package net.sprocketgames.mainframe.hardware.power;

import net.minecraft.core.*;
import net.minecraft.ChatFormatting;
import net.sprocketgames.mainframe.hardware.HardwareReadout;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

public class ReservoirBlock extends net.sprocketgames.mainframe.hardware.ConnectedPart implements EntityBlock {
    enum Role { SECTION, GLASS, INPUT, SUPPLY, RETURN, OUTPUT }
    final Role role;
    ReservoirBlock(Properties properties,Role role){
        super(properties);
        this.role=role;
        if(role!=Role.GLASS && role!=Role.SECTION)registerDefaultState(defaultBlockState().setValue(BlockStateProperties.FACING,Direction.NORTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(BlockStateProperties.FACING);}
    @Override protected BlockState initial(BlockPlaceContext ctx){return defaultBlockState().setValue(BlockStateProperties.FACING,ctx.getClickedFace());}
    @Override protected BlockState connect(BlockState s,Direction d,BlockState n,net.minecraft.world.level.BlockGetter level,BlockPos p){return s;}
    static class Glass extends ReservoirBlock {
        static final net.minecraft.world.level.block.state.properties.IntegerProperty LEVEL=net.minecraft.world.level.block.state.properties.IntegerProperty.create("level",0,17);
        static final net.minecraft.world.level.block.state.properties.BooleanProperty[] JOIN=java.util.Arrays.stream(Direction.values())
                .map(d->net.minecraft.world.level.block.state.properties.BooleanProperty.create(d.getSerializedName())).toArray(net.minecraft.world.level.block.state.properties.BooleanProperty[]::new);
        Glass(Properties p){this(p,Role.GLASS);}
        @Override protected float getShadeBrightness(BlockState state, net.minecraft.world.level.BlockGetter level, BlockPos pos) {
            return role == Role.GLASS ? 1.0F : super.getShadeBrightness(state, level, pos);
        }
        Glass(Properties p,Role role){super(p,role);var s=defaultBlockState().setValue(LEVEL,0);for(var j:JOIN)s=s.setValue(j,false);registerDefaultState(s);}
        @Override protected BlockState initial(BlockPlaceContext ctx){return defaultBlockState();}
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(JOIN).add(LEVEL);}
        @Override protected BlockState connect(BlockState s,Direction d,BlockState n,net.minecraft.world.level.BlockGetter level,BlockPos p){
            return s.setValue(JOIN[d.ordinal()],n.getBlock() instanceof ReservoirBlock);
        }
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
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit){
        if(net.sprocketgames.mainframe.hardware.HardwareBlocks.holdingBlock(player))return InteractionResult.PASS;
        if (player instanceof net.minecraft.server.level.ServerPlayer sender && level instanceof ServerLevel world
                && level.getBlockEntity(pos) instanceof ReservoirNode node && AccessPolicy.teammate(node.owner, sender.getUUID())
                && AccessPolicy.allowed(world, pos, sender.getUUID())) {
            var data = ReservoirNetwork.inspect(world, pos, sender.getUUID());
            var report = new HardwareReadout(Component.translatable("block.mainframe.coolant_reservoir"));
            if (data.length != 7) {
                report.line(HardwareReadout.status("mainframe.cooling.status.0", ChatFormatting.YELLOW));
                report.line(HardwareReadout.detail("mainframe.reservoir.incomplete"));
            } else {
                report.line(HardwareReadout.detail("mainframe.cooling.inventory", data[1], data[2]));
                if (data[1] > 0) report.line(HardwareReadout.detail("mainframe.cooling.temperature",
                        String.format(java.util.Locale.ROOT, "%.1f", data[3] / 1000.0)));
                if (data[4] > 0) report.line(HardwareReadout.status("mainframe.cooling.active", ChatFormatting.GREEN, data[4]));
                else if (data[1] < data[5]) report.line(HardwareReadout.status("mainframe.cooling.low", ChatFormatting.YELLOW));
                else report.line(HardwareReadout.detail("mainframe.cooling.idle"));
                report.line(HardwareReadout.detail("mainframe.cooling.reserve", data[5]));
                report.line(HardwareReadout.detail("mainframe.cooling.export", data[6]));
            }
            report.send(sender);
        }
        return InteractionResult.SUCCESS;
    }
}
