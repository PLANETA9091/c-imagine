package dev.cim.f2v;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.List;

/** Explicit full three-cell probe: one shared local clock, three independently sampled
 * real native block entities, four physical display parts. Production routing and
 * the independent native client clock remain outside this fixture.
 */
final class NativeKineticFixture {
    static final String FLAG="cim.f2v.kineticFullFixture";
    static final String MOTOR_STATE="create:creative_motor[facing=east]";
    static final String HOUSING_HASH="cim.f2v.kineticHousingHash";
    static final String MOTOR_HASH="cim.f2v.kineticMotorNormalHash";
    static boolean enabled(){return Boolean.getBoolean(FLAG);}
    static String key(String property){
        String h=System.getProperty(property);
        if(h==null||!h.matches("[0-9a-f]{16}"))throw new IllegalArgumentException("missing native fixture "+property);
        return MOTOR_STATE+"#q"+h;
    }
    private final GalleryPlugin plugin;
    private static final class Part {
        final ItemDisplay display; final boolean rotating;
        float rpm=Float.NaN;
        double angle=Double.NaN;
        Quaternionf rotation;
        Part(ItemDisplay e,boolean moving){display=e;rotating=moving;}
        void pose(long tick,float actualSpeed){
            if(!display.isValid())throw new IllegalStateException("native fixture display invalid");
            double next=rotating?NativeKineticProbe.deltaDegrees(tick,actualSpeed):0;
            if(Float.compare(actualSpeed,rpm)!=0) {
                rpm=actualSpeed; angle=Double.NaN;
                display.setInterpolationDuration(rotating&&rpm!=0?1:0);
            }
            if(Double.compare(next,angle)==0)return;
            Quaternionf q=new Quaternionf().rotateX((float)Math.toRadians(next)).rotateY((float)Math.PI);
            if(rotation!=null&&rotation.dot(q)<0)q.set(-q.x,-q.y,-q.z,-q.w);
            display.setTransformation(new Transformation(new Vector3f(),q,new Vector3f(1,1,1),new Quaternionf()));
            display.setInterpolationDelay(0);
            rotation=q;angle=next;
        }
        void remove(){display.remove();}
    }
    private Part shaft,neighbor,housing,motor;
    private GalleryPack.Resolved housingModel,motorModel;
    private long clock;
    NativeKineticFixture(GalleryPlugin p){plugin=p;}
    private Part spawn(GalleryPack.Resolved row,int x,boolean moving) {
        if(row.lightBlock()<0||row.lightSky()<0)throw new IllegalArgumentException("capture light missing");
        var world=plugin.getServer().getWorlds().getFirst();
        ItemStack paper=new ItemStack(Material.PAPER);
        paper.editMeta(m->{var cmd=m.getCustomModelDataComponent();cmd.setFloats(List.of(row.cmd()));m.setCustomModelDataComponent(cmd);});
        ItemDisplay e=world.spawn(new Location(world,x+.5,-56.5,9.5),ItemDisplay.class,it->{
            it.setItemStack(paper);it.setBillboard(Display.Billboard.FIXED);it.addScoreboardTag("cimgal");it.setBrightness(new Display.Brightness(row.lightBlock(),row.lightSky()));it.setInterpolationDuration(0);
        });
        plugin.getLogger().info("native-full-fixture spawn part="+(moving?"rotating":"housing")+" x="+x+" cmd="+row.cmd()+" model="+row.stateId());
        return new Part(e,moving);
    }
    void start(GalleryPack.Resolved shaftRow,GalleryPack.Resolved housingRow,GalleryPack.Resolved motorRow) {
        stop();clock=0;
        if(!NativeKineticProbe.capture().equals(GalleryPack.galleryLookupKey(shaftRow.stateId()))||
           !key(HOUSING_HASH).equals(GalleryPack.galleryLookupKey(housingRow.stateId()))||
           !key(MOTOR_HASH).equals(GalleryPack.galleryLookupKey(motorRow.stateId())))throw new IllegalArgumentException("native fixture model identity");
        housingModel=housingRow;motorModel=motorRow;
        try{shaft=spawn(shaftRow,32,true);neighbor=spawn(shaftRow,33,true);}catch(RuntimeException e){stop();throw e;}
    }
    void adoptMotor(){
        if(motor!=null||housing!=null||housingModel==null||motorModel==null)throw new IllegalStateException("invalid motor display lifecycle");
        try{housing=spawn(housingModel,31,false);housing.pose(clock,0);motor=spawn(motorModel,31,true);}
        catch(RuntimeException e){removeMotor();throw e;}
    }
    void removeMotor(){if(motor!=null){motor.remove();motor=null;}if(housing!=null){housing.remove();housing=null;}}
    void sample(float center,float adjoining,Float actualMotor){
        if(shaft==null||neighbor==null)throw new IllegalStateException("missing fixtures");
        clock++;shaft.pose(clock,center);neighbor.pose(clock,adjoining);
        if(actualMotor!=null){
            if(housing==null||motor==null)throw new IllegalStateException("native motor not represented");
            housing.pose(clock,0);motor.pose(clock,actualMotor);
        }else if(motor!=null||housing!=null)throw new IllegalStateException("removed native motor still represented");
    }
    String status(){
        return "full-fixture=true clock="+clock+" center="+(shaft==null?"absent":shaft.rpm)+" neighbor="+(neighbor==null?"absent":neighbor.rpm)+" motor-speed="+(motor==null?"absent":motor.rpm)+" visible-parts="+((shaft==null?0:1)+(neighbor==null?0:1)+(motor==null?0:1)+(housing==null?0:1));
    }
    void stop(){removeMotor();if(shaft!=null){shaft.remove();shaft=null;}if(neighbor!=null){neighbor.remove();neighbor=null;}}
}
