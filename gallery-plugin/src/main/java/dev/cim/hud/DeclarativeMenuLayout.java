package dev.cim.hud;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;

/** Resolve a screen from the actual native MenuType identity and native semantic
 * membership, not the block ID, registry name heuristic or server slot x/y.
 * The positioning contract is the source declarative family's Position and
 * SlotGridLayout operations. Unsupported dynamic layout is reported, not guessed.
 */
public final class DeclarativeMenuLayout {
    public record NativeSlot(int index, String semantic, int order, boolean fixed) {}
    public record RawSlot(int index,int containerSlot,String owner,String slotClass) {}
    public record NativeIcon(String sprite,float opacity,boolean withItem,boolean enabled) {}
    public record Native(String type,String menuClass,Set<String> fields,List<NativeSlot> slots,List<String> gaps,Map<Integer,NativeIcon> icons,long epoch,List<RawSlot> rawSlots) {
        public Native(String type,String menuClass,Set<String> fields,List<NativeSlot> slots,List<String> gaps){
            this(type,menuClass,fields,slots,gaps,Map.of(),-1,List.of());
        }
        public static Native parse(String receipt) {
            String type=null,menuClass=null;long epoch=-1;
            Set<String> fields=new HashSet<>();
            List<NativeSlot> slots=new ArrayList<>();
            List<String> gaps=new ArrayList<>();
            Set<Integer> indexes=new HashSet<>();
            Map<Integer,NativeIcon> icons=new HashMap<>();
            List<RawSlot> rawSlots=new ArrayList<>();Set<Integer> rawIndexes=new HashSet<>();
            for(String line:receipt.split("\n")){
                String[] f=line.split("\t",-1);
                switch(f[0]){
                    case "menu-layout" -> {if(f.length!=3||type!=null)throw new IllegalArgumentException("bad menu header");type=f[1];menuClass=f[2].replace('.','/');}
                    case "menu-epoch" -> {if(f.length!=2||epoch!=-1)throw new IllegalArgumentException("bad menu epoch");epoch=Long.parseLong(f[1]);}
                    case "menu-field" -> {if(f.length!=2)throw new IllegalArgumentException("bad field");fields.add(f[1]);}
                    case "slot-native" -> {
                        if(f.length!=5||(!f[3].equals("player")&&!f[3].equals("menu")))throw new IllegalArgumentException("bad raw native slot");
                        int index=Integer.parseInt(f[1]),container=Integer.parseInt(f[2]);
                        if(index<0||container<0||!rawIndexes.add(index)||f[4].isBlank())throw new IllegalArgumentException("invalid raw native slot");
                        rawSlots.add(new RawSlot(index,container,f[3],sourceClass(f[4])));
                    }
                    case "slot-semantic" -> {
                        if(f.length!=5||(!f[4].equals("fixed")&&!f[4].equals("resizable")))throw new IllegalArgumentException("bad semantic");
                        int idx=Integer.parseInt(f[1]),order=Integer.parseInt(f[3]);
                        if(idx<0||order<0||!indexes.add(idx))throw new IllegalArgumentException("duplicate/invalid slot");
                        slots.add(new NativeSlot(idx,f[2],order,f[4].equals("fixed")));
                    }
                    case "slot-icon" -> {
                        if(f.length!=6)throw new IllegalArgumentException("bad slot icon");
                        int idx=Integer.parseInt(f[1]);float opacity=Float.parseFloat(f[3]);
                        if(!Float.isFinite(opacity)||opacity<0||opacity>1||icons.put(idx,new NativeIcon(f[2],opacity,Boolean.parseBoolean(f[4]),Boolean.parseBoolean(f[5])))!=null)
                            throw new IllegalArgumentException("invalid slot icon");
                    }
                    case "slot-gap","semantic-gap","slot-icon-gap" -> gaps.add(line);
                    default -> {if(!line.isBlank())throw new IllegalArgumentException("unexpected native schema "+f[0]);}
                }
            }
            if(type==null||(fields.isEmpty()&&rawSlots.isEmpty()))throw new IllegalArgumentException("no proven native menu identity");
            if(!indexes.containsAll(icons.keySet()))throw new IllegalArgumentException("icon for unknown native slot");
            return new Native(type,menuClass,Set.copyOf(fields),List.copyOf(slots),List.copyOf(gaps),Map.copyOf(icons),epoch,List.copyOf(rawSlots));
        }
    }
    static String sourceClass(String name){return name.replace('.','/').replaceFirst("^cim/shadow/mc1211/","");}
    public record Slot(int menuIndex,int x,int y,String semantic) {}
    public record NumberButton(int x,int y,int width,int height,int delta,int alternate){}
    public record Numeric(String key,String getter,String action,String payloadClass,String artPrefix,int inputX,int inputY,int inputWidth,int inputHeight,int normalWash,int hoverWash,List<NumberButton> buttons){}
    public record NumberHit(Numeric numeric,NumberButton button){}
    public record Navigation(String key,int x,int y,int width,int height,String icon,String payloadClass,String factory,List<String> args){}
    public record Resolved(String source,String screenClass,String backgroundSprite,int width,int height,
                           List<Slot> slots,List<String> gaps,JsonObject style,int labelWash,List<Navigation> navigation,List<Numeric> numbers) {
        public boolean completeSlots(){return gaps.isEmpty();}
        /** Draw/click coordinate is relative to the centre-aligned source background. */
        public int originX(){return -width/2-1;}
        public int originY(){return -height/2-1;}
        public Numeric inputAt(double x,double y){
            double sx=x-originX(),sy=y-originY();
            for(Numeric n:numbers)if(sx>=n.inputX&&sx<n.inputX+n.inputWidth&&sy>=n.inputY&&sy<n.inputY+n.inputHeight)return n;
            return null;
        }
        public NumberHit numberAt(double x,double y){
            double sx=x-originX(),sy=y-originY();
            for(Numeric n:numbers)for(NumberButton b:n.buttons)
                if(sx>=b.x&&sx<b.x+b.width&&sy>=b.y&&sy<b.y+b.height)return new NumberHit(n,b);
            return null;
        }
        public Navigation widgetAt(double x,double y){
            double sx=x-originX(),sy=y-originY();
            return navigation.stream().filter(w->sx>=w.x&&sx<w.x+w.width&&sy>=w.y&&sy<w.y+w.height).findFirst().orElse(null);
        }
        public Slot at(double x,double y){
            double sx=x-originX(),sy=y-originY();
            return slots.stream().filter(s->sx>=s.x&&sx<s.x+16&&sy>=s.y&&sy<s.y+16).findFirst().orElse(null);
        }
    }
    private final JsonArray styles;
    private final WidgetAtlas atlas;
    private DeclarativeMenuLayout(JsonArray styles,WidgetAtlas atlas){this.styles=styles;this.atlas=atlas;}
    public static DeclarativeMenuLayout load(Path actualPack)throws IOException{
        try(ZipFile zip=new ZipFile(actualPack.toFile())){
            var s=zip.getEntry(DeclarativeScreenArt.MANIFEST);
            var a=zip.getEntry(WidgetAtlas.MANIFEST);
            if(s==null||a==null)throw new IOException("served pack has no native declarative art");
            try(var in=zip.getInputStream(s);var ai=zip.getInputStream(a)){
                return new DeclarativeMenuLayout(JsonParser.parseString(new String(in.readAllBytes(),StandardCharsets.UTF_8)).getAsJsonArray(),WidgetAtlas.read(ai.readAllBytes()));
            }
        }
    }
    public Resolved resolve(Native nativeMenu){
        JsonObject chosen=null, registration=null;
        for(var element:styles){
            JsonObject entry=element.getAsJsonObject();
            if(!entry.has("sourceRegistrations"))continue;
            for(var rr:entry.getAsJsonArray("sourceRegistrations")){
                JsonObject reg=rr.getAsJsonObject();
                if(!nativeMenu.menuClass.equals(reg.get("menuClass").getAsString())
                        ||!nativeMenu.fields.contains(reg.get("menuField").getAsString()))continue;
                if(chosen!=null)throw new IllegalArgumentException("ambiguous source native registration");
                chosen=entry;registration=reg;
            }
        }
        if(chosen==null||!chosen.has("backgroundSprite"))throw new IllegalArgumentException("no exact source screen background");
        String sprite=chosen.get("backgroundSprite").getAsString();
        if(!atlas.has(sprite))throw new IllegalArgumentException("missing served sprite");
        JsonObject style=chosen.getAsJsonObject("style");
        JsonArray bounds=style.getAsJsonObject("background").getAsJsonArray("srcRect");
        int width=bounds.get(2).getAsInt(),height=bounds.get(3).getAsInt();
        List<Slot> slots=new ArrayList<>();
        List<String> gaps=new ArrayList<>(nativeMenu.gaps);
        JsonObject definitions=style.getAsJsonObject("slots");
        Map<String,Set<Integer>> groupOrders=new HashMap<>();
        List<NativeSlot> activeUpgrades=nativeMenu.slots.stream().filter(s->s.semantic.equals("UPGRADE"))
                .sorted(java.util.Comparator.comparingInt(NativeSlot::order)).toList();
        JsonObject widgets=style.getAsJsonObject("widgets");
        for(NativeSlot slot:nativeMenu.slots){
            if(!groupOrders.computeIfAbsent(slot.semantic,k->new HashSet<>()).add(slot.order)){
                gaps.add("duplicate semantic order "+slot.index);continue;
            }
            boolean upgrade=slot.semantic.equals("UPGRADE")&&slot.fixed&&registration.has("upgradePanel")
                    &&registration.get("upgradePanel").getAsString().equals("source:appeng/client/gui/widgets/UpgradesPanel")
                    &&widgets!=null&&widgets.has("upgrades")&&activeUpgrades.size()<=8;
            if(!slot.fixed||(!upgrade&&(definitions==null||!definitions.has(slot.semantic)))){
                gaps.add("unsupported slot layout "+slot.index+" "+slot.semantic);continue;
            }
            JsonObject pos=upgrade?widgets.getAsJsonObject("upgrades"):definitions.getAsJsonObject(slot.semantic);
            if(pos.has("hidden")&&pos.get("hidden").getAsBoolean())continue;
            int x=axis(pos,"left","right",width),y=axis(pos,"top","bottom",height);
            String grid=pos.has("grid")?pos.get("grid").getAsString():"";
            int i=slot.order;
            // Native UpgradesPanel.updateBeforeRender uses x+1,y+6,
            // then +18 for each active member, not the server's 0,0.
            if(upgrade){x+=1;y+=6+18*activeUpgrades.indexOf(slot);grid="";}
            switch(grid){
                case "" -> {}
                case "HORIZONTAL" -> x+=18*i;
                case "VERTICAL" -> y+=18*i;
                case "BREAK_AFTER_9COLS","BREAK_AFTER_3COLS","BREAK_AFTER_2COLS" -> {
                    int cols=grid.charAt("BREAK_AFTER_".length())-'0';
                    x+=18*(i%cols);y+=18*(i/cols);
                }
                case "IO_BUS_CONFIG" -> {
                    int[][] offsets={{0,0},{-18,0},{18,0},{0,-18},{0,18},{-18,-18},{18,-18},{-18,18},{18,18}};
                    x+=offsets[i%offsets.length][0];y+=offsets[i%offsets.length][1];
                }
                default -> {gaps.add("unknown native grid "+grid);continue;}
            }
            boolean overlaps=false;
            for(Slot prior:slots)if(x<prior.x+16&&x+16>prior.x&&y<prior.y+16&&y+16>prior.y){overlaps=true;break;}
            if(x<0||y<0||x+16>width+(upgrade?28:0)||y+16>height||overlaps){
                gaps.add("out-of-bounds/overlap slot "+slot.index);continue;
            }
            slots.add(new Slot(slot.index,x,y,slot.semantic));
        }
        List<Navigation> nav=new ArrayList<>();
        if(registration.has("navigationWidgets")&&widgets!=null)for(var element:registration.getAsJsonArray("navigationWidgets")){
            JsonObject w=element.getAsJsonObject();String key=w.get("key").getAsString();
            if(!widgets.has(key)||!w.get("widgetClass").getAsString().equals("appeng/client/gui/widgets/TabButton"))continue;
            JsonObject pos=widgets.getAsJsonObject(key);
            if(!pos.has("width")||!pos.has("height"))continue;
            int x=axis(pos,"left","right",width),y=axis(pos,"top","bottom",height);
            int ww=pos.get("width").getAsInt(),hh=pos.get("height").getAsInt();
            String icon=w.get("icon").getAsString();
            if(ww!=20||hh!=20||!atlas.has(icon)||!atlas.has("appeng/client/gui/Icon.TAB_BUTTON_BACKGROUND"))continue;
            List<String> args=new ArrayList<>();for(var a:w.getAsJsonArray("args"))args.add(a.getAsString());
            nav.add(new Navigation(key,x,y,ww,hh,icon,w.get("payloadClass").getAsString(),w.get("factory").getAsString(),List.copyOf(args)));
        }
        List<Numeric> numbers=new ArrayList<>();
        if(registration.has("numericWidgets")&&widgets!=null)for(var element:registration.getAsJsonArray("numericWidgets")){
            JsonObject n=element.getAsJsonObject();String key=n.get("key").getAsString(),input=n.get("input").getAsString();
            if(!n.has("artPrefix")||!n.has("normalColorWash")||!n.has("hoverColorWash")||!widgets.has(key)||!widgets.has(input))continue;
            JsonObject boundsN=widgets.getAsJsonObject(key),inputN=widgets.getAsJsonObject(input);
            int x=axis(boundsN,"left","right",width),y=axis(boundsN,"top","bottom",height);
            int ix=axis(inputN,"left","right",width),iy=axis(inputN,"top","bottom",height);
            int iw=inputN.get("width").getAsInt(),ih=inputN.get("height").getAsInt();
            List<NumberButton> buttons=new ArrayList<>();
            for(var bb:n.getAsJsonArray("buttons")){
                JsonObject b=bb.getAsJsonObject();
                buttons.add(new NumberButton(x+b.get("dx").getAsInt(),y+b.get("dy").getAsInt(),b.get("w").getAsInt(),b.get("h").getAsInt(),b.get("delta").getAsInt(),b.get("alternate").getAsInt()));
            }
            numbers.add(new Numeric(key,n.get("getter").getAsString(),n.get("action").getAsString(),n.get("payloadClass").getAsString(),n.get("artPrefix").getAsString(),ix,iy,iw,ih,n.get("normalColorWash").getAsInt(),n.get("hoverColorWash").getAsInt(),List.copyOf(buttons)));
        }
        return new Resolved(chosen.get("source").getAsString(),registration.get("screenClass").getAsString(),sprite,
                width,height,List.copyOf(slots),List.copyOf(gaps),style.deepCopy(),chosen.has("labelWash")?chosen.get("labelWash").getAsInt():-1,List.copyOf(nav),List.copyOf(numbers));
    }
    /** Diagnostic only: compare a native server schema receipt to an independently
     * captured native client slot list. Capture coordinates never feed resolve(). */
    public static void main(String[] args)throws IOException{
        if(args.length!=3)throw new IllegalArgumentException("usage: pack schema-receipt native-client.tsv");
        List<String> truth=java.nio.file.Files.readAllLines(Path.of(args[2]));
        String[] header=truth.getFirst().split("\\t");
        Map<Integer,Slot> expected=new HashMap<>();
        for(String row:truth){
            String[] f=row.split("\\t");
            if(f[0].equals("slot"))expected.put(Integer.parseInt(f[5]),new Slot(Integer.parseInt(f[5]),Integer.parseInt(f[1]),Integer.parseInt(f[2]),"truth"));
        }
        StringBuilder selected=new StringBuilder();boolean taking=false;
        for(String row:java.nio.file.Files.readAllLines(Path.of(args[1]))){
            String[] f=row.split("\\t");
            if(f[0].equals("menu-layout")){
                if(taking)break;
                taking=f.length==3&&f[1].equals(header[1])&&f[2].equals(header[2]);
            }else if(taking&&!Set.of("menu-field","menu-epoch","slot-semantic","slot-gap","semantic-gap","slot-icon","slot-icon-gap").contains(f[0]))break;
            if(taking)selected.append(row).append('\n');
        }
        var result=load(Path.of(args[0])).resolve(Native.parse(selected.toString()));
        int correct=0;
        for(Slot slot:result.slots){
            Slot prior=expected.get(slot.menuIndex);
            if(prior!=null&&prior.x==slot.x&&prior.y==slot.y)correct++;
            else System.out.println("mismatch "+slot+" expected "+prior);
        }
        System.out.println(header[1]+" native client exact positions: "+correct+"/"+expected.size()
                +", resolved "+result.slots.size()+", gaps "+result.gaps);
        if(!result.completeSlots()||correct!=expected.size()||result.slots.size()!=expected.size())
            throw new IllegalStateException("native source coordinate mismatch");
    }

    private static int axis(JsonObject p,String near,String far,int extent){
        return p.has(near)?p.get(near).getAsInt():p.has(far)?extent-p.get(far).getAsInt():0;
    }
}
