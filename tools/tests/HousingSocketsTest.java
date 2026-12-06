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
    private static void checkGraphicsCableExit() {
        for(var face:Direction.values()){
            var port=new WireMap.Port(BlockPos.ZERO,face);
            var outward=PortGeometry.normal(face);
            int anchor=PortGeometry.faceAnchor(LegacySockets.graphicsOutputSocket(face));
            var tip=CableGeometry.plugTip(port,anchor);
            var straight=tip.add(outward.scale(.22));
            java.util.function.Function<BlockPos,net.minecraft.world.phys.shapes.VoxelShape> terrain=p->
                    p.equals(BlockPos.ZERO)?net.minecraft.world.phys.shapes.Shapes.block():net.minecraft.world.phys.shapes.Shapes.empty();
            double radius=CableKind.DISPLAY.radius;
            check(CableGeometry.hit(List.of(tip,straight),radius,false,terrain)==null,
                    "Full-size Display Cable must clear its socket housing on "+face);
            check(CableGeometry.hit(List.of(straight,tip),radius,false,terrain)==null,
                    "Full-size Display Cable must clear the destination housing on "+face);
            check(CableGeometry.hit(List.of(tip,BlockPos.ZERO.getCenter()),radius,false,terrain)!=null,
                    "A cable turning through the housing is still obstructed");
        }
        var exit=new Vec3(.5,1.24,.56);
        var floor=new Vec3(-.5,.05,.56);
        var shoulder=CableGeometry.topShoulder(exit,floor,new Vec3(0,1,0));
        check(shoulder.y==exit.y && shoulder.x<exit.x && shoulder.x>floor.x,
                "Top socket curves sideways before descending");
        check(CableGeometry.topShoulder(exit,floor,new Vec3(-1,0,0)).equals(exit),
                "Side socket keeps its original departure");
    }
    private static void checkRoutedCableUnits() {
        var start=new WireMap.Port(BlockPos.ZERO,Direction.EAST);
        var end=new WireMap.Port(new BlockPos(3,0,0),Direction.WEST);
        var points=List.of(start.pos().getCenter(),new Vec3(2,.5,.5),new Vec3(3.75,.5,.5));
        for(var kind:List.of(CableKind.NETWORK,CableKind.DISPLAY,CableKind.POWER,CableKind.FIBRE)){
            var wires=new WireMap(()->{});
            var path=new CablePath(kind,points,start.pos(),end.pos());
            var lead=new WireMap.Lead(start,end,kind.domain,UUID.randomUUID(),true,0,0,path);
            check(kind.itemsFor(3)==3 && kind.itemsFor(path.length)==4 && kind.itemsFor(kind.range)==kind.range,
                    "Routed cable cost uses rounded-up path length");
            check(wires.add(lead),"Record paid cable");
            var restored=WireMap.load(wires.bytes(),()->{});
            var saved=restored.at(start);
            check(saved!=null && saved.paid() && saved.units()==4,"Refund quantity survives save and reload");
            check(restored.remove(saved) && !restored.remove(saved),"Cable can only be refunded once");
        }
        check(CableKind.NETWORK_PATCH.itemsFor(8)==1 && CableKind.DISPLAY_PATCH.itemsFor(8)==1,
                "Patch Leads retain their one-item cost");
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
    private static void checkPlugExits(List<Vec3> points,Vec3 startNormal,Vec3 endNormal){
        var first=points.get(1).subtract(points.getFirst());
        var last=points.get(points.size()-2).subtract(points.getLast());
        check(first.dot(startNormal)>=.025-1e-8 && first.cross(startNormal).lengthSqr()<1e-12,
                "lead leaves the first plug on its axis");
        check(last.dot(endNormal)>=.025-1e-8 && last.cross(endNormal).lengthSqr()<1e-12,
                "lead enters the last plug on its axis");
    }

    private static void checkPatchBends(List<Vec3> points){
        for(int i=1;i<points.size()-1;i++){
            var a=points.get(i).subtract(points.get(i-1)).normalize();
            var b=points.get(i+1).subtract(points.get(i)).normalize();
            check(a.dot(b)>.60,"patch jacket must not fold over at a corner: "+points.get(i));
        }
    }

    private static void checkShortCableDetour(){
        double radius=.018;
        var start=new Vec3(-1.1,.5,.5);
        var end=new Vec3(2.1,.5,.5);
        var forward=new Vec3(1,0,0);
        var back=new Vec3(-1,0,0);
        var block=new net.minecraft.world.phys.AABB(0,0,0,1,1,1);
        var wall=block.inflate(radius);
        var floor=new net.minecraft.world.phys.AABB(-4,-1,-4,4,0,4).inflate(radius);
        java.util.function.BiPredicate<Vec3,Vec3> clear=(p,q)->
                java.util.stream.Stream.of(wall,floor).noneMatch(box->box.contains(p) || box.contains(q) || box.clip(p,q).isPresent());
        java.util.function.Predicate<List<Vec3>> pathClear=points->
                java.util.stream.IntStream.range(1,points.size()).allMatch(i->clear.test(points.get(i-1),points.get(i)));
        var hanging=PatchLeadCurve.hanging(start,end,forward,back,1);
        check(!pathClear.test(hanging),"test wall blocked direct cable");
        check(hanging.stream().anyMatch(p->p.y<.30),"unsupported cable should hang");
        var seed=PatchLeadCurve.bypass(start,end,forward,back,block.inflate(radius+.024),8,pathClear);
        check(seed!=null && pathClear.test(seed),"patch cable bypass");
        var route=PatchLeadCurve.relax(seed,8,clear);
        check(route.getFirst().equals(start) && route.getLast().equals(end) && pathClear.test(route)
                && CableGeometry.length(route)<=8,"relaxed cable keeps endpoints, clearance and reach");
        checkPlugExits(route,forward,back);
        checkPatchBends(route);
        check(route.equals(PatchLeadCurve.relax(seed,8,clear)),"relaxation is deterministic");
        check(PatchLeadCurve.bypass(start,end,forward,back,block,3,pathClear)==null,"detour must respect cable reach");
        var top=new Vec3(.5,1.051,.5);
        var side=new Vec3(1.051,.48,.5);
        var up=new Vec3(0,1,0);
        var corner=PatchLeadCurve.bypass(top,side,up,forward,block.inflate(radius+.024),8,pathClear);
        check(corner!=null,"top-to-side cable has a corner bypass");
        var draped=PatchLeadCurve.relax(corner,8,clear);
        check(pathClear.test(draped),"top-to-side cable clears the corner after settling");
        checkPlugExits(draped,up,forward);
        checkPatchBends(draped);
        var rear=new Vec3(1.051,.55,.25);
        var adjacentTop=new Vec3(1.5,1.051,1.50);
        for(double slack:new double[]{1,.6,0}){
            var lead=PatchLeadCurve.hanging(rear,adjacentTop,forward,up,slack);
            checkPlugExits(lead,forward,up);
            checkPatchBends(lead);
            check(lead.stream().allMatch(p->p.y>=rear.y-1e-8),
                    "a lead climbing from a rear socket does not dip before climbing");
            var tops=PatchLeadCurve.hanging(top,new Vec3(1.5,top.y,.5),up,up,slack);
            checkPlugExits(tops,up,up);
            check(pathClear.test(tops),"top sockets keep the cable above the machine surface");
        }
        var supportedStart=new Vec3(-.8,1.08,.5);
        var supportedEnd=new Vec3(1.8,1.08,.5);
        var overTop=PatchLeadCurve.hanging(supportedStart,supportedEnd,forward,back,0);
        var resting=PatchLeadCurve.relax(overTop,8,clear);
        check(pathClear.test(resting) && resting.stream().anyMatch(p->p.x>.1 && p.x<.9 && p.y<1.035),
                "cable should settle against the top face");
        var adjacent=PatchLeadCurve.hanging(new Vec3(0,1,0),new Vec3(.5,1,0),back,forward,1);
        checkPlugExits(adjacent,back,forward);
        checkPatchBends(adjacent);
        check(adjacent.stream().anyMatch(p->p.y<.98) && CableGeometry.length(adjacent)<.8,"short adjacent lead stays compact");
    }

    private static void checkAdjacentComputerLead(){
        var left=BlockPos.ZERO;
        var right=left.east();
        var rear=PortGeometry.normal(Direction.SOUTH);
        var up=PortGeometry.normal(Direction.UP);
        var start=CableGeometry.plugTip(new WireMap.Port(left,Direction.SOUTH.ordinal()),
                PortGeometry.faceAnchor(LegacySockets.computerRearSocket(Direction.SOUTH)));
        var end=CableGeometry.plugTip(new WireMap.Port(right,Direction.UP.ordinal()),
                PortGeometry.faceAnchor(new Vec3(.5,13/16d,.5)));
        var kind=CableKind.NETWORK_PATCH;
        java.util.function.Function<BlockPos,net.minecraft.world.phys.shapes.VoxelShape> shapeAt=pos->
                pos.equals(left) || pos.equals(right)?LegacySockets.COMPUTER:net.minecraft.world.phys.shapes.Shapes.empty();

        for(boolean reversed:new boolean[]{false,true}){
            var plan=reversed?CableGeometry.patchPlan(kind,end,start,up,rear,shapeAt)
                    :CableGeometry.patchPlan(kind,start,end,rear,up,shapeAt);
            check(plan.error().isEmpty() && plan.blocked()==null && plan.length()<=kind.range,
                    "rear-to-top lead clears both adjacent computer housings");
            var points=reversed?plan.points().reversed():plan.points();
            checkPlugExits(points,rear,up);
            for(int i=1;i<points.size()-1;i++){
                var p=points.get(i);
                var in=p.subtract(points.get(i-1)).normalize();
                var out=points.get(i+1).subtract(p).normalize();
                check(p.y>=start.y-.035,"the lead does not hook down before it climbs");
                check(in.dot(out)>.90,"the lead turns gradually at the computer edge");
            }
        }
    }

    private static void checkLeadBehindMachineRow(){
        var top=new Vec3(.5,13/16d+.003+CableGeometry.PLUG,.5);
        var rear=new Vec3(2+7/32d,25/32d,1+.003+CableGeometry.PLUG);
        var south=PortGeometry.normal(Direction.SOUTH);
        var up=PortGeometry.normal(Direction.UP);
        var furnace=BlockPos.ZERO.east().east();
        var kind=CableKind.NETWORK_PATCH;
        var middle=furnace.west();
        for(boolean rearBlocked:new boolean[]{false,true}){
            var plan=CableGeometry.patchPlan(kind,top,rear,up,south,pos->{
                if(pos.equals(BlockPos.ZERO) || pos.equals(middle))return LegacySockets.COMPUTER;
                if(pos.equals(furnace))return net.minecraft.world.phys.shapes.Shapes.block();
                if(rearBlocked && (pos.equals(BlockPos.ZERO.south()) || pos.equals(middle.south())))
                    return net.minecraft.world.phys.shapes.Shapes.box(0,0,0,1,.75,.4);
                return net.minecraft.world.phys.shapes.Shapes.empty();
            });
            check(plan.error().isEmpty() && plan.blocked()==null && plan.length()<=kind.range,"lead clears the machine row");
            var points=plan.points();
            checkPlugExits(points,up,south);
            var crosses=points.stream().filter(p->p.x>=1 && p.x<=1.9).toList();
            check(!crosses.isEmpty(),"lead crosses the middle machine");
            if(rearBlocked){
                check(crosses.stream().anyMatch(p->p.z<1),"lead can cross above the row when the rear is obstructed");
            }else{
                check(crosses.stream().allMatch(p->p.z>1),"lead reaches the rear edge before crossing the middle computer");
            }
            for(int i=1;i<points.size()-1;i++){
                var p=points.get(i);
                if(rearBlocked && (p.x<.75 || p.x>1.9))continue;
                var in=p.subtract(points.get(i-1)).normalize();
                var out=points.get(i+1).subtract(p).normalize();
                check(in.dot(out)>(rearBlocked?.84:.90),"the lead bends smoothly across the machine row");
            }
        }
    }

    public static void main(String[] args) {
        String starter="mainframe:basic_computer";
        check(CableRoutes.independentStarters(starter,starter),"touching Basic Computers must stay independent");
        check(!CableRoutes.independentStarters(starter,"mainframe:induction_furnace")
                && !CableRoutes.independentStarters("mainframe:network_cable",starter),
                "preserve direct machine and rigid cable contacts");
        check(CableKind.DISPLAY.domain==DISPLAY && !CableKind.DISPLAY.patch()
                && CableKind.DISPLAY.range==CableKind.NETWORK.range && CableKind.DISPLAY.radius==CableKind.NETWORK.radius,
                "Full-size display routing uses the same reach and clearance as full-size network routing");
        checkRoutedCableUnits();
        checkGraphicsCableExit();
        checkShortCableDetour();
        checkAdjacentComputerLead();
        checkLeadBehindMachineRow();
        for(var facing:Direction.values()){
            checkRouter(facing);
            var originalCentre=new Vec3(.5,.5,.5);
            var output=LegacySockets.graphicsOutputSocket(facing);
            var outputOffset=output.subtract(originalCentre);
            check(outputOffset.dot(PortGeometry.normal(facing))==7.5/16
                    && (facing.getAxis().isHorizontal()?outputOffset.y==-.5/16:outputOffset.z==1/16d),
                    "Graphics Output plug must be recessed and offset from the centre of the face");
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
                    check(LegacySockets.facingSocket("mainframe:basic_computer",facing,face,NETWORK),
                            "Basic Computer network socket");
                    check(!LegacySockets.facingSocket("mainframe:basic_computer",facing,face,DISPLAY),
                            "Basic Computer accepted display cable");
                }
            }
            check(pads==4 && !LegacySockets.sidePad(facing,facing) && !LegacySockets.sidePad(facing,facing.getOpposite()),"transfer openings");
            if(facing.getAxis().isHorizontal()){
                var rear=facing.getOpposite();
                var socket=LegacySockets.computerRearSocket(rear);
                var offset=socket.subtract(.5,0,.5);
                check(socket.y==10.25/16 && offset.dot(PortGeometry.normal(rear))==7/16d
                        && offset.dot(JackFixtureBlock.right(rear))==4.5/16,"Basic Computer rear socket seating");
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
