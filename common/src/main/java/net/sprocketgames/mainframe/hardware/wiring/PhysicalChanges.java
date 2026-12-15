package net.sprocketgames.mainframe.hardware.wiring;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/** State-change notification also covers edits made with neighbor updates suppressed. */
public final class PhysicalChanges {
    @FunctionalInterface public interface Change { void accept(ServerLevel level,BlockPos pos,BlockState state); }
    private static final Map<ServerLevel,WireMap> observed=new IdentityHashMap<>();
    private static final List<Change> listeners=new ArrayList<>();
    private PhysicalChanges(){}
    public static void listen(Change listener) { listeners.add(listener); }
    static void loaded(ServerLevel level,ChunkAccess chunk) {
        var map=observed.computeIfAbsent(level,NativeWireData::at);
        map.proofs.loaded(chunk);
        Wiring.loaded(level,chunk,map);
        net.sprocketgames.mainframe.hardware.HardwareBlocks.loadedTraces(level,chunk);
    }
    static void unloaded(ServerLevel level){observed.remove(level);}
    static void stopped(){observed.clear();}
    public static void changed(ServerLevel level,BlockPos p,BlockState prior,BlockState state) {
        if(!level.getServer().isSameThread())return;
        net.sprocketgames.mainframe.hardware.HardwarePanels.stateChanged(level,p,prior,state);
        net.sprocketgames.mainframe.hardware.HardwareBlocks.placedTrace(level,p,prior,state);
        net.sprocketgames.mainframe.hardware.display.GraphicsNode.changed(level,p,prior,state);
        net.sprocketgames.mainframe.hardware.power.SupplyNetwork.changed(level,p,prior,state);
        net.sprocketgames.mainframe.hardware.power.ReservoirNetwork.changed(level,p,prior,state);
        net.sprocketgames.mainframe.hardware.CpuLifecycle.changed(level,p,prior,state);
        var map=observed.get(level);
        if(map!=null) {
            if(prior.getBlock()!=state.getBlock())CableFittings.changed(level,p,prior,state,map);
            map.proofs.stateChanged(p,state);
            if(prior.getBlock()!=state.getBlock() && prior.getBlock() instanceof JackFixtureBlock)
                Wiring.endpointReplaced(level,p,map);
            Wiring.hostChanged(level,p,state,map);
        }
        for(var listener:listeners)listener.accept(level,p,state);
    }
}
