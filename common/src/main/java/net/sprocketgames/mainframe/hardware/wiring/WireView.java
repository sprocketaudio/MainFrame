package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.terminal.StationPlatform;

final class WireView {
    record Cycle(int direction) implements CustomPacketPayload {
        static final Type<Cycle> TYPE=WireRegistration.type("wire_color");
        static final StreamCodec<RegistryFriendlyByteBuf,Cycle> CODEC=StreamCodec.of((b,p)->b.writeByte(p.direction()),b->new Cycle(b.readByte()));
        public Type<Cycle> type(){return TYPE;}
    }
    record Tap(Direction face,int total,int slot) {}
    record Trace(BlockPos pos,int color,int sides,List<Tap> taps,CableRoutes.Domain domain) {
        void write(RegistryFriendlyByteBuf buf){
            buf.writeBlockPos(pos);buf.writeByte(color);buf.writeByte(sides);buf.writeByte(domain.ordinal());
            buf.writeByte(taps.size());
            for(var tap:taps){
                buf.writeEnum(tap.face());buf.writeByte(tap.total());buf.writeByte(tap.slot());
            }
        }
        static Trace read(RegistryFriendlyByteBuf buf){
            var pos=buf.readBlockPos();int color=buf.readUnsignedByte()&15,sides=buf.readUnsignedByte()&63;
            var domain=CableRoutes.Domain.values()[buf.readUnsignedByte()];
            int count=buf.readUnsignedByte();
            if(count>6)throw new IllegalArgumentException("Too many concealed cable taps");
            var taps=new ArrayList<Tap>(count);
            for(int i=0;i<count;i++){
                var face=buf.readEnum(Direction.class);
                int total=buf.readUnsignedByte(), slot=buf.readUnsignedByte();
                if(total>RearSocketLayout.MAX_SLOTS || slot>=Math.max(1,total))
                    throw new IllegalArgumentException("Invalid concealed cable socket");
                taps.add(new Tap(face,total,slot));
            }
            return new Trace(pos,color,sides,List.copyOf(taps),domain);
        }
    }
    private static final int MAX_SPANS=768, MAX_POINTS=20000;

