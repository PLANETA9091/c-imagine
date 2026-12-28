package dev.cim.hud;

import dev.cim.f2v.BlockLooks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3d;

/**
 * Experimental real-model player-private Ponder renderer. Uses actual
 * vanilla BlockDisplay and exact source ItemDisplay definitions, not GUI
 * screenshots. The affine camera-plane transform preserves source X/Y and
 * orders the geometry with compressed depth. Perspective, diffuse shading,
 * fades, BE visuals and target GUI comparison are still distinct gates.
 * No global shader changes; ordinary players never see the scene entities.
 */
final class PonderDisplayRenderer implements AutoCloseable {
    private static final double LEGACY_DISTANCE=4.0,DEFAULT_DEPTH_COMPRESSION=0.00006;
    private static final int MAX_DISPLAY_PIECES=2048;
    private final Player player;
    private final JavaPlugin plugin;
    private final Location anchor;
    private final Vector forward,right,up;
    private final double distance,halfY,depthCompression;
    private final Set<String> transformReceipts=new HashSet<>();
    private record Key(int section,PonderTimeline.Position pos,int part){}
    private record Rendered(Display display,String model,String state,double[] transform,int light){}
    private final Map<Key,Rendered> live=new HashMap<>();
    private final Map<Integer,Rendered> guiLive=new HashMap<>();
    private boolean closed;
    PonderDisplayRenderer(Player player,JavaPlugin plugin,double fixtureFov){
        this.player=player;this.plugin=plugin;
        if(fixtureFov<30||fixtureFov>110)throw new IllegalArgumentException("fixture camera FOV");
        Location eye=player.getEyeLocation();forward=eye.getDirection().normalize();
        right=forward.clone().crossProduct(new Vector(0,1,0)).normalize();
        up=right.clone().crossProduct(forward).normalize();
        anchor=eye.clone();anchor.setYaw(0);anchor.setPitch(0);
        // A world-sized GUI plane can intersect the actual floor. Scale
        // distance, lateral extent and native depth together, preserving
        // their exact projection ratios while moving the whole tutorial
        // in front of nearby world geometry. Legacy distance stays default
        // until near-plane compatibility is tested on actual clients.
        distance=Double.parseDouble(System.getProperty("cim.ponder.distance",
                String.valueOf(LEGACY_DISTANCE)));
        if(!Double.isFinite(distance)||distance<.20||distance>LEGACY_DISTANCE)
            throw new IllegalArgumentException("fixture private plane distance");
        halfY=distance*Math.tan(Math.toRadians(fixtureFov/2));
        double legacyDepth=Double.parseDouble(System.getProperty("cim.ponder.depthCompression",
                String.valueOf(DEFAULT_DEPTH_COMPRESSION)));
        if(!Double.isFinite(legacyDepth)||legacyDepth<0.00002||legacyDepth>0.002)
            throw new IllegalArgumentException("fixture depth compression range");
        depthCompression=legacyDepth*distance/LEGACY_DISTANCE;
    }
    private Vector point(PonderProjection source,PonderRenderPlan.Piece piece,double x,double y,double z){
        var section=piece.transform().nativeMatrix();
        var q=source.projectSection(section,x,y,z);
        double nx=2*q.x()/source.width()-1,ny=1-2*q.y()/source.height();
        double halfX=halfY*source.width()/source.height();
        // Keep native depth ordering; exact orthographic target remains a separate gate.
        double depth=distance-(q.nativeZ()-200)*depthCompression;
        return right.clone().multiply(nx*halfX).add(up.clone().multiply(ny*halfY)).add(forward.clone().multiply(depth));
    }
    private static double[] localPoint(PonderRenderPlan.Piece piece,double x,double y,double z){
        var m=piece.localMatrix();
        if(m.isEmpty())return new double[]{x,y,z};
        return new double[]{
                m.get(0)*x+m.get(4)*y+m.get(8)*z+m.get(12),
                m.get(1)*x+m.get(5)*y+m.get(9)*z+m.get(13),
                m.get(2)*x+m.get(6)*y+m.get(10)*z+m.get(14)};
    }
    private Vector entityPoint(PonderProjection source,PonderRenderPlan.Piece p,double x,double y,double z){
        double[] a=localPoint(p,x,y,z);
        return point(source,p,p.pos().x()+a[0],p.pos().y()+a[1],p.pos().z()+a[2]);
    }
    private double[] matrix(PonderProjection source,PonderRenderPlan.Piece p){
        double x=p.pos().x(),y=p.pos().y(),z=p.pos().z();
        Vector origin;
        Vector[] axes=new Vector[3];
        if(p.vanilla()){
            origin=point(source,p,x,y,z);
            axes[0]=point(source,p,x+1,y,z).subtract(origin);
            axes[1]=point(source,p,x,y+1,z).subtract(origin);
            axes[2]=point(source,p,x,y,z+1).subtract(origin);
        }else if(!p.localMatrix().isEmpty()){
            // Native entity mesh vertices are in block coordinates. Apply
            // the observed model-space rigid pose before the original
            // virtual section and camera transforms. Item carriers reverse
            // X/Z on their fixed display context, as the ordinary lane does.
            origin=entityPoint(source,p,.5,.5,.5);
            axes[0]=entityPoint(source,p,-.5,.5,.5).subtract(origin);
            axes[1]=entityPoint(source,p,.5,1.5,.5).subtract(origin);
            axes[2]=entityPoint(source,p,.5,.5,-.5).subtract(origin);
        }else{
            // Item models have their local origin at the block center and the
            // vanilla item_display yaw correction. Use real authored look rotations.
            x+=.5;y+=.5;z+=.5;
            origin=point(source,p,x,y,z);
            Quaternionf rotation=BlockLooks.rotation(p.rotX(),p.rotY()).rotateY((float)Math.PI);
            for(int i=0;i<3;i++){
                Vector3f axis=new Vector3f(i==0?1:0,i==1?1:0,i==2?1:0);
                rotation.transform(axis);
                axes[i]=point(source,p,x+axis.x,y+axis.y,z+axis.z).subtract(origin);
            }
        }
        // Preserve the analytic camera-space rows in double precision until
        // quaternion/scale factorization. Premature floats would destroy
        // the tiny depth axis at arbitrary camera headings.
        double[] result=new double[16];
        for(int i=0;i<3;i++){result[i*4]=axes[i].getX();result[i*4+1]=axes[i].getY();result[i*4+2]=axes[i].getZ();}
        result[12]=origin.getX();result[13]=origin.getY();result[14]=origin.getZ();result[15]=1;
        for(double v:result)if(!Double.isFinite(v))throw new IllegalStateException("nonfinite target display matrix");
        return result;
    }
    private void configure(Display d,PonderRenderPlan.Piece piece){
        d.setVisibleByDefault(false);d.setPersistent(false);
        d.setBillboard(Display.Billboard.FIXED);d.setViewRange(2);
        d.setDisplayWidth(10);d.setDisplayHeight(10);
        d.setBrightness(new Display.Brightness(piece.transform().blockLight(),piece.transform().skyLight()));
        d.setInterpolationDuration(0);d.setInterpolationDelay(0);
        d.setShadowRadius(0);d.setShadowStrength(0);
    }
    private void setExactTransform(Display display,double[] transform){
        try{
            var c=PonderAffineTransform.factor(transform,
                    new Vector3d(right.getX(),right.getY(),right.getZ()),
                    new Vector3d(up.getX(),up.getY(),up.getZ()),
                    new Vector3d(-forward.getX(),-forward.getY(),-forward.getZ()));
            display.setTransformation(new org.bukkit.util.Transformation(
                    c.translation(),c.left(),c.scale(),c.right()));
        }catch(IllegalArgumentException unsupported){
            if(!Boolean.getBoolean("cim.ponder.approximateTransform"))throw unsupported;
            plugin.getLogger().warning("[cim-ponder] explicit approximate transform fallback: "+unsupported.getMessage());
            float[] legacy=new float[16];
            for(int i=0;i<16;i++)legacy[i]=(float)transform[i];
            display.setTransformationMatrix(new Matrix4f().set(legacy));
        }
    }
    private Display spawn(PonderRenderPlan.Piece piece,double[] transform){
        Display display;
        if(piece.vanilla()){
            var data=Bukkit.createBlockData(piece.state().canonical());
            display=anchor.getWorld().spawn(anchor,BlockDisplay.class,d->{
                configure(d,piece);d.setBlock(data);setExactTransform(d,transform);
            });
        }else{
            ItemStack item=new ItemStack(Material.PAPER);
            var meta=item.getItemMeta();
            NamespacedKey key=NamespacedKey.fromString(piece.model());
            if(key==null)throw new IllegalArgumentException("invalid original-model key "+piece.model());
            meta.setItemModel(key);item.setItemMeta(meta);
            display=anchor.getWorld().spawn(anchor,ItemDisplay.class,d->{
                configure(d,piece);d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setItemStack(item);setExactTransform(d,transform);
            });
        }
        if(Boolean.getBoolean("cim.ponder.transformReceipt")&&piece.model()!=null
                &&transformReceipts.add(piece.model())){
            var actual=display.getTransformation();
            Matrix4f reconstructed=new Matrix4f().translation(actual.getTranslation())
                    .rotate(actual.getLeftRotation()).scale(actual.getScale())
                    .rotate(actual.getRightRotation());
            float[] seen=reconstructed.get(new float[16]);double residual=0;
            for(int i=0;i<16;i++)residual=Math.max(residual,Math.abs(seen[i]-transform[i]));
            plugin.getLogger().info("[cim-ponder] actual transform receipt model="+piece.model()+
                    " depth="+depthCompression+" scale="+actual.getScale()+
                    " matrix_error="+residual+" expected="+java.util.Arrays.toString(transform)+
                    " actual="+java.util.Arrays.toString(seen));
        }
        player.showEntity(plugin,display);
        return display;
    }
    int apply(PonderRenderPlan.Plan plan){
        if(closed)throw new IllegalStateException("closed source scene");
        if(plan.projection()==null)throw new IllegalArgumentException("missing proven native projection");
        if(plan.pieces().size()>MAX_DISPLAY_PIECES)throw new IllegalArgumentException("fixture display bound");
        Set<Key> active=new HashSet<>();Map<String,Integer> ordinals=new HashMap<>();
        for(var piece:plan.pieces()){
            String identity=piece.section()+":"+piece.pos();
            int part=ordinals.merge(identity,1,Integer::sum)-1;
            Key key=new Key(piece.section(),piece.pos(),part);active.add(key);
            double[] transform=matrix(plan.projection(),piece);
            Rendered old=live.get(key);
            String model=piece.model(),state=piece.state().canonical();
            int light=piece.transform().blockLight()*16+piece.transform().skyLight();
            if(old==null||((old.model==null)!=(model==null))||!old.display.isValid()){
                if(old!=null)old.display.remove();
                live.put(key,new Rendered(spawn(piece,transform),model,state,transform,light));
            }else{
                if(model!=null&&!java.util.Objects.equals(old.model,model)){
                    ItemDisplay display=(ItemDisplay)old.display;
                    ItemStack item=display.getItemStack();
                    var meta=item.getItemMeta();
                    meta.setItemModel(NamespacedKey.fromString(model));item.setItemMeta(meta);
                    display.setItemStack(item);
                }
                if(piece.vanilla()&&!old.state.equals(state))((BlockDisplay)old.display).setBlock(Bukkit.createBlockData(state));
                if(!java.util.Arrays.equals(transform,old.transform))setExactTransform(old.display,transform);
                if(old.light()!=light)old.display.setBrightness(new Display.Brightness(light/16,light%16));
                live.put(key,new Rendered(old.display,model,state,transform,light));
            }
        }
        for(var key:new ArrayList<>(live.keySet()))if(!active.contains(key))live.remove(key).display.remove();
        return live.size();
    }
    private Vector guiPoint(PonderGuiDrawPlan.Draw draw,int width,int height,double x,double y,double z){
        double[] p=draw.at(x,y,z);
        // A standalone GUI draw's native center is at its own depth, not
        // the board's reference depth. Match the exact projected center
        // and scale while keeping the original model transform affine.
        double centerDepth=distance-(draw.matrix().get(14)-200)*depthCompression;
        double itemHalfY=halfY*centerDepth/distance;
        double halfX=itemHalfY*width/height;
        double depth=distance-(p[2]-200)*depthCompression;
        if(depth<.1)throw new IllegalArgumentException("native GUI item outside safe camera plane");
        return right.clone().multiply((2*p[0]/width-1)*halfX)
                .add(up.clone().multiply((1-2*p[1]/height)*itemHalfY))
                .add(forward.clone().multiply(depth));
    }
    private double[] guiMatrix(PonderGuiDrawPlan.Draw draw,int width,int height){
        Vector o=guiPoint(draw,width,height,.5,.5,.5);
        Vector[] axes={guiPoint(draw,width,height,-.5,.5,.5).subtract(o),
                guiPoint(draw,width,height,.5,1.5,.5).subtract(o),
                guiPoint(draw,width,height,.5,.5,-.5).subtract(o)};
        double[] result=new double[16];
        for(int i=0;i<3;i++){result[i*4]=axes[i].getX();result[i*4+1]=axes[i].getY();result[i*4+2]=axes[i].getZ();}
        result[12]=o.getX();result[13]=o.getY();result[14]=o.getZ();result[15]=1;
        return result;
    }
    private ItemStack guiItem(String model){
        ItemStack item=new ItemStack(Material.PAPER);
        var meta=item.getItemMeta();
        NamespacedKey key=NamespacedKey.fromString(model);
        if(key==null)throw new IllegalArgumentException("invalid original GUI model key");
        meta.setItemModel(key);item.setItemMeta(meta);return item;
    }
    int applyGui(com.google.gson.JsonObject frame){
        if(closed)throw new IllegalStateException("closed source scene");
        var draws=PonderGuiDrawPlan.from(frame);
        int width=frame.get("guiWidth").getAsInt(),height=frame.get("guiHeight").getAsInt();
        if(width<1||height<1)throw new IllegalArgumentException("invalid original GUI dimensions");
        for(int i=0;i<draws.size();i++){
            var draw=draws.get(i);double[] transform=guiMatrix(draw,width,height);
            Rendered old=guiLive.get(i);
            ItemDisplay display;
            if(old==null||!old.display.isValid()){
                if(old!=null)old.display.remove();
                display=anchor.getWorld().spawn(anchor,ItemDisplay.class,d->{
                    d.setVisibleByDefault(false);d.setPersistent(false);
                    d.setBillboard(Display.Billboard.FIXED);d.setViewRange(2);
                    d.setDisplayWidth(10);d.setDisplayHeight(10);
                    d.setBrightness(new Display.Brightness(15,15));
                    d.setInterpolationDuration(0);d.setInterpolationDelay(0);
                    d.setShadowRadius(0);d.setShadowStrength(0);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setItemStack(guiItem(draw.model()));setExactTransform(d,transform);
                });
                player.showEntity(plugin,display);
            }else{
                display=(ItemDisplay)old.display;
                if(!old.model.equals(draw.model()))display.setItemStack(guiItem(draw.model()));
                if(!java.util.Arrays.equals(transform,old.transform))setExactTransform(display,transform);
            }
            guiLive.put(i,new Rendered(display,draw.model(),draw.item(),transform,255));
        }
        for(int index:new ArrayList<>(guiLive.keySet()))if(index>=draws.size())guiLive.remove(index).display.remove();
        return guiLive.size();
    }
    @Override public void close(){
        closed=true;for(Rendered value:live.values())value.display.remove();live.clear();
        for(Rendered value:guiLive.values())value.display.remove();guiLive.clear();
    }
}
