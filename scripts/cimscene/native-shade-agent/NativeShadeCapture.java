package dev.cim.instrument;

import java.io.*;
import java.util.Locale;
import java.util.*;
import java.lang.reflect.*;

/** Bootstrap-only sink, no Minecraft dependencies. Observe one fixture, never alter renderer output. */
public final class NativeShadeCapture {
    private static PrintWriter out;
    private static boolean active;
    private static long sample;
    private static float speed, time, angle;
    private static float r,g,b,a;

    public static void enter(int x,int y,int z,float rpm) {
        active=x==32 && y==-57 && z==9;
        if(active) {
            speed=rpm;
            sample++;
            time=angle=Float.NaN;
        }
    }
    /** Capture the actual Flywheel model passed to the live instancer. */
    public static void flywheel(int x,int y,int z,float rpm,Object model,Object instance) {
        String fixture=System.getProperty("cim.nativeFlywheelFixturePrefix");
        String path;
        if(fixture!=null){
            if(x<31||x>33||y!=-57||z!=9)return;
            path=fixture+"-x"+x+".txt";
        }else{
            if(x!=32||y!=-57||z!=9)return;
            path=System.getProperty("cim.nativeFlywheelCapture");
        }
        if(path==null)return;
        try (PrintWriter w=new PrintWriter(new BufferedWriter(new FileWriter(path,true)))) {
            ClassLoader loader=model.getClass().getClassLoader();
            Class<?> modelType=Class.forName("dev.engine_room.flywheel.api.model.Model",false,loader);
            Class<?> meshType=Class.forName("dev.engine_room.flywheel.api.model.Mesh",false,loader);
            Class<?> configType=Class.forName("dev.engine_room.flywheel.api.model.Model$ConfiguredMesh",false,loader);
            Class<?> matType=Class.forName("dev.engine_room.flywheel.api.material.Material",false,loader);
            Class<?> verticesType=Class.forName("dev.engine_room.flywheel.api.vertex.MutableVertexList",false,loader);
            Class<?> instanceType=instance.getClass();
            w.println("instance rpm="+rpm+" speedDegreesPerSecond="+instanceType.getField("rotationalSpeed").get(instance)
                +" offset="+instanceType.getField("rotationOffset").get(instance)
                +" axis="+instanceType.getField("rotationAxisX").get(instance)+","+instanceType.getField("rotationAxisY").get(instance)+","+instanceType.getField("rotationAxisZ").get(instance)
                +" rotation="+instanceType.getField("rotation").get(instance));
            for(Object entry:(List<?>)modelType.getMethod("meshes").invoke(model)) {
                Object mat=configType.getMethod("material").invoke(entry);
                Object mesh=configType.getMethod("mesh").invoke(entry);
                int count=(int)meshType.getMethod("vertexCount").invoke(mesh);
                w.println("mesh count="+count+" indexCount="+meshType.getMethod("indexCount").invoke(mesh)
                    +" cardinal="+matType.getMethod("cardinalLightingMode").invoke(mat)
                    +" light="+matType.getMethod("light").invoke(mat)
                    +" useLight="+matType.getMethod("useLight").invoke(mat)
                    +" ao="+matType.getMethod("ambientOcclusion").invoke(mat)
                    +" texture="+matType.getMethod("texture").invoke(mat)
                    +" mipmap="+matType.getMethod("mipmap").invoke(mat));
                String[] fields={"x","y","z","r","g","b","a","u","v","overlay","light","normalX","normalY","normalZ"};
                Map<String,Integer> keys=new HashMap<>();
                for(int j=0;j<fields.length;j++)keys.put(fields[j],j);
                Number[][] values=new Number[count][fields.length];
                Object sink=Proxy.newProxyInstance(loader,new Class<?>[]{verticesType},(proxy,method,args)->{
                    if(method.getName().equals("vertexCount"))return count;
                    Integer k=keys.get(method.getName());
                    if(k!=null&&args.length==2){values[(int)args[0]][k]=(Number)args[1];return null;}
                    throw new UnsupportedOperationException(method.toString());
                });
                meshType.getMethod("write",verticesType).invoke(mesh,sink);
                w.println(String.join(",",fields));
                for(Number[] row:values) {
                    if(Arrays.stream(row).anyMatch(Objects::isNull))throw new IllegalStateException("incomplete mesh vertex");
                    w.println(String.join(",",Arrays.stream(row).map(Object::toString).toList()));
                }
            }
        } catch(Exception e) {System.err.println("[native-shade-agent] Flywheel capture failed: "+e);e.printStackTrace();}
    }
    public static void leave(){ active=false; }
    public static void clock(float t,float theta){ if(active){time=t;angle=theta;} }
    public static void pre(float red,float green,float blue,float alpha) {
        if(active){r=red;g=green;b=blue;a=alpha;}
    }
    public static void vertex(int count,int index,boolean diffuse,boolean real,
                              float x,float y,float z,float nx,float ny,float nz,
                              float l0x,float l0y,float l0z,float l1x,float l1y,float l1z,
                              float u,float v,int light,float rr,float gg,float bb) {
        if(!active)return;
        try {
            if(out==null) {
                String path=System.getProperty("cim.nativeShadeCapture");
                if(path==null){active=false;return;}
                out=new PrintWriter(new BufferedWriter(new FileWriter(path)));
                out.println("sample,rpm,renderTime,angleRadians,count,index,diffuse,realNormal,x,y,z,nx,ny,nz,l0x,l0y,l0z,l1x,l1y,l1z,u,v,light,preR,preG,preB,preA,postR,postG,postB");
            }
            out.printf(Locale.ROOT,"%d,%s,%s,%s,%d,%d,%b,%b,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%s,%d,%s,%s,%s,%s,%s,%s,%s%n",
                sample,speed,time,angle,count,index,diffuse,real,x,y,z,nx,ny,nz,l0x,l0y,l0z,l1x,l1y,l1z,u,v,light,r,g,b,a,rr,gg,bb);
            if(index==count-1)out.flush();
        } catch(IOException ex){throw new UncheckedIOException(ex);}
    }
}
