package dev.cim.f2v;

import dev.cim.hud.DeclarativeMenuLayout;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Function;

/** Isolated console-only probe exercising native source menu, actual item
 * callbacks and exact source registration/layout, not a rendered screen claim. */
final class NativeMenuLayoutProbe {
    static String run() {
        if(!Boolean.getBoolean("cim.f2v.nativeMenuLayoutProbe")||!LiveBridge.ready())throw new IllegalStateException("native menu probe unavailable");
        DeclarativeMenuLayout pack;
        try{pack=DeclarativeMenuLayout.load(Path.of(System.getProperty("cim.f2v.menuLayoutPack")));}
        catch(java.io.IOException e){throw new IllegalStateException(e);}
        Function<String,String> request=LiveBridge.entry();
        StringBuilder out=new StringBuilder("native-declarative-menu-proof\n");
        int x=65;
        for(String[] fixture:new String[][]{{"ae2:drive","ae2:item_storage_cell_1k","STORAGE_CELL"},{"ae2:condenser","ae2:cell_component_256k","STORAGE_CELL"},{"ae2:vibration_chamber","minecraft:coal","MACHINE_INPUT"}}){
            String cell=(x++)+"\t-57\t12",actor=UUID.randomUUID().toString();
            if(!call(request,"save\t"+cell).isBlank())throw new IllegalStateException("occupied native test cell");
            try{
                String open=call(request,"open-block\t"+actor+"\tcimlayout\t"+fixture[0]+"\t"+cell+"\nfresh\ninv\t9\t{\"id\":\""+fixture[1]+"\",\"count\":1}");
                if(!open.startsWith("menu\t"))throw new IllegalStateException("not a native menu "+open);
                String receipt=call(request,"menu-layout\t"+actor);
                var nativeMenu=DeclarativeMenuLayout.Native.parse(receipt);
                var layout=pack.resolve(nativeMenu);
                out.append(open).append(receipt).append("resolved\t").append(layout.source()).append('\t').append(layout.width()).append('x').append(layout.height()).append('\n');
                for(var slot:layout.slots())out.append("position\t").append(slot.menuIndex()).append('\t').append(slot.semantic()).append('\t').append(slot.x()).append('\t').append(slot.y()).append('\n');
                for(String gap:layout.gaps())out.append("layout-gap\t").append(gap).append('\n');
                // Round-trip all half-open native hit rectangles, and refuse a wrong source registration.
                for(var slot:layout.slots()){
                    var at=layout.at(slot.x()+8-layout.width()/2,slot.y()+8-layout.height()/2);
                    if(at==null||at.menuIndex()!=slot.menuIndex())throw new IllegalStateException("native slot hit mismatch");
                }
                boolean wrongFieldRejected=false;
                try{pack.resolve(new DeclarativeMenuLayout.Native(nativeMenu.type(),nativeMenu.menuClass(),
                        java.util.Set.of("wrong/Menu.TYPE"),nativeMenu.slots(),nativeMenu.gaps()));}
                catch(IllegalArgumentException expected){wrongFieldRejected=true;}
                if(!wrongFieldRejected)throw new IllegalStateException("wrong native field was accepted");
                out.append("native-hit-proof\t").append(layout.slots().size()).append("\twrong-field-rejected\n");
                if(!layout.completeSlots())throw new IllegalStateException("incomplete native slot layout "+layout.gaps());
                int from=-1;
                for(String row:open.split("\n"))if(row.startsWith("slot\t")){
                    String[] f=row.split("\t");
                    if(f[3].equals("player")&&f[4].equals("9"))from=Integer.parseInt(f[2]);
                }
                int to=layout.slots().stream().filter(s->s.semantic().equals(fixture[2])).findFirst().orElseThrow().menuIndex();
                if(from<0)throw new IllegalStateException("missing real inventory item");
                String picked=call(request,"click\t"+actor+"\t"+from+"\t0\tPICKUP");
                if(!picked.contains("carried\t{\"id\":\""+fixture[1]+"\""))throw new IllegalStateException("native pickup failed: "+picked);
                String placed=call(request,"click\t"+actor+"\t"+to+"\t0\tPICKUP");
                boolean exact=false;
                for(String row:placed.split("\n"))if(row.startsWith("slot\t")){
                    String[] f=row.split("\t");
                    if(Integer.parseInt(f[2])==to&&f[5].contains("\"id\":\""+fixture[1]+"\""))exact=true;
                }
                if(!exact||!placed.contains("carried\t-"))throw new IllegalStateException("native placement failed: "+placed);
                String close=call(request,"close\t"+actor);
                out.append("close-receipt\t").append(close);
                String reopen=call(request,"open-block\t"+actor+"\tcimlayout\t"+fixture[0]+"\t"+cell);
                boolean persisted=false;
                for(String row:reopen.split("\n"))if(row.startsWith("slot\t")){
                    String[] f=row.split("\t");
                    if(Integer.parseInt(f[2])==to&&f[5].contains("\"id\":\""+fixture[1]+"\""))persisted=true;
                }
                if(!persisted)throw new IllegalStateException("native reopen lost item");
                out.append("native-menu-pass\t").append(fixture[0]).append('\t').append(from).append("->").append(to).append('\t').append(fixture[1]).append('\n');
            }catch(RuntimeException failure){
                out.append("native-menu-fail\t").append(fixture[0]).append('\t').append(failure.getMessage()).append('\n');
            }finally{
                call(request,"close\t"+actor);
                out.append(call(request,"release\t"+cell+"\tgone"));
            }
        }
        return out.toString();
    }
    private static String call(Function<String,String> fn,String request){
        String r=fn.apply(request);
        if(r==null||r.startsWith("error\t"))throw new IllegalStateException("native menu "+r);
        return r;
    }
}
