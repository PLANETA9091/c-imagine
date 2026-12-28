package dev.cim.hud;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipFile;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.plugin.java.JavaPlugin;

/** Shared translated modal lifecycle, with actual camera/pointer/click input.
 * A family skin paints original authored art; the native provider owns mutation.
 * A stock game's use-button release is not a packet. Until an actual protocol
 * release signal is available, this host uses an explicit left-click to confirm
 * and sneak to cancel, without a vanilla dialog or inventory fallback.
 */
public final class ValueWidgetHost implements Listener {
    private final JavaPlugin plugin;
    private final HudService hud;
    private final CameraLock camera;
    private final Map<String,Skin> skins=new HashMap<>();
    private final java.util.Set<UUID> pointerArmed=new java.util.HashSet<>();
    private final Map<UUID,Session> sessions=new HashMap<>();
    private final Map<UUID,ContainerSession> containers=new HashMap<>();
    private final NativeContainerRenderer containerRenderer;
    private final NativeSurfaceLibrary nativeSurfaces;
    private final NativeClientScreenLibrary clientScreens;
    private final Map<UUID,NativeClientScreenLibrary.Screen> clientScreenSessions=new HashMap<>();
    private final ChatInputCapture chatInput;
    private final ModMenuHub modHub;
    private final PonderDemoData ponderDemo;
    private final Map<UUID,PonderDemoSession> ponderSessions=new HashMap<>();
    private final Map<UUID,HubSession> hubs=new HashMap<>();
    private record HubSession(ModMenuHub.State state,ScreenPointer pointer,ModalPresentation presentation,long earliestClick) {}
    private record ContainerSession(NativeContainerOpenEvent open,ScreenPointer pointer,ModalPresentation presentation,long earliestClick,Map<String,Integer> numbers,FieldFocus focus) {}
    private static final class FieldFocus {
        String key; String hint; long generation;
        void clear(){key=null;hint=null;generation++;}
    }
    private long clock;
    interface Skin {
        boolean supports(ValueBoardLayout.Board board);
        void draw(HudFrame f,ValueBoardLayout layout,ValueBoardLayout.Selection selected);
        default ModalPresentation.Dim dim(){return ModalPresentation.Dim.NATIVE_SOFT;}
        default boolean hideEmptyHands(){return true;}
    }
    private record Session(ValueWidgetOpenEvent open,ValueBoardLayout layout,ScreenPointer pointer,Skin skin,
                           ModalPresentation presentation,long earliestClick) {}

