package dev.cim.scenemod;
import java.nio.file.*;
import net.minecraft.client.Minecraft;
/** Isolated integrated-source fixture input only. Static allowlist, no
 * arbitrary commands from disk, never use on public server/normal client. */
final class NativeClockFixtureInput {
    private static final String INPUT=System.getProperty("cim.nativeClockFixtureInput");
    private static long last=-1, lastPoll;
    static void tick(Minecraft mc){
        if(INPUT==null||mc.getSingleplayerServer()==null||mc.player==null||mc.level==null||mc.screen!=null)return;
        long now=System.currentTimeMillis();if(now-lastPoll<100)return;lastPoll=now;
        try{
            Path p=Path.of(INPUT);if(!Files.exists(p))return;
            String[] row=Files.readString(p).strip().split(" +");if(row.length!=2)throw new IllegalArgumentException("fixture input shape");long seq=Long.parseLong(row[0]);if(seq<=last)return;
            String[] xyz=System.getProperty("cim.nativeWorldEntityPositions","").split(",");if(xyz.length!=3)throw new IllegalArgumentException("dedicated fixture position required");
            int x=Integer.parseInt(xyz[0]),y=Integer.parseInt(xyz[1]),z=Integer.parseInt(xyz[2]);
            String command=switch(row[1]){case "water-on"->"setblock "+(x+1)+" "+(y+1)+" "+z+" minecraft:water";case "water-off"->"fill "+(x-2)+" "+y+" "+(z-3)+" "+(x+4)+" "+(y+5)+" "+(z+3)+" minecraft:air replace minecraft:water";default->throw new IllegalArgumentException("unrecognized fixture action");};
            mc.player.connection.sendCommand(command);last=seq;Files.writeString(p.resolveSibling("fixture-command-receipts.txt"),seq+" "+now+" "+command+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        }catch(Exception ex){throw new IllegalStateException("isolated native clock input failed",ex);}
    }
}
