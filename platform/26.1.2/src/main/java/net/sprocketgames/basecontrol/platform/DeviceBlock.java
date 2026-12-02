package net.sprocketgames.basecontrol.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.sprocketgames.basecontrol.hardware.HardwareBlocks;

public class DeviceBlock extends Block implements EntityBlock {
    public DeviceBlock(Properties properties) { super(properties); }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeviceEntity(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof DeviceEntity device) {
            device.place(by instanceof ServerPlayer player ? player.getUUID() : null);
            if (state.is(BaseControl.COMPUTER.get())) {
                var data=stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                        net.minecraft.world.item.component.CustomData.EMPTY);
                int defaultCharge=by instanceof Player player && player.isCreative()?net.sprocketgames.basecontrol.core.StarterPower.CAPACITY:0;
                device.starterPower().restore(data.copyTag().getIntOr(DeviceEntity.POWER_KEY,defaultCharge));
                device.setChanged();
            }
        }
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!state.is(BaseControl.COMPUTER.get()) || HardwareBlocks.holdingBlock(player)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server && level.getBlockEntity(pos) instanceof DeviceEntity device
                && device.permits(server.getUUID())) server.openMenu(device);
        return InteractionResult.SUCCESS;
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof DeviceEntity device) {
            if(state.is(BaseControl.SENSOR.get()))net.sprocketgames.basecontrol.runtime.PeripheralIndicator.tickSensor(device,level);
            else device.checkLease();
        }
    }
}
