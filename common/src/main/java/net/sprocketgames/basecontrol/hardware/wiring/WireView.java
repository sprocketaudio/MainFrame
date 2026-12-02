package net.sprocketgames.basecontrol.hardware.wiring;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.basecontrol.runtime.AccessPolicy;
import net.sprocketgames.basecontrol.terminal.StationPlatform;

final class WireView {
    record Cycle(int direction) implements CustomPacketPayload {
        static final Type<Cycle> TYPE=WireRegistration.type("wire_color");
        static final StreamCodec<RegistryFriendlyByteBuf,Cycle> CODEC=StreamCodec.of((b,p)->b.writeByte(p.direction()),b->new Cycle(b.readByte()));
        public Type<Cycle> type(){return TYPE;}
    }
    record Trace(BlockPos pos,int color,int sides,int taps,boolean display) {}
    record Span(BlockPos a,Direction aFace,BlockPos b,Direction bFace,boolean display,int startAnchor,int endAnchor) {}
    record Snapshot(String dimension,int toolState,List<Trace> cells,List<Span> leads) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE=WireRegistration.type("physical_wire_view");
        static final StreamCodec<RegistryFriendlyByteBuf,Snapshot> CODEC=StreamCodec.of((buf,data)->{
            buf.writeUtf(data.dimension,256);buf.writeByte(data.toolState);buf.writeByte(data.cells.size());
            for(var c:data.cells){buf.writeBlockPos(c.pos);buf.writeByte(c.color);buf.writeByte(c.sides);buf.writeByte(c.taps);buf.writeBoolean(c.display);}
            buf.writeByte(data.leads.size());
            for(var s:data.leads){buf.writeBlockPos(s.a);buf.writeEnum(s.aFace);buf.writeBlockPos(s.b);buf.writeEnum(s.bFace);buf.writeBoolean(s.display);buf.writeInt(s.startAnchor);buf.writeInt(s.endAnchor);}
        },buf->{
            var dimension=buf.readUtf(256);int toolState=buf.readUnsignedByte();var traces=new ArrayList<Trace>();var spans=new ArrayList<Span>();
            int count=buf.readUnsignedByte();if(count>128)throw new IllegalArgumentException("Too many concealed wires");
            for(int i=0;i<count;i++)traces.add(new Trace(buf.readBlockPos(),buf.readUnsignedByte()&15,buf.readUnsignedByte()&63,buf.readUnsignedByte()&63,buf.readBoolean()));
            count=buf.readUnsignedByte();if(count>48)throw new IllegalArgumentException("Too many patch leads");
            for(int i=0;i<count;i++)spans.add(new Span(buf.readBlockPos(),buf.readEnum(Direction.class),buf.readBlockPos(),buf.readEnum(Direction.class),buf.readBoolean(),buf.readInt(),buf.readInt()));
            return new Snapshot(dimension,toolState,List.copyOf(traces),List.copyOf(spans));
        });
        public Type<Snapshot> type(){return TYPE;}
    }
    static final int PATCH_CONTEXT=256, RIGID_CONTEXT=257, DISPLAY_PATCH_CONTEXT=258, DISPLAY_RIGID_CONTEXT=259;
    static CableRoutes.Domain aimDomain(int context){
        return context>=DISPLAY_PATCH_CONTEXT?CableRoutes.Domain.DISPLAY:CableRoutes.Domain.NETWORK;
    }
    static boolean rigidAim(int context){return context==RIGID_CONTEXT || context==DISPLAY_RIGID_CONTEXT;}
    record Aim(String dimension,BlockPos pos,int context,String fault,int freeJacks) implements CustomPacketPayload {
        static final Type<Aim> TYPE=WireRegistration.type("wire_aim");
        static final StreamCodec<RegistryFriendlyByteBuf,Aim> CODEC=StreamCodec.of((buf,data)->{
            buf.writeUtf(data.dimension,256);buf.writeBlockPos(data.pos);buf.writeShort(data.context);buf.writeUtf(data.fault,24);
            buf.writeShort(data.freeJacks);
        },buf->new Aim(buf.readUtf(256),buf.readBlockPos(),buf.readUnsignedShort(),buf.readUtf(24),buf.readUnsignedShort()));
        public Type<Aim> type(){return TYPE;}
    }
    static void install(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(WireView::player);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e)->{
            var id=e.getEntity().getUUID();previous.remove(id);previousAim.remove(id);changed.remove(id);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppedEvent e)->{
            previous.clear();previousAim.clear();changed.clear();
        });
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("2")
                .playToServer(Cycle.TYPE,Cycle.CODEC,(p,ctx)->{if(ctx.player() instanceof ServerPlayer actor)Wiring.cycle(actor,p.direction());})
                .playToClient(Snapshot.TYPE,Snapshot.CODEC,(p,ctx)->WirePicture.receive(p))
                .playToClient(Aim.TYPE,Aim.CODEC,(p,ctx)->WirePicture.receiveAim(p)));
    }
    private static final Map<UUID,Snapshot> previous=new HashMap<>();
    private static final Map<UUID,Aim> previousAim=new HashMap<>();
    private static final Set<UUID> changed=new HashSet<>();

    static void changed(ServerPlayer actor){
        if(!(actor instanceof net.neoforged.neoforge.common.util.FakePlayer))changed.add(actor.getUUID());
    }

    private static void player(PlayerTickEvent.Post event) {
        if(!(event.getEntity() instanceof ServerPlayer actor))return;
        var id=actor.getUUID();
        int tick=actor.tickCount+actor.getId();
        boolean edited=changed.remove(id);
        boolean inspect=!actor.isSpectator() && actor.getMainHandItem().is(WireRegistration.TOOL.get());
        boolean selecting=!actor.isSpectator() && cableContext(actor.getMainHandItem())!=0;
        if((inspect || selecting) && (edited || tick%2==0)){
            var aim=aim(actor);
            if(!aim.equals(previousAim.put(id,aim)) || tick%10==0)PacketDistributor.sendToPlayer(actor,aim);
        }else if(!inspect && !selecting)previousAim.remove(id);
        if(!edited && tick%15!=0)return;
        var picture=snapshot(actor);
        if(picture.toolState()==32 && picture.leads().isEmpty()){
            if(previous.remove(id)!=null)PacketDistributor.sendToPlayer(actor,picture);
        }else if(!picture.equals(previous.put(id,picture)) || tick%60==0)
            PacketDistributor.sendToPlayer(actor,picture);
    }

    static int context(net.minecraft.world.entity.player.Player actor){
        var tool=actor.getMainHandItem();var off=actor.getOffhandItem();
        int family=Wiring.family(tool,off)==CableRoutes.Domain.DISPLAY?16:0;
        int reel=off.is(WireRegistration.CONCEALED_NETWORK.get())?1:off.is(WireRegistration.CONCEALED_DISPLAY.get())?2:off.isEmpty()?0:3;
        return Wiring.color(tool)+family+(actor.isShiftKeyDown()?32:0)+64*reel;
    }
    static int cableContext(net.minecraft.world.item.ItemStack stack){
        if(stack.is(WireRegistration.PATCH.get()))return PATCH_CONTEXT;
        if(stack.is(WireRegistration.DISPLAY_PATCH.get()))return DISPLAY_PATCH_CONTEXT;
        var rigid=Wiring.rigidStack(stack);
        if(rigid==null)return 0;
        return rigid==CableRoutes.Domain.DISPLAY?DISPLAY_RIGID_CONTEXT:RIGID_CONTEXT;
    }

    private static Aim aim(ServerPlayer actor){
        var world=(ServerLevel)actor.level();var dimension=StationPlatform.dimension(world);
        int cable=cableContext(actor.getMainHandItem());
        int context=cable!=0?cable:context(actor);
        double reach=Math.min(8,actor.blockInteractionRange());
        if(rayLoaded(actor,world,reach) && actor.pick(reach,1,false) instanceof net.minecraft.world.phys.BlockHitResult hit
                && hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK){
            var pos=hit.getBlockPos();
            var state=world.getBlockState(pos);
            if(cable!=0){
                int free=0;
                if(state.getBlock() instanceof JackFixtureBlock fixture && fixture.domain==aimDomain(cable)
                        && hit.getDirection()==JackFixtureBlock.front(state) && CableRoutes.permitted(world,pos,actor.getUUID()) && AccessPolicy.mayBuild(actor,world,pos)){
                    var data=NativeWireData.at(world);
                    int count=rigidAim(cable)?1:fixture.frontCount(state);
                    if(data.fault()==null)for(int jack=0;jack<count;jack++){
                        if(data.at(WireMap.Port.jack(pos,jack))==null && (jack!=0 || !CableRoutes.rigidAttached(world,pos,state)))
                            free|=1<<jack;
                    }
                }
                return new Aim(dimension,pos,context,"none",free);
            }
            var selected=(context&16)!=0?CableRoutes.Domain.DISPLAY:CableRoutes.Domain.NETWORK;
            var domain=Wiring.targetDomain(world,pos,state,selected);
            return new Aim(dimension,pos,context,domain==null?"none":Wiring.placement(actor,world,pos,domain,context&15),0);
        }
        return new Aim(dimension,BlockPos.ZERO,context,"none",0);
    }

    private static boolean rayLoaded(ServerPlayer actor,ServerLevel world,double reach){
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
    static Snapshot snapshot(ServerPlayer actor){
        ServerLevel world=(ServerLevel)actor.level(); var data=NativeWireData.at(world);
        boolean inspect=!actor.isSpectator() && actor.getMainHandItem().is(WireRegistration.TOOL.get());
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
                if(c.pos().distSqr(at)>24*24 || !AccessPolicy.teammate(c.owner(),actor.getUUID()) || !AccessPolicy.allowed(world,c.pos(),actor.getUUID()))continue;
                int mask=0,taps=0;
                for(var side:Direction.values()) {
                    var p=c.pos().relative(side);var neighbour=data.cell(p,c.domain(),c.color());
                    if(neighbour!=null && AccessPolicy.teammate(neighbour.owner(),actor.getUUID()) && AccessPolicy.allowed(world,p,actor.getUUID()))mask|=1<<side.ordinal();
                }
                for(var tap:CableRoutes.taps(world,data,c.pos(),c.domain(),c.color())) {
                    var p=tap.pos();
                    if(!CableRoutes.permitted(world,p,actor.getUUID()))continue;
                    for(var side:Direction.values())if(c.pos().relative(side).equals(p))taps|=1<<side.ordinal();
                }
                traces.add(new Trace(c.pos(),c.color(),mask,taps,c.domain()==CableRoutes.Domain.DISPLAY));
            }
        }
        var spans=new ArrayList<Span>();
        for(var l:found) {
            if(spans.size()>=48)break;
            if(l.start().pos().distSqr(at)>32*32 || !AccessPolicy.teammate(l.owner(),actor.getUUID())
                    || !CableRoutes.permitted(world,l.start().pos(),actor.getUUID()) || !CableRoutes.permitted(world,l.end().pos(),actor.getUUID()))continue;
            if(PatchShape.cells(l).stream().anyMatch(p->!AccessPolicy.allowed(world,p,actor.getUUID())) || !PatchShape.clear(world,l))continue;
            spans.add(new Span(l.start().pos(),l.startFace(),l.end().pos(),l.endFace(),l.domain()==CableRoutes.Domain.DISPLAY,l.startAnchor(),l.endAnchor()));
        }
        int toolState=inspect?Wiring.color(actor.getMainHandItem())+(Wiring.family(actor.getMainHandItem(),actor.getOffhandItem())==CableRoutes.Domain.DISPLAY?16:0):32;
        return new Snapshot(StationPlatform.dimension(world),toolState,List.copyOf(traces),List.copyOf(spans));

    }
}
