package dev.cim.hud;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ordered, filtered original Ponder index, recovered from the real source
 * screen. Raw registry entries are not silently promoted to visible UI items. */
public final class PonderNativeCatalog {
    public record Subject(String id,String item,String title){}
    public record Widget(int x,int y,int width,int height,String item){}
    private final Map<String,Subject> byId;
    private final List<Subject> ordered;
    private final List<Widget> originalFirstPage;
    private final String activeSubject;
    private final int rows,columns,pageSize,width,height,registrations;
    private PonderNativeCatalog(List<Subject> ordered,List<Widget> widgets,String activeSubject,int rows,int columns,
                               int pageSize,int width,int height,int registrations){
        this.ordered=List.copyOf(ordered);originalFirstPage=List.copyOf(widgets);this.activeSubject=activeSubject;
        this.rows=rows;this.columns=columns;this.pageSize=pageSize;this.width=width;this.height=height;this.registrations=registrations;
        if(rows<1||columns<1||rows*columns!=pageSize||width<1||height<1)throw new IllegalArgumentException("native index dimensions");
        Map<String,Subject> ids=new LinkedHashMap<>();
        for(Subject subject:ordered)if(ids.putIfAbsent(subject.id(),subject)!=null)throw new IllegalArgumentException("duplicate source subject");
        byId=Map.copyOf(ids);
        if(widgets.size()!=Math.min(pageSize,ordered.size()))throw new IllegalArgumentException("native widget count mismatch");
        for(int i=0;i<widgets.size();i++)if(!widgets.get(i).item.equals(ordered.get(i).item))
            throw new IllegalArgumentException("native first-page item order mismatch");
    }
    public static PonderNativeCatalog load(Path path)throws IOException{
        JsonObject index=null;int registry=0;String active=null;
        try(var stream=Files.lines(path)){
            for(String line:(Iterable<String>)stream::iterator){
                JsonObject j=JsonParser.parseString(line).getAsJsonObject();
                switch(j.get("type").getAsString()){
                    case "registry" -> registry=j.getAsJsonArray("entries").size();
                    case "index" -> index=j;
                    case "open" -> active=j.get("subject").getAsString();
                    case "failure" -> throw new IOException("source catalog capture failure: "+j);
                    default -> { }
                }
            }
        }
        if(index==null||registry==0)throw new IOException("no original native Ponder index");
        List<Subject> subjects=new ArrayList<>();
        for(var e:index.getAsJsonArray("orderedNativeSubjects")){
            JsonObject j=e.getAsJsonObject();
            subjects.add(new Subject(j.get("subject").getAsString(),j.get("nativeItem").getAsString(),j.get("localizedTitle").getAsString()));
        }
        List<Widget> widgets=new ArrayList<>();
        for(var e:index.getAsJsonArray("visibleWidgets")){
            JsonObject j=e.getAsJsonObject();
            widgets.add(new Widget(j.get("getX").getAsInt(),j.get("getY").getAsInt(),j.get("getWidth").getAsInt(),
                j.get("getHeight").getAsInt(),j.get("nativeItem").getAsString()));
        }
        return new PonderNativeCatalog(subjects,widgets,active,index.get("maxItemRows").getAsInt(),
            index.get("maxItemsPerRow").getAsInt(),index.get("maxItemsPerPage").getAsInt(),
            index.get("guiWidth").getAsInt(),index.get("guiHeight").getAsInt(),registry);
    }
    public Subject active(){return byId.get(activeSubject);}
    public int count(){return ordered.size();}
    public int registrations(){return registrations;}
    public int pages(){return Math.max(1,(count()+pageSize-1)/pageSize);}
    public List<Subject> page(int page){
        if(page<0||page>=pages())throw new IndexOutOfBoundsException(page);
        return ordered.subList(page*pageSize,Math.min((page+1)*pageSize,ordered.size()));
    }
    public int sourceWidth(){return width;}
    public int sourceHeight(){return height;}
    public List<Widget> firstPageWidgets(){return originalFirstPage;}
}
