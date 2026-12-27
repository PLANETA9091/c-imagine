package dev.cim.hud;

/** One widget FAMILY skin, shared across every native ValueSettingsBehaviour,
 * not a motor or one-off block menu. Other families use the same host and
 * atlas primitives. Source fields and program constants follow Create 6's
 * actual ValueSettingsScreen.renderWindow and renderBrassFrame. */
final class CreateValueBoardSkin {
    private static final String SOURCE="com/simibubi/create/foundation/gui/AllGuiTextures.";
    static WidgetAtlas.Variant variants(String id){
        if(!id.startsWith(SOURCE))return null;
        return switch(id.substring(SOURCE.length())){
            case "BRASS_FRAME_TOP","BRASS_FRAME_BOTTOM","VALUE_SETTINGS_BAR",
                 "VALUE_SETTINGS_LABEL_BG","VALUE_SETTINGS_CURSOR" -> WidgetAtlas.Variant.COLUMNS;
            case "BRASS_FRAME_LEFT","BRASS_FRAME_RIGHT" -> WidgetAtlas.Variant.ROWS;
            case "VALUE_SETTINGS_OUTER_BG","VALUE_SETTINGS_BAR_BG" -> WidgetAtlas.Variant.FILL;
            default -> null;
        };
    }
    private final WidgetAtlas atlas;
    CreateValueBoardSkin(WidgetAtlas atlas){this.atlas=atlas;}
    boolean ready(){
        return atlas.has(SOURCE+"VALUE_SETTINGS_OUTER_BG@fill:128x128")&&
            atlas.has(SOURCE+"VALUE_SETTINGS_BAR@column:0")&&
            atlas.has(SOURCE+"BRASS_FRAME_LEFT@row:0")&&
            atlas.has(SOURCE+"VALUE_SETTINGS_CURSOR@column:0");
    }
    private void draw(HudFrame f,String id,int x,int y){atlas.draw(f,SOURCE+id,x,y);}
    private void crop(HudFrame f,String id,int x,int y,int w){atlas.cropColumns(f,SOURCE+id,x,y,w);}
    private void fill(HudFrame f,String id,int x,int y,int w,int h){atlas.fill(f,SOURCE+id,x,y,w,h);}
    private void side(HudFrame f,String id,int x,int y,int h){atlas.stretchRows(f,SOURCE+id,x,y,h);}
    private void frame(HudFrame f,int x,int y,int w,int h){
        draw(f,"BRASS_FRAME_TL",x,y);draw(f,"BRASS_FRAME_TR",x+w-4,y);
        draw(f,"BRASS_FRAME_BL",x,y+h-4);draw(f,"BRASS_FRAME_BR",x+w-4,y+h-4);
        if(h>8){side(f,"BRASS_FRAME_LEFT",x,y+4,h-8);side(f,"BRASS_FRAME_RIGHT",x+w-3,y+4,h-8);}
        if(w>8){crop(f,"BRASS_FRAME_TOP",x+4,y,w-8);crop(f,"BRASS_FRAME_BOTTOM",x+4,y+h-3,w-8);}
    }
    void paint(HudFrame f,ValueBoardLayout layout,ValueBoardLayout.Selection selected){
        var b=layout.board();
        int x=layout.left(),y=layout.top(),w=layout.width(),h=layout.height(),label=layout.labelWidth(),bar=layout.barWidth();
        int outerW=Math.max(w+13,Math.max(HudText.width(b.title()),HudText.width("Left Click to Confirm / Sneak to Cancel"))+10);
        int outerX=x-11-Math.max(0,outerW-w-13)/2;
        fill(f,"VALUE_SETTINGS_OUTER_BG",outerX,y-17,outerW,h+33);
        fill(f,"VALUE_SETTINGS_OUTER_BG",outerX+1,y-18,outerW-2,1);
        fill(f,"VALUE_SETTINGS_OUTER_BG",outerX+1,y+h+16,outerW-2,1);
        f.freeText(-HudText.width(b.title())/2,y-14,b.title());
        String hint="Left Click to Confirm / Sneak to Cancel";
        f.freeText(-HudText.width(hint)/2,y+h+6,hint);
        frame(f,x+label+14,y-3,bar+8,h+5);
        fill(f,"VALUE_SETTINGS_BAR_BG",x+label+17,y,bar+2,h-1);
        for(int row=0;row<b.rows().size();row++){
            int ry=y+row*11,rx=x+label+18;
            if(!b.iconMode()){
                crop(f,"VALUE_SETTINGS_LABEL_BG",x-4,ry,label+8);
                for(int offset=0;offset<bar;offset+=248)
                    crop(f,"VALUE_SETTINGS_BAR",rx+offset,ry+1,Math.min(248,bar-offset));
                f.freeLabel(x,ry+1,b.rows().get(row));
            }
            for(int value=0;value<=b.maximum();value+=b.milestone()){
                int pos=rx+(value/b.milestone())*(layout.milestoneWidth()+b.milestone()*layout.step());
                draw(f,b.iconMode()?"VALUE_SETTINGS_WIDE_MILESTONE":"VALUE_SETTINGS_MILESTONE",pos,ry+1);
            }
        }
        if(!b.iconMode())frame(f,x-7,y-3,label+14,h+5);
        var p=layout.point(selected);
        // Current source value formatter is not returned in this pilot yet.
        // Render row/value only; unsupported icon formatter stays unhandled.
        String value=Integer.toString(selected.value());
        int textW=HudText.width(value),cx=Math.round(p.x())-textW/2-3,cy=Math.round(p.y())-7;
        draw(f,"VALUE_SETTINGS_CURSOR_LEFT",cx,cy);
        crop(f,"VALUE_SETTINGS_CURSOR",cx+3,cy,textW+2);
        draw(f,"VALUE_SETTINGS_CURSOR_RIGHT",cx+textW+5,cy);
        f.freeLabel(cx+4,cy+3,value);
    }
}
