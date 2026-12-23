package net.sprocketgames.mainframe.watch;

import com.mojang.logging.LogUtils;
import java.util.Optional;
import java.util.function.Function;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Resolve one active equipment slot. Never use cosmetic slots or a second watch in hand. */
final class WatchSlot {
    private static volatile Function<Player, ItemStack> lookup = initialise();

    static ItemStack read(Player player) { return lookup.apply(player); }

    private static Function<Player, ItemStack> initialise() {
        if (!ModList.get().isLoaded("curios")) return Player::getOffhandItem;
        try {
            var inventory = Class.forName("top.theillusivec4.curios.api.CuriosApi")
                    .getMethod("getCuriosInventory", LivingEntity.class);
            var find = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler")
                    .getMethod("findCurio", String.class, int.class);
            var stack = Class.forName("top.theillusivec4.curios.api.SlotResult").getMethod("stack");
            return player -> {
                try {
                    var holder = (Optional<?>) inventory.invoke(null, player);
                    if (holder.isEmpty()) return ItemStack.EMPTY;
                    var slot = (Optional<?>) find.invoke(holder.get(), "watch", 0);
                    return slot.isPresent() ? (ItemStack) stack.invoke(slot.get()) : ItemStack.EMPTY;
                } catch (ReflectiveOperationException | LinkageError e) {
                    lookup = unused -> ItemStack.EMPTY;
                    LogUtils.getLogger().warn("Unable to read the Curios Watch slot", e);
                    return ItemStack.EMPTY;
                }
            };
        } catch (ReflectiveOperationException | LinkageError e) {
            LogUtils.getLogger().warn("Curios Watch slot API unavailable", e);
            return unused -> ItemStack.EMPTY;
        }
    }
}
