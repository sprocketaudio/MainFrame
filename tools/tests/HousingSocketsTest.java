package net.sprocketgames.mainframe.hardware.wiring;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.sprocketgames.mainframe.runtime.WiredNetwork;
import static net.sprocketgames.mainframe.hardware.wiring.CableRoutes.Domain.DISPLAY;
import static net.sprocketgames.mainframe.hardware.wiring.CableRoutes.Domain.NETWORK;

/** Offline checks against the placement policy and the persistent port index. */
public final class HousingSocketsTest {
    private static void check(boolean result,String reason) {
        if(!result)throw new AssertionError(reason);
    }
    private static WiredNetwork.Result scanHub(Direction direction,int arrivalPort) {
        return WiredNetwork.discover(1,new WiredNetwork.Access() {
            public WiredNetwork.Node node(long position) {
                return position==1 ? WiredNetwork.Node.COMPUTER : WiredNetwork.Node.HUB;
            }
            public long neighbor(long position,int face) {return 2;}
            public WiredNetwork.Hop hop(long position,int face) {
                return position==1 && face==0 ? new WiredNetwork.Hop(2,arrivalPort) : null;
            }
            public boolean hubInput(long position,int port) {
                return BroadcastHubBlock.isInput(direction,port);
            }
        },10);
    }
    private static void checkRouter(Direction face) {
        boolean side=face.getAxis().isHorizontal();
        check(LegacySockets.routerSocket(face,NETWORK)==side,"router socket face");
        check(!LegacySockets.routerSocket(face,DISPLAY),"router accepted display");
        if(!side)return;
        var centre=LegacySockets.routerSocketCentre(face);
        check(centre.y==4.5/16 && centre.subtract(new net.minecraft.world.phys.Vec3(.5,centre.y,.5))
                .dot(PortGeometry.normal(face))==7/16d,"router plug seating");
        var result=WiredNetwork.discover(1,new WiredNetwork.Access() {
            public WiredNetwork.Node node(long position) {
                if(position==1)return WiredNetwork.Node.COMPUTER;
                if(position==2)return WiredNetwork.Node.ROUTER;
                throw new AssertionError("router bridged separate networks");
            }
            public long neighbor(long position,int port) {return position+1;}
            public WiredNetwork.Hop hop(long position,int port) {
                return port==0 ? new WiredNetwork.Hop(position+1,face.ordinal()) : null;
            }
        },10);
        check(result.status()==WiredNetwork.Status.READY && result.infrastructure().get(2L)==WiredNetwork.Node.ROUTER,
                "router must be discoverable on each side without merging networks");
    }
    private static void checkSharedRouterKeepsLocalNetworksSeparate() {
        var router=BlockPos.ZERO;
        var networks=List.of(Direction.NORTH,Direction.EAST,Direction.SOUTH,Direction.WEST);
        for(var face:networks){
            var computer=router.relative(face);
            var sensor=computer.relative(face);
            var result=WiredNetwork.discover(computer.asLong(),new WiredNetwork.Access(){
                public WiredNetwork.Node node(long packed){
                    var pos=BlockPos.of(packed);
                    if(pos.equals(router))return WiredNetwork.Node.ROUTER;
                    for(var port:networks){
                        if(pos.equals(router.relative(port)))return WiredNetwork.Node.COMPUTER;
                        if(pos.equals(router.relative(port,2)))return WiredNetwork.Node.SENSOR;
                    }
                    return WiredNetwork.Node.EMPTY;
                }
                public long neighbor(long packed,int side){
                    return BlockPos.of(packed).relative(Direction.values()[side]).asLong();
                }
            },32);
            check(result.status()==WiredNetwork.Status.READY && result.sensors().equals(List.of(sensor.asLong()))
                    && result.infrastructure().get(router.asLong())==WiredNetwork.Node.ROUTER,
                    "each connected computer discovers its own sensor and the shared router");
        }
    }
    private static void checkPreviousHubSockets(Direction facing) {
        var rear=new WireMap.Port(BlockPos.ZERO,facing.getOpposite());
        int rearAnchor=BroadcastHubBlock.previousAnchor(facing,rear.index());
        var normal=PortGeometry.normal(facing);
        var expectedRear=new Vec3(.5,.375,.5).subtract(normal.scale(.378));
        check(PortGeometry.tip(rear,rearAnchor).distanceToSqr(expectedRear)<1e-12,"previous rear anchor");
        check(BroadcastHubBlock.previousAnchor(facing,Direction.UP.ordinal())==-1,"retired top socket");
        for(int i=0;i<4;i++){
            var front=WireMap.Port.jack(BlockPos.ZERO,i);
            int anchor=BroadcastHubBlock.previousAnchor(facing,front.index());
            var expectedFront=new Vec3(.5,i<2?8.5/16:3.5/16,.5).add(normal.scale(.378))
                    .add(JackFixtureBlock.right(facing).scale(i%2==0?-.1875:.1875));
            check(PortGeometry.face(front,anchor)==facing && PortGeometry.tip(front,anchor).distanceToSqr(expectedFront)<1e-12,
                    "previous front anchor");
            var lead=new WireMap.Lead(front,new WireMap.Port(BlockPos.ZERO.relative(facing),facing.getOpposite()),
                    NETWORK,UUID.randomUUID(),false,anchor,rearAnchor);
            var wires=new WireMap(()->{});
            check(wires.add(lead) && lead.equals(WireMap.load(wires.bytes(),()->{}).at(front)),"previous hub cable reload");
        }
    }
    private static void checkDisconnectOneSocket() {
        var first=WireMap.Port.jack(BlockPos.ZERO,0);
        var second=WireMap.Port.jack(BlockPos.ZERO,1);
        var owner=UUID.randomUUID();
        var left=new WireMap.Lead(first,new WireMap.Port(new BlockPos(-1,0,-2),Direction.SOUTH),
                NETWORK,owner,true,BroadcastHubBlock.previousAnchor(Direction.NORTH,first.index()),0);
        var right=new WireMap.Lead(second,new WireMap.Port(new BlockPos(1,0,-2),Direction.SOUTH),
                NETWORK,owner,true,BroadcastHubBlock.previousAnchor(Direction.NORTH,second.index()),0);
        var wires=new WireMap(()->{});
        check(wires.add(left) && wires.add(right),"two adjacent cables installed");
        check(wires.remove(wires.at(first)) && wires.at(first)==null && wires.at(left.end())==null,
                "disconnect clears both ends of the selected lead");
        check(!wires.remove(left) && wires.at(second)==right && wires.at(right.end())==right,
                "disconnect is idempotent and leaves adjacent cable installed");
    }
    private static void checkConcealedSocketFirst() {
        var wall=BlockPos.ZERO;
        for(var face:Direction.values()){
            for(int slot=0;slot<12;slot++){
                var start=RearSocketLayout.centre(wall,face,12,slot);
                var end=RearSocketLayout.stubTip(wall,face,12,slot);
                var normal=PortGeometry.normal(face);
                check(Math.abs(end.subtract(wall.getCenter()).dot(normal)-.25)<1e-8,"stub reaches a quarter block");
                check(end.subtract(start).cross(normal).lengthSqr()<1e-12,"stub lines up with its socket");
            }
        }
        var socket=new WireView.RearSockets(Direction.NORTH,12,(1<<0)|(1<<2)|(1<<11),(1<<0)|(1<<11),13L<<44);
        check(socket.pendingColour(0)==0 && socket.pendingColour(2)==-1 && socket.pendingColour(11)==13,
                "pending socket colours include white and the last row");
        var wires=new WireMap(()->{});
        var owner=UUID.randomUUID();
        var fixture=wall.north();
        var binding=new WireMap.Binding(WireMap.Port.rear(fixture,13),NETWORK,13,owner,"mainframe:network_switch",false,0);
        check(wires.bind(binding) && wires.cell(wall,NETWORK,13)==null,"socket reservation needs no wire");
        var restored=WireMap.load(wires.bytes(),()->{});
        check(binding.equals(restored.rearBinding(fixture,0)) && restored.cell(wall,NETWORK,13)==null,"stub survives reload");
        check(restored.add(new WireMap.Cell(wall,NETWORK,13,owner,"minecraft:stone",true))
                && binding.equals(restored.rearBinding(fixture,0)),"matching wire reuses the reserved socket");
    }
    public static void main(String[] args) {
        for(var facing:Direction.values()){
            checkRouter(facing);
            int pads=0;
            for(var face:Direction.values()){
                if(LegacySockets.sidePad(facing,face))pads++;
                for(String part:List.of("mainframe:sensor","mainframe:actuator")){
                    check(LegacySockets.facingSocket(part,facing,face,NETWORK)==(face!=facing.getOpposite()),"mounting face");
                    check(!LegacySockets.facingSocket(part,facing,face,DISPLAY),"module accepted display");
                }
                check(LegacySockets.facingSocket("mainframe:display_panel",facing,face,DISPLAY)
                        ==(face.getAxis()!=facing.getAxis()),"panel edge");
                if(facing.getAxis().isHorizontal()){
                    boolean sideOrRear=face.getAxis().isHorizontal() && face!=facing;
                    check(LegacySockets.facingSocket("mainframe:terminal",facing,face,DISPLAY)==sideOrRear,"terminal display");
                    check(!LegacySockets.facingSocket("mainframe:terminal",facing,face,NETWORK),"terminal accepted network");
                    check(LegacySockets.facingSocket("mainframe:wireless_bridge",facing,face,NETWORK)==sideOrRear,"bridge network");
                    check(LegacySockets.facingSocket("mainframe:basic_computer",facing,face,NETWORK)
                            ==(face!=facing.getOpposite()),"Basic Computer rear network socket");
                }
            }
            check(pads==4 && !LegacySockets.sidePad(facing,facing) && !LegacySockets.sidePad(facing,facing.getOpposite()),"transfer openings");
            if(facing.getAxis().isHorizontal()){
                checkPreviousHubSockets(facing);
                int input=facing.getOpposite().ordinal();
                check(scanHub(facing,input).infrastructure().get(2L)==WiredNetwork.Node.HUB,"network discovered rear hub input");
                check(scanHub(facing,Direction.UP.ordinal()).status()==WiredNetwork.Status.WRONG_PORT,"accepted retired top input");
                check(LegacySockets.hubConnection(facing,input,"mainframe:network_switch").isEmpty(),"hub uplink");
                check(!LegacySockets.hubConnection(facing,input,"mainframe:actuator").isEmpty(),"member on hub uplink");
                for(int jack=0;jack<4;jack++){
                    int port=WireMap.Port.FRONT+jack;
                    check(scanHub(facing,port).status()==WiredNetwork.Status.WRONG_PORT,"accepted front output as network input");
                    check(LegacySockets.hubConnection(facing,port,"mainframe:actuator").isEmpty(),"hub member");
                    check(!LegacySockets.hubConnection(facing,port,"mainframe:network_switch").isEmpty(),"network on hub output");
                }
            }
        }
        var pos=BlockPos.ZERO;
        var side=new WireMap.Port(pos,Direction.WEST);
        var other=new WireMap.Port(pos.west(2),Direction.EAST);
        var saved=new WireMap.Lead(side,other,NETWORK,UUID.randomUUID(),false,0,0);
        var wires=new WireMap(()->{});
        check(wires.add(saved) && wires.attachedLead(pos,NETWORK)==saved && wires.attachedLead(pos,DISPLAY)==null,"logical port");
        wires=WireMap.load(wires.bytes(),()->{});
        check(wires.fault()==null && saved.equals(wires.attachedLead(pos,NETWORK)),"occupied socket after reload");
        check(wires.remove(saved) && wires.attachedLead(pos,NETWORK)==null,"release on removal");
        checkDisconnectOneSocket();
        checkConcealedSocketFirst();
        checkSharedRouterKeepsLocalNetworksSeparate();
        System.out.println("PASS socket families, mounting surfaces, orientations and persistent occupancy");
    }
}
