import java.nio.file.*;import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
public class NativeTooltipPositionProof{
 public static void main(String[] args)throws Exception{
  int n=0; for(String line:Files.readAllLines(Path.of(args[0]))){if(line.isBlank())continue;String[] s=line.split(",");int w=Integer.parseInt(s[0]),h=Integer.parseInt(s[1]),x=Integer.parseInt(s[2]),y=Integer.parseInt(s[3]),tw=Integer.parseInt(s[4]),th=Integer.parseInt(s[5]),px=Integer.parseInt(s[6]),py=Integer.parseInt(s[7]);var p=DefaultTooltipPositioner.INSTANCE.positionTooltip(w,h,x,y,tw,th);if(p.x()!=px||p.y()!=py)throw new AssertionError(line+" got "+p);n++;}
  System.out.println("PASS "+n+" exact actual installed original native DefaultTooltipPositioner calls");
 }
}
