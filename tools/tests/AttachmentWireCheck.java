package net.sprocketgames.mainframe.hardware.wiring;

import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.sprocketgames.mainframe.core.AttachmentTopology.Kind;
import net.sprocketgames.mainframe.manufacturing.AttachmentShapes;

public final class AttachmentWireCheck {
    public static void main(String[] args) {
        for (var face : Direction.values()) {
            roundTrip(face, CableKind.NETWORK);
            roundTrip(face, CableKind.POWER);
            for(var kind:List.of(Kind.CONNECTOR,Kind.THERMAL,Kind.RESONANCE,Kind.REAGENT)){
                var shape=AttachmentShapes.shape(kind,face.getOpposite());
                for(boolean power:new boolean[]{false,true}){
                    var port=CableGeometry.machineSocket(face,power);
                    var normal=PortGeometry.normal(face);
                    var hit=shape.clip(port.add(normal.scale(.1)),port.subtract(normal.scale(.1)),BlockPos.ZERO);
                    if(hit==null || hit.getDirection()!=face || hit.getLocation().distanceToSqr(port)>1e-9)
                        throw new AssertionError(kind+" socket face "+face+" no longer meets its cable anchor");
                }
            }
        }
        System.out.println("All four attachment shapes meet their network and power anchors in six orientations; saved cables round-trip");
    }

    private static void roundTrip(Direction face, CableKind kind) {
        boolean power = kind == CableKind.POWER;
        var startPos = BlockPos.ZERO;
        var endPos = startPos.relative(face, 3);
        var endFace = face.getOpposite();
        var start = port(startPos, face, power);
        var end = port(endPos, endFace, power);
        var startAnchor = anchor(face, power);
        var endAnchor = anchor(endFace, power);
        var points = List.of(CableGeometry.plugTip(start,startAnchor), CableGeometry.plugTip(end,endAnchor));
        var path = new CablePath(kind,points,startPos,endPos);
        var lead = new WireMap.Lead(start,end,kind.domain,UUID.randomUUID(),true,startAnchor,endAnchor,path);
        var wires = new WireMap(() -> {});
        if (!wires.add(lead)) throw new AssertionError("Could not install " + kind);
        var reloaded = WireMap.load(wires.bytes(), () -> {});
        var saved = reloaded.at(start);
        if (reloaded.fault()!=null || saved==null || saved!=reloaded.at(end) || !saved.paid()
                || saved.startAnchor()!=startAnchor || saved.endAnchor()!=endAnchor || saved.units()!=lead.units())
            throw new AssertionError("Cable did not survive save/reload: " + kind + " " + face);
    }

    private static WireMap.Port port(BlockPos pos, Direction face, boolean power) {
        return power ? new WireMap.Port(pos,WireMap.Port.POWER + face.ordinal()*4) : new WireMap.Port(pos,face);
    }

    private static int anchor(Direction face, boolean power) {
        var socket = CableGeometry.machineSocket(face,power);
        return power ? PortGeometry.pack(socket,face) : PortGeometry.faceAnchor(socket);
    }
}
