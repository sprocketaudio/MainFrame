package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Preview the same server-side geometry used for installation. */
final class CableRemotePreview {
    private static final Map<UUID,Integer> lastRequest=new HashMap<>();
    private CableRemotePreview(){}

    record Target(BlockPos block,int port,Direction face,Vec3 point) {
        static Target of(WireMap.Port socket,CableGeometry.Pin pin,CableKind kind) {
            if(socket!=null)return new Target(socket.pos(),socket.index(),null,null);
            if(pin==null)return null;
            if(GuidedRoute.placing(pin))return new Target(BlockPos.containing(pin.position()).relative(pin.face().getOpposite()),-1,pin.face(),pin.position());
            if(GuidedRoute.guided(pin))return new Target(BlockPos.containing(pin.position()),-1,pin.face(),pin.position());
            var inside=pin.position().subtract(PortGeometry.normal(pin.face()).scale(kind.radius+.014));
            return new Target(BlockPos.containing(inside),-1,pin.face(),pin.position());
        }
        void write(RegistryFriendlyByteBuf b) {
            b.writeBlockPos(block);b.writeByte(port);
            if(port==-1){b.writeEnum(face);WireView.Span.put(b,point);}
        }
        static Target read(RegistryFriendlyByteBuf b) {
            var at=b.readBlockPos();int port=b.readByte();
            if(port<-1 || port>=WireMap.Port.COUNT)throw new IllegalArgumentException("Invalid socket");
            return port>=0?new Target(at,port,null,null):new Target(at,-1,b.readEnum(Direction.class),WireView.Span.take(b));
        }
    }

