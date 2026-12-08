package net.sprocketgames.mainframe.hardware.wiring;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.sprocketgames.mainframe.core.PowerFanout;

public final class PowerDistributorCheck {
    public static void main(String[] args) {
        for (Direction facing : Direction.Plane.HORIZONTAL) savedWires(facing);
        automaticDirection();
        transfers();
        System.out.println("Power distributor: four orientations and outlets, reload, disconnect, branching, chaining and loop checks passed");
    }

    private static void savedWires(Direction facing) {
        var wires = new WireMap(() -> {});
        var origin = BlockPos.ZERO;
        var anchors = new HashSet<Integer>();
        var input = PowerSockets.distributorSocket(facing, facing, 0);
        require(input.subtract(.5, 1.5/16, .5).dot(PortGeometry.normal(facing)) == 7/16d, "input end");
        require(PowerSockets.distributorSocket(facing, facing.getOpposite(), 0) == null, "single end socket");
        for (int slot=0; slot<4; slot++) {
            var socket = PowerSockets.distributorSocket(facing, Direction.UP, slot);
            require(socket.y == 3/16d && socket.subtract(.5, 3/16d, .5).dot(PortGeometry.normal(facing.getOpposite()))
                    == (slot*3.5-5.25)/16, "rotated outlet");
            var start = PowerSockets.outlet(origin, slot);
            var end = port(new BlockPos(2+slot, 0, 3), facing);
            int a = PortGeometry.pack(socket, Direction.UP);
            int b = PortGeometry.pack(input, facing);
            require(anchors.add(a), "independent anchors");
            var path = new CablePath(CableKind.POWER, List.of(CableGeometry.plugTip(start,a),
                    CableGeometry.plugTip(end,b)), origin, end.pos());
            require(wires.add(new WireMap.Lead(start,end,CableKind.POWER.domain,UUID.randomUUID(),true,a,b,path)),
                    "simultaneous outlets");
        }
        var saved = WireMap.load(wires.bytes(), () -> {});
        require(saved.fault() == null, "reload");
        for (int slot=0; slot<4; slot++) {
            var outlet = PowerSockets.outlet(origin,slot);
            var lead = saved.at(outlet);
            require(lead != null && lead.paid() && lead.units() == wires.at(outlet).units(), "saved cable");
            var outlets = (java.util.function.Predicate<WireMap.Port>) port->port.pos().equals(origin);
            require(PowerSockets.closesLoop(saved, lead.end().pos(),origin,outlets), "cycle rejected");
            require(!PowerSockets.closesLoop(saved, origin,lead.end().pos(),outlets), "parallel route permitted");
            require(PowerSockets.outputPort(origin,facing,false,slot).equals(outlet), "split output");
            var combined = PowerSockets.outputPort(origin,facing,true,slot);
            require(slot == 0 ? port(origin,facing).equals(combined) : combined == null, "combined output");
        }
        var first = PowerSockets.outlet(origin,0);
        var removed = saved.at(first);
        saved.remove(removed);
        require(saved.at(first) == null && saved.at(removed.end()) == null
                && saved.at(PowerSockets.outlet(origin,1)) != null, "independent removal");
        require(saved.add(removed), "reuse outlet");
    }

    private static WireMap.Port port(BlockPos pos, Direction face) {
        return new WireMap.Port(pos, WireMap.Port.POWER+face.ordinal()*4);
    }

    private static void automaticDirection(){
        var wires=new WireMap(()->{});
        var first=BlockPos.ZERO;
        var second=new BlockPos(3,0,0);
        var source=port(new BlockPos(-3,0,0),Direction.EAST);
        var consumer=port(new BlockPos(6,0,0),Direction.WEST);
        var firstEnd=port(first,Direction.WEST);
        var secondEnd=port(second,Direction.WEST);
        var firstTop=PowerSockets.outlet(first,0);
        var secondTop=PowerSockets.outlet(second,0);
        java.util.function.Function<WireMap.Port,PowerSockets.Role> roles=port->
                port.equals(source)?PowerSockets.Role.SOURCE:port.equals(consumer)?PowerSockets.Role.CONSUMER:
                        PowerSockets.Role.DISTRIBUTOR;
        var chain=connect(wires,firstTop,secondEnd);
        require(PowerSockets.connectionFault(wires,source,firstEnd,roles).isEmpty(),"source selects splitting");
        require(PowerSockets.connectionFault(wires,secondTop,firstEnd,roles).equals("power_loop"),"automatic loop rejection");
        var feed=connect(wires,source,firstEnd);
        require(!PowerSockets.directions(wires,firstEnd,false,null,roles,true).get(second),"chained splitting");
        require(PowerSockets.connectionFault(wires,source,secondTop,roles).equals("power_direction"),"incompatible top source");
        require(wires.at(firstEnd)==feed && wires.at(firstTop)==chain,"rejection preserves connections");
        wires.remove(feed);
        require(PowerSockets.connectionFault(wires,firstEnd,consumer,roles).isEmpty(),"consumer selects combining after disconnect");
        connect(wires,firstEnd,consumer);
        require(PowerSockets.directions(wires,firstEnd,true,null,roles,true).get(second),"chained combining");
        require(PowerSockets.connectionFault(wires,secondTop,source,roles).isEmpty(),"combining top source");
    }

    private static WireMap.Lead connect(WireMap wires,WireMap.Port a,WireMap.Port b){
        var path=new CablePath(CableKind.POWER,List.of(a.pos().getCenter(),b.pos().getCenter()),a.pos(),b.pos());
        var lead=new WireMap.Lead(a,b,CableKind.POWER.domain,UUID.randomUUID(),true,0,0,path);
        require(wires.add(lead),"install power test cable");
        return lead;
    }

    private static void transfers() {
        PowerFanout.Outlets<String> outlets = (node, slot) -> switch (node + slot) {
            case "root0" -> new PowerFanout.Link<>("first",false);
            case "root1" -> new PowerFanout.Link<>("branch",true);
            case "branch1" -> new PowerFanout.Link<>("root",true);
            case "branch2" -> new PowerFanout.Link<>("second",false);
            default -> null;
        };
        var received = new HashMap<String,Integer>();
        int used = PowerFanout.send("root",40,0,outlets,(name,remaining)->{
            int accepted = Math.min(remaining,name.equals("first")?12:40);
            received.merge(name,accepted,Integer::sum);
            return accepted;
        });
        require(used == 40 && received.equals(java.util.Map.of("first",12,"second",28)), "single budget through chain");
        require(PowerFanout.send("root",40,0,outlets,(name,remaining)->0) == 0, "no demand");
        received.clear();
        for (int tick=0; tick<4; tick++) {
            PowerFanout.send("root",1,tick,(node,slot)->new PowerFanout.Link<>("load"+slot,false),
                    (name,remaining)->{received.merge(name,remaining,Integer::sum); return remaining;});
        }
        require(received.size() == 4 && received.values().stream().allMatch(value->value == 1), "rotating priority");
        var demand = new java.util.concurrent.atomic.AtomicInteger(25);
        int merged = 0;
        for (int source = 0; source < 4; source++) {
            merged += PowerFanout.send("combiner",10,source,
                    (node,slot)->slot == 0 ? new PowerFanout.Link<>("consumer",false) : null,
                    (name,offer)->{
                        int accepted = Math.min(offer,demand.get());
                        demand.addAndGet(-accepted);
                        return accepted;
                    });
        }
        require(merged == 25 && demand.get() == 0, "four inputs share the remaining demand");
    }

    private static void require(boolean condition, String check) {
        if (!condition) throw new AssertionError(check);
    }
}
