package dev.cim.f2v;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Actual original source moving-scene lifecycle, independent of any specific
 * flying machine/contraption. Stable native render pages are leased to a
 * source scene+parent+world identity. Source simulation owns physics and
 * authoritative raw previous/current pose/time; this class never calculates
 * rigid bodies or changes Shulker collision.
 */
final class NativeMovingSceneLifecycle {
    record Identity(UUID world,String dimension,String sourceLifetime,String registrySha,
                    String resourceGenerationSha,String scene,String parent) {
        Identity {
            if(world==null||dimension==null||dimension.isBlank()||sourceLifetime==null||sourceLifetime.isBlank()
                    ||registrySha==null||!registrySha.matches("[0-9a-f]{64}")
                    ||resourceGenerationSha==null||!resourceGenerationSha.matches("[0-9a-f]{64}")
                    ||scene==null||scene.isBlank()||scene.length()>256||parent==null||parent.length()>256
                    ||scene.equals(parent))throw new IllegalArgumentException("Invalid native moving source identity");
        }
        boolean sameAuthority(Identity b) {
            return world.equals(b.world)&&dimension.equals(b.dimension)&&sourceLifetime.equals(b.sourceLifetime)
                    &&registrySha.equals(b.registrySha)&&resourceGenerationSha.equals(b.resourceGenerationSha);
        }
    }
    record Frame(Identity identity,long expectedSequence,long nextSequence,long sourceTick,List<String> pages) {
        Frame { pages=List.copyOf(pages); }
    }
    static final class Plan {
        final NativeMovingSceneLifecycle owner;
        final List<Frame> frames;
        Plan(NativeMovingSceneLifecycle owner,List<Frame> frames){this.owner=owner;this.frames=List.copyOf(frames);}
    }
    private static final class Scene {
        Identity identity;
        final Set<String> pages;
        long sourceTick,sequence;
        Scene(Identity id,List<String> pageKeys,long tick,long seq){identity=id;pages=new HashSet<>(pageKeys);sourceTick=tick;sequence=seq;}
    }
    private final Map<String,Scene> scenes=new HashMap<>();
    private final Map<String,String> pageOwners=new HashMap<>();
    private Plan pending;

    private Scene require(Identity id){
        Scene s=scenes.get(id.scene);
        if(s==null||!s.identity.equals(id))throw new IllegalArgumentException("Unknown/foreign native scene generation");
        return s;
    }

    private void parent(Identity id){
        if(id.parent.isEmpty())return;
        Scene p=scenes.get(id.parent);
        if(p==null||!id.sameAuthority(p.identity))throw new IllegalArgumentException("Missing/foreign original parent scene");
        String current=id.parent;Set<String> seen=new HashSet<>();
        while(!current.isEmpty()){
            if(current.equals(id.scene)||!seen.add(current))throw new IllegalArgumentException("Cyclic original scene hierarchy");
            Scene s=scenes.get(current);if(s==null)throw new IllegalArgumentException("Missing original ancestor");
            current=s.identity.parent;
        }
    }

    void register(Identity id,List<String> pageKeys,long sourceTick,long sequence){
        if(pending!=null||sourceTick<0||sequence<0||scenes.containsKey(id.scene)||pageKeys.size()>256)
            throw new IllegalArgumentException("Native scene lease invalid");
        parent(id);
        Set<String> seen=new HashSet<>();
        for(String key:pageKeys)if(key==null||key.isBlank()||!seen.add(key)||pageOwners.containsKey(key))
            throw new IllegalArgumentException("Duplicate/foreign moving page lease");
        scenes.put(id.scene,new Scene(id,pageKeys,sourceTick,sequence));
        for(String key:pageKeys)pageOwners.put(key,id.scene);
    }

    /** New admitted source pages may join an existing original scene lifetime. */
    void attachPages(Identity id,long expectedSequence,List<String> pageKeys){
        if(pending!=null)throw new IllegalStateException("Native moving scene transaction pending");
        Scene s=require(id);
        if(s.sequence!=expectedSequence||s.pages.size()+pageKeys.size()>256)throw new IllegalArgumentException("Native scene attach revision/capacity");
        Set<String> seen=new HashSet<>();
        for(String key:pageKeys)if(key==null||key.isBlank()||!seen.add(key)||pageOwners.containsKey(key))
            throw new IllegalArgumentException("Duplicate moving page lease");
        for(String key:pageKeys){s.pages.add(key);pageOwners.put(key,id.scene);}
    }

    boolean ownsPage(String key){return pageOwners.containsKey(key);}

    /** All scene frames checked before native sparse cohort publication. */
    Plan prepare(List<Frame> frames){
        if(pending!=null||frames.isEmpty()||frames.size()>256)throw new IllegalStateException("Native moving scene transaction pending/extent");
        Set<String> sceneKeys=new HashSet<>(),pageKeys=new HashSet<>();
        for(Frame f:frames){
            Scene s=require(f.identity);
            if(!sceneKeys.add(f.identity.scene)||f.expectedSequence!=s.sequence||f.nextSequence<=s.sequence||f.sourceTick<s.sourceTick)
                throw new IllegalArgumentException("Native scene epoch/tick mismatch");
            for(String key:f.pages)if(!s.pages.contains(key)||!pageKeys.add(key))throw new IllegalArgumentException("Foreign or duplicate moving scene page");
        }
        pending=new Plan(this,frames);return pending;
    }

    void commit(Plan p){
        if(p==null||p!=pending||p.owner!=this)throw new IllegalArgumentException("Native moving scene plan ownership");
        for(Frame f:p.frames){Scene s=require(f.identity);s.sequence=f.nextSequence;s.sourceTick=f.sourceTick;}
        pending=null;
    }
    void abort(Plan p){if(p!=pending||p==null||p.owner!=this)throw new IllegalArgumentException("Native moving scene plan ownership");pending=null;}

    /** Parent changes are original source lifecycle events, never inferred from pose. */
    Identity reparent(Identity id,String nextParent,long expectedSequence,long nextSequence,long sourceTick){
        if(pending!=null)throw new IllegalStateException("Native scene cohort pending");
        Scene s=require(id);
        if(s.sequence!=expectedSequence||nextSequence<=expectedSequence||sourceTick<s.sourceTick)
            throw new IllegalArgumentException("Native scene reparent revision");
        Identity next=new Identity(id.world,id.dimension,id.sourceLifetime,id.registrySha,id.resourceGenerationSha,id.scene,nextParent);
        parent(next);s.identity=next;s.sequence=nextSequence;s.sourceTick=sourceTick;return next;
    }

    /** Source unload owns its pages; children must first detach/reparent. */
    List<String> release(Identity id,long expectedSequence){
        if(pending!=null)throw new IllegalStateException("Native scene cohort pending");
        Scene s=require(id);if(expectedSequence!=s.sequence)throw new IllegalArgumentException("Native scene unload revision");
        for(Scene other:scenes.values())if(other.identity.parent.equals(id.scene))
            throw new IllegalStateException("Original source child must detach before scene unload");
        scenes.remove(id.scene);
        List<String> removed=new ArrayList<>(s.pages);for(String key:removed)pageOwners.remove(key);
        return List.copyOf(removed);
    }

    void close(){pending=null;scenes.clear();pageOwners.clear();}
}
