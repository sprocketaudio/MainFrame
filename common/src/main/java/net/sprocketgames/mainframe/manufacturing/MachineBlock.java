package net.sprocketgames.mainframe.manufacturing;

import net.sprocketgames.mainframe.hardware.ModelShapes;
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
    final MachineKind kind;
    public MachineBlock(Properties properties,boolean furnace){
        this(properties,furnace,false);
    }
    public MachineBlock(Properties properties,boolean furnace,boolean extractor){
        this(properties,extractor?MachineKind.EXTRACTOR:furnace?MachineKind.FURNACE:MachineKind.SYNTHESISER);
    }
    public MachineBlock(Properties properties,MachineKind kind){
        super(properties.noOcclusion());
        this.kind=kind;
        this.furnace=kind.recovery();
        this.extractor=kind==MachineKind.EXTRACTOR;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH)
                .setValue(BlockStateProperties.LIT,false));
    }
    boolean attachmentHost() { return furnace || kind.synthesis(); }

    boolean supportsAttachment(net.sprocketgames.mainframe.core.AttachmentTopology.Kind kind) {
        if(this.kind==MachineKind.BIO_SYNTHESISER)return kind==net.sprocketgames.mainframe.core.AttachmentTopology.Kind.COMPRESSION
                || kind==net.sprocketgames.mainframe.core.AttachmentTopology.Kind.FIELD;
        if(this.kind==MachineKind.SYNTHESISER)return kind!=net.sprocketgames.mainframe.core.AttachmentTopology.Kind.HOST
                && kind!=net.sprocketgames.mainframe.core.AttachmentTopology.Kind.CONNECTOR
                && kind!=net.sprocketgames.mainframe.core.AttachmentTopology.Kind.REAGENT;
        return furnace && (kind == (extractor?net.sprocketgames.mainframe.core.AttachmentTopology.Kind.RESONANCE
                :net.sprocketgames.mainframe.core.AttachmentTopology.Kind.THERMAL)
                || kind == net.sprocketgames.mainframe.core.AttachmentTopology.Kind.REAGENT);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder){
        builder.add(BlockStateProperties.HORIZONTAL_FACING,BlockStateProperties.LIT);
    }
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getShape(BlockState state,
            net.minecraft.world.level.BlockGetter level,BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context){
        if(extractor)return ModelShapes.stationaryOutline(state);
        return kind.fabrication()?FabricationShapes.outline(kind,state.getValue(BlockStateProperties.HORIZONTAL_FACING)):
                ModelShapes.of(state);
    }
    @Override protected net.minecraft.world.phys.shapes.VoxelShape getCollisionShape(BlockState state,
            net.minecraft.world.level.BlockGetter level,BlockPos pos,net.minecraft.world.phys.shapes.CollisionContext context){
        return kind.fabrication()?FabricationShapes.shape(kind,state.getValue(BlockStateProperties.HORIZONTAL_FACING)):
                ModelShapes.of(state);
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
