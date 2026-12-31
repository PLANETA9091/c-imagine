import net.minecraft.world.level.material.MapColor;
public final class NativeMapPaletteFactors {
 public static void main(String[] args) {
  int[] brightness={180,220,255,135};
  for(int id=0;id<64;id++){
   int c=MapColor.byId(id).col;System.out.println("base "+id+" "+(c&0xffffff));
   for(int shade=0;shade<4;shade++){
    int packed=(id<<2)|shade,raw=MapColor.getColorFromPackedId(packed),m=brightness[shade];
    int expect=(((c>>16)&255)*m/255<<16)|(((c>>8)&255)*m/255<<8)|((c&255)*m/255);
    if((raw>>>24)==255&&((raw&0xffffff)!=expect))throw new AssertionError("native MapColor integer math "+packed);
    System.out.println("packet "+packed+" "+Integer.toUnsignedString(raw));
   }
  }
  System.out.println("PASS native MapColor opaque palette RGB exact integer formula");
 }
}
