package net.sprocketgames.mainframe.hardware.power;

import net.sprocketgames.mainframe.hardware.FloorPlacement;
import net.minecraft.core.*;
import net.sprocketgames.mainframe.hardware.CpuInspection;
import net.sprocketgames.mainframe.hardware.MachineMenu;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

public class ReservoirBlock extends net.sprocketgames.mainframe.hardware.ConnectedPart implements EntityBlock,MachineMenu {
    enum Role { SECTION, GLASS, INPUT, SUPPLY, RETURN }
    final Role role;
    ReservoirBlock(Properties properties,Role role){
        super(properties);
        this.role=role;
        if(role!=Role.GLASS && role!=Role.SECTION){
            var state=defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH);
            for(var join:Glass.JOIN)state=state.setValue(join,false);
            registerDefaultState(state);
        }
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(BlockStateProperties.FACING).add(Glass.JOIN);}
    @Override protected BlockState initial(BlockPlaceContext ctx){return defaultBlockState().setValue(BlockStateProperties.FACING,FloorPlacement.facing(ctx));}
    @Override protected BlockState connect(BlockState s,Direction d,BlockState n,net.minecraft.world.level.BlockGetter level,BlockPos p){return s;}
    static BlockState panels(BlockState state,BlockPos pos,java.util.function.Predicate<BlockPos> member){
        for(var face:Direction.values())state=state.setValue(Glass.JOIN[face.ordinal()],member.test(pos.relative(face)));
        return state;
    }

    static class Glass extends ReservoirBlock {
        static final net.minecraft.world.level.block.state.properties.IntegerProperty LEVEL=net.minecraft.world.level.block.state.properties.IntegerProperty.create("level",0,34);
        static final net.minecraft.world.level.block.state.properties.BooleanProperty[] JOIN=java.util.Arrays.stream(Direction.values())
                .map(d->net.minecraft.world.level.block.state.properties.BooleanProperty.create(d.getSerializedName())).toArray(net.minecraft.world.level.block.state.properties.BooleanProperty[]::new);
        Glass(Properties p){this(p,Role.GLASS);}
        @Override protected float getShadeBrightness(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
            return role == Role.GLASS ? 1.0F : super.getShadeBrightness(state, level, pos);
        }
        Glass(Properties p,Role role){super(p,role);var s=defaultBlockState().setValue(LEVEL,0);for(var j:JOIN)s=s.setValue(j,false);registerDefaultState(s);}
        @Override protected BlockState initial(BlockPlaceContext ctx){return defaultBlockState();}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(JOIN).add(LEVEL);}
    }
    public static boolean circulationFace(BlockState state,Direction outward){
        return state.getBlock() instanceof ReservoirBlock r && (r.role==Role.SUPPLY || r.role==Role.RETURN) && state.getValue(BlockStateProperties.FACING)==outward;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new NativeReservoir(pos,state);}
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack item){
        super.setPlacedBy(level,pos,state,placer,item);
        if(level instanceof ServerLevel && level.getBlockEntity(pos) instanceof ReservoirNode node && placer instanceof Player player){
            node.owner=player.getUUID();node.setChanged();ReservoirNetwork.ownerAssigned(node);
        }
    }

    @Override public boolean hasMachineMenu(BlockState state){return role==Role.SUPPLY || role==Role.RETURN;}
    @Override public void openMachineMenu(BlockState state,ServerLevel world,BlockPos pos,ServerPlayer sender){
        if(!hasMachineMenu(state) || !(world.getBlockEntity(pos) instanceof ReservoirNode node))return;
        if(!AccessPolicy.canUse(node.owner,sender.getUUID()) || !AccessPolicy.allowed(world,pos,sender.getUUID())){
            net.sprocketgames.mainframe.runtime.PlayerFeedback.accessDenied(sender);
            return;
        }
        CpuInspection.openEquipment(sender,world,pos);
    }
}