    record Span(CableKind kind, Direction start, Direction end, Vec3 before, Vec3 after, List<Vec3> points,boolean highlighted,int signal) {
        Span(CableKind kind,Direction start,Direction end,Vec3 before,Vec3 after,List<Vec3> points){
            this(kind,start,end,before,after,points,false,0);
        }
        Span highlight(int signal){return new Span(kind,start,end,before,after,points,true,signal);}
        private static int direction(Direction dir) { return dir == null ? 6 : dir.ordinal(); }
        private static Direction direction(int value) {
            if(value>6)throw new IllegalArgumentException("Invalid plug orientation");
            return value == 6 ? null : Direction.values()[value];
        }
        static void put(RegistryFriendlyByteBuf buf, Vec3 v) {
            buf.writeDouble(v.x); buf.writeDouble(v.y); buf.writeDouble(v.z);
        }
        static Vec3 take(RegistryFriendlyByteBuf buf) {
            return new Vec3(buf.readDouble(),buf.readDouble(),buf.readDouble());
        }
        void write(RegistryFriendlyByteBuf buf) {
            buf.writeEnum(kind);buf.writeByte(direction(start) | signal<<4);buf.writeByte(direction(end));buf.writeByte(points.size() | (highlighted?128:0));
            for(var point:points)put(buf,point);
            if(start==null)put(buf,before);
            if(end==null)put(buf,after);
        }
        static Span read(RegistryFriendlyByteBuf buf) {
            var kind=buf.readEnum(CableKind.class);
            int flag=buf.readUnsignedByte();var start=direction(flag&15);var end=direction(buf.readUnsignedByte());
            int bits=buf.readUnsignedByte(),n=bits&127;
            if(n<2 || n>CableSections.POINTS_PER_SECTION)throw new IllegalArgumentException("Invalid cable section");
            var points=new ArrayList<Vec3>(n);
            for(int i=0;i<n;i++)points.add(take(buf));
            return new Span(kind,start,end,start==null?take(buf):null,end==null?take(buf):null,List.copyOf(points),(bits&128)!=0,flag>>4);
        }
    }
    record Snapshot(String dimension,int toolState,List<Trace> cells,List<Span> leads) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=WireRegistration.type("physical_wire_view");
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((buf,data)->{
            buf.writeUtf(data.dimension,256);buf.writeByte(data.toolState);buf.writeByte(data.cells.size());
            for(var c:data.cells)c.write(buf);
            buf.writeVarInt(data.leads.size());
            for(var span:data.leads)span.write(buf);
        },buf->{
            var dimension=buf.readUtf(256);int toolState=buf.readUnsignedByte();var traces=new ArrayList<Trace>();var spans=new ArrayList<Span>();
            int count=buf.readUnsignedByte();if(count>128)throw new IllegalArgumentException("Too many concealed wires");
            for(int i=0;i<count;i++)traces.add(Trace.read(buf));
            count=buf.readVarInt();if(count<0 || count>MAX_SPANS)throw new IllegalArgumentException("Invalid cable count");
            int vertices=0;
            for(int i=0;i<count;i++){
                var span=Span.read(buf);vertices+=span.points.size();
                if(vertices>MAX_POINTS)throw new IllegalArgumentException("Too many cable vertices");
                spans.add(span);
            }
            return new Snapshot(dimension,toolState,List.copyOf(traces),List.copyOf(spans));
        });
        public Type<Snapshot> type(){return TYPE;}
    }
    static final int PATCH_CONTEXT=256, RIGID_CONTEXT=257, DISPLAY_PATCH_CONTEXT=258, DISPLAY_RIGID_CONTEXT=259, POWER_CONTEXT=260;
    static CableRoutes.Domain aimDomain(int context){
        if(context==POWER_CONTEXT)return CableRoutes.Domain.POWER;
        return context>=DISPLAY_PATCH_CONTEXT?CableRoutes.Domain.DISPLAY:CableRoutes.Domain.NETWORK;
    }
    static boolean rigidAim(int context){return context==RIGID_CONTEXT || context==DISPLAY_RIGID_CONTEXT || context==POWER_CONTEXT;}
    record RearSockets(Direction mount,int total,int occupied,int pending,long colours) {
        int pendingColour(int slot){
            return (pending & (1<<slot))==0 ? -1 : (int)(colours>>>(4*slot))&15;
        }
    }
    record Aim(String dimension,BlockPos pos,int context,String fault,int freeJacks,int port,List<RearSockets> rear) implements CustomPacketPayload {
        Aim(String dimension,BlockPos pos,int context,String fault,int freeJacks,int port){
            this(dimension,pos,context,fault,freeJacks,port,List.of());
        }
        static final Type<Aim> TYPE=WireRegistration.type("wire_aim");
        static final StreamCodec<RegistryFriendlyByteBuf,Aim> CODEC=StreamCodec.of((buf,data)->{
            buf.writeUtf(data.dimension,256);buf.writeBlockPos(data.pos);buf.writeShort(data.context);buf.writeUtf(data.fault,24);
            buf.writeShort(data.freeJacks);buf.writeByte(data.port);
            buf.writeByte(data.rear.size());
            for(var bank:data.rear){
                buf.writeEnum(bank.mount);buf.writeByte(bank.total);buf.writeShort(bank.occupied);buf.writeShort(bank.pending);
                if(bank.pending!=0)buf.writeLong(bank.colours);
            }
        },buf->{
            String dimension=buf.readUtf(256);var pos=buf.readBlockPos();int context=buf.readUnsignedShort();
            String fault=buf.readUtf(24);int free=buf.readUnsignedShort(),port=buf.readByte(),count=buf.readUnsignedByte();
            if(count>6)throw new IllegalArgumentException("Invalid rear socket bank count");
            var banks=new ArrayList<RearSockets>(count);
            for(int i=0;i<count;i++){
                var mount=buf.readEnum(Direction.class);
                int total=buf.readUnsignedByte(),occupied=buf.readUnsignedShort(),pending=buf.readUnsignedShort();
                if(total<1 || total>RearSocketLayout.MAX_SLOTS || (occupied>>>total)!=0 || (pending&~occupied)!=0)
                    throw new IllegalArgumentException("Invalid rear socket capacity");
                banks.add(new RearSockets(mount,total,occupied,pending,pending==0?0:buf.readLong()));
            }
            return new Aim(dimension,pos,context,fault,free,port,List.copyOf(banks));
        });
        public Type<Aim> type(){return TYPE;}
    }
    static void install(IEventBus bus) {
        CableTerrain.install();
        CableRemotePreview.install(bus);
        NeoForge.EVENT_BUS.addListener(WireView::player);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->{
            var id=e.getEntity().getUUID();previous.remove(id);previousAim.remove(id);changed.remove(id);
            CableTerrain.forget(e.getEntity().level(),id); CableRemotePreview.logout(id);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e)->{
            previous.clear();previousAim.clear();changed.clear();CableSections.clear();
        });
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("7")
                .playToServer(Cycle.TYPE,Cycle.CODEC,(p,ctx)->{if(ctx.player() instanceof ServerPlayer actor)Wiring.cycle(actor,p.direction());})
                .playToServer(DisconnectCable.TYPE,DisconnectCable.CODEC,(p,ctx)->{
                    if(ctx.player() instanceof ServerPlayer actor)Wiring.disconnect(actor,p);
                })
                .playToClient(Snapshot.TYPE,Snapshot.CODEC,(p,ctx)->WirePicture.receive(p))
                .playToClient(Aim.TYPE,Aim.CODEC,(p,ctx)->WirePicture.receiveAim(p)));
    }
    private static final Map<UUID,Snapshot> previous=new HashMap<>();
    private static final Map<UUID,Aim> previousAim=new HashMap<>();
    private static final Set<UUID> changed=new HashSet<>();

    static void changed(ServerPlayer actor){
        if(!(actor instanceof net.neoforged.neoforge.common.util.FakePlayer))changed.add(actor.getUUID());
    }

    static boolean showsReelHint(ServerPlayer actor,BlockPos target){
        if(!actor.getMainHandItem().is(WireRegistration.TOOL.get()))return false;
        var aim=previousAim.get(actor.getUUID());
        return aim!=null && "reel".equals(aim.fault()) && aim.pos().equals(target)
                && aim.context()==context(actor) && aim.dimension().equals(StationPlatform.dimension((ServerLevel)actor.level()));
    }

    private static void player(PlayerTickEvent.Post event) {
        if(!(event.getEntity() instanceof ServerPlayer actor))return;
        var id=actor.getUUID();
        int tick=actor.tickCount+actor.getId();
        boolean edited=changed.remove(id);
        var hand=CableDraft.hand(actor);
        if(hand!=null && !actor.isSpectator())try(var access=AccessPolicy.inspection(actor)){
            CableTerrain.observe(actor.level(),actor,CableDraft.active(actor,actor.getItemInHand(hand)));
        }
        boolean inspect=!actor.isSpectator() && actor.getMainHandItem().is(WireRegistration.TOOL.get());
        boolean selecting=!actor.isSpectator() && cableContext(actor)!=0;
        if((inspect || selecting) && (edited || tick%2==0)){
            Aim aim;
            try(var access=AccessPolicy.inspection(actor)){aim=aim(actor);}
            var previous=previousAim.put(id,aim);
            if(!aim.equals(previous) || tick%10==0)PacketDistributor.sendToPlayer(actor,aim);
        }else if(!inspect && !selecting)previousAim.remove(id);
        if(!edited && tick%15!=0)return;
        var picture=snapshot(actor);
        if(picture.toolState()==255 && picture.leads().isEmpty()){
            if(previous.remove(id)!=null)PacketDistributor.sendToPlayer(actor,picture);
        }else if(!picture.equals(previous.put(id,picture)) || tick%60==0)
            PacketDistributor.sendToPlayer(actor,picture);
    }

    static int context(net.minecraft.world.entity.player.Player actor){
        var tool=actor.getMainHandItem();var off=actor.getOffhandItem();
        var family=Wiring.family(tool,off);
        return Wiring.color(tool)+family.ordinal()*16+(actor.isShiftKeyDown()?64:0)
                +(off.is(WireRegistration.reel(family))?128:0);
    }
    static int cableContext(net.minecraft.world.item.ItemStack stack){
        var kind=CableKind.of(stack);
        if(kind==null)return 0;
        if(kind.domain==CableRoutes.Domain.POWER)return POWER_CONTEXT;
        if(kind.patch())return kind.domain==CableRoutes.Domain.DISPLAY?DISPLAY_PATCH_CONTEXT:PATCH_CONTEXT;
        return kind.domain==CableRoutes.Domain.DISPLAY?DISPLAY_RIGID_CONTEXT:RIGID_CONTEXT;
    }

    static int cableContext(net.minecraft.world.entity.player.Player player) {
        var hand=CableDraft.hand(player);
        return hand==null?0:cableContext(player.getItemInHand(hand));
    }

    private static Aim aim(ServerPlayer actor){
        var world=(ServerLevel)actor.level();var dimension=StationPlatform.dimension(world);
        int cable=cableContext(actor);
        int context=cable!=0?cable:context(actor);
        double reach=Math.min(8,actor.blockInteractionRange());
        if(rayLoaded(actor,world,reach) && actor.pick(reach,1,false) instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK){
            var pos=hit.getBlockPos();
            var state=world.getBlockState(pos);
            if(cable!=0){
                var domain=aimDomain(cable);
                var port=Wiring.targetPort(state,hit,domain);
                if(port==null)return new Aim(dimension,pos,context,"none",0,-1);
                if(!CableRoutes.permitted(world,pos,actor.getUUID()) || !AccessPolicy.mayBuild(actor,world,pos))
                    return new Aim(dimension,pos,context,"denied",0,port.index());
                var data=NativeWireData.at(world);
                String fault=data.fault();
                if(fault==null)fault=Wiring.patchFree(world,data,port,state,domain,actor.getUUID())
                        && CableRoutes.assemblySocket(world,port,actor.getUUID())?"":"occupied";
                int free=port.jack() && !port.power() && fault.isEmpty()?1<<port.jackIndex():0;
                return new Aim(dimension,pos,context,fault,free,port.index());
            }
            if(Wiring.reverseTarget(state,hit)){
                boolean allowed=CableRoutes.permitted(world,pos,actor.getUUID()) && AccessPolicy.mayBuild(actor,world,pos)
                        && AccessPolicy.mayBuild(actor,world,Wiring.overlayWall(pos,state));
                return new Aim(dimension,pos,context,allowed?"reverse_hint":"denied",0,-1);
            }
            var selected=Wiring.family(actor.getMainHandItem(),actor.getOffhandItem());
            var domain=Wiring.targetDomain(world,pos,state,selected);
            if(domain==null)return new Aim(dimension,pos,context,"none",0,-1);
            var wall=Wiring.overlayWall(pos,state);
            boolean hasReel=actor.getOffhandItem().is(Wiring.material(domain).getItem());
            if(Wiring.mountedDistributor(state) && !hasReel)
                return new Aim(dimension,wall,context,"rear_reel",0,-1);
            if(world.hasChunkAt(wall) && Wiring.concealedHost(world,wall,world.getBlockState(wall))
                    && AccessPolicy.mayBuild(actor,world,wall) && CableRoutes.permitted(world,wall,actor.getUUID())){
                var banks=rearSockets(actor,world,wall,domain);
                if(!banks.isEmpty()){
                    var socket=hasReel?Wiring.aimedRearSocket(actor,world,wall,domain):null;
                    if(socket!=null){
                        var connector=world.getBlockState(socket.pos());
                        var fault=Wiring.rearPlacement(actor,world,socket.pos(),connector,domain,context&15,socket.slot());
                        int selection=socket.mount().ordinal()*RearSocketLayout.MAX_SLOTS+socket.slot();
                        return new Aim(dimension,wall,context,fault,0,selection,banks);
                    }
                    var fault=pos.equals(wall)?Wiring.placement(actor,world,wall,domain,context&15):"rear_aim";
                    return new Aim(dimension,wall,context,fault,0,-1,banks);
                }
            }
            String fault=Wiring.placement(actor,world,pos,domain,context&15);
            return new Aim(dimension,pos,context,fault,0,-1);
        }
        return new Aim(dimension,BlockPos.ZERO,context,"none",0,-1);
    }

    private static List<RearSockets> rearSockets(ServerPlayer actor,ServerLevel world,BlockPos wall,CableRoutes.Domain domain){
        var data=NativeWireData.at(world);
        if(data.fault()!=null)return List.of();
        var banks=new ArrayList<RearSockets>();
        for(var side:Direction.values()){
            var fixture=Wiring.rearFixture(actor,world,wall,side,domain);
            if(fixture==null)continue;
            var pos=wall.relative(side);
            int total=fixture.rearCount(world.getBlockState(pos));
            int occupied=0,pending=0;
            long colours=0;
            for(var binding:data.bindingsAt(pos)){
                int slot=binding.slot();
                if(slot<0 || slot>=total)continue;
                occupied|=1<<slot;
                if(data.cell(wall,domain,binding.color())==null && AccessPolicy.canUse(binding.owner(),actor.getUUID())){
                    pending|=1<<slot;
                    colours|=(long)binding.color()<<(4*slot);
                }
            }
            banks.add(new RearSockets(side,total,occupied,pending,colours));
        }
        return List.copyOf(banks);
    }

    static boolean rayLoaded(ServerPlayer actor,ServerLevel world,double reach){
        var from=actor.getEyePosition();
        var to=from.add(actor.getViewVector(1).scale(reach));
        var a=BlockPos.containing(from);var b=BlockPos.containing(to);
        for(int x=Math.min(a.getX(),b.getX())>>4;x<=Math.max(a.getX(),b.getX())>>4;x++){
            for(int z=Math.min(a.getZ(),b.getZ())>>4;z<=Math.max(a.getZ(),b.getZ())>>4;z++){
                if(!world.hasChunk(x,z))return false;
            }
        }
        return true;
    }
    // Exposed spans contain only physical geometry. Keep even their tangent samples in tracked chunks.
    private static boolean visible(ServerLevel world, ServerPlayer viewer, Span span) {
        var points=span.points();
        if(points.getFirst().distanceToSqr(viewer.position())>48*48)return false;
        int lastX=Integer.MIN_VALUE,lastZ=Integer.MIN_VALUE;
        for(int i=-1;i<=points.size();i++){
            var p=i<0?span.before():i==points.size()?span.after():points.get(i);
            if(p==null)continue;
            int x=Mth.floor(p.x)>>4,z=Mth.floor(p.z)>>4;
            if(x==lastX && z==lastZ)continue;
            long chunk=((long)z<<32)|Integer.toUnsignedLong(x);
            if(!viewer.getChunkTrackingView().contains(x,z) || viewer.connection.chunkSender.isPending(chunk)
                    || !world.hasChunk(x,z))return false;
            lastX=x;lastZ=z;
        }
        return true;
    }

    private static int deviceSignal(ServerLevel world,BlockPos pos,ServerPlayer player){
        if(!world.hasChunkAt(pos))return 0;
        if(world.getBlockEntity(pos) instanceof net.sprocketgames.mainframe.manufacturing.MachineEntity machine
                && AccessPolicy.teammate(machine.ownerId(),player.getUUID()) && machine.inspectionVisible(player.getUUID())){
            if(!machine.connected())return 2;
            return machine.activeProductionJobs()>0?1:0;
        }
        return 0;
    }

    // Resolve only the portion of the network the player is allowed to inspect.
    private static Set<WireMap.Lead> network(ServerLevel world,ServerPlayer p,Set<WireMap.Lead> found){
        if(!net.sprocketgames.mainframe.wear.Visors.hud(p,"machine_diagnostics"))return Set.of();
        var chunks=new HashMap<Long,Boolean>();
        var visible=new LinkedHashSet<WireMap.Lead>();
        for(var lead:found){
            if(!AccessPolicy.teammate(lead.owner(),p.getUUID()))continue;
            if(lead.route().isEmpty() && !PatchShape.clear(world,lead))continue;
            if(CableSections.get(world,lead).allowed(world,p.getUUID(),chunks))visible.add(lead);
        }
        if(visible.isEmpty() || net.sprocketgames.mainframe.wear.Visors.enabled(p,"all_networks"))return visible;
        var at=p.blockPosition();
        double reach=Math.min(8,p.blockInteractionRange());
        if(rayLoaded(p,world,reach) && p.pick(reach,1,false) instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK)at=hit.getBlockPos();
        var graph=new HashMap<BlockPos,List<WireMap.Lead>>();
        for(var lead:visible){
            graph.computeIfAbsent(lead.start().pos(),k->new ArrayList<>()).add(lead);
            graph.computeIfAbsent(lead.end().pos(),k->new ArrayList<>()).add(lead);
        }
        var pending=new ArrayDeque<BlockPos>();
        pending.add(Collections.min(graph.keySet(),Comparator.comparingDouble(at::distSqr)));
        var isolated=new HashSet<WireMap.Lead>();
        while(!pending.isEmpty()){
            var edges=graph.remove(pending.removeFirst());
            if(edges!=null)for(var edge:edges)if(isolated.add(edge)){
                pending.add(edge.start().pos());pending.add(edge.end().pos());
            }
        }
        return isolated;
    }
    static Snapshot snapshot(ServerPlayer actor){
        boolean inspect=!actor.isSpectator() && actor.getMainHandItem().is(WireRegistration.TOOL.get());
        if(!inspect)return snapshot(actor,false);
        try(var access=AccessPolicy.inspection(actor)){return snapshot(actor,true);}
    }
    private static Snapshot snapshot(ServerPlayer actor,boolean inspect){
        ServerLevel world=(ServerLevel)actor.level(); var data=NativeWireData.at(world);
        var at=actor.blockPosition(); var traces=new ArrayList<Trace>();var found=new LinkedHashSet<WireMap.Lead>();
        int cx=at.getX()>>4,cz=at.getZ()>>4;
        // Inspect nearby chunks before those at the edge of the view.
        int checked=0;
        for(int r=0;r<=2;r++)for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++) {
            if(Math.max(Math.abs(dx),Math.abs(dz))!=r)continue;
            if(found.size()<96)for(var l:data.leadsIn(cx+dx,cz+dz)) {found.add(l);if(found.size()>=96)break;}
            if(!inspect || traces.size()>=128 || checked>=512)continue;
            for(var c:data.cellsIn(cx+dx,cz+dz)) {
                if(++checked>512 || traces.size()>=128)break;
                if(c.pos().distSqr(at)>24*24 || !AccessPolicy.canUse(c.owner(),actor.getUUID()) || !AccessPolicy.allowed(world,c.pos(),actor.getUUID()))continue;
                int mask=0;
                var taps=new ArrayList<Tap>();
                for(var side:Direction.values()) {
                    var p=c.pos().relative(side);var neighbour=data.cell(p,c.domain(),c.color());
                    if(neighbour!=null && AccessPolicy.canUse(neighbour.owner(),actor.getUUID()) && AccessPolicy.allowed(world,p,actor.getUUID()))mask|=1<<side.ordinal();
                }
                for(var tap:CableRoutes.taps(world,data,c.pos(),c.domain(),c.color())) {
                    var p=tap.pos();
                    if(!CableRoutes.permitted(world,p,actor.getUUID()))continue;
                    var state=world.getBlockState(p);
                    var face=CableRoutes.back(state).getOpposite();
                    var binding=data.binding(tap);
                    if(state.getBlock() instanceof JackFixtureBlock fixture && binding.slot()>=0){
                        int total=fixture.rearCount(state);
                        if(binding.slot()<total)taps.add(new Tap(face,total,binding.slot()));
                    }else taps.add(new Tap(face,0,0));
                }
                traces.add(new Trace(c.pos(),c.color(),mask,List.copyOf(taps),c.domain()));
            }
        }
        var spans=new ArrayList<Span>();
        var openings=new LinkedHashSet<BlockPos>();
        int pointCount=0;
        var illuminated=network(world,actor,found);
        for(var lead:found) {
            if(lead.path()!=null)for(var pos:lead.path().tray.exposedTrays())
                if(pos.distSqr(at)<=16*16)openings.add(pos);
            if(lead.route().isEmpty() && !PatchShape.clear(world,lead))continue;
            var cable=CableSections.get(world,lead);
            boolean inspectable=illuminated.contains(lead);
            int signal=inspectable && lead.domain()==CableRoutes.Domain.NETWORK
                    ?Math.max(deviceSignal(world,lead.start().pos(),actor),deviceSignal(world,lead.end().pos(),actor)):0;
            for(var section:cable.spans) {
                if(!visible(world,actor,section))continue;
                if(spans.size()==MAX_SPANS || pointCount+section.points().size()>MAX_POINTS)break;
                spans.add(inspectable?section.highlight(signal):section);pointCount+=section.points().size();
            }
        }
        // Spend only the remaining picture budget on close-up details inside open trays.
        for(var pos:openings)for(var section:data.bundle(pos)){
            if(spans.size()==MAX_SPANS || pointCount+section.points().size()>MAX_POINTS)break;
            if(!visible(world,actor,section))continue;
            spans.add(section);
            pointCount+=section.points().size();
        }
        int toolState=inspect?Wiring.color(actor.getMainHandItem())+Wiring.family(actor.getMainHandItem(),actor.getOffhandItem()).ordinal()*16:255;
        return new Snapshot(StationPlatform.dimension(world),toolState,List.copyOf(traces),List.copyOf(spans));

    }
}
