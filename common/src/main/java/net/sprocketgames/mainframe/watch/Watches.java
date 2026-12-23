package net.sprocketgames.mainframe.watch;

import com.mojang.serialization.Codec;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Watches {
    public static final int CAPACITY = 32_000;
    static final int INPUT = 256;
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("mainframe");
    private static final DeferredRegister<DataComponentType<?>> TYPES =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, "mainframe");
    static final Supplier<DataComponentType<Integer>> ENERGY = TYPES.register("watch_energy",
            () -> DataComponentType.<Integer>builder().persistent(Codec.intRange(0, CAPACITY))
                    .networkSynchronized(ByteBufCodecs.VAR_INT).build());
    static final Supplier<DataComponentType<String>> PAD=TYPES.register("recall_pad",
            ()->DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
    private static final Supplier<SmartWatch> WATCH = ITEMS.registerItem("smart_watch", SmartWatch::new);

    private Watches() {}

    public static void install(IEventBus bus) {
        Augments.install(bus);
        TYPES.register(bus);
        ITEMS.register(bus);
        bus.addListener(WatchEnergy::register);
    }

    public static Item item() { return WATCH.get(); }
    public static boolean isWatch(ItemStack stack) { return stack.is(item()); }

    public static ItemStack equipped(Player player) {
        if (!player.isAlive() || player.isSpectator()) return ItemStack.EMPTY;
        ItemStack stack = WatchSlot.read(player);
        return isWatch(stack) ? stack : ItemStack.EMPTY;
    }

    public static int battery(ItemStack stack) {
        return isWatch(stack) ? Math.clamp(stack.getOrDefault(ENERGY.get(), 0), 0, CAPACITY) : 0;
    }

    public static boolean consume(ItemStack stack, int amount) {
        if (amount < 0 || !isWatch(stack)) return false;
        int stored = battery(stack);
        if (amount > stored) return false;
        if (amount > 0) stack.set(ENERGY.get(), stored - amount);
        return true;
    }

    public static int charge(ItemStack stack, int amount) {
        if (amount <= 0 || !isWatch(stack)) return 0;
        int stored = battery(stack);
        int accepted = Math.min(amount, CAPACITY - stored);
        if (accepted > 0) stack.set(ENERGY.get(), stored + accepted);
        return accepted;
    }

    private static final class SmartWatch extends Item {
        SmartWatch(Properties properties) { super(properties.stacksTo(1)); }
        @Override public boolean isBarVisible(ItemStack stack) { return true; }
        @Override public int getBarWidth(ItemStack stack) { return Math.round(13f * battery(stack) / CAPACITY); }
        @Override public int getBarColor(ItemStack stack) { return 0x80e0c0; }
    }
}
