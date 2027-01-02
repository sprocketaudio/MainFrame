package net.sprocketgames.mainframe.software;

import java.util.*;
import com.google.gson.Gson;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.cartography.Cartography;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.sprocketgames.mainframe.hardware.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.sprocketgames.mainframe.runtime.*;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.StationRoom;
import net.sprocketgames.mainframe.wear.Visors;

/** All changes are made on the server using the open, authorised bay menu. */
public final class Software {
    private Software(){}
    private static final Gson JSON=new Gson();
    public record App(String id,String name,String description,int order,int storage,int ram,int power){
        // Plain strings in custom datapacks are literal. Resolve bundled keys on the client.
        public MutableComponent displayName(){
            return display(name,"software.mainframe."+id);
        }
        public MutableComponent displayDescription(){
            return display(description,"software.mainframe."+id+".description");
        }
        private static MutableComponent display(String value,String key){
            return value.equals("translate:"+key) ? Component.translatable(key) : Component.literal(value);
        }
        boolean valid(){
            return id.matches("[a-z0-9_]{1,48}") && name.length()<=64 && description.length()<=256
                    && storage>0 && storage<=512 && ram>0 && ram<=512 && power>=1 && power<=10000;
        }
    }

    // Item registration precedes datapack loading. Definitions use their file id as the cartridge key.
    private static final DeferredRegister.Items ITEMS=DeferredRegister.createItems("mainframe");
    static final net.neoforged.neoforge.registries.DeferredItem<Item> DUMMY=ITEMS.registerSimpleItem("dummy_cartridge");
    private static final Map<String,java.util.function.Supplier<Item>> MODULES=new LinkedHashMap<>();
    public static int glyphIndex(String id){return MODULE_ORDER.indexOf(id);}
    static final List<String> MODULE_ORDER=List.of("navigation","machine_diagnostics","biological_analysis","structural_analysis",
                "cartography","geological_survey","threat_analysis","motion_tracking","trajectory_prediction");
    public static List<String> moduleIds(){return MODULE_ORDER;}
    static {
        for(String id:MODULE_ORDER){
            MODULES.put(id,ITEMS.registerSimpleItem(id+"_module"));
        }
    }
    public static Set<String> orderedModules(Set<String> installed){
        var ordered=new LinkedHashSet<String>();
        for(String id:MODULE_ORDER)if(installed.contains(id))ordered.add(id);
        ordered.addAll(installed);
        return ordered;
    }
    public static ItemStack module(String id){
        var item=MODULES.get(id);
        return item==null?ItemStack.EMPTY:new ItemStack(item.get());
    }
    // The creative tab may be built before the server sends the software catalogue.
    public static int moduleOrder(Item item){
        String id=moduleId(item);
        if(id.isEmpty())return Integer.MAX_VALUE;
        var definition=app(id);
        return definition==null?MODULE_ORDER.indexOf(id):definition.order();
    }
    public static boolean isModule(Item item){
        return !moduleId(item).isEmpty();
    }
    public static String moduleId(ItemStack stack){
        return stack.isEmpty()?"":moduleId(stack.getItem());
    }
    private static String moduleId(Item item){
        var key=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
        if(!key.getNamespace().equals("mainframe") || !key.getPath().endsWith("_module"))return "";
        String id=key.getPath().substring(0,key.getPath().length()-7);
        var registered=MODULES.get(id);
        return registered!=null && registered.get()==item?id:"";
    }