    record Ask(UUID token,int serial,int pins,Target target) implements CustomPacketPayload {
        static final Type<Ask> TYPE=WireRegistration.type("cable_route_request");
        static final StreamCodec<RegistryFriendlyByteBuf,Ask> CODEC=StreamCodec.of((b,r)->{
            b.writeUUID(r.token);b.writeInt(r.serial);b.writeByte(r.pins);r.target.write(b);
        },b->new Ask(b.readUUID(),b.readInt(),b.readUnsignedByte(),Target.read(b)));
        public Type<Ask> type(){return TYPE;}
    }
    record Reply(UUID token,int serial,CableGeometry.Plan plan) implements CustomPacketPayload {
        static final Type<Reply> TYPE=WireRegistration.type("cable_route_reply");
        static final StreamCodec<RegistryFriendlyByteBuf,Reply> CODEC=StreamCodec.of((b,r)->{
            b.writeUUID(r.token);b.writeInt(r.serial);var plan=r.plan;
            b.writeUtf(plan.error(),24);b.writeDouble(plan.length());
            b.writeBoolean(plan.blocked()!=null);
            if(plan.blocked()!=null){b.writeBlockPos(plan.blocked());b.writeVarInt(plan.blockedSegment());}
            b.writeVarInt(plan.visible().size());
            for(var run:plan.visible().isEmpty()?List.of(plan.points()):plan.visible()){
                b.writeVarInt(run.size());
                for(var p:run)WireView.Span.put(b,p);
            }
        },b->{
            var token=b.readUUID();int serial=b.readInt();var error=b.readUtf(24);double length=b.readDouble();
            BlockPos blocked=b.readBoolean()?b.readBlockPos():null;int segment=blocked==null?-1:b.readVarInt();
            int pieces=b.readVarInt();
            if(pieces<0 || pieces>CableDraft.MAX_PINS+1)throw new IllegalArgumentException("Invalid tray run count");
            var visible=new ArrayList<List<Vec3>>(pieces);
            var points=new ArrayList<Vec3>();
            int limit=CableGeometry.MAX_POINTS+10*pieces;
            for(int part=0;part<Math.max(1,pieces);part++){
                int count=b.readVarInt();
                if(count<0 || count>limit)throw new IllegalArgumentException("Invalid route");
                limit-=count;
                var run=new ArrayList<Vec3>(count);
                for(int i=0;i<count;i++)run.add(WireView.Span.take(b));
                if(pieces==0)points=run;
                else if(!run.isEmpty()){
                    visible.add(List.copyOf(run));
                    if(points.isEmpty())points.add(run.getFirst());
                    if(part==pieces-1)points.add(run.getLast());
                }
            }
            return new Reply(token,serial,new CableGeometry.Plan(List.copyOf(points),length,blocked,segment,error,List.of(),List.copyOf(visible)));
        });
        public Type<Reply> type(){return TYPE;}
    }
    static void install(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent e)->e.registrar("3")
                .playToServer(Ask.TYPE,Ask.CODEC,(p,ctx)->{if(ctx.player() instanceof ServerPlayer actor)request(actor,p);})
                .playToClient(Reply.TYPE,Reply.CODEC,(p,ctx)->Client.receive(p)));
    }
    static void logout(UUID actor){lastRequest.remove(actor);}
    private static void request(ServerPlayer actor,Ask ask) {
        try(var access=AccessPolicy.interaction(actor)){
            preview(actor,ask);
        }
    }
    private static void preview(ServerPlayer actor,Ask ask) {
        var hand=CableDraft.hand(actor);
        if(hand==null || actor.isSpectator())return;
        var draft=CableDraft.active(actor,actor.getItemInHand(hand));
        if(draft==null || !draft.token().equals(ask.token) || draft.pins().size()!=ask.pins)return;
        Integer last=lastRequest.get(actor.getUUID());
        if(last!=null && actor.tickCount>=last && actor.tickCount-last<5)return;
        lastRequest.put(actor.getUUID(),actor.tickCount);
        var world=(ServerLevel)actor.level();double reach=Math.min(8,actor.blockInteractionRange());
        if(!WireView.rayLoaded(actor,world,reach) || !(actor.pick(reach,1,false) instanceof BlockHitResult hit)
                || hit.getType()!=HitResult.Type.BLOCK || !hit.getBlockPos().equals(ask.target.block))return;
        var t=ask.target; var kind=draft.kind();
        var state=world.getBlockState(hit.getBlockPos());var dest=Wiring.targetPort(state,hit,kind.domain);
        CableGeometry.Pin pin=null;
        if(dest!=null){if(dest.index()!=t.port)return;}
        else {
            if(t.port!=-1 || CableRoutes.endpoint(state,CableRoutes.Domain.NETWORK)
                    || CableRoutes.endpoint(state,CableRoutes.Domain.DISPLAY) || PowerSockets.endpoint(state) || kind.patch())return;
            var actual=GuidedRoute.target(world,hit,draft,kind,actor.getOffhandItem());
            if(t.face!=actual.face())return;
            if(!(actual.position().distanceToSqr(t.point)<=.04))return;
            pin=GuidedRoute.guided(actual)?actual:new CableGeometry.Pin(t.point,t.face);
        }
        if(!allowed(actor,world,draft,t.block) || !allowed(actor,world,draft,draft.start().pos()))return;
        var plan=CableGeometry.plan(world,draft,dest,pin);
        if(plan.error().equals("out_of_range")){
            // A teleport may put the destination millions of blocks away. Only the
            // measured distance is meaningful for an out-of-range unsurveyed line.
            plan=new CableGeometry.Plan(List.of(),plan.length(),null,-1,"out_of_range",List.of());
        }
        for(var pos:CableGeometry.cells(plan.points(),kind.radius)){
            if(!allowed(actor,world,draft,pos)){
                plan=new CableGeometry.Plan(List.of(),0,null,-1,"denied",List.of());
                break;
            }
        }
        PacketDistributor.sendToPlayer(actor,new Reply(ask.token,ask.serial,plan));
    }
    private static boolean allowed(ServerPlayer actor,ServerLevel world,CableDraft draft,BlockPos p) {
        if(CableTerrain.loaded(world,p))return AccessPolicy.mayBuild(actor,world,p) && CableRoutes.permitted(world,p,actor.getUUID());
        return CableTerrain.approved(world,draft,p) && AccessPolicy.passiveRouteAllowed(world,p,actor.getUUID());
    }

    static CableGeometry.Plan fallback(Level world,CableDraft draft,WireMap.Port destination,CableGeometry.Pin surface,CableGeometry.Plan local) {
        var target=Target.of(destination,surface,draft.kind());
        return target==null?local:Client.fallback(world,draft,target);
    }

    static void clear() {
        Client.pending=null;
        Client.received=null;
        Client.nextRequest=0;
        Client.receivedAt=0;
    }

    private static final class Client {
        private static Ask pending;
        private static Reply received;
        private static long nextRequest,receivedAt;
        private static int serial;
        private static final CableGeometry.Plan CHECKING = new CableGeometry.Plan(List.of(),0,null,-1,"checking_route",List.of());
        static CableGeometry.Plan fallback(Level level,CableDraft draft,Target target) {
            long tick=level.getGameTime();
            if(pending==null || !pending.token.equals(draft.token())){
                pending=null;received=null;nextRequest=tick;
            }
            boolean matches=pending!=null && pending.pins==draft.pins().size() && pending.target.equals(target);
            if(tick>=nextRequest){
                // Keep an exact, recent response visible while refreshing unchanged terrain.
                if(!matches)received=null;
                pending=new Ask(draft.token(),++serial,draft.pins().size(),target);
                var player=net.minecraft.client.Minecraft.getInstance().player;
                if(player!=null)player.connection.send(new ServerboundCustomPayloadPacket(pending));
                nextRequest=tick+8;matches=true;
            }
            return matches && received!=null && tick-receivedAt<=24?received.plan:CHECKING;
        }
        static void receive(Reply reply) {
            if(pending!=null && reply.token.equals(pending.token) && reply.serial==pending.serial) {
                received=reply;
                var level=net.minecraft.client.Minecraft.getInstance().level;
                receivedAt=level==null?0:level.getGameTime();
            }
        }
    }
}
