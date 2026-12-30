package net.sprocketgames.mainframe.hardware.power;

import net.sprocketgames.mainframe.hardware.ModelShapes;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.sprocketgames.mainframe.hardware.FloorPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.sprocketgames.mainframe.hardware.CpuInspection;
import net.sprocketgames.mainframe.hardware.MachineMenu;
import net.sprocketgames.mainframe.hardware.HardwarePanels;

public class ThermalStationBlock extends Block implements EntityBlock,MachineMenu {
    enum Kind { CHAMBER, FUEL, FLUID_INPUT, FLUID_OUTPUT, ARRAY, CELL, OUTPUT, WATER_FEED }
    static final net.minecraft.world.level.block.state.properties.IntegerProperty GAUGE=
            net.minecraft.world.level.block.state.properties.IntegerProperty.create("gauge",0,12);
    protected boolean hasGauge(){return false;}
    final Kind kind;
    ThermalStationBlock(Properties properties,Kind kind){
        super(kind==Kind.CELL?properties.noOcclusion():properties.noOcclusion().lightLevel(
                state->state.getValue(BlockStateProperties.LIT)?(kind==Kind.ARRAY?2:9):0));
        this.kind=kind;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH)
                .setValue(BlockStateProperties.LIT,false).setValue(HardwarePanels.JOINS,0));
    }
    static boolean is(BlockState state,Kind kind){return state.getBlock() instanceof ThermalStationBlock b && b.kind==kind;}
    public static boolean fluidFace(BlockState state,Direction outward){
        return (is(state,Kind.FLUID_INPUT) || is(state,Kind.FLUID_OUTPUT))
                && state.getValue(BlockStateProperties.FACING)==outward;
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        if(hasGauge())builder.add(GAUGE);
        builder.add(BlockStateProperties.FACING,BlockStateProperties.LIT,HardwarePanels.JOINS);
    }
    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (kind) {
            case CELL, ARRAY, OUTPUT -> ModelShapes.outline(state);
            default -> super.getShape(state, level, pos, context);
        };
    }
    @Override protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (kind) {
            case CELL, ARRAY, OUTPUT -> ModelShapes.of(state);
            default -> super.getCollisionShape(state, level, pos, context);
        };
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext placement){
        var front=switch(kind){
            case CHAMBER -> placement.getHorizontalDirection().getOpposite();
            // The electrical socket is on the rear, opposite the stored front.
            case OUTPUT -> placement.isSecondaryUseActive()?placement.getClickedFace().getOpposite()
                    :FloorPlacement.facing(placement).getOpposite();
            default -> FloorPlacement.facing(placement);
        };
        var state=defaultBlockState().setValue(BlockStateProperties.FACING,front);
        if(kind==Kind.CELL || kind==Kind.ARRAY || kind==Kind.OUTPUT){
            var level=placement.getLevel();
            if(!ThermalStations.allowsPlacement(placement.getClickedPos(),state,
                    pos->level.hasChunkAt(pos)?level.getBlockState(pos):null))return null;
        }
        return state;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){
        return kind==Kind.CELL?null:new NativeThermalStation(pos,state);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack item){
        if(placer instanceof Player player && level.getBlockEntity(pos) instanceof ThermalStationNode node){
            node.owner=player.getUUID();node.setChanged();
            if(level instanceof ServerLevel world)ReservoirNetwork.topologyChanged(world);
        }
    }
    @Override public boolean hasMachineMenu(BlockState state){return kind==Kind.CHAMBER || kind==Kind.ARRAY || kind==Kind.FUEL;}
    @Override public void openMachineMenu(BlockState state,ServerLevel world,BlockPos pos,ServerPlayer player){
        if(!(world.getBlockEntity(pos) instanceof ThermalStationNode node))return;
        if(!node.permitted(player.getUUID())){
            net.sprocketgames.mainframe.runtime.PlayerFeedback.accessDenied(player);
            return;
        }
        if(kind==Kind.FUEL){
            player.openMenu(new net.minecraft.world.SimpleMenuProvider(
                    (id,inventory,actor)->new BoilerMenu(id,inventory,node),getName()));
            return;
        }
        CpuInspection.openEquipment(player,world,pos);
    }
}
