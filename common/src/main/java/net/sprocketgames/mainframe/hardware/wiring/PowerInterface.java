package net.sprocketgames.mainframe.hardware.wiring;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;

public final class PowerInterface extends Block implements EntityBlock {
    static final BooleanProperty IMPORT=BooleanProperty.create("importing");

    PowerInterface(Properties properties){
        super(properties);
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH).setValue(IMPORT,false));
    }
    static Direction socket(BlockState state){return state.getValue(BlockStateProperties.FACING);}

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(BlockStateProperties.FACING,IMPORT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context){
        return defaultBlockState().setValue(BlockStateProperties.FACING,context.getNearestLookingDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation){
        return state.setValue(BlockStateProperties.FACING,rotation.rotate(socket(state)));
    }
    @Override public BlockState mirror(BlockState state,Mirror mirror){
        return state.setValue(BlockStateProperties.FACING,mirror.mirror(socket(state)));
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new NativePowerInterface(pos,state);}
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        super.setPlacedBy(level,pos,state,placer,stack);
        if(placer!=null && level.getBlockEntity(pos) instanceof Buffer buffer){
            buffer.owner=placer.getUUID();
            buffer.setChanged();
        }
    }
    @Override protected void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random){
        if(world.getBlockEntity(pos) instanceof Buffer buffer)buffer.send(world);
    }

    public abstract static class Buffer extends BlockEntity {
        public int[] charge(UUID viewer){
            return AccessPolicy.canUse(owner,viewer)?new int[]{stored,CAPACITY}:null;
        }
        static final int CAPACITY=16384;
        int stored;
        UUID owner;
        boolean transferring;

        Buffer(BlockPos pos,BlockState state){super(WireRegistration.INTERFACES.get(),pos,state);}
        boolean importing(){return getBlockState().getValue(IMPORT);}
        boolean available(){
            return !transferring && !isRemoved() && level instanceof ServerLevel world
                    && world.getServer().isSameThread() && LoadedWorld.loaded(world,worldPosition)
                    && world.getBlockEntity(worldPosition)==this;
        }
        @Override public void onLoad(){super.onLoad();wake();}
        void wake(){
            if(stored>0 && level instanceof ServerLevel world && !isRemoved())
                world.scheduleTick(worldPosition,getBlockState().getBlock(),1);
        }
        void changed(){setChanged();wake();}

        // Only the red lead may fill the export buffer. External faces can draw from it
        // even when a neighbouring cable waits for extraction instead of accepting a push.
        int offer(int amount,boolean wired){
            return available() && importing()!=wired ? Math.clamp(amount,0,CAPACITY-stored):0;
        }
        int take(int amount){
            return available() && !importing()?Math.clamp(amount,0,stored):0;
        }
        abstract int push(ServerLevel world,BlockPos pos,Direction side,boolean wired);
        void send(ServerLevel world){
            if(stored==0 || !available())return;
            var socket=socket(getBlockState());
            transferring=true;
            try{
                if(importing()){
                    PowerSockets.deliver(world,worldPosition,socket,(pos,side)->push(world,pos,side,true));
                }else{
                    var sides=Direction.values();
                    int first=Math.floorMod(world.getGameTime(),sides.length);
                    for(int i=0;i<sides.length && stored>0;i++){
                        var side=sides[(first+i)%sides.length];
                        if(side==socket)continue;
                        var target=worldPosition.relative(side);
                        if(AccessPolicy.automationAllowed(world,target,owner))push(world,target,side.getOpposite(),false);
                    }
                }
            }finally{
                transferring=false;
                wake();
            }
        }
    }
}
