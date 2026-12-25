package net.sprocketgames.mainframe.cartography;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import com.google.gson.Gson;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.server.*;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.terminal.StationPlatform;
import net.sprocketgames.mainframe.terminal.StationRoom;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.wear.Visors;
import net.sprocketgames.mainframe.software.Software;
import static net.sprocketgames.mainframe.cartography.Atlas.*;

/** Only the server samples the world. The archive worker receives immutable coordinates and colour samples. */
public final class Cartography {
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    private static final String MAP="cartography", GEO="geological_survey";
    private static final Gson JSON=new Gson();
    private static Atlas atlas;
    private static ThreadPoolExecutor io;
    private static Path root;
    private static final Map<UUID,Session> sessions=new HashMap<>();
    private static final class Settings {
        int rays=96, range=36, radius=2, surveyRadius=32, surveyCost=2400, surveyInterval=200;
        boolean sharing=true;
        List<String> exclude=List.of();
        Map<String,List<String>> materials=Map.of();
        Map<String,String> requires=Map.of();
    }
    private static Settings cfg=new Settings();
    private static final class Session {
        final SurveyWrites writes=new SurveyWrites(io,ex->LOG.error("Cartography survey write failed",ex));
        int ray,near,mid,far,sky,next,nextAction,nextList,scanAt,shareAt,wirelessAt;
        Offer offer;
        volatile boolean reading;
        Survey survey;
        String recording="";
        Point foot;
        final SurfaceScan surface=new SurfaceScan();
        final LinkedHashSet<Point> frontier=new LinkedHashSet<>();
        final LinkedHashSet<Point> recent=new LinkedHashSet<>();
        void expand(Point p){
            if(!recent.add(p))return;
            if(recent.size()>4096)recent.removeFirst();
            if(frontier.size()>186)return;
            for(int d=-1;d<=1;d+=2){
                frontier.add(p.plus(d,0,0));frontier.add(p.plus(0,0,d));frontier.add(p.plus(0,d,0));
            }
        }
        String view="";
        final LinkedHashMap<Point,Integer> known=new LinkedHashMap<>();
        final ArrayDeque<MapPacket> out=new ArrayDeque<>();
    }
    private record Offer(UUID from,Path source,Path target,boolean os,int expires){}
    private static final Set<Path> busy=ConcurrentHashMap.newKeySet();
    private static final class Copy implements Runnable {
        final ServerPlayer actor;
        final net.minecraft.server.MinecraftServer server;
        final Path source,target;
        final boolean limit;
        Atlas.Transfer pages;
        final List<SurveyWrites> writes;
        Copy(ServerPlayer actor,Path source,Path target,boolean limit){
            this.actor=actor;this.source=source;this.target=target;this.limit=limit;
            writes=SurveyWrites.active(io);
            server=((ServerLevel)actor.level()).getServer();
        }
        @Override public void run(){
            try{
                if(pages==null){
                    for(var queue:writes)queue.flush();
                    pages=atlas.new Transfer(source,target,limit);
                }
                while(!pages.step()){
                    if(io.isShutdown())continue;
                    try{io.execute(this);return;}
                    catch(RejectedExecutionException congested){/* Finish this transfer while the queue drains. */}
                }
                finish(pages.full?"full":"done");
            }catch(Exception e){LOG.error("Could not transfer map data",e);finish("failed");}
        }
        private void finish(String outcome){
            busy.remove(source);busy.remove(target);
            if(pages!=null)pages.close();
            if(!io.isShutdown())server.execute(()->{
                if(server.getPlayerList().getPlayer(actor.getUUID())==actor)feedback(actor,outcome);
            });
        }
    }
    private static void feedback(ServerPlayer p,String key){
        p.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mainframe.map."+key));
        send(p,new MapPacket("#result",key,at(p.blockPosition())));
    }
    private static boolean copy(ServerPlayer actor,Path from,Path to,boolean limit){
        if(io==null || io.isShutdown() || io.getQueue().size()>=480 || busy.size()>=32 || !busy.add(from))return false;
        if(!busy.add(to)){busy.remove(from);return false;}
        try{io.execute(new Copy(actor,from,to,limit));return true;}
        catch(RejectedExecutionException rejected){busy.remove(from);busy.remove(to);return false;}
    }
    interface Job {void run() throws IOException;}
    private static void submit(Job job){
        // Leave space for each running transfer to schedule its next batch.
        if(io==null || io.isShutdown() || io.getQueue().size()>=480)return;
        try{io.execute(()->{try{job.run();}catch(Exception ex){LOG.error("Cartography archive operation failed",ex);}});}
        catch(RejectedExecutionException e){LOG.warn("Cartography archive queue full");}
    }
    public static void install(IEventBus bus){
        bus.addListener((RegisterPayloadHandlersEvent event)->event.registrar("1")
            .playToServer(MapPacket.REQUEST,MapPacket.ASK,(p,c)->{if(c.player() instanceof ServerPlayer player)request(player,p);})
            .playToClient(MapPacket.DATA,MapPacket.SEND,(p,c)->MapClient.receive(p)));
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e)->{
            root=e.getServer().getWorldPath(LevelResource.ROOT).resolve("data/mainframe-atlas");
            atlas=new Atlas();
            io=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(512),r->new Thread(r,"MainFrame atlas"));
            configure(e.getServer().overworld());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.OnDatapackSyncEvent e)->{
            if(e.getPlayer()==null)configure(e.getPlayerList().getServer().overworld());
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->sessions.remove(e.getEntity().getUUID()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post e)->{
            if(io!=null && e.getServer().getTickCount()%100==0)submit(atlas::flush);
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e)->{
            if(io==null)return;
            io.shutdown();
            try{
                while(!io.awaitTermination(10,TimeUnit.SECONDS))LOG.warn("Waiting for cartography data");
                atlas.flush();
            }catch(Exception ex){LOG.error("Failed to save maps",ex);}
            sessions.clear();busy.clear();io=null;atlas=null;
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event)->{
            if(event.getEntity() instanceof ServerPlayer p && io!=null)tick(p);
        });
    }
    private static void configure(ServerLevel world){
        catalogues.clear();
        cfg=new Settings();
        world.getServer().getResourceManager().listResources("cartography",id->id.getPath().equals("cartography/settings.json") && id.getNamespace().equals("mainframe"))
            .forEach((key,file)->{
                try(var reader=file.openAsReader()){
                    Settings s=JSON.fromJson(reader,Settings.class);
                    s.rays=Math.clamp(s.rays,1,96);s.range=Math.clamp(s.range,4,64);
                    s.radius=Math.clamp(s.radius,1,3);s.surveyRadius=Math.clamp(s.surveyRadius,2,64);
                    s.surveyCost=Math.clamp(s.surveyCost,1,400000);s.surveyInterval=Math.max(40,s.surveyInterval);
                    Objects.requireNonNull(s.materials);Objects.requireNonNull(s.exclude);Objects.requireNonNull(s.requires);cfg=s;
                }catch(Exception ex){LOG.error("Invalid cartography settings",ex);}
            });
    }
    // Read the dimension's biome features once. No chunk loads or hidden block positions.
    private static final Map<String,Map<String,List<String>>> catalogues=new HashMap<>();
    private static Map<String,List<String>> ores(ServerPlayer player){
        return catalogues.computeIfAbsent(dim(player),dimension->{
            var level=(ServerLevel)player.level();
            var ids=new TreeSet<String>();
            var features=new HashSet<net.minecraft.world.level.levelgen.placement.PlacedFeature>();
            for(var biome:level.getChunkSource().getGenerator().getBiomeSource().possibleBiomes())
                for(var stage:biome.value().getGenerationSettings().features())
                    for(var feature:stage)features.add(feature.value());
            for(var placed:features)placed.getFeatures().forEach(entry->{
                Object value=entry;
                if(value instanceof net.minecraft.core.Holder<?> holder)value=holder.value();
                if(value instanceof net.minecraft.world.level.levelgen.feature.ConfiguredFeature<?,?> feature
                        && feature.config() instanceof net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration ore)
                    for(var target:ore.targetStates){
                        var state=target.state;
                        String id=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                        if(state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || id.endsWith("_ore")
                                || id.contains(":ore_") || id.equals("minecraft:ancient_debris"))ids.add(id);
                    }
            });
            var result=new LinkedHashMap<String,List<String>>();
            // Preserve configured material groups and support flat test worlds without ore features.
            for(var entry:cfg.materials.entrySet()){
                var blocks=entry.getValue().stream().filter(id->!cfg.exclude.contains(id)).toList();
                if(blocks.isEmpty())continue;
                boolean custom=blocks.stream().anyMatch(id->!id.startsWith("minecraft:"));
                if(!custom && !dimension.equals("minecraft:overworld") && Collections.disjoint(ids,blocks))continue;
                result.put(entry.getKey(),blocks);
                ids.removeAll(blocks);
            }
            ids.removeAll(cfg.exclude);
            for(String id:ids){
                String base=id.replace(":deepslate_",":");
                if(!base.equals(id) && ids.contains(base))continue;
                String deep=id.replace(":",":deepslate_");
                result.putIfAbsent(id,ids.contains(deep)?List.of(id,deep):List.of(id));
            }
            return result;
        });
    }
    private static String dim(ServerPlayer p){return StationPlatform.dimension((ServerLevel)p.level());}
    private static String folder(String dimension){return Base64.getUrlEncoder().withoutPadding().encodeToString(dimension.getBytes(StandardCharsets.UTF_8));}
    private static Point at(BlockPos p){return new Point(p.getX(),p.getY(),p.getZ());}
    private static BlockPos pos(Point p){return new BlockPos(p.x(),p.y(),p.z());}
    private static Path book(ServerPlayer p,boolean os){
        UUID id=os?Software.library(p):Visors.active(p,MAP) || Visors.active(p,GEO)?Visors.identity(Visors.equipped(p)):null;
        return id==null?null:os?root.resolve("library-"+id).resolve(p.getUUID().toString())
            :root.resolve(p.getUUID().toString()).resolve("visor-"+id);
    }
    public static boolean sync(ServerPlayer p,ItemStack visor,UUID library,boolean restore,int availableMB){
        UUID id=Visors.identity(visor);
        if(id==null || library==null || io==null || !restore && availableMB<64 || io.getQueue().size()>=500)return false;
        var who=p.getUUID().toString();
        var a=root.resolve(who).resolve("visor-"+id);
        var b=root.resolve("library-"+library).resolve(who);
        return copy(p,restore?b:a,restore?a:b,!restore);
    }
    public static void waymark(ServerPlayer p,BlockPos pos,String name){
        var b=book(p,false);
        if(b==null || name.isBlank())return;
        var path=b.resolve(folder(dim(p)));
        var spot=new Spot(at(pos),MARK,0x60e5c9,name.substring(0,Math.min(80,name.length())));
        submit(()->atlas.record(path,List.of(spot)));
    }
    private static void tick(ServerPlayer p){
        if(p.isSpectator())return;
        Session s=sessions.get(p.getUUID());
        if(s!=null){
            if(!s.out.isEmpty()){
                boolean os=s.view.startsWith("os");
                Path src=book(p,os);
                if(src!=null && has(p,os,MAP) && s.view.equals((os?"os":"dev")+src+s.out.peek().target())){
                    int bytes=0;
                    for(int n=0;n<6 && !s.out.isEmpty();n++){
                        int size=s.out.peek().bytes().length;
                        if(n>0 && bytes+size>32768)break;
                        bytes+=size;
                        send(p,s.out.remove());
                    }
                }else s.out.clear();
            }
            if(s.survey!=null)try(var scope=AccessPolicy.inspection(p)){
                if(!s.survey.step(p))s.survey=null;
            }
        }
        if(!Visors.active(p,MAP))return;
        if(s==null){s=new Session();sessions.put(p.getUUID(),s);}
        var b=book(p,false);
        if(b==null || io.getQueue().size()>192 || !s.writes.available())return;
        var path=b.resolve(folder(dim(p)));
        var here=at(p.blockPosition());
        if(!s.recording.equals(path.toString()) || s.foot!=null && s.foot.distance(here)>cfg.range){
            s.foot=null;s.surface.reset();s.recording=path.toString();s.frontier.clear();s.recent.clear();s.near=s.mid=s.far=0;
        }
        var seen=new LinkedHashMap<Point,Spot>();
        var clear=new HashSet<Point>();
        var world=(ServerLevel)p.level();
        var eye=p.getEyePosition();
        var actor=p.getUUID();
        if(!world.hasChunkAt(p.blockPosition()))return;
        try(var scope=AccessPolicy.inspection(p)){
            var cursor=new BlockPos.MutableBlockPos();
            var column=world.getChunkSource().getChunkNow(here.x()>>4,here.z()>>4);
            if(column==null)return;
            int ground=column.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,here.x(),here.z());
            if(ground<=here.y() && !world.dimensionType().hasCeiling()){
                s.surface.scan(world,here,actor,cursor,seen,clear);
            }else{
                underground(world,here,actor,eye,cursor,s,seen,clear);
            }
            if(!here.equals(s.foot) && AccessPolicy.allowed(world,p.blockPosition(),actor)){
                seen.put(here,new Spot(here,FOOT,0x60aeac,""));s.foot=here;
            }
        }
        if(!seen.isEmpty() || !clear.isEmpty())s.writes.offer(()->{
            atlas.clearObserved(path,clear);
            atlas.record(path,seen.values());
        });
    }
    // Scan a disc from its centre out. A moving player only adds the entering
    // crescent. Revisit a bounded slice each tick for edits and late chunk loads.
    private static final class SurfaceScan {
        private record Column(int x,int z){}
        private record Sample(int y,int base,int low,long checked,net.minecraft.world.level.block.state.BlockState state){}
        private static int neighbour(ServerLevel world,int x,int z,int fallback){
            var chunk=world.getChunkSource().getChunkNow(x>>4,z>>4);
            return chunk==null?fallback:chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
        }
        private final LinkedHashMap<Column,Sample> samples=new LinkedHashMap<>(256,.75f,true);
        private final ArrayDeque<Column> pending=new ArrayDeque<>();
        private List<Column> disc=List.of();
        private Point origin;
        private int radius,index;
        private final Map<Column,List<Column>> crescents=new HashMap<>();
        void reset(){origin=null;samples.clear();pending.clear();}
        void scan(ServerLevel world,Point here,UUID actor,BlockPos.MutableBlockPos cursor,Map<Point,Spot> seen,Set<Point> clear){
            if(radius!=cfg.range){
                reset();crescents.clear();radius=cfg.range;
                var offsets=new ArrayList<Column>();
                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
                    if(x*x+z*z<=radius*radius)offsets.add(new Column(x,z));
                offsets.sort(Comparator.comparingInt(o->o.x*o.x+o.z*o.z));
                disc=offsets;index=0;
            }
            boolean first=origin==null;
            if(first || origin.x()!=here.x() || origin.z()!=here.z()){
                if(first || pending.size()>disc.size()){
                    pending.clear();origin=null;
                }
                var entering=disc;
                if(origin!=null){
                    var delta=new Column(here.x()-origin.x(),here.z()-origin.z());
                    if(Math.abs(delta.x)<=2 && Math.abs(delta.z)<=2){
                        entering=crescents.computeIfAbsent(delta,d->disc.stream().filter(o->{
                            int x=o.x+d.x,z=o.z+d.z;
                            return x*x+z*z>radius*radius;
                        }).toList());
                    }
                }
                for(var offset:entering){
                    int x=here.x()+offset.x,z=here.z()+offset.z;
                    if(origin!=null && entering==disc){
                        int dx=x-origin.x(),dz=z-origin.z();
                        if(dx*dx+dz*dz<=radius*radius)continue;
                    }
                    pending.add(new Column(x,z));
                }
                origin=here;
            }
            int budget=first?1280:pending.isEmpty()?96:512;
            for(int i=0;i<Math.min(budget,disc.size());i++){
                Column col;
                if(!pending.isEmpty()){
                    col=pending.remove();
                    int dx=col.x-here.x(),dz=col.z-here.z();
                    if(dx*dx+dz*dz>radius*radius)continue;
                }else{
                    var offset=disc.get(index);
                    index=(index+1)%disc.size();
                    col=new Column(here.x()+offset.x,here.z()+offset.z);
                }
                int x=col.x,z=col.z;
                var chunk=world.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk==null)continue;
                int y=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x,z);
                cursor.set(x,y,z);
                var state=chunk.getBlockState(cursor);
                int base=chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x,z);
                int low=Math.min(Math.min(neighbour(world,x-1,z,base),neighbour(world,x+1,z,base)),
                        Math.min(neighbour(world,x,z-1,base),neighbour(world,x,z+1,base)));
                low=Math.max(base-24,Math.min(base,low+1));
                var previous=samples.get(col);
                if(previous!=null && previous.y==y && previous.base==base && previous.low==low && previous.state==state
                        && (y==low || world.getGameTime()-previous.checked<60))continue;
                if(!AccessPolicy.allowed(world,cursor,actor))continue;
                if(previous!=null && previous.y>y)clear.add(new Point(x,previous.y,z));
                samples.put(col,new Sample(y,base,low,world.getGameTime(),state));
                if(samples.size()>disc.size()*2)samples.pollFirstEntry();
                // Include the ground under leaves and exposed cliff faces. Never
                // extrapolate a solid column or inspect the interior of a roof.
                for(int h=y;h>=low;h--){
                    if(h<y && h>base){h=base;}
                    cursor.set(x,h,z);
                    var block=chunk.getBlockState(cursor);
                    if(h!=y && !AccessPolicy.allowed(world,cursor,actor))continue;
                    var point=new Point(x,h,z);
                    if(block.isAir()){clear.add(point);continue;}
                    int color=block.getMapColor(world,cursor).col;
                    seen.put(point,new Spot(point,SURFACE,color==0?0x577378:color,BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString()));
                }
            }
        }
    }
    private static void underground(ServerLevel world,Point here,UUID actor,net.minecraft.world.phys.Vec3 eye,
                                    BlockPos.MutableBlockPos cursor,Session s,Map<Point,Spot> seen,Set<Point> clear){
        Ray ray=(x,y,z)->{
            cursor.set(x,y,z);
            if(!world.hasChunkAt(cursor))return true;
            var state=world.getBlockState(cursor);
            if(state.isAir() || state.canBeReplaced() && state.getFluidState().isEmpty() && state.getCollisionShape(world,cursor).isEmpty()){
                clear.add(new Point(x,y,z));
                return false;
            }
            if(AccessPolicy.allowed(world,cursor,actor)){
                var point=new Point(x,y,z);
                if(point.distance(here)<=16)s.expand(point);
                int color=state.getMapColor(world,cursor).col;
                String name=BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
                seen.putIfAbsent(point,new Spot(point,TERRAIN,color==0?0x577378:color,name));
            }
            return true;
        };
        // Aim at block centres in expanding rings. A vertical sight line anchors the
        // sampling plane during flight. The normal ray still stops at the first hit.
        int floor=here.y();
        for(int drop=0;drop<cfg.range;drop++){
            cursor.set(here.x(),floor-1,here.z());
            if(!world.hasChunkAt(cursor))break;
            var ground=world.getBlockState(cursor);
            if(!ground.isAir() && !(ground.canBeReplaced() && ground.getFluidState().isEmpty()
                    && ground.getCollisionShape(world,cursor).isEmpty()))break;
            floor--;
        }
        for(int i=0;i<cfg.rays;i++){
            int phase=s.ray++ & 7;
            // Spend part of the existing budget on adjacent faces. Each must be
            // independently visible from the player, including on slopes and in caves.
            if(phase==6 && !s.frontier.isEmpty()){
                var target=s.frontier.removeFirst();
                if(!s.recent.contains(target)){
                    double x=target.x()+.5-eye.x,y=target.y()+.5-eye.y,z=target.z()+.5-eye.z;
                    double length=Math.sqrt(x*x+y*y+z*z);
                    if(length>.01 && length<=cfg.range){
                        trace(eye.x,eye.y,eye.z,x/length,y/length,z/length,(int)Math.ceil(length),ray);
                        continue;
                    }
                }
            }
            if(phase==3 || phase==7){
                // Sweep walls, slopes and ceilings independently of camera direction.
                int index=(s.sky++&65535)+1;
                // Neighbouring rays share a heading so distant hits arrive in small patches.
                double angle=(index/4)*2.399963229728653+(index%2)*.046;
                double dy=1.92*(((index/4)*.41421356237)%1)-.98+(index%4/2)*.04;
                double radius=Math.sqrt(1-dy*dy);
                trace(eye.x,eye.y,eye.z,radius*Math.cos(angle),dy,radius*Math.sin(angle),cfg.range,ray);
            }else{
                // Refresh the centre every few ticks and spend most rays on the
                // rest of the minimap. Keep distant rings progressing during travel.
                int n=switch(phase){
                    case 0 -> Math.floorMod(s.near++,81);
                    case 1,2,4 -> 81+Math.floorMod(s.mid++,37*37-81);
                    default -> Math.floorMod(s.far++,(cfg.range*2+1)*(cfg.range*2+1));
                };
                int ring=(int)(Math.sqrt(n)+1)/2;
                int side=2*ring,offset=n-(side-1)*(side-1);
                int dx=n==0?0:offset<side?offset-ring:offset<2*side?ring:offset<3*side?ring-(offset-2*side):-ring;
                int dz=n==0?0:offset<side?-ring:offset<2*side?offset-side-ring:offset<3*side?ring:ring-(offset-3*side);
                int tx=here.x()+dx,tz=here.z()+dz;
                double x=tx+.5-eye.x,z=tz+.5-eye.z;
                double y=floor-.01-eye.y;
                double length=Math.sqrt(x*x+y*y+z*z);
                trace(eye.x,eye.y,eye.z,x/length,y/length,z/length,cfg.range,ray);
            }
        }
    }
    private static void send(ServerPlayer p,MapPacket packet){PacketDistributor.sendToPlayer(p,packet);}
    private static boolean has(ServerPlayer p,boolean os,String id){return os?Software.has(p,id):Visors.active(p,id);}
    private record OreMenu(List<String> keys,List<String> icons,String preferred){
        byte[] encode(List<String> dimensions){
            return JSON.toJson(List.of(dimensions,keys,icons,List.of(preferred))).getBytes(StandardCharsets.UTF_8);
        }
    }
    private static OreMenu oreMenu(ServerPlayer p){
        var catalogue=ores(p);
        var keys=catalogue.keySet().stream().filter(k->k.length()<=160).limit(1024).toList();
        var icons=keys.stream().map(k->catalogue.get(k).getFirst()).toList();
        return new OreMenu(keys,icons,Visors.surveyChoice(p,dim(p)));
    }
    private static void request(ServerPlayer p,MapPacket q){
        if(io==null || p.isSpectator())return;
        if(q.op().equals("ore_list")){
            if(!Visors.active(p,GEO))return;
            var session=sessions.computeIfAbsent(p.getUUID(),k->new Session());
            if(p.tickCount<session.nextList)return;
            session.nextList=p.tickCount+4;
            send(p,new MapPacket("#ores",dim(p),0,Math.max(0,session.scanAt-p.tickCount),cfg.surveyRadius,
                    oreMenu(p).encode(List.of())));
            return;
        }
        if(q.op().equals("select_ore")){
            if(Visors.active(p,GEO) && ores(p).containsKey(q.target()))Visors.surveyChoice(p,dim(p),q.target());
            return;
        }
        if(!Set.of("osopen","osview","devopen","devview","scan","share","osshare","mark","osmark","osupload","accept").contains(q.op()))return;
        Session s=sessions.computeIfAbsent(p.getUUID(),k->new Session());
        if(p.tickCount<s.next && (q.op().endsWith("view") || q.op().endsWith("open")))return;
        if(p.tickCount<s.nextAction)return;
        if(!q.op().endsWith("view") && !q.op().endsWith("open"))s.nextAction=p.tickCount+5;
        s.next=p.tickCount+2;
        boolean os=q.op().startsWith("os");
        var b=book(p,os);
        if(b==null){send(p,new MapPacket("#offline","",q.point()));return;}
        if(q.op().equals("scan")){
            if(!Visors.active(p,GEO) || s.survey!=null)return;
            String ore=q.target().isEmpty()?Visors.surveyChoice(p,dim(p)):q.target();
            if(!ores(p).containsKey(ore)){
                send(p,new MapPacket("#choose_ore",dim(p),at(p.blockPosition())));
                return;
            }
            Visors.surveyChoice(p,dim(p),ore);
            if(p.tickCount<s.scanAt){feedback(p,"cooldown");return;}
            var required=cfg.requires.get(ore);
            if(required!=null && !Visors.active(p,required)){feedback(p,"denied");return;}
            if(!Visors.spend(p,cfg.surveyCost)){feedback(p,"scan_power");return;}
            s.survey=new Survey(p,b,ore);
            send(p,new MapPacket("#survey","",new Point(s.survey.duration(),cfg.surveyInterval,0)));
            s.scanAt=p.tickCount+cfg.surveyInterval;return;
        }
        if(q.op().equals("osupload")){
            if(p.tickCount<s.wirelessAt)return;
            s.wirelessAt=p.tickCount+100;
            UUID disk=StationRoom.remoteDesktop(p)?Software.backup(p):null;
            if(disk==null || !Visors.active(p,MAP) || !sync(p,Visors.equipped(p),disk,false,64))feedback(p,"failed");
            else feedback(p,"started");
            return;
        }
        var players=((ServerLevel)p.level()).getServer().getPlayerList();
        if(q.op().equals("accept")){
            Offer request=s.offer;
            s.offer=null;
            var sender=request==null?null:players.getPlayer(request.from());
            if(sender!=null && cfg.sharing && request.expires()>p.tickCount && sender.getName().getString().equals(q.target())
                && AccessPolicy.teammate(sender.getUUID(),p.getUUID()) && b.equals(request.target()) && Visors.active(p,MAP)
                && request.source().equals(book(sender,request.os())) && has(sender,request.os(),MAP)
                && copy(p,request.source(),b,false))feedback(p,"started");
            else feedback(p,"failed");
            return;
        }
        boolean cartography=has(p,os,MAP);
        if(!os && !cartography){send(p,new MapPacket("#offline","",q.point()));return;}
        if(q.op().endsWith("share")){
            if(!cfg.sharing || !cartography || p.tickCount<s.shareAt)return;
            s.shareAt=p.tickCount+200;
            var who=players.getPlayerByName(q.target());
            if(who!=null && who!=p && AccessPolicy.teammate(who.getUUID(),p.getUUID()) && Visors.active(who,MAP)){
                Path target=book(who,false);
                Session guest=sessions.computeIfAbsent(who.getUUID(),k->new Session());
                if(target!=null && (guest.offer==null || guest.offer.expires()<=who.tickCount)){
                    guest.offer=new Offer(p.getUUID(),b,target,os,who.tickCount+1200);
                    String name=p.getName().getString();
                    send(who,new MapPacket("#offer",name,at(who.blockPosition())));
                    who.sendSystemMessage(net.minecraft.network.chat.Component.translatable("mainframe.map.offer",name));
                    feedback(p,"sent");return;
                }
            }
            feedback(p,"denied");return;
        }
        String dimension=q.target().isBlank()?dim(p):q.target();
        if(!dimension.matches("[a-z0-9_.-]+:[a-z0-9_./-]+") || dimension.length()>160)return;
        String view=(os?"os":"dev")+b+dimension;
        if(q.op().endsWith("mark")){
            var at=q.point();
            if(!s.view.equals(view) || !s.known.containsKey(at.region()) || busy.contains(b))return;
            var target=b.resolve(folder(dimension));
            submit(()->atlas.mark(target,at,os));
            return;
        }
        boolean initial=!view.equals(s.view) || q.op().endsWith("open");
        if(initial){s.view="";s.known.clear();s.out.clear();}
        if(!s.out.isEmpty() || s.reading || io.getQueue().size()>400)return;
        int flags=(cartography?1:0)|(has(p,os,GEO)?4:0)
            |(os && StationRoom.remoteDesktop(p) && Software.backup(p)!=null && Visors.active(p,MAP)?8:0)
            |(cfg.sharing?16:0);
        Path dir=b.resolve(folder(dimension));
        var centre=q.point().region();
        int radius=cfg.radius,surveyRange=cfg.surveyRadius;
        if(Math.abs((long)centre.x())>1875000 || Math.abs((long)centre.z())>1875000 || Math.abs((long)centre.y())>256)return;
        s.view=view;
        var server=((ServerLevel)p.level()).getServer();
        var known=Map.copyOf(s.known);
        var menu=initial && !os && (flags&4)!=0 && dimension.equals(dim(p))
                ?oreMenu(p):new OreMenu(List.of(),List.of(),"");
        s.next=p.tickCount+(os?10:4);
        s.reading=true;
        submit(()->{
            try{
            var result=new ArrayList<MapPacket>();
            if(initial){
                List<String> dims=new ArrayList<>();
                if(Files.isDirectory(b))try(var list=Files.newDirectoryStream(b)){
                    for(Path f:list)if(Files.isDirectory(f) && dims.size()<64)
                        dims.add(new String(Base64.getUrlDecoder().decode(f.getFileName().toString()),StandardCharsets.UTF_8));
                }
                result.add(new MapPacket("#settings",dimension,flags,radius,surveyRange,menu.encode(dims)));
            }
            int bytes=0;
            outer:for(int k=0;k<=radius;k++)for(int x=-k;x<=k;x++)for(int z=-k;z<=k;z++)for(int y=-k-1;y<=k;y++){
                // Include the valley below a high camera, even across a page boundary.
                if(Math.max(Math.max(Math.abs(x),Math.abs(z)),y<0?-y-1:y)!=k)continue;
                var region=centre.plus(x,y,z);
                byte[] data=atlas.changed(dir,region,known.get(region));
                if(data==null || data.length>524288)continue;
                result.add(new MapPacket("#page",dimension,region.x(),region.y(),region.z(),data));
                bytes+=data.length;
                if(bytes>262144 || result.size()>=48)break outer;
            }
            server.execute(()->{
                if(!s.view.equals(view) || !s.out.isEmpty())return;
                for(var packet:result)if(packet.op().equals("#page")){
                    s.known.putLast(packet.point(),Arrays.hashCode(packet.bytes()));
                    if(s.known.size()>512)s.known.pollFirstEntry();
                }
                s.out.addAll(result);
            });
            }finally{s.reading=false;}
        });
    }
    private static final class Survey {
        final String name,dimension;
        final Path source;
        final Point origin;
        final Set<String> minerals=new HashSet<>();
        private final Map<net.minecraft.world.level.block.Block,Boolean> matchCache=new IdentityHashMap<>();
        final int range=cfg.surveyRadius;
        private static final int SECTIONS_PER_TICK=3;
        private final List<Point> sections=new ArrayList<>();
        private final Set<Point> scanned=new HashSet<>();
        private int index,offset;
        int duration(){return (sections.size()+SECTIONS_PER_TICK-1)/SECTIONS_PER_TICK;}
        final List<Point> hits=new ArrayList<>();
        Survey(ServerPlayer player,Path source,String name){
            this.name=name;this.source=source;dimension=dim(player);origin=at(player.blockPosition());
            minerals.addAll(ores(player).get(name));minerals.removeAll(cfg.exclude);
            var lo=origin.plus(-range,-range,-range).region();
            var hi=origin.plus(range,range,range).region();
            for(int x=lo.x();x<=hi.x();x++)for(int y=lo.y();y<=hi.y();y++)for(int z=lo.z();z<=hi.z();z++)
                sections.add(new Point(x,y,z));
            sections.sort(Comparator.comparingInt(origin.region()::distance));
        }
        private boolean matches(net.minecraft.world.level.block.state.BlockState state){
            return matchCache.computeIfAbsent(state.getBlock(),block->minerals.contains(BuiltInRegistries.BLOCK.getKey(block).toString()));
        }
        boolean step(ServerPlayer p){
            if(!dimension.equals(dim(p)) || !Visors.active(p,GEO) || !source.equals(book(p,false)) || at(p.blockPosition()).distance(origin)>range){
                send(p,new MapPacket("#scan_cancel","",origin));
                return false;
            }
            var world=(ServerLevel)p.level();
            // Reject entire sections using their palette before reading individual blocks.
            int checks=0;
            for(int n=0;n<SECTIONS_PER_TICK && index<sections.size();n++){
                var region=sections.get(index);
                var chunk=world.getChunkSource().getChunkNow(region.x(),region.z());
                if(chunk!=null){
                    int sectionIndex=region.y()-chunk.getSectionYFromSectionIndex(0);
                    var data=chunk.getSections();
                    if(sectionIndex>=0 && sectionIndex<data.length){
                        var section=data[sectionIndex];
                        if(section.maybeHas(this::matches)){
                            while(offset<4096){
                                int cell=offset++,x=cell&15,y=(cell>>8)&15,z=(cell>>4)&15;
                                if(!matches(section.getBlockState(x,y,z)))continue;
                                var pt=new Point(region.x()*16+x,region.y()*16+y,region.z()*16+z);
                                int dx=pt.x()-origin.x(),dy=pt.y()-origin.y(),dz=pt.z()-origin.z();
                                if(dx*dx+dy*dy+dz*dz>range*range)continue;
                                if(AccessPolicy.allowed(world,pos(pt),p.getUUID()))hits.add(pt);
                                if(++checks>=192)return true;
                            }
                        }
                        scanned.add(region);
                    }
                }
                offset=0;index++;
            }
            if(index<sections.size())return true;
            var deposits=Atlas.deposits(origin,hits,name);
            var nearest=deposits.isEmpty()?new Spot(origin,ORE,0,name+" (0)"):deposits.getFirst();
            // One bounded snapshot of the permission-checked hits, relative to the existing marker.
            Point anchor=nearest.p();
            // Opposite extremes of a 64-block radius can exceed a signed byte.
            hits.removeIf(hit->Math.abs(hit.x()-anchor.x())>127 || Math.abs(hit.y()-anchor.y())>127 || Math.abs(hit.z()-anchor.z())>127);
            int count=Math.min(hits.size(),MapPacket.MAX_OUTLINES);
            if(hits.size()>count)hits.sort(Comparator.comparingInt(origin::distance));
            byte[] offsets=new byte[count*3];
            for(int j=0;j<count;j++){
                Point hit=hits.get(j);
                offsets[3*j]=(byte)(hit.x()-anchor.x());
                offsets[3*j+1]=(byte)(hit.y()-anchor.y());
                offsets[3*j+2]=(byte)(hit.z()-anchor.z());
            }
            send(p,new MapPacket("#deposit",nearest.label(),anchor.x(),anchor.y(),anchor.z(),offsets));
            submit(()->atlas.refreshOre(source.resolve(folder(dimension)),origin,range,name,deposits,scanned));
            return false;
        }
    }
}

