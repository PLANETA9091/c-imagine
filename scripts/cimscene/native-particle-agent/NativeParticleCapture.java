package dev.cim.instrument;

import java.io.*;
import java.util.*;

/** Observe only the actual reserved source fixture; no Minecraft dependencies. */
public final class NativeParticleCapture {
    private static PrintWriter out;
    private static final IdentityHashMap<Object,Integer> ids=new IdentityHashMap<>();
    private static final Map<Integer,Integer> rendered=new HashMap<>();
    private static final Map<Object,Integer> clocks=new WeakHashMap<>();
    public static void clock(Object obj,int tick){clocks.put(obj,tick);}
    public static void note(String kind,Object obj,double ox,double oy,double oz,double x,double y,double z,
                            int age,int lifetime,boolean visible,boolean removed,float radius,float size,
                            float r,float g,float b,float alpha,String sprite){
        if(ox!=31.5||oy!=-56.5||oz!=9.5)return;
        String path=System.getProperty("cim.nativeParticleCapture");if(path==null)return;
        try{
            if(out==null){out=new PrintWriter(new BufferedWriter(new FileWriter(path)));out.println("kind,id,nanos,ox,oy,oz,x,y,z,age,lifetime,visible,removed,radius,size,r,g,b,alpha,sprite,clock");}
            int id=ids.computeIfAbsent(obj,k->ids.size()+1);
            // At least one real render invocation per age, avoid frame-rate-dependent log explosion.
            if(kind.equals("render")&&Objects.equals(rendered.put(id,age),age))return;
            out.printf(Locale.ROOT,"%s,%d,%d,%.8f,%.8f,%.8f,%.8f,%.8f,%.8f,%d,%d,%b,%b,%.8f,%.8f,%.8f,%.8f,%.8f,%.8f,%s,%d%n",
                kind,id,System.nanoTime(),ox,oy,oz,x,y,z,age,lifetime,visible,removed,radius,size,r,g,b,alpha,sprite,clocks.getOrDefault(obj,-1));
            out.flush();
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
}
