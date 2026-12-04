package net.sprocketgames.mainframe.hardware;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.HardwareSurvey.Pos;
import net.sprocketgames.mainframe.hardware.display.GraphicsNode;
import net.sprocketgames.mainframe.hardware.power.ReservoirNetwork;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

/** Resolve a location only from an authorised computer's existing formation. */
public final class AssemblyLocation {
    public record Box(long min,long max) {
        public Box(BlockPos first,BlockPos last){this(first.asLong(),last.asLong());}
        public static Box cell(BlockPos pos){return new Box(pos,pos);}
    }
    private static BlockPos block(Pos p){return new BlockPos(p.x(),p.y(),p.z());}
    public static List<Box> fault(CpuEntity cpu,int category,BlockPos expected,UUID actor){
        var categories=net.sprocketgames.mainframe.core.HardwareSurvey.Category.values();
        var report=CpuLifecycle.report(cpu,actor);
        if(category<0 || category>=categories.length || report==null || !(cpu.getLevel() instanceof ServerLevel world)
                || !AccessPolicy.allowed(world,expected,actor))return List.of();
        var type=categories[category];
        var inspection=report.inspection();
        boolean found=matchesFault(inspection.diagnostics().get(type),expected) || inspection.assemblyFaults().entrySet().stream().anyMatch(entry->
                entry.getKey().category()==type && matchesFault(entry.getValue(),expected) && AccessPolicy.allowed(world,block(entry.getKey().anchor()),actor));
        return found?List.of(Box.cell(expected)):List.of();
    }
    private static boolean matchesFault(net.sprocketgames.mainframe.core.HardwareSurvey.Fault issue,BlockPos expected){
        return issue!=null && issue.reason().hasFaultSite() && issue.position()!=null && block(issue.position()).equals(expected);
    }
    public static List<Box> boxes(CpuEntity cpu,String kind,BlockPos anchor,UUID actor){
        var report=CpuLifecycle.report(cpu,actor);
        if(report==null || !(cpu.getLevel() instanceof ServerLevel world) || !AccessPolicy.allowed(world,anchor,actor))return List.of();
        var p=new Pos(anchor.getX(),anchor.getY(),anchor.getZ());
        if(kind.equals("reservoir") || kind.equals("circuit"))return ReservoirNetwork.location(cpu,actor,kind,anchor);
        if(kind.equals("graphics")){
            var card=report.inspection().cards().get(p);
            if(card==null || !report.graphicsControllers().containsKey(p) || !card.valid())return List.of();
            var node=GraphicsNode.at(world,p);
            return node!=null && node.permitted(actor)?List.of(new Box(block(card.min()),block(card.max()))):List.of();
        }
        boolean installed=switch(kind){
            case "cpu"->anchor.equals(cpu.getBlockPos()) && report.inspection().cpuFault()==null;
            case "power"->report.powerControllers().contains(p);
            case "ram"->report.bankMemoryMb().containsKey(p);
            case "networking"->report.networkControllers().contains(p);
            case "storage"->report.drives().containsKey(p);
            case "communications"->report.communications().containsKey(p);
            default->false;
        };
        if(!installed)return List.of();
        var bounds=report.inspection().assemblyBounds().getOrDefault(p,List.of());
        if(bounds.size()<=1)return bounds.stream().map(b->new Box(block(b.min()),block(b.max()))).toList();
        // A peripheral socket can complete a cuboid or extend one face of its host.
        var cells=new HashSet<BlockPos>();
        for(var bound:bounds)
            for(var cell:BlockPos.betweenClosed(block(bound.min()),block(bound.max())))cells.add(cell.immutable());
        return cover(cells);
    }
    /** Cover occupied blocks with solid cuboids. Called only on Locate for irregular tanks and pipes. */
    public static List<Box> cover(Collection<BlockPos> cells){
        var remaining=new TreeSet<BlockPos>(cells);
        var boxes=new ArrayList<Box>();
        while(!remaining.isEmpty()){
            var start=remaining.first();
            int dx=0,dy=0,dz=0;
            while(remaining.contains(start.offset(dx+1,0,0)))dx++;
            depth:while(true){
                for(int x=0;x<=dx;x++)if(!remaining.contains(start.offset(x,0,dz+1)))break depth;
                dz++;
            }
            height:while(true){
                for(int x=0;x<=dx;x++)for(int z=0;z<=dz;z++)if(!remaining.contains(start.offset(x,dy+1,z)))break height;
                dy++;
            }
            boxes.add(new Box(start,start.offset(dx,dy,dz)));
            for(int y=0;y<=dy;y++)for(int z=0;z<=dz;z++)for(int x=0;x<=dx;x++)remaining.remove(start.offset(x,y,z));
        }
        return List.copyOf(boxes);
    }
    private AssemblyLocation(){}
}