    public ValueWidgetHost(JavaPlugin plugin,Path actualPack)throws IOException{
        this.plugin=plugin;
        WidgetAtlas atlas;
        try(ZipFile zip=new ZipFile(actualPack.toFile())){
            var manifest=zip.getEntry(WidgetAtlas.MANIFEST);
            if(manifest==null)throw new IOException("actual served pack has no widget atlas");
            try(var in=zip.getInputStream(manifest)){atlas=WidgetAtlas.read(in.readAllBytes());}
        }
        var create=new CreateValueBoardSkin(atlas);
        // Provider family ID, not block/mod registry lookup: ordinary Create
        // controls may use this family without any additional host code.
        if(create.ready())skins.put("create:value_settings",new Skin(){
            @Override public boolean supports(ValueBoardLayout.Board b){return !b.iconMode();}
            @Override public void draw(HudFrame f,ValueBoardLayout l,ValueBoardLayout.Selection s){create.paint(f,l,s);}
        });
        NativeContainerRenderer renderer=null;
        if(Boolean.getBoolean("cim.f2v.containerHost"))renderer=new NativeContainerRenderer(plugin,actualPack,atlas);
        containerRenderer=renderer;
        nativeSurfaces=Boolean.getBoolean("cim.hud.nativeSurfaceProof")?NativeSurfaceLibrary.load(actualPack):null;
        clientScreens=nativeSurfaces==null?null:NativeClientScreenLibrary.load(actualPack);
        chatInput=new ChatInputCapture(plugin);
        modHub=Boolean.getBoolean("cim.f2v.modHub")?new ModMenuHub(Path.of(System.getProperty("user.dir"),"mods")):null;
        PonderDemoData proof=null;
        String receipt=System.getProperty("cim.ponder.targetProof"),models=System.getProperty("cim.ponder.models");
        if(receipt!=null&&models!=null&&modHub!=null){
            try{
                proof=PonderDemoData.load(Path.of(receipt),Path.of(models),actualPack);
                var subject=proof.catalog().active();String namespace=subject.id().split(":",2)[0];
                modHub.register(new ModMenuHub.Route(namespace,"ponder-proof","Ponder proof",this::openPonderDemo));
                plugin.getLogger().info("[cim-ponder] gated source geometry proof ready: "+subject.id()+"; source catalog="+proof.catalog().count());
            }catch(Exception failure){plugin.getLogger().warning("[cim-ponder] target proof unavailable: "+failure);proof=null;}
        }
        ponderDemo=proof;
        if(skins.isEmpty()&&containerRenderer==null&&modHub==null)throw new IOException("no complete widget skins in served pack");
        camera=new CameraLock(plugin);
        hud=new HudService();
        hud.register(this::draw);
        hud.startScoped(plugin);
        plugin.getServer().getPluginManager().registerEvents(this,plugin);
        plugin.getServer().getScheduler().runTaskTimer(plugin,()->clock++,1L,1L);
        plugin.getLogger().info("[cim-widget] shared host ready from served pack, families="+skins.keySet());
    }
    public boolean open(Player p){return sessions.containsKey(p.getUniqueId())||containers.containsKey(p.getUniqueId())||hubs.containsKey(p.getUniqueId())||ponderSessions.containsKey(p.getUniqueId());}
    private void openPonderDemo(Player p){
        if(ponderDemo==null||open(p))return;
        PonderDemoSession s=new PonderDemoSession(p,plugin,ponderDemo,
            Double.parseDouble(System.getProperty("cim.ponder.fixtureFov","70")),
            Integer.getInteger("cim.ponder.startSample",0),Boolean.getBoolean("cim.ponder.pause"));
        camera.engage(p,"screen",()->close(p));
        if(!camera.locked(p)){s.close();return;}
        ponderSessions.put(p.getUniqueId(),s);hud.show(p);
    }
    /** Gateway is an actual vanilla registry custom-click, not a key guess. */
    @EventHandler
    public void onModsLaunch(io.papermc.paper.event.player.PlayerCustomClickEvent event){
        if(modHub==null||!event.getIdentifier().asString().equals("cim:open_mods")
            ||!(event.getCommonConnection() instanceof io.papermc.paper.connection.PlayerGameConnection connection))return;
        Player p=connection.getPlayer();
        Bukkit.getScheduler().runTask(plugin,()->{
            if(!p.isOnline()||open(p)||!p.hasResourcePack()||p.isInsideVehicle()
                ||p.getOpenInventory().getTopInventory().getType()!=org.bukkit.event.inventory.InventoryType.CRAFTING)return;
            // The registry launcher returns to the vanilla pause parent; the explicit
            // selection permits dismissing that layer. Native clientSideCloseContainer
            // clears its GUI. No active inventory is intercepted or discarded.
            p.closeInventory();
            openModHub(p);
        });
    }
    private void openModHub(Player p){
        if(modHub==null||open(p))return;
        var pointer=new ScreenPointer(210,118,p.getYaw(),p.getPitch());
        camera.engage(p,"screen",()->close(p));
        if(!camera.locked(p))return;
        var presentation=new ModalPresentation(p,plugin.getLogger(),true);
        presentation.refresh(clock);
        hubs.put(p.getUniqueId(),new HubSession(new ModMenuHub.State(),pointer,presentation,clock+12));
        hud.show(p);
        plugin.getLogger().info("[cim-modhub] actual custom click opened shared HUD; archive identities="+modHub.count());
    }
    @EventHandler
    public void onOpen(ValueWidgetOpenEvent event){
        Player p=event.player();UUID id=p.getUniqueId();
        if(open(p))return;
        Skin skin=skins.get(event.control().provider());
        var board=event.control().board();
        if(skin==null||!skin.supports(board))return;
        // Width derives from native data, not a fixed motor slider.
        int max=board.rows().stream().mapToInt(HudText::width).max().orElse(0);
        ValueBoardLayout layout=new ValueBoardLayout(board,max);
        if(layout.width()>410||layout.height()>170){
            plugin.getLogger().warning("[cim-widget] board outside validated GUI bounds");
            return;
        }
        var pointer=new ScreenPointer(210,118,p.getYaw(),p.getPitch());
        var initial=layout.point(board.initial());
        pointer.moveTo(initial.x(),initial.y());
        camera.engage(p,"screen",()->close(p));
        if(!camera.locked(p))return;
        var presentation=new ModalPresentation(p,plugin.getLogger(),skin.hideEmptyHands());
        presentation.refresh(clock);
        sessions.put(id,new Session(event,layout,pointer,skin,presentation,clock+12));
        event.markHandled();
        hud.show(p);
        plugin.getLogger().info("[cim-widget] open provider="+event.control().provider()+" board="+board);
    }
    /** A source-observed raw menu is not required to expose AE2-style semantic APIs. */
    private DeclarativeMenuLayout.Resolved resolveContainer(NativeContainerOpenEvent.View view){
        try{return containerRenderer.resolve(view);}
        catch(RuntimeException unsupported){
            if(nativeSurfaces!=null&&nativeSurfaces.supports(null,view))return null;
            throw unsupported;
        }
    }
    @EventHandler
    public void onContainer(NativeContainerOpenEvent event){
        Player p=event.player();
        if(containerRenderer==null||open(p))return;
        DeclarativeMenuLayout.Resolved layout;
        try{layout=resolveContainer(event.view());}
        catch(RuntimeException unsupported){plugin.getLogger().warning("[cim-container] "+unsupported.getMessage());return;}
        var pointer=new ScreenPointer(210,118,p.getYaw(),p.getPitch());
        // Source-only profile must know the initial live state before it owns input.
        if(layout==null&&nativeSurfaces.effect(null,event.view(),pointer)==null)return;
        camera.engage(p,"screen",()->close(p));
        if(!camera.locked(p))return;
        boolean sourceSurface=nativeSurfaces!=null&&nativeSurfaces.supports(layout,event.view());
        var presentation=new ModalPresentation(p,plugin.getLogger(),true);
        presentation.refresh(clock);
        ContainerSession session=new ContainerSession(event,pointer,presentation,clock+12,new HashMap<>(),new FieldFocus());
        containers.put(p.getUniqueId(),session);
        event.markHandled();
        try{loadNumbers(session,layout);}
        catch(RuntimeException failure){plugin.getLogger().warning("[cim-container] native numeric read failed "+failure);close(p);return;}
        hud.show(p);
        plugin.getLogger().info("[cim-container] native open "+(layout==null?event.view().schema().type()+" (source-observed raw layout)":layout.source())+" slots="+event.view().slots().size()+"; dynamic widgets/item tint/blur parity pending");
    }
    private void loadNumbers(ContainerSession s,DeclarativeMenuLayout.Resolved layout){
        s.numbers.clear();
        if(layout==null)return;
        for(var n:layout.numbers())s.numbers.put(n.key(),s.open.number(n,null));
    }
    private void selectNumericInput(Player p,ContainerSession session,DeclarativeMenuLayout.Numeric n,String hint){
        long epoch=session.open.view().schema().epoch();
        long generation=++session.focus.generation;
        session.focus.key=n.key();session.focus.hint=hint;
        java.util.function.BooleanSupplier alive=()->containers.get(p.getUniqueId())==session
            &&session.open.view().schema().epoch()==epoch&&session.focus.generation==generation;
        chatInput.arm(p,alive,text->{
            if(!alive.getAsBoolean())return;
            int value;
            try{value=Integer.parseInt(text.strip());}
            catch(NumberFormatException invalid){selectNumericInput(p,session,n,"Invalid whole number - T to retry");return;}
            try{
                int after=session.open.number(n,value);
                session.numbers.put(n.key(),after);
                session.focus.clear();
                plugin.getLogger().info("[cim-container] real native private chat numeric "+n.key()+" -> "+after);
            }catch(RuntimeException failure){plugin.getLogger().warning("[cim-container] native field input rejected "+failure);close(p);}
        },session.focus::clear);
    }
    private void containerClick(Player p,ContainerSession s,int button){
        if(clock<s.earliestClick||!camera.ready(p)||!pointerArmed.contains(p.getUniqueId()))return;
        s.pointer.look(p.getYaw(),p.getPitch());
        try{
            var layout=resolveContainer(s.open.view());
            if(button==0&&clientScreens!=null){
                var widget=nativeSurfaces.widgetAt(layout,s.open.view(),s.pointer);
                var destination=clientScreens.destination(nativeSurfaces.screenClass(layout,s.open.view()),widget);
                if(destination!=null){
                    clientScreenSessions.put(p.getUniqueId(),destination);
                    plugin.getLogger().info("[cim-client-screen] source-observed widget transition -> "+destination.state());return;
                }
            }
            if(layout==null){
                if(nativeSurfaces.effect(null,s.open.view(),s.pointer)==null)return;
                Integer index=nativeSurfaces.hitSlot(null,s.open.view(),s.pointer);
                if(index!=null){if(!s.open.click(index,button)){close(p);return;}plugin.getLogger().info("[cim-container] real native click slot="+index+" button="+button+" source-observed raw layout");}
                return;
            }
            var input=layout.inputAt(s.pointer.rawX(),s.pointer.rawY());
            if(input!=null&&button==0){selectNumericInput(p,s,input,"T to type  |  Enter to apply");return;}
            chatInput.cancel(p);s.focus.clear();
            var widget=layout.widgetAt(s.pointer.rawX(),s.pointer.rawY());
            if(widget!=null&&button==0){
                if(!s.open.navigate(widget)){close(p);return;}
                var next=resolveContainer(s.open.view());
                loadNumbers(s,next);
                plugin.getLogger().info("[cim-container] real native navigation "+widget.key()+" -> "+(next==null?s.open.view().schema().type():next.source())+" epoch="+s.open.view().schema().epoch());
                return;
            }
            var num=layout.numberAt(s.pointer.rawX(),s.pointer.rawY());
            if(num!=null&&button==0){
                int before=s.open.number(num.numeric(),null);
                long candidate=(long)before+num.button().delta();
                if(candidate<Integer.MIN_VALUE||candidate>Integer.MAX_VALUE)return;
                int after=s.open.number(num.numeric(),(int)candidate);
                s.numbers.put(num.numeric().key(),after);
                plugin.getLogger().info("[cim-container] real native numeric "+num.numeric().key()+" "+before+" -> "+after);
                return;
            }
            Integer sourceSlot=nativeSurfaces==null?null:nativeSurfaces.hitSlot(layout,s.open.view(),s.pointer);
            var at=layout.at(s.pointer.rawX(),s.pointer.rawY());
            Integer index=sourceSlot!=null?sourceSlot:at==null?null:at.menuIndex();
            if(index!=null){
                if(!s.open.click(index,button)){close(p);return;}
                plugin.getLogger().info("[cim-container] real native click slot="+index+" button="+button+" pointer="+s.pointer.x()+","+s.pointer.y());
            }
        }catch(RuntimeException failure){
            plugin.getLogger().warning("[cim-container] native click failed "+failure);close(p);
        }
    }
    private void draw(Player p,HudFrame frame){
        if(!camera.ready(p))return;
        if(pointerArmed.add(p.getUniqueId())){
            ScreenPointer pointer=ponderSessions.containsKey(p.getUniqueId())?ponderSessions.get(p.getUniqueId()).pointer:
                hubs.containsKey(p.getUniqueId())?hubs.get(p.getUniqueId()).pointer:
                containers.containsKey(p.getUniqueId())?containers.get(p.getUniqueId()).pointer:
                sessions.containsKey(p.getUniqueId())?sessions.get(p.getUniqueId()).pointer:null;
            if(pointer!=null)pointer.rebase(p.getYaw(),p.getPitch());
        }
        PonderDemoSession ponder=ponderSessions.get(p.getUniqueId());
        if(ponder!=null){
            try{ponder.draw(p,frame,clock);}catch(RuntimeException failure){plugin.getLogger().warning("[cim-ponder] proof draw failed: "+failure);close(p);}
            return;
        }
        HubSession hub=hubs.get(p.getUniqueId());
        if(hub!=null){
            hub.pointer.look(p.getYaw(),p.getPitch());hub.presentation.refresh(clock);
            hub.presentation.drawBackdrop(frame,ModalPresentation.Dim.NATIVE_HEAVY);modHub.draw(frame,hub.pointer,hub.state);return;
        }
        ContainerSession c=containers.get(p.getUniqueId());
        if(c!=null){
            try{
                c.pointer.look(p.getYaw(),p.getPitch());c.presentation.refresh(clock);
                var clientScreen=clientScreenSessions.get(p.getUniqueId());
                if(clientScreen!=null){
                    if(!c.presentation.activatePostEffect(clientScreen.effect())){clientScreenSessions.remove(p.getUniqueId());return;}
                    frame.free(c.pointer.x(),c.pointer.y(),String.valueOf(HudPack.CURSOR),HudPack.CURSOR_ADVANCE);return;
                }
                var layout=resolveContainer(c.open.view());
                String nativeEffect=nativeSurfaces==null?null:nativeSurfaces.effect(layout,c.open.view(),c.pointer);
                if(nativeEffect!=null&&c.presentation.activatePostEffect(nativeEffect)){
                    frame.free(c.pointer.x(),c.pointer.y(),String.valueOf(HudPack.CURSOR),HudPack.CURSOR_ADVANCE);
                }else{
                    c.presentation.drawBackdrop(frame,ModalPresentation.Dim.NATIVE_HEAVY);
                    if(layout!=null)containerRenderer.draw(frame,layout,c.open.view(),c.pointer,c.numbers,c.focus.key,c.focus.hint);
                    else {String hint="Native menu state not yet captured";int width=HudText.width(hint);frame.freeRun(-width/2,0,hint,width);frame.free(c.pointer.x(),c.pointer.y(),String.valueOf(HudPack.CURSOR),HudPack.CURSOR_ADVANCE);}
                }
            }catch(RuntimeException failure){plugin.getLogger().warning("[cim-container] draw failed "+failure);close(p);}
            return;
        }

        Session s=sessions.get(p.getUniqueId());
        if(s==null)return;
        s.pointer.look(p.getYaw(),p.getPitch());
        var selected=s.layout.closest(s.pointer.rawX(),s.pointer.rawY(),false);
        s.presentation.refresh(clock);
        s.presentation.drawBackdrop(frame,s.skin.dim());
        s.skin.draw(frame,s.layout,selected);
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onSwing(PlayerAnimationEvent event){
        Player p=event.getPlayer();
        if(open(p)&&(!camera.ready(p)||!pointerArmed.contains(p.getUniqueId()))){event.setCancelled(true);return;}
        if(clientScreenSessions.containsKey(p.getUniqueId())){event.setCancelled(true);return;}
        PonderDemoSession ponder=ponderSessions.get(p.getUniqueId());
        if(ponder!=null){event.setCancelled(true);if(ponder.click(p))close(p);return;}
        HubSession hub=hubs.get(p.getUniqueId());
        if(hub!=null){
            event.setCancelled(true);if(clock<hub.earliestClick)return;
            hub.pointer.look(p.getYaw(),p.getPitch());
            var selected=modHub.click(hub.pointer,hub.state,()->close(p));
            if(selected!=null)selected.accept(p);
            return;
        }
        ContainerSession c=containers.get(p.getUniqueId());
        if(c!=null){event.setCancelled(true);containerClick(p,c,0);return;}
        Session s=sessions.get(p.getUniqueId());
        if(s==null)return;
        event.setCancelled(true);
        if(clock<s.earliestClick)return;
        s.pointer.look(p.getYaw(),p.getPitch());
        var selection=s.layout.closest(s.pointer.rawX(),s.pointer.rawY(),false);
        try{
            if(s.open.apply(selection))plugin.getLogger().info("[cim-widget] native selection accepted "+selection);
            else plugin.getLogger().warning("[cim-widget] native selection rejected "+selection);
        }finally{close(p);}
    }
    @EventHandler(priority=EventPriority.HIGHEST)
    public void onUse(PlayerInteractEvent event){
        Player p=event.getPlayer();
        var c=containers.get(p.getUniqueId());
        if(open(p))event.setCancelled(true);
        if(clientScreenSessions.containsKey(p.getUniqueId()))return;
        if(c!=null&&event.getHand()==org.bukkit.inventory.EquipmentSlot.HAND&&
            (event.getAction()==org.bukkit.event.block.Action.RIGHT_CLICK_AIR||event.getAction()==org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK))
            containerClick(p,c,1);
    }
    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event){
        if(event.isSneaking()&&open(event.getPlayer()))close(event.getPlayer());
    }
    @EventHandler
    public void onQuit(PlayerQuitEvent event){close(event.getPlayer());}
    public void close(Player p){
        pointerArmed.remove(p.getUniqueId());
        clientScreenSessions.remove(p.getUniqueId());chatInput.cancel(p);
        PonderDemoSession ponder=ponderSessions.remove(p.getUniqueId());
        if(ponder!=null){ponder.close();hud.hide(p);camera.release(p,"screen");return;}
        HubSession hub=hubs.remove(p.getUniqueId());
        if(hub!=null){hub.presentation.close();hud.hide(p);camera.release(p,"screen");return;}
        ContainerSession c=containers.remove(p.getUniqueId());
        if(c!=null){
            try{c.open.finish();}
            finally{c.presentation.close();hud.hide(p);camera.release(p,"screen");}
            return;
        }
        Session s=sessions.remove(p.getUniqueId());
        if(s==null)return;
        try{s.open.finish();}
        finally{
            s.presentation.close();
            hud.hide(p);
            camera.release(p,"screen");
        }
    }
    public void stop(){
        for(Player p:Bukkit.getOnlinePlayers())close(p);
    }
}
