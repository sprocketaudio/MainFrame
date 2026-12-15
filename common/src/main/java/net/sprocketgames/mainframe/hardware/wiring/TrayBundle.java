package net.sprocketgames.mainframe.hardware.wiring;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** A shallow view into an open tray. Exposed leads already draw their own bends. */
final class TrayBundle {
    // Keep the end rings in the tracked chunk, even at a chunk boundary.
    static final double EDGE=.4999;
    private record Strand(CableKind kind,int faces) {}

    static List<WireView.Span> build(BlockPos pos,Collection<WireMap.Lead> leads){
        int mouths=0;
        var passing=new ArrayList<Strand>();
        for(var lead:leads){
            var path=lead.path();
            if(path==null)continue;
            int faces=path.openings.getOrDefault(pos,0);
            if(faces==0)continue;
            int external=path.tray.externalFaces(pos);
            if(external!=0)mouths|=external;
            else if(Integer.bitCount(faces)==2)passing.add(new Strand(path.kind,faces));
        }
        if(mouths==0 || passing.isEmpty())return List.of();

        // Prefer a mix of colours and turns, then fill spare lanes with repeated runs.
        // Choosing by kind and direction keeps the picture independent of load order.
        passing.sort(Comparator.comparing(Strand::kind).thenComparingInt(Strand::faces));
        var selected=new LinkedHashSet<Strand>();
        var colours=EnumSet.noneOf(CableKind.class);
        for(var strand:passing)if(colours.add(strand.kind))selected.add(strand);
        selected.addAll(passing);
        var strands=new ArrayList<>(selected);
        for(var strand:passing)if(!selected.remove(strand))strands.add(strand);
        var result=new ArrayList<WireView.Span>();
        for(int slot=0;slot<Math.min(TrayRouting.SLOTS,strands.size());slot++){
            var strand=strands.get(slot);
            var line=points(pos.getCenter(),strand.faces,mouths,slot);
            result.add(new WireView.Span(strand.kind,null,null,line.getFirst(),line.getLast(),line));
        }
        return List.copyOf(result);
    }

    private static List<Vec3> points(Vec3 centre,int faces,int mouths,int slot){
        var a=PortGeometry.normal(Direction.values()[Integer.numberOfTrailingZeros(faces)]);
        var b=PortGeometry.normal(Direction.values()[31-Integer.numberOfLeadingZeros(faces)]);
        var pivot=centre;
        int bit=1;
        for(var axis:List.of(Direction.EAST,Direction.UP,Direction.SOUTH)){
            var n=PortGeometry.normal(axis);
            if(a.dot(n)!=0 || b.dot(n)!=0)continue;
            boolean front=(mouths & 1<<axis.ordinal())!=0;
            boolean back=(mouths & 1<<axis.getOpposite().ordinal())!=0;
            double shift=front==back?0:front?-.085:.085;
            pivot=pivot.add(n.scale(shift+((slot&bit)==0?-.0425:.0425)));
            bit<<=1;
        }
        if(a.dot(b)<0)return List.of(pivot.add(a.scale(EDGE)),pivot.add(b.scale(EDGE)));

        // At an elbow, splay the two rows along the bisector into nested curves.
        double offset=(slot&2)==0?-.0425:.0425;
        pivot=pivot.add(a.add(b).scale(offset));
        var line=new ArrayList<Vec3>();
        line.add(pivot.add(a.scale(EDGE-offset)));
        line.add(pivot.add(a.scale(.22-offset)));
        TrayRouting.curve(line,pivot,pivot.add(b.scale(.22-offset)));
        line.add(pivot.add(b.scale(EDGE-offset)));
        return List.copyOf(line);
    }
}
