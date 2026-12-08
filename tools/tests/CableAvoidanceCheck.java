package net.sprocketgames.mainframe.hardware.wiring;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;

public final class CableAvoidanceCheck {
    private static final double RADIUS = 1/32d;

    public static void main(String[] args) {
        topSocket();
        var floor = List.of(new Vec3(-2,.045,0),new Vec3(2,.045,0));
        var cross = new CableAvoidance.Segment(new Vec3(0,.045,-2),new Vec3(0,.045,2),RADIUS);
        var raised = route(floor,cross,true);
        double lift=raised.stream().mapToDouble(p->p.y).max().orElseThrow()-.045;
        require(lift>=2*RADIUS && lift<2*RADIUS+.012,"floor crossing fits both cable radii");
        require(CableGeometry.length(raised)>CableGeometry.length(floor),"detour contributes to measured length");
        require(CableKind.NETWORK.itemsFor(CableGeometry.length(raised))==5,"detour crosses an item boundary");
        var start = new WireMap.Port(BlockPos.containing(raised.getFirst()),Direction.EAST);
        var end = new WireMap.Port(BlockPos.containing(raised.getLast()),Direction.WEST);
        var installed = new CablePath(CableKind.NETWORK,raised,start.pos(),end.pos());
        var wires = new WireMap(()->{});
        var lead = new WireMap.Lead(start,end,CableKind.NETWORK.domain,UUID.randomUUID(),true,0,0,installed);
        require(wires.add(lead),"install detour");
        var reload = WireMap.load(wires.bytes(),()->{});
        var saved = reload.at(start);
        require(saved!=null && saved.paid() && saved.units()==5 && saved.route().equals(raised),"detour and refund survive reload");
        require(reload.remove(saved) && reload.at(end)==null,"remove routed detour");

        var parallel = List.of(new Vec3(-2,.045,-.3),new Vec3(-1,.045,0),new Vec3(1,.045,0),new Vec3(2,.045,-.3));
        var side = route(parallel,new CableAvoidance.Segment(new Vec3(-1,.045,0),new Vec3(1,.045,0),RADIUS),true);
        require(side.stream().allMatch(p->p.y==.045),"parallel run stays alongside");

        var suspended = List.of(new Vec3(-2,3,0),new Vec3(2,3,0));
        var around = route(suspended,new CableAvoidance.Segment(new Vec3(0,2,0),new Vec3(0,4,0),RADIUS),false);
        require(around.stream().anyMatch(p->Math.abs(p.z)>2*RADIUS),"suspended run bends around the obstacle");
        System.out.println("Floor crossing, parallel and suspended detours, fixed ends and routed cable accounting passed");
    }

    private static void topSocket() {
        var scale = CableKind.POWER;
        var tip = new Vec3(.5,3/16d+CableGeometry.PLUG+.003,.5);
        var exit = CableGeometry.routedExit(tip,new Vec3(0,1,0));
        var floor = new Vec3(2.5,.04325,.5);
        java.util.function.Function<BlockPos,net.minecraft.world.phys.shapes.VoxelShape> shape = pos ->
                pos.getY()==-1 ? Shapes.block() : pos.equals(BlockPos.ZERO)
                        ? Shapes.box(1/16d,0,5/16d,15/16d,3/16d,11/16d) : Shapes.empty();
        var leg = new ArrayList<>(List.of(tip,exit));
        require(CableGeometry.floorLeg(scale,leg,exit,floor,shape,true,false),"floor under distributor");
        require(leg.get(2).x>exit.x && leg.get(2).y<exit.y,"turns down while moving away");
        require(CableGeometry.hit(CableGeometry.round(leg),RADIUS,false,shape)==null,"top socket and housing clearance");
        var reverse = new ArrayList<Vec3>();
        require(CableGeometry.floorLeg(scale,reverse,floor,exit,shape,false,true),"reverse placement");
        require(reverse.reversed().equals(leg.subList(2,leg.size())),"same approach in reverse");
    }

    private static List<Vec3> route(List<Vec3> original, CableAvoidance.Segment obstacle, boolean supported) {
        var nearby = new HashMap<BlockPos,List<CableAvoidance.Segment>>();
        for(var pos:CableGeometry.cells(List.of(obstacle.a(),obstacle.b()),.15)) nearby.put(pos,List.of(obstacle));
        var result = CableAvoidance.detour(original,RADIUS,nearby,points->true,point->supported);
        require(result!=null && result!=original,"route detours");
        require(result.getFirst().equals(original.getFirst()) && result.getLast().equals(original.getLast()),"fixed sockets");
        require(CableAvoidance.detour(result,RADIUS,nearby,points->true,point->supported)==result,"result is clear");
        return result;
    }

    private static void require(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
}
