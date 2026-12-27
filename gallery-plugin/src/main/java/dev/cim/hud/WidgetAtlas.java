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

    /** A provider declares which source fields must support dynamic drawing.
     * These primitives are shared regardless of mod family. */
    enum Variant { COLUMNS, ROWS, FILL }
    public boolean cropColumns(HudFrame frame,String id,int x,int y,int width){
        if(width<0||width>2048)return false;
        int n=0;
        while(has(id+"@column:"+n))n++;
        if(n==0)return false;
        StringBuilder run=new StringBuilder(width*2);
        for(int i=0;i<width;i++){
            // Source strip repeats only once its authored width is exhausted.
            Tile t=sprites.get(id+"@column:"+(i%n)).getFirst();
            run.append(t.glyph).append(HudFrame.move(-1));
        }
        frame.free(x,y,run.toString(),width);
        return true;
    }
    public boolean stretchRows(HudFrame frame,String id,int x,int y,int height){
        if(height<0||height>2048)return false;
        int n=0;
        while(has(id+"@row:"+n))n++;
        if(n==0)return false;
        for(int j=0;j<height;j++)draw(frame,id+"@row:"+Math.min(n-1,(int)((j+.5)*n/height)),x,y+j);
        return true;
    }
    public boolean fill(HudFrame frame,String id,int x,int y,int width,int height){
        if(width<0||height<0||width>2048||height>2048||!has(id+"@fill:128x128"))return false;
        for(int dy=0;dy<height;){
            int h=Math.min(128,Integer.highestOneBit(height-dy));
            for(int dx=0;dx<width;){
                int w=Math.min(128,Integer.highestOneBit(width-dx));
                draw(frame,id+"@fill:"+w+"x"+h,x+dx,y+dy);
                dx+=w;
            }
            dy+=h;
        }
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
            BufferedImage crop=slice(src,sprite.u,sprite.v,sprite.width,sprite.height);
            put(id,crop);
            Variant variant=CreateValueBoardSkin.variants(id);
            if(variant==Variant.COLUMNS){
                for(int x=0;x<crop.getWidth();x++)put(id+"@column:"+x,slice(crop,x,0,1,crop.getHeight()));
            }else if(variant==Variant.ROWS){
                for(int y=0;y<crop.getHeight();y++)put(id+"@row:"+y,slice(crop,0,y,crop.getWidth(),1));
            }else if(variant==Variant.FILL){
                if(crop.getWidth()!=1||crop.getHeight()!=1)throw new IOException("fill variant is not a single source texel");
                int pixel=crop.getRGB(0,0);
                for(int w=1;w<=128;w*=2)for(int h=1;h<=128;h*=2){
                    BufferedImage scaled=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                    int[] pixels=new int[w*h];
                    java.util.Arrays.fill(pixels,pixel);scaled.setRGB(0,0,w,h,pixels,0,w);
                    put(id+"@fill:"+w+"x"+h,scaled);
                }
            }
            return true;
        }
        private static BufferedImage slice(BufferedImage src,int x,int y,int w,int h){
            BufferedImage out=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
            out.setRGB(0,0,w,h,src.getRGB(x,y,w,h,null,0,w),0,w);
            return out;
        }
        /** Derived source geometry only (e.g. verified authored nine-slice pixels). */
        void putSourceVariant(String id,BufferedImage crop)throws IOException{
            if(!sprites.containsKey(id))put(id,crop);
        }
        private void put(String id,BufferedImage crop)throws IOException{
            if(sprites.containsKey(id))throw new IOException("duplicate widget sprite: "+id);
            ArrayList<Tile> tiles=new ArrayList<>();
            for(int y=0;y<crop.getHeight();y+=TILE)for(int x=0;x<crop.getWidth();x+=TILE){
                int code=BASE+art.size();
                if(code>=END)throw new IOException("dynamic widget glyph capacity exceeded; preserve coverage gap");
                int w=Math.min(TILE,crop.getWidth()-x),h=Math.min(TILE,crop.getHeight()-y);
                BufferedImage img=slice(crop,x,y,w,h);
                if((img.getRGB(w-1,h-1)>>>24)==0)img.setRGB(w-1,h-1,0x01000000);
                art.put((char)code,img);
                tiles.add(new Tile((char)code,x,y,w,h));
            }
            sprites.put(id,List.copyOf(tiles));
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
