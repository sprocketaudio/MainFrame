package net.sprocketgames.mainframe.hardware.display;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.core.HardwareSurvey.Part;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.hardware.wiring.CableRoutes;

/** A graph step checks a bounded set of physical faces and concealed colours. Rectangular screens use the same work budget. */
final class DisplayScan {
    private final DisplaySystem.Gpu gpu;
    private final ArrayDeque<BlockPos> wire = new ArrayDeque<>();
    private final Set<BlockPos> visited = new HashSet<>();
    private final java.util.Map<BlockPos,Integer> copperDistance = new java.util.HashMap<>();
    private final Set<BlockPos> tiles = new HashSet<>();
    final List<DisplaySystem.Device> found = new ArrayList<>();
    private Rectangle panel;
    boolean valid = true, done;
    String status = "ready";

    DisplayScan(DisplaySystem.Gpu gpu) { this.gpu=gpu; gpu.sockets.keySet().forEach(p -> enqueue(p,0)); }
    private void enqueue(BlockPos p,int distance) {
        if (visited.add(p)) { copperDistance.put(p,distance); wire.addLast(p); }
    }
    private BlockState state(BlockPos p) {
        gpu.observe(p);
        if (!gpu.level.hasChunkAt(p) || !AccessPolicy.automationAllowed(gpu.level,p,gpu.cpu.ownerId())) return null;
        return gpu.level.getBlockState(p);
    }
    private void claimPath(BlockPos p) {
        gpu.routeChunks.putIfAbsent(new DisplaySystem.Chunk(gpu.level,p),p);
    }
    private void fail(String reason) { valid=false; done=true; status=reason; }
    int advance(int budget) {
        int used=0;
        while (!done && used < budget) {
            used++;
            if (gpu.observed.size() > 32768) { fail("too_large"); break; }
            if (panel != null) { if (panel.step()) panel=null; }
            else if (wire.isEmpty()) done=true;
            else visit(wire.removeFirst());
        }
        return Math.max(1,used);
    }
    private boolean ownedPanel(BlockPos pos) {
        if (!(gpu.level.getBlockEntity(pos) instanceof PanelEntity tile) || tile.owner == null) {
            fail("panel_data");
            return false;
        }
        return AccessPolicy.teammate(tile.owner,gpu.cpu.ownerId());
    }
    private void visit(BlockPos p) {
        var s=state(p);
        if (s == null || !DisplaySystem.connects(s)) return;
        claimPath(p);
        if (HardwareBlocks.isTerminal(s.getBlock())) {
            if (gpu.level.getBlockEntity(p) instanceof CpuEntity terminal && AccessPolicy.teammate(terminal.ownerId(),gpu.cpu.ownerId()))
                found.add(new DisplaySystem.Device(p,0,0,List.of(p)));
            return;
        }
        if (s.is(DisplayRegistration.PANEL.get())) {
            if (!tiles.contains(p) && ownedPanel(p))
                panel = new Rectangle(p,s.getValue(BlockStateProperties.FACING));
            return;
        }
        boolean socket = HardwareBlocks.part(s) == Part.GRAPHICS_OUTPUT;
        if (socket && !gpu.sockets.containsKey(p)) { fail("conflict"); return; }
        boolean cable=s.is(DisplayRegistration.CABLE.get()) || CableRoutes.displaySocket(s);
        int distance=cable?copperDistance.get(p)+8:0;
        if(distance>1024){fail("range");return;}
        int links=0;
        for (int face=0;face<CableRoutes.portCount(s,CableRoutes.Domain.DISPLAY);face++) {
            if (socket && (gpu.sockets.get(p) & (1 << face)) == 0) continue;
            var link=CableRoutes.link(gpu.level,p,face,gpu.cpu.ownerId(),CableRoutes.Domain.DISPLAY,gpu::observe);
            if(link==null)continue;
            if(link.status()!=net.sprocketgames.mainframe.runtime.WiredNetwork.Status.READY){
                fail(link.status()==net.sprocketgames.mainframe.runtime.WiredNetwork.Status.BRANCHED?"branch":"disconnected"); return;
            }
            if(link.special()){
                gpu.links.add(link);
                for(var point:link.path()){gpu.observe(point);claimPath(point);}
            }
            var n=link.destination();
            var target=state(n);
            if (target == null || !DisplaySystem.connects(target)) continue;
            if (socket && HardwareBlocks.part(target) == Part.GRAPHICS_OUTPUT && !link.special()) continue;
            links++;
            if(!visited.contains(n) && distance+link.copperUnits()>1024){fail("range");return;}
            enqueue(n,distance+link.copperUnits());
        }
        if (cable && links > 2) {
            // Finish the bounded scan so a terminal on either leg can explain the fault.
            valid=false;
            status="branch";
        }
    }

    private final class Rectangle {
        final BlockPos first;
        final Direction normal,right,up;
        final ArrayDeque<BlockPos> pending = new ArrayDeque<>();
        final List<BlockPos> members = new ArrayList<>();
        int xMin, xMax, yMin, yMax;

        Rectangle(BlockPos first, Direction face) {
            this.first=first; normal=face; right=DisplayPanelBlock.horizontal(face); up=DisplayPanelBlock.vertical(face);
            tiles.add(first); pending.add(first);
        }
        boolean step() {
            if (pending.isEmpty()) {
                int w=xMax-xMin+1,h=yMax-yMin+1;
                if (w*h != members.size()) { fail("rectangle"); return true; }
                found.add(new DisplaySystem.Device(first.relative(right,xMin).relative(up,yMax),w,h,List.copyOf(members)));
                return true;
            }
            var p=pending.removeFirst();
            int x=coordinate(p,right), y=coordinate(p,up);
            xMin=Math.min(xMin,x); xMax=Math.max(xMax,x);
            yMin=Math.min(yMin,y); yMax=Math.max(yMax,y);
            if (xMax-xMin>=8 || yMax-yMin>=8) { fail("rectangle"); return true; }
            members.add(p); claimPath(p);
            for (var direction : List.of(right, right.getOpposite(), up, up.getOpposite())) {
                var n=p.relative(direction);
                if (tiles.contains(n)) continue;
                var s=state(n);
                if (s != null && s.is(DisplayRegistration.PANEL.get()) && s.getValue(BlockStateProperties.FACING) == normal
                        && ownedPanel(n)) {
                    tiles.add(n); pending.addLast(n);
                }
            }
            return false;
        }
        int coordinate(BlockPos pos,Direction axis) {
            return (pos.getX()-first.getX())*axis.getStepX() + (pos.getY()-first.getY())*axis.getStepY()
                    + (pos.getZ()-first.getZ())*axis.getStepZ();
        }
    }
}
