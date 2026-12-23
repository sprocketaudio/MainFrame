package net.sprocketgames.mainframe.hardware.charge;

import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;
import net.sprocketgames.mainframe.hardware.*;

class ChargingBlock extends Block implements EntityBlock, MachineMenu {
    static final IntegerProperty ACTIVITY=IntegerProperty.create("activity",0,2);
    private static final Property<Direction> FRONT=BlockStateProperties.HORIZONTAL_FACING;
    ChargingBlock(Properties properties){
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FRONT,Direction.NORTH).setValue(ACTIVITY,0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){builder.add(FRONT,ACTIVITY);}
    @Override public BlockState getStateForPlacement(BlockPlaceContext context){
        return defaultBlockState().setValue(FRONT,context.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation){return state.setValue(FRONT,rotation.rotate(state.getValue(FRONT)));}
    @Override public BlockState mirror(BlockState state,Mirror mirror){return state.setValue(FRONT,mirror.mirror(state.getValue(FRONT)));}
    @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx){return ModelShapes.of(state);}
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new NativeStation(pos,state);}
    @Override public void setPlacedBy(Level world,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        super.setPlacedBy(world,pos,state,placer,stack);
        if(placer!=null && world.getBlockEntity(pos) instanceof ChargingStation station)station.placed(placer.getUUID());
    }
    @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level world,BlockState state,BlockEntityType<T> type){
        return world instanceof ServerLevel server && type==ChargingStation.TYPE.get()
                ? (l,p,s,entity)->((ChargingStation)entity).tick(server):null;
    }
    @Override public void openMachineMenu(BlockState state,ServerLevel world,BlockPos pos,ServerPlayer player){
        ChargingMenu.open(world,pos,player);
    }
    @Override public void animateTick(BlockState state,Level world,BlockPos pos,RandomSource random){
        if(state.getValue(ACTIVITY)!=2 || random.nextInt(10)!=0)return;
        double a=random.nextDouble()*Math.PI*2;
        world.addParticle(ParticleTypes.ELECTRIC_SPARK,pos.getX()+.5+.27*Math.cos(a),pos.getY()+.86,
                pos.getZ()+.5+.27*Math.sin(a),0,.015,0);
    }
}
