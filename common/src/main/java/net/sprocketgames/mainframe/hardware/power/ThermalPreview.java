package net.sprocketgames.mainframe.hardware.power;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.hardware.HardwarePanels;
import net.sprocketgames.mainframe.hardware.power.ThermalStationBlock.Kind;

/** Apply the same panel masks to the visible portion of a validated guide. */
public final class ThermalPreview {
    private ThermalPreview(){}

    public static void connect(Map<BlockPos,BlockState> states,int layer){
        var shell=new HashMap<BlockPos,Integer>();
        states.forEach((pos,state)->{
            if(ThermalStationBlock.is(state,Kind.CHAMBER))
                ThermalStations.boilerPanels(pos.relative(state.getValue(BlockStateProperties.FACING).getOpposite()),shell);
        });
        states.replaceAll((pos,state)->{
            if(state.getBlock() instanceof ReservoirBlock)
                return ReservoirBlock.panels(state,pos,p->states.containsKey(p) && states.get(p).getBlock() instanceof ReservoirBlock);
            if(shell.containsKey(pos) && state.hasProperty(HardwarePanels.JOINS)){
                int mask=shell.get(pos);
                if(pos.getY()==layer)mask&=~(1<<Direction.UP.ordinal());
                return state.setValue(HardwarePanels.JOINS,mask+1);
            }
            if(ThermalStationBlock.is(state,Kind.CELL) || ThermalStationBlock.is(state,Kind.OUTPUT)
                    || ThermalStationBlock.is(state,Kind.ARRAY))
                return state.setValue(HardwarePanels.JOINS,ThermalStations.arrayMask(pos,states::get)+1);
            return state;
        });
    }
}
