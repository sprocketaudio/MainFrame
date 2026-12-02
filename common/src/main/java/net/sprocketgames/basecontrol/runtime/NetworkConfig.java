package net.sprocketgames.basecontrol.runtime;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.sprocketgames.basecontrol.core.AddressBook;

public final class NetworkConfig {
    private static final ModConfigSpec SPEC;
    static final ModConfigSpec.IntValue ADDRESSES;
    private static final ControlRoomLimits.Settings CONTROL_ROOM;
    static {
        var builder = new ModConfigSpec.Builder();
        ADDRESSES = builder.comment("Maximum number of devices a computer can have on its network.")
                .defineInRange("networkAddresses", 128, 1, AddressBook.MAXIMUM);
        CONTROL_ROOM = new ControlRoomLimits.Settings(builder);
        SPEC = builder.build();
    }
    private NetworkConfig() {}
    public static int addressLimit() { return ADDRESSES.get(); }
    public static ControlRoomLimits controlRoom() { return CONTROL_ROOM.read(); }
    public static void register(ModContainer mod) { mod.registerConfig(ModConfig.Type.SERVER, SPEC); }
}
