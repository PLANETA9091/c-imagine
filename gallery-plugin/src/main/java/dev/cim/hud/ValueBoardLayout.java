package dev.cim.hud;

import java.util.List;
import java.util.Objects;

/**
 * Data-driven board coordinates, independent of Minecraft block identity.
 * The layout parameters are those observed in Create 6's ValueSettingsScreen;
 * other widget families can supply a different layout via a provider.
 * Native row/value coordinates, not a percent slider or a signed-number guess.
 */
public final class ValueBoardLayout {
    public record Selection(int row, int value) {}
    public record Point(float x, float y) {}
    public record Board(String title, List<String> rows, int maximum, int milestone, boolean iconMode, Selection initial) {
        public Board {
            Objects.requireNonNull(title);
            rows = List.copyOf(rows);
            Objects.requireNonNull(initial);
            if(rows.isEmpty() || rows.size() > 64 || maximum < 0 || maximum > 4096 ||
                    milestone < 1 || initial.row < 0 || initial.row >= rows.size() ||
                    initial.value < 0 || initial.value > maximum)
                throw new IllegalArgumentException("Invalid board descriptor");
        }
    }

    private final Board board;
    private final int labelWidth, milestoneWidth, step, barWidth, width, height;

    public ValueBoardLayout(Board board, int measuredLabelWidth) {
        this.board = Objects.requireNonNull(board);
        if(measuredLabelWidth < 0 || measuredLabelWidth > 1024) throw new IllegalArgumentException("label width");
        labelWidth = board.iconMode ? -18 : measuredLabelWidth;
        milestoneWidth = board.iconMode ? 8 : 4;
        step = board.maximum > 128 ? 1 : 2;
        barWidth = (board.maximum + 1) * step + 1 + (board.maximum / board.milestone + 1) * milestoneWidth;
        width = labelWidth + 14 + barWidth + 10;
        height = board.rows.size() * 11;
    }
    public Board board() { return board; }
    public int width() { return width; }
    public int height() { return height; }
    public int barWidth() { return barWidth; }
    public int labelWidth() { return labelWidth; }
    public int milestoneWidth() { return milestoneWidth; }
    public int step() { return step; }
    public int left() { return -width / 2; }
    public int top() { return -height / 2; }
    public Point point(Selection selection) {
        int row = selection.row, value = selection.value;
        if(row < 0 || row >= board.rows.size() || value < 0 || value > board.maximum)
            throw new IllegalArgumentException("outside board");
        return rawPoint(row,value);
    }
    private Point rawPoint(int row,int value) {
        float x = left() + (Math.max(1,value)-1)/board.milestone*milestoneWidth
                + value*step + 1.5f + labelWidth+14+4;
        if(value % board.milestone == 0) x += milestoneWidth/2;
        if(value > 0) x += milestoneWidth;
        return new Point(x, top() + (row+.5f)*11f-.5f);
    }

    /** Source ties prefer the later row/value; coarse steps snap and clamp
     * only after choosing the closest native coordinate. */
    public Selection closest(float x, float y, boolean coarse) {
        if(!Float.isFinite(x)||!Float.isFinite(y))throw new IllegalArgumentException("nonfinite pointer");
        int nearestRow=0;
        float best=Float.POSITIVE_INFINITY;
        for(int i=0;i<board.rows.size();i++){
            float distance=Math.abs(point(new Selection(i,0)).y-y);
            if(distance<=best){nearestRow=i;best=distance;}
        }
        int nearestValue=0;
        best=Float.POSITIVE_INFINITY;
        int stride=coarse?board.milestone:1;
        // Native coarse mode evaluates the milestone coordinate even past
        // the final partial milestone and clamps only the returned value.
        for(int index=0;index<=board.maximum;index++){
            int candidate=index*stride;
            float distance=Math.abs(rawPoint(nearestRow,candidate).x-x);
            if(distance>best)break;
            nearestValue=candidate;best=distance;
        }
        nearestValue=Math.min(board.maximum,nearestValue);
        return new Selection(nearestRow,nearestValue);
    }

    public static void main(String[] args) {
        Board b = new Board("Generated Speed in RPM",List.of("⟳","⟲"),256,32,false,new Selection(1,16));
        ValueBoardLayout l = new ValueBoardLayout(b,8);
        if(l.barWidth()!=294||l.width()!=326||l.height()!=22)throw new AssertionError("native dimensions");
        for(int row=0; row<2; row++)for(int v=0;v<=256;v++){
            Selection expected=new Selection(row,v);Point p=l.point(expected);
            if(!l.closest(p.x,p.y,false).equals(expected))throw new AssertionError("coordinate round trip "+expected);
        }
        Board other=new Board("Options",List.of("one","two","three"),12,1,true,new Selection(2,7));
        ValueBoardLayout o=new ValueBoardLayout(other,24);
        for(int row=0;row<3;row++)for(int v=0;v<=12;v++){
            Selection expected=new Selection(row,v);Point p=o.point(expected);
            if(!o.closest(p.x,p.y,false).equals(expected))throw new AssertionError("icon coordinates "+expected);
        }
        if(!l.closest(10000,10000,false).equals(new Selection(1,256)))throw new AssertionError("bounds");
        System.out.println("ValueBoardLayout: 553 row/value round trips and dimensions OK");
    }
}