    private static volatile Map<String,App> applications=Map.of();
    public static App app(String id){return applications.get(id);}
    static Collection<App> all(){return applications.values();}
    private static Map<String,App> index(Collection<App> apps){
        var result=new LinkedHashMap<String,App>();
        apps.stream().sorted(Comparator.comparingInt(App::order).thenComparing(App::id)).forEach(a->result.put(a.id,a));
        return Collections.unmodifiableMap(result);
    }
    private static void refresh(MinecraftServer server){
        var definitions=new ArrayList<App>();
        server.getResourceManager().listResources("software",id->id.getNamespace().equals("mainframe")
                && id.getPath().endsWith(".json")).forEach((key,resource)->{
            try(var reader=resource.openAsReader()){
                App app=JSON.fromJson(reader,App.class);
                if(!MODULES.containsKey(app.id) || !app.valid() || JSON.toJson(app).length()>4094 || !key.getPath().equals("software/"+app.id()+".json") || definitions.size()>=64)
                    throw new IllegalArgumentException("Invalid application definition");
                definitions.add(app);
            }catch(Exception ex){com.mojang.logging.LogUtils.getLogger().error("Cannot load {}",key,ex);}
        });
        applications=index(definitions);
    }
    record Request(int container,String action,String id,String dock,String device) implements CustomPacketPayload {
        static final Type<Request> TYPE=StationPlatform.type("software_action");
        static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=StreamCodec.of((b,r)->{
            b.writeVarInt(r.container);b.writeUtf(r.action,16);b.writeUtf(r.id,48);b.writeUtf(r.dock,36);b.writeUtf(r.device,36);
        },b->new Request(b.readVarInt(),b.readUtf(16),b.readUtf(48),b.readUtf(36),b.readUtf(36)));
        public Type<Request> type(){return TYPE;}
    }
    record Update(boolean catalog,String json) implements CustomPacketPayload {
        static final Type<Update> TYPE=StationPlatform.type("software_status");
        static final StreamCodec<RegistryFriendlyByteBuf,Update> CODEC=StreamCodec.of((b,r)->{
            b.writeBoolean(r.catalog);b.writeUtf(r.json,262144);
        },b->new Update(b.readBoolean(),b.readUtf(262144)));
        public Type<Update> type(){return TYPE;}
    }
    public static void install(IEventBus bus){
        ITEMS.register(bus);
        SoftwareBay.install(bus);
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("2")
                .playToServer(Request.TYPE,Request.CODEC,(r,c)->{
                    if(c.player() instanceof ServerPlayer player)handle(player,r);
                })
                .playToClient(Update.TYPE,Update.CODEC,(r,c)->{
                    if(r.catalog)applications=index(Arrays.asList(JSON.fromJson(r.json,App[].class)));
                    else if(c.player().containerMenu instanceof SoftwareBayMenu menu){
                        var view=JSON.fromJson(r.json,View.class);
                        if(menu.containerId==view.container)menu.update(view);
                    }
                }));
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->refresh(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e)->{applications=Map.of();requests.clear();inspections.clear();});
        NeoForge.EVENT_BUS.addListener((OnDatapackSyncEvent e)->{
            if(e.getPlayer()==null || applications.isEmpty())refresh(e.getPlayerList().getServer());
            var update=new Update(true,JSON.toJson(all()));
            e.getRelevantPlayers().forEach(player->PacketDistributor.sendToPlayer(player,update));
        });
        NeoForge.EVENT_BUS.addListener(Dock::interact);
        NeoForge.EVENT_BUS.addListener(Dock::drop);
    }

    private static final Map<ServerPlayer,Integer> requests=new WeakHashMap<>();
    private static final Map<ServerPlayer,Integer> inspections=new WeakHashMap<>();
    private static List<DriveEntity> disks(ServerPlayer player){
        var network=StationRoom.softwareNetwork(player);
        return network==null || network.cpu()==null?List.of():network.cpu().mountedPlatters(player.getUUID());
    }
    private static DriveEntity primary(List<DriveEntity> disks,UUID actor){
        for(var disk:disks)if(disk.software().backedUp(actor))return disk;
        return disks.stream().filter(d->!d.software().empty()).findFirst().orElse(disks.isEmpty()?null:disks.getFirst());
    }
    public static UUID backup(ServerPlayer player){
        var disk=primary(disks(player),player.getUUID());
        return disk!=null && disk.software().backedUp(player.getUUID())?disk.identity():null;
    }
    public static UUID library(ServerPlayer player){
        var disk=primary(disks(player),player.getUUID());
        return disk==null?null:disk.identity();
    }
    public static boolean has(ServerPlayer player,String id){
        var network=StationRoom.softwareNetwork(player);
        if(network==null)return false;
        for(var endpoint:network.softwarePeripherals(player.getUUID()))
            if(SoftwareBay.isBay(endpoint.getBlockState()) && SoftwareBay.modules(endpoint).contains(id))return true;
        return false;
    }
    record Device(String dock,String name,String position,String id,String visorName,int battery,int capacity,int free,Set<String> installed){}
    record View(int container,boolean connected,Set<String> modules,List<Device> devices,
                String preferredDock,boolean storage,boolean canSync,boolean canRestore,String message){}

    private static void reply(ServerPlayer player,View view){
        PacketDistributor.sendToPlayer(player,new Update(false,JSON.toJson(view)));
    }

    private static void handle(ServerPlayer player,Request r){
        if(player.isSpectator() || !player.isAlive())return;
        int tick=player.tickCount;
        // A periodic inspection and a button press may arrive in the same server tick.
        var limit=r.action.equals("inspect")?inspections:requests;
        if(Objects.equals(limit.put(player,tick),tick))return;
        try(var scope=AccessPolicy.interaction(player)){
            if(!(player.containerMenu instanceof SoftwareBayMenu menu) || menu.containerId!=r.container
                    || menu.bay==null || !menu.bay.allowed(player))return;
            var actor=player.getUUID();
            var bay=menu.bay.device;
            var network=AdvancedNetwork.softwareHost(bay,actor);
            var endpoints=network==null?List.<CpuEntity>of():network.softwarePeripherals(actor);
            if(!endpoints.contains(bay)){
                reply(player,new View(menu.containerId,false,SoftwareBay.modules(bay),List.of(),"",false,false,false,""));
                return;
            }
            var primary=network.cpu()==null?null:primary(network.cpu().mountedPlatters(actor),actor);
            var modules=SoftwareBay.modules(bay);
            var docks=new ArrayList<CpuEntity>();
            for(var endpoint:endpoints){
                if(Dock.isDock(endpoint.getBlockState()))docks.add(endpoint);
            }
            var selected=app(r.id);
            boolean backedUp=primary!=null && primary.software().backedUp(actor);
            boolean canSync=primary!=null && (backedUp || primary.canInstall(SoftwareLibrary.BACKUP_MB));
            String preference="mainframe_dock_"+network.softwareHostId();
            String preferred="";
            var message="";
            List<Device> devices=new ArrayList<>();
            for(var dock:docks){
                if(devices.size()>=64)break;
                var item=Dock.visor(dock);
                String key=dock.deviceId().toString();
                var pos=dock.getBlockPos();
                String position=pos.getX()+", "+pos.getY()+", "+pos.getZ();
                if(!Visors.isVisor(item) || !Visors.authorise(item,player))continue;
                String id=Visors.identity(item).toString();
                if(key.equals(r.dock) && id.equals(r.device)){
                    if(r.action.equals("select")){
                        player.getPersistentData().putString(preference,key);
                    }else if(selected!=null && r.action.equals("install") && modules.contains(selected.id)){
                        message=Visors.install(item,selected.id)?"installed":"full";
                    }else if(selected!=null && r.action.equals("remove")){
                        if(Visors.uninstall(item,selected.id))message="removed";
                    }else if(primary!=null && (r.action.equals("sync") || r.action.equals("restore"))){
                        boolean restore=r.action.equals("restore");
                        var library=primary.identity();
                        if((restore?backedUp:canSync) && Cartography.sync(player,item,library,restore,SoftwareLibrary.BACKUP_MB)){
                            if(!backedUp){
                                primary.software().backupSpace(actor);
                                primary.softwareChanged();
                                backedUp=true;
                            }
                            Visors.sync(player,item,library,restore);
                            message=restore?"restored":"synced";
                        }else message="sync_failed";
                    }
                    if(!message.isEmpty())Dock.store(dock,item);
                }
                var installed=Visors.installed(item);
                int used=installed.stream().map(Software::app).filter(Objects::nonNull).mapToInt(App::storage).sum();
                if(net.minecraft.nbt.StringTag.valueOf(key).equals(player.getPersistentData().get(preference)))preferred=key;
                devices.add(new Device(key,network.deviceName(dock,actor),position,id,Visors.customName(item),Visors.battery(item),Visors.capacity(item),
                        Visors.STORAGE-used,installed));
            }
            devices.sort(Comparator.comparing(Device::name,String.CASE_INSENSITIVE_ORDER).thenComparing(Device::position));
            reply(player,new View(menu.containerId,true,modules,devices,preferred,primary!=null,canSync,backedUp,message));
        }
    }
}
