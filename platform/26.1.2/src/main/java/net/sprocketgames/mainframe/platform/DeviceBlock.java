package net.sprocketgames.mainframe.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.sprocketgames.mainframe.hardware.MachineMenu;

public class DeviceBlock extends Block implements EntityBlock,MachineMenu {
    public DeviceBlock(Properties properties) { super(properties); }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DeviceEntity(pos, state);
    }

    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel && level.getBlockEntity(pos) instanceof DeviceEntity device) {
            device.place(by instanceof ServerPlayer player ? player.getUUID() : null);
            if (state.is(Mainframe.COMPUTER.get())) {
                var data=stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                        net.minecraft.world.item.component.CustomData.EMPTY);
                int defaultCharge=by instanceof Player player && player.isCreative()?net.sprocketgames.mainframe.core.StarterPower.CAPACITY:0;
                device.starterPower().restore(data.copyTag().getIntOr(DeviceEntity.POWER_KEY,defaultCharge),
                        data.copyTag().getIntOr(net.sprocketgames.mainframe.core.StarterPower.WORK_CREDIT_KEY,0));
                device.setChanged();
            }
        }
    }

    @Override public boolean hasMachineMenu(BlockState state){return state.is(Mainframe.COMPUTER.get()) || state.is(Mainframe.INTERFACE.get());}
    @Override public void openMachineMenu(BlockState state,ServerLevel level,BlockPos pos,ServerPlayer server) {
        if(state.is(Mainframe.INTERFACE.get())){
            net.sprocketgames.mainframe.runtime.PeripheralConfig.openInterface(server,level,pos,null);
            return;
        }
        if (level.getBlockEntity(pos) instanceof DeviceEntity device
                && device.permits(server.getUUID())){
            var saved=server.getPersistentData();
            var id=device.deviceId();
            boolean showHelp=net.sprocketgames.mainframe.runtime.BasicComputerSync.needsHelp(saved,id);
            var route=ComputerService.route(device);
            int initialReading=ComputerMenu.initialReading(device,server,route);
            var initialStatus=ComputerMenu.initialSnapshot(device,server,route);
            if(server.openMenu(device,buf->{buf.writeBoolean(showHelp);buf.writeVarInt(device.controller.settings.input().ordinal());buf.writeInt(initialReading);buf.writeBoolean(initialStatus!=null);if(initialStatus!=null)net.sprocketgames.mainframe.runtime.BasicComputerSync.Snapshot.CODEC.encode(buf,initialStatus);}).isPresent() && showHelp)
                net.sprocketgames.mainframe.runtime.BasicComputerSync.markHelpSeen(saved,id);
        }
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (level.getBlockEntity(pos) instanceof DeviceEntity device) {
            if(state.is(Mainframe.SENSOR.get()))net.sprocketgames.mainframe.runtime.PeripheralIndicator.tickSensor(device,level);
            else device.checkLease();
        }
    }
}
