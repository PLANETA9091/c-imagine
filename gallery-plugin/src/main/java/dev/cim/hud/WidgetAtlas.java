package dev.cim.hud;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import javax.imageio.ImageIO;
import dev.cim.f2v.discovery.GuiSpriteBytecodeScanner.Sprite;

/** Shared dynamic GUI art registry. Every entry addresses a scanned, original
 * mod sprite field and source rectangle; no framebuffer captures or block IDs.
 * Dynamic layout code composes these same glyphs through HudFrame.
 */
public final class WidgetAtlas {
    static final String MANIFEST="assets/cimhud/widget-atlas.tsv";
    static final String UNRESOLVED="assets/cimhud/widget-atlas-unresolved.tsv";
    private static final int BASE=0xF000, END=0xF900, TILE=240;
    public record Tile(char glyph,int x,int y,int width,int height) {}
    private final Map<String,List<Tile>> sprites;
    private WidgetAtlas(Map<String,List<Tile>> sprites){this.sprites=Map.copyOf(sprites);}
    public static WidgetAtlas read(byte[] content) throws IOException {
        Map<String,List<Tile>> sprites = new TreeMap<>();
        for(String line:new String(content,StandardCharsets.UTF_8).split("\\R")){
            if(line.isEmpty())continue;
            String[] f=line.split("\\t",-1);
            if(f.length!=6)throw new IOException("invalid widget art manifest");
            int glyph=Integer.parseInt(f[1]),x=Integer.parseInt(f[2]),y=Integer.parseInt(f[3]),w=Integer.parseInt(f[4]),h=Integer.parseInt(f[5]);
            if(glyph<BASE||glyph>=END||x<0||y<0||w<1||w>TILE||h<1||h>TILE)throw new IOException("invalid widget tile");
            sprites.computeIfAbsent(f[0], k->new ArrayList<>()).add(new Tile((char)glyph,x,y,w,h));
        }
        return new WidgetAtlas(sprites);
    }
    public boolean has(String id){return sprites.containsKey(id);}
    public int count(){return sprites.size();}
    /** Paint exact authored 1:1 source crop. Stretch/crop variants require a
     * separate declared operation, never an approximate generated image. */
    public boolean draw(HudFrame frame,String id,int x,int y){
        List<Tile> tiles=sprites.get(id);
        if(tiles==null)return false;
        for(Tile t:tiles)frame.free(x+t.x,y+t.y,String.valueOf(t.glyph),t.width+1);
        return true;
    }

    static final class Baker {
        final Map<Character,BufferedImage> art=new LinkedHashMap<>();
        final Map<String,List<Tile>> sprites=new TreeMap<>();
        final List<String> unresolved=new ArrayList<>();
        private boolean missing(Sprite sprite,String reason){
            unresolved.add(sprite.owner+"."+sprite.field+"\t"+sprite.texture+"\t"+sprite.u+","+sprite.v+","+sprite.width+","+sprite.height+"\t"+reason);
            return false;
        }
        byte[] gaps(){return String.join("\n",unresolved).getBytes(StandardCharsets.UTF_8);}
        boolean add(Sprite sprite, byte[] png) throws IOException {
            if(png==null)return missing(sprite,"source atlas missing or ambiguous");
            if(sprite.width<1||sprite.height<1)return missing(sprite,"invalid source size");
            BufferedImage src=ImageIO.read(new ByteArrayInputStream(png));
            if(src==null||sprite.u<0||sprite.v<0||sprite.u+sprite.width>src.getWidth()||sprite.v+sprite.height>src.getHeight()){
                return missing(sprite,"out-of-bounds source rectangle");
            }
            String id=sprite.owner+"."+sprite.field;
            if(sprites.containsKey(id))throw new IOException("duplicate widget sprite: "+id);
            ArrayList<Tile> tiles=new ArrayList<>();
            for(int y=0;y<sprite.height;y+=TILE)for(int x=0;x<sprite.width;x+=TILE){
                int code=BASE+art.size();
                if(code>=END)throw new IOException("dynamic widget glyph capacity exceeded; preserve coverage gap");
                int w=Math.min(TILE,sprite.width-x),h=Math.min(TILE,sprite.height-y);
                BufferedImage img=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                img.setRGB(0,0,w,h,src.getRGB(sprite.u+x,sprite.v+y,w,h,null,0,w),0,w);
                // Same alpha-one advance pin as ScreenPack. It is not a
                // painted background pixel, only ensures correct pen return.
                if((img.getRGB(w-1,h-1)>>>24)==0)img.setRGB(w-1,h-1,0x01000000);
                art.put((char)code,img);
                tiles.add(new Tile((char)code,x,y,w,h));
            }
            sprites.put(id,List.copyOf(tiles));
            return true;
        }
        byte[] manifest(){
            StringBuilder out=new StringBuilder();
            sprites.forEach((id,tiles)->tiles.forEach(t->out.append(id).append('\t')
                    .append((int)t.glyph).append('\t').append(t.x).append('\t').append(t.y)
                    .append('\t').append(t.width).append('\t').append(t.height).append('\n')));
            return out.toString().getBytes(StandardCharsets.UTF_8);
        }
    }
}
