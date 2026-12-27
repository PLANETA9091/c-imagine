package dev.cim.f2v;

import java.nio.file.*;
import java.util.*;

/** Compare the very same runtime math against observed source, not a fitted screenshot. */
public final class RotationParticleAudit {
    public static void main(String[] args) throws Exception {
        var lines=Files.readAllLines(Path.of(args[0]));
        if(!lines.getFirst().endsWith(",clock"))throw new IllegalArgumentException("native clock absent");
        Map<Integer,NativeRotationParticle> states=new HashMap<>();
        Set<Integer> visible=new HashSet<>(),hidden=new HashSet<>(),rendered=new HashSet<>(),removed=new HashSet<>();
        double pos=0,rad=0,color=0,alpha=0;int samples=0,renderRows=0;
        for(var line:lines.subList(1,lines.size())){
            String[] f=line.split(",",-1);
            if(f.length!=21)throw new IllegalArgumentException("native columns");
            int id=Integer.parseInt(f[1]),age=Integer.parseInt(f[9]),life=Integer.parseInt(f[10]),clock=Integer.parseInt(f[20]);
            boolean vis=Boolean.parseBoolean(f[11]),gone=Boolean.parseBoolean(f[12]);
            NativeRotationParticle.Pose p;
            switch(f[0]){
                case "spawn" -> {
                    if(states.containsKey(id)||life<10||life>41||clock<0)throw new AssertionError("source spawn");
                    float size=Float.parseFloat(f[14]);if(size<.075f||size>.15f)throw new AssertionError("native size");
                    var state=new NativeRotationParticle(31.5,-56.5,9.5,10,.75f,.65f,2293538,life,size,"x");
                    states.put(id,state);(vis?visible:hidden).add(id);p=state.start(clock);
                }
                case "tick" -> {p=states.get(id).step(clock);if(gone){if(p!=null||age!=life+1)throw new AssertionError("native expiry");removed.add(id);continue;}}
                case "render" -> {if(!vis||hidden.contains(id))throw new AssertionError("invisible source rendered");rendered.add(id);renderRows++;continue;}
                default -> throw new AssertionError("unknown source sample");
            }
            if(p==null||p.age()!=age||!f[19].equals("minecraft:glitter_"+p.sprite()))throw new AssertionError("native age/sprite");
            pos=Math.max(pos,Math.max(Math.abs(p.x()-Double.parseDouble(f[6])),Math.max(Math.abs(p.y()-Double.parseDouble(f[7])),Math.abs(p.z()-Double.parseDouble(f[8])))));
            rad=Math.max(rad,Math.abs(p.radius()-Double.parseDouble(f[13])));
            color=Math.max(color,Math.max(Math.abs(p.r()-Double.parseDouble(f[15])),Math.max(Math.abs(p.g()-Double.parseDouble(f[16])),Math.abs(p.b()-Double.parseDouble(f[17])))));
            alpha=Math.max(alpha,Math.abs(p.alpha()-Double.parseDouble(f[18])));samples++;
        }
        // Position tolerance: at most roughly one native 65536-entry trigonometric table step.
        if(visible.size()!=20||hidden.size()!=20||!rendered.equals(visible)||removed.size()!=40||
           pos>1e-4||rad>1e-7||color>1e-7||alpha>1e-7)
            throw new AssertionError("native motion or visibility mismatch "+pos+" "+rad+" "+color+" "+alpha+" expired="+removed.size());
        System.out.printf(Locale.ROOT,"{\"native_motion_samples\":%d,\"render_rows\":%d,\"visible\":%d,\"hidden\":%d,\"expired\":%d,\"max_position_error\":%.10g,\"max_radius_error\":%.10g,\"max_rgb_error\":%.10g,\"max_alpha_error\":%.10g}%n",samples,renderRows,visible.size(),hidden.size(),removed.size(),pos,rad,color,alpha);
    }
}
