package dev.cim.f2v;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.block.BlockFace;

/** Console-only real-native fixture census and callback proof. No screen
 * rendering claim. The actual blocks represent different native behaviours;
 * the test derives candidate rays from each actual native source anchor,
 * then drives the same generic provider without block-specific input code.
 */
final class NativeWidgetFamilyProbe {
    static final String FLAG="cim.f2v.nativeWidgetFamilyProbe";
    private static final String ACTOR="widgetprobe";
    private final Function<String,String> request;
    private final UUID actor=UUID.randomUUID();
    private NativeWidgetFamilyProbe(Function<String,String> request){this.request=request;}
    static String run(){
        if(!Boolean.getBoolean(FLAG)||!LiveBridge.ready())throw new IllegalStateException("native family fixture not available");
        Function<String,String> bridge=LiveBridge.entry();
        if(bridge==null)throw new IllegalStateException("native bridge absent");
        return new NativeWidgetFamilyProbe(bridge).test();
    }
    private String call(String text){
        String r=request.apply(text);
        if(r==null||r.startsWith("error\t"))throw new IllegalStateException("native widget test "+r);
        return r;
    }
    private String test(){
        StringBuilder out=new StringBuilder("native-widget-family-proof\n");
        List<String> fixtures=List.of("create:creative_motor[facing=east]","create:rotation_speed_controller","create:pulse_repeater");
        int x=52;
        for(String state:fixtures){
            String cell=(x++)+"\t-57\t12",id=state.split("\\[")[0];
            if(!call("save\t"+cell).isBlank())throw new IllegalStateException("fixture occupied "+cell);
            boolean adopted=false;
            try{
                String a=call("adopt\t"+cell+"\t"+id+"\t"+state);
                if(!a.startsWith("adopted\t"))throw new IllegalStateException("adopt failed "+a);
                adopted=true;
                String census=call("widget-census\t"+cell);
                out.append(census);
                String ray=null,hit=null;
                for(String line:census.split("\n")){
                    if(!line.startsWith("widget-anchor\t"))continue;
                    String[] f=line.split("\t");
                    if(!f[7].equals("true"))continue;
                    BlockFace face=BlockFace.valueOf(f[3].toUpperCase(java.util.Locale.ROOT));
                    double px=Double.parseDouble(f[4]),py=Double.parseDouble(f[5]),pz=Double.parseDouble(f[6]);
                    String candidate=(px+face.getModX()*2.5)+"\t"+(py+face.getModY()*2.5)+"\t"+(pz+face.getModZ()*2.5)+"\t"+
                            (px-face.getModX()*2.5)+"\t"+(py-face.getModY()*2.5)+"\t"+(pz-face.getModZ()*2.5)+"\tcreative\t0";
                    String probe=call(prefix("probe")+cell+"\t"+candidate);
                    if(probe.startsWith("widget-hit\t")){ray=candidate;hit=probe;break;}
                    out.append("ray-reject\t").append(f[3]).append('\t').append(probe.strip()).append('\n');
                }
                if(ray==null){out.append("native-widget-no-hit\t").append(id).append('\n');continue;}
                out.append("probe-receipt\t").append(hit);
                String open=call(prefix("open")+cell+"\t"+ray);
                out.append("open-receipt\t").append(open);
                String[] opened=open.split("\n"),metadata=opened[0].split("\t"),board=opened[1].split("\t");
                String token=metadata[9];
                int maximum=Integer.parseInt(board[1]),row=Integer.parseInt(board[4]),value=Integer.parseInt(board[5]);
                String invalid=call(prefix("apply")+cell+"\t"+ray+"\t"+token+"\t"+row+"\t"+(maximum+1));
                if(!invalid.equals("widget-invalid-selection\n"))throw new IllegalStateException("out-of-bounds result "+invalid);
                String stale=call(prefix("apply")+cell+"\t"+ray+"\t"+token+"\t"+row+"\t"+value);
                if(!stale.equals("widget-stale\n"))throw new IllegalStateException("replayed token "+stale);
                String opened2=call(prefix("open")+cell+"\t"+ray);
                String token2=opened2.split("\n")[0].split("\t")[9];
                String cancelled=call(prefix("cancel")+token2);
                if(!cancelled.equals("widget-cancelled\n"))throw new IllegalStateException("cancel failed");
                String opened3=call(prefix("open")+cell+"\t"+ray);
                String token3=opened3.split("\n")[0].split("\t")[9];
                int selected=value<maximum?value+1:Math.max(0,value-1);
                String applied=call(prefix("apply")+cell+"\t"+ray+"\t"+token3+"\t"+row+"\t"+selected);
                out.append("apply-receipt\t").append(applied);
                if(!applied.startsWith("widget-hit\t")||!applied.split("\n")[0].endsWith("\ttrue"))
                    throw new IllegalStateException("native selection rejected "+applied);
                String[] after=applied.split("\n")[1].split("\t");
                if(Integer.parseInt(after[5])!=selected||Integer.parseInt(after[4])!=row)
                    throw new IllegalStateException("native selected setting differs "+applied);
                out.append("native-save\t").append(call("save\t"+cell));
                out.append("native-widget-pass\t").append(id).append('\t').append(value).append("->").append(selected).append('\n');
            }finally{
                if(adopted)out.append("release-receipt\t").append(call("release\t"+cell+"\tgone").strip()).append('\n');
            }
        }
        try{call("close\t"+actor);}catch(RuntimeException ignored){}
        return out.toString();
    }
    private String prefix(String op){return "widget-native\t"+actor+"\t"+ACTOR+"\t"+op+"\t";}
}
