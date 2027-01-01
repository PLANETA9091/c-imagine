package dev.cim.hud;
import java.util.*;
/** General original native layout/pointer hit operation. Source provider
 * revision and logical coordinates must be authenticated by the private menu
 * adapter. This does not execute widget actions, guess hit order, or poll an
 * unavailable vanilla client OS cursor. No fixed slot count/screen identity. */
public final class NativeGuiInputLayout{
 public record Scope(UUID sourceLifetime,String originalProvider,String registrySHA256,long revision){
  public Scope{Objects.requireNonNull(sourceLifetime);if(originalProvider==null||originalProvider.isBlank()||registrySHA256==null||!registrySHA256.matches("[0-9a-f]{64}")||revision<0)throw new IllegalArgumentException("Unqualified original GUI layout");}
 }
 public record Pointer(Scope scope,double x,double y){public Pointer{Objects.requireNonNull(scope);if(!Double.isFinite(x)||!Double.isFinite(y))throw new IllegalArgumentException("Original source logical pointer");}}
 public record Widget(int ordinal,int x,int y,int width,int height,boolean active,boolean visible){
  public Widget{if(ordinal<0||width<0||height<0)throw new IllegalArgumentException("Source original widget bounds");}
  public boolean contains(double px,double py){return active&&visible&&px>=x&&px<(double)x+width&&py>=y&&py<(double)y+height;}
 }
 public record Slot(int index,int x,int y,boolean active){public Slot{if(index<0)throw new IllegalArgumentException("Source slot index");}}
 public record Layout(Scope scope,int originX,int originY,List<Widget> widgets,List<Slot> slots){
  public Layout{Objects.requireNonNull(scope);widgets=List.copyOf(widgets);slots=List.copyOf(slots);if(widgets.size()>4096||slots.size()>4096)throw new IllegalArgumentException("Original GUI layout extent");Set<Integer>w=new HashSet<>(),s=new HashSet<>();for(Widget q:widgets)if(!w.add(q.ordinal))throw new IllegalArgumentException("Duplicate source widget ordinal");for(Slot q:slots)if(!s.add(q.index))throw new IllegalArgumentException("Duplicate source slot index");}
 }
 public record Hit(List<Integer> widgetHover,int slotHover){public Hit{widgetHover=List.copyOf(widgetHover);}}
 private NativeGuiInputLayout(){}
 public static Hit hit(Layout layout,Pointer pointer){
  if(!layout.scope.equals(pointer.scope))throw new IllegalArgumentException("Foreign or stale original GUI input scope");
  List<Integer> hovered=new ArrayList<>();for(Widget w:layout.widgets)if(w.contains(pointer.x,pointer.y))hovered.add(w.ordinal);
  double x=pointer.x-layout.originX,y=pointer.y-layout.originY;int slot=-1;
  for(Slot s:layout.slots)if(s.active&&x>=s.x-1.0&&x<s.x+17.0&&y>=s.y-1.0&&y<s.y+17.0){slot=s.index;break;}
  return new Hit(hovered,slot);
 }
}
