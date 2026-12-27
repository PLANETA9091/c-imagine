package dev.cim.f2v;

import dev.cim.hud.DeclarativeMenuLayout;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Function;

/** Isolated real native payload and lifecycle proof, source widget records
 * from baked manifest. Two real source openers; no manufactured menu. */
final class NativeNavigationProbe {
    static String run(){
        if(!Boolean.getBoolean("cim.f2v.nativeMenuLayoutProbe")||!LiveBridge.ready())throw new IllegalStateException("test-only native navigation probe");
        DeclarativeMenuLayout pack;
        try{pack=DeclarativeMenuLayout.load(Path.of(System.getProperty("cim.f2v.menuLayoutPack")));}
        catch(java.io.IOException e){throw new IllegalStateException(e);}
        Function<String,String> request=LiveBridge.entry();
        StringBuilder out=new StringBuilder("native-navigation-proof\n");
        int x=69;
        for(String id:new String[]{"ae2:drive","ae2:interface"}){
            String cell=(x++)+"\t-57\t12",actor=UUID.randomUUID().toString();
            if(!call(request,"save\t"+cell).isBlank())throw new IllegalStateException("occupied native test cell");
            try{
                String opened=call(request,"open-block\t"+actor+"\tcimnavigation\t"+id+"\t"+cell+"\nfresh");
                var start=DeclarativeMenuLayout.Native.parse(call(request,"menu-layout\t"+actor));
                var layout=pack.resolve(start);
                var nav=layout.navigation().stream().filter(n->n.key().equals("openPriority")).findFirst().orElseThrow();
                out.append("start\t").append(start.type()).append('\t').append(start.epoch()).append('\t').append(nav).append('\n');
                String click=call(request,command(actor,start.epoch(),nav));out.append("native-click\t").append(click);
                var child=DeclarativeMenuLayout.Native.parse(call(request,"menu-layout\t"+actor));
                if(child.epoch()==start.epoch()||!child.type().equals("ae2:priority"))throw new IllegalStateException("native submenu not opened "+child.type());
                String stale=request.apply(command(actor,start.epoch(),nav));
                if(!stale.startsWith("error\tstale native menu generation"))throw new IllegalStateException("stale generation accepted");
                out.append("stale-rejected\t").append(stale).append('\n');
                var numeric=pack.resolve(child).numbers().stream().findFirst().orElseThrow();
                String prefix="menu-number\t"+actor+"\t"+child.epoch()+"\t"+numeric.getter()+"\t"+numeric.action()+"\t"+numeric.payloadClass();
                String before=call(request,prefix);
                if(!before.equals("menu-number\t0\n"))throw new IllegalStateException("unexpected native numeric start "+before);
                String change=call(request,prefix+"\t37");
                if(!change.equals("menu-number\t37\n")||!call(request,prefix).equals(change))
                    throw new IllegalStateException("native number readback failed "+change);
                String invalid=request.apply(prefix.replace("\t"+numeric.action()+"\t","\t__invalid_action__\t")+"\t99");
                if(!invalid.startsWith("error\t")||!call(request,prefix).equals(change))throw new IllegalStateException("unregistered action accepted");
                out.append("native-value\t").append(before.strip()).append(" -> ").append(change.strip()).append(" invalid rejected\n");
                var back=pack.resolve(child).navigation().stream().filter(n->n.key().equals("back")).findFirst().orElseThrow();
                String returned=call(request,command(actor,child.epoch(),back));out.append("native-back\t").append(returned);
                var parent=DeclarativeMenuLayout.Native.parse(call(request,"menu-layout\t"+actor));
                if(!parent.type().equals(start.type())||parent.epoch()==child.epoch())throw new IllegalStateException("native parent not restored");
                String closed=call(request,"close\t"+actor);out.append("native-close\t").append(closed);
                if(!closed.contains("priority:37"))throw new IllegalStateException("native priority not persisted");
                out.append("native-navigation-pass\t").append(id).append("\t").append(start.epoch()).append("->").append(child.epoch()).append("->").append(parent.epoch()).append("\tpriority=37\n");
            }catch(RuntimeException failure){
                out.append("native-navigation-fail\t").append(id).append('\t').append(failure.getMessage()).append('\n');
            }finally{
                call(request,"close\t"+actor);
                out.append(call(request,"release\t"+cell+"\tgone"));
            }
        }
        return out.toString();
    }
    private static String command(String actor,long epoch,DeclarativeMenuLayout.Navigation widget){
        return "menu-factory\t"+actor+"\t"+epoch+"\t"+widget.payloadClass()+"\t"+widget.factory()+
                (widget.args().isEmpty()?"":"\t"+String.join("\t",widget.args()));
    }
    private static String call(Function<String,String> req,String text){
        String s=req.apply(text);if(s==null||s.startsWith("error\t"))throw new IllegalStateException("native "+s);return s;
    }
}
