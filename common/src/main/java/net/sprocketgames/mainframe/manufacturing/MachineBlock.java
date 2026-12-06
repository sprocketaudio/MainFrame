package net.sprocketgames.mainframe.manufacturing;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.Direction;

public class MachineBlock extends Block implements EntityBlock {
    public final boolean furnace;
    final boolean extractor;
    public MachineBlock(Properties properties,boolean furnace){
        this(properties,furnace,false);
    }
    public MachineBlock(Properties properties,boolean furnace,boolean extractor){
        super(properties.noOcclusion());
        this.furnace=furnace || extractor;
        this.extractor=extractor;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH)
                .setValue(BlockStateProperties.LIT,false));
    }
    boolean attachmentHost() { return furnace; }

    boolean supportsAttachment(net.sprocketgames.mainframe.core.AttachmentTopology.Kind kind) {
        return furnace && (kind == (extractor?net.sprocketgames.mainframe.core.AttachmentTopology.Kind.RESONANCE
                :net.sprocketgames.mainframe.core.AttachmentTopology.Kind.THERMAL)
                || kind == net.sprocketgames.mainframe.core.AttachmentTopology.Kind.REAGENT);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(BlockStateProperties.HORIZONTAL_FACING,BlockStateProperties.LIT);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,ctx.getHorizontalDirection().getOpposite());
    }
    @Override protected void tick(BlockState state,net.minecraft.server.level.ServerLevel world,BlockPos pos,net.minecraft.util.RandomSource random){
        if(state.getValue(BlockStateProperties.LIT) && world.getBlockEntity(pos) instanceof MachineEntity machine)
            machine.clearLight(world.getGameTime());
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new NativeMachine(pos,state);}
    @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,net.minecraft.world.entity.player.Player player){
        if(player.isCreative() && level instanceof net.minecraft.server.level.ServerLevel world &&
                world.getBlockEntity(pos) instanceof MachineEntity machine)machine.dropCreativeContents(world);
        return super.playerWillDestroy(level,pos,state,player);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity actor,ItemStack stack){
        super.setPlacedBy(level,pos,state,actor,stack);
        if(!level.isClientSide() && actor!=null && level.getBlockEntity(pos) instanceof MachineEntity machine)
            machine.placed(actor.getUUID(),stack);
    }
}
