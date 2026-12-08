package net.sprocketgames.mainframe;

import javax.annotation.Nullable;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.*;
import net.sprocketgames.mainframe.hardware.MachineMenu;
import net.sprocketgames.mainframe.runtime.AccessPolicy;

class DeviceBlock extends Block implements EntityBlock,MachineMenu {
    enum Role { COMPUTER, SENSOR, ACTUATOR, INTERFACE }
    final Role role;

    DeviceBlock(Properties properties, Role role) {
        super(properties);
        this.role = role;
        registerDefaultState(net.sprocketgames.mainframe.hardware.wiring.PortGeometry.defaults(defaultBlockState().setValue(facingProperty(), Direction.NORTH).setValue(BlockStateProperties.LIT,false)));
    }

    protected net.minecraft.world.level.block.state.properties.EnumProperty<Direction> facingProperty() {return BlockStateProperties.FACING;}

    private boolean plate() { return role == Role.SENSOR || role == Role.ACTUATOR; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(facingProperty(),BlockStateProperties.LIT);
            net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(p->builder.add(p));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var support=context.getClickedPos().relative(context.getClickedFace().getOpposite());
        if(plate() && !net.sprocketgames.mainframe.hardware.wiring.LegacySockets.mountable(
                context.getLevel().getBlockState(support),context.getClickedFace()))return null;
        return net.sprocketgames.mainframe.hardware.wiring.PortGeometry.place(defaultBlockState().setValue(BlockStateProperties.FACING, context.getClickedFace()),context);
    }
    @Override protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        if(role==Role.INTERFACE)return net.sprocketgames.mainframe.hardware.wiring.LegacySockets.transferShape(s);
        if(role==Role.COMPUTER)return net.sprocketgames.mainframe.hardware.wiring.LegacySockets.COMPUTER;
        return plate() ? net.sprocketgames.mainframe.hardware.wiring.PortGeometry.plate(s) : Shapes.block();
    }
    @Override protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
        if (!plate()) return true;
        var direction = s.getValue(BlockStateProperties.FACING);
        var support = pos.relative(direction.getOpposite());
        return level.hasChunkAt(support) && !level.getBlockState(support).isAir();
    }
    @Override protected BlockState updateShape(BlockState s, Direction side, BlockState other,
            LevelAccessor level, BlockPos pos, BlockPos neighbor) {
        if (plate() && side == s.getValue(BlockStateProperties.FACING).getOpposite() && other.isAir()) {
            return Blocks.AIR.defaultBlockState();
        }
        return role!=Role.INTERFACE?net.sprocketgames.mainframe.hardware.wiring.PortGeometry.arm(s,side,other):s;
    }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new DeviceEntity(pos, state); }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity entity, ItemStack stack) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof DeviceEntity device) {
            device.placed(entity instanceof Player ? entity.getUUID() : null);
            if (role==Role.COMPUTER) {
                var data=stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                int charge=data==null ? 0 : data.copyTag().getInt("mainframe_starter_fe");
                int credit=data==null?0:data.copyTag().getInt(net.sprocketgames.mainframe.core.StarterPower.WORK_CREDIT_KEY);
                device.power.restore(entity instanceof Player player && player.isCreative() ? net.sprocketgames.mainframe.core.StarterPower.CAPACITY : charge,credit);
                device.setChanged();
            }
        }
    }
    @Override protected void onPlace(BlockState s, Level level, BlockPos p, BlockState old, boolean piston) {
        if (s.getBlock() != old.getBlock()) NetworkRuntime.dirty(level);
    }
    @Override protected void onRemove(BlockState s, Level level, BlockPos p, BlockState next, boolean piston) {
        if (s.getBlock() != next.getBlock()) NetworkRuntime.cut(level, p);
        super.onRemove(s, level, p, next, piston);
    }
    @Override public boolean hasMachineMenu(BlockState state){return role==Role.COMPUTER || role==Role.INTERFACE;}
    @Override public void openMachineMenu(BlockState state,ServerLevel level,BlockPos p,ServerPlayer actor) {
        if(role==Role.INTERFACE){
            net.sprocketgames.mainframe.runtime.PeripheralConfig.openInterface(actor,level,p,null);
            return;
        }
        if (level.getBlockEntity(p) instanceof DeviceEntity device) {
            if (device.canUse(actor)) {
                var saved=actor.getPersistentData();
                var id=device.deviceId();
                boolean showHelp=net.sprocketgames.mainframe.runtime.BasicComputerSync.needsHelp(saved,id);
                int initialReading=ComputerMenu.initialReading(device,actor);
                var initialStatus=ComputerMenu.initialSnapshot(device,actor);
                if(actor.openMenu(new SimpleMenuProvider((menuId, inventory, ignored) -> new ComputerMenu(menuId, inventory, device),
                        Component.translatable("block.mainframe.basic_computer")),buf->{buf.writeBoolean(showHelp);buf.writeVarInt(device.rule.settings.input().ordinal());buf.writeInt(initialReading);buf.writeBoolean(initialStatus!=null);if(initialStatus!=null)net.sprocketgames.mainframe.runtime.BasicComputerSync.Snapshot.CODEC.encode(buf,initialStatus);}).isPresent() && showHelp)
                    net.sprocketgames.mainframe.runtime.BasicComputerSync.markHelpSeen(saved,id);
            } else net.sprocketgames.mainframe.runtime.PlayerFeedback.actionBar(actor,"gui.mainframe.denied");
        }
    }
    @Override protected boolean isSignalSource(BlockState state) { return role == Role.ACTUATOR; }
    @Override protected int getSignal(BlockState s, BlockGetter level, BlockPos pos, Direction face) {
        if(role!=Role.ACTUATOR || face!=s.getValue(BlockStateProperties.FACING))return 0;
        BlockEntity entity;
        if(level instanceof ServerLevel server){
            entity=net.sprocketgames.mainframe.runtime.LoadedWorld.blockEntity(server,pos);
        }else entity=level.getBlockEntity(pos);
        return entity instanceof DeviceEntity device ? device.inspectionSignal() : 0;
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof DeviceEntity device) {
            if(role==Role.ACTUATOR){device.supervise();net.sprocketgames.mainframe.runtime.PeripheralIndicator.show(device,device.output());}
            else if(role==Role.SENSOR)net.sprocketgames.mainframe.runtime.PeripheralIndicator.tickSensor(device,level);
        }
    }
}
