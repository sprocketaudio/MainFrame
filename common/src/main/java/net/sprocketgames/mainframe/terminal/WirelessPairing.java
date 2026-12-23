package net.sprocketgames.mainframe.terminal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.sprocketgames.mainframe.hardware.CpuEntity;
import net.sprocketgames.mainframe.hardware.HardwareBlocks;
import net.sprocketgames.mainframe.runtime.AccessPolicy;
import net.sprocketgames.mainframe.runtime.LoadedWorld;
import net.sprocketgames.mainframe.runtime.PlayerFeedback;

/** The item remembers a computer's identity. Each wireless use must recheck access. */
public final class WirelessPairing {
    private WirelessPairing() {}

    static boolean device(ItemStack stack){
        return net.sprocketgames.mainframe.watch.Watches.isWatch(stack) || stack.is(StationPlatform.TABLET.get());
    }
    static void pair(ItemStack device,CpuEntity cpu){
        String pair=StationPlatform.dimension((ServerLevel)cpu.getLevel())+"|"+cpu.getBlockPos().asLong()+"|"+cpu.computerId();
        CustomData.update(DataComponents.CUSTOM_DATA,device,t->t.putString("mainframe_pair",pair));
    }

    public static boolean bound(ItemStack stack) {
        return !StationPlatform.pairing(stack).isEmpty();
    }

    public static CpuEntity paired(ServerPlayer player,ItemStack stack) {
        String raw=StationPlatform.pairing(stack);
        if(raw.isEmpty() || raw.length()>384)return null;
        String[] parts=raw.split("\\|",-1);
        if(parts.length!=3)return null;
        long packed;
        try {packed=Long.parseLong(parts[1]);} catch(NumberFormatException ex){return null;}
        var pos=BlockPos.of(packed);
        for(ServerLevel level:((ServerLevel)player.level()).getServer().getAllLevels()){
            if(StationPlatform.dimension(level).equals(parts[0]) && LoadedWorld.blockEntity(level,pos) instanceof CpuEntity cpu
                    && cpu.computerId().toString().equals(parts[2]))return cpu;
        }
        return null;
    }
}
