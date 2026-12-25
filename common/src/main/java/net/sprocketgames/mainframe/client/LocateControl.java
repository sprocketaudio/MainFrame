package net.sprocketgames.mainframe.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Label and troubleshooting tooltip for a world location action. */
public final class LocateControl {
    private LocateControl() {}

    public static Component label() { return Component.translatable("mainframe.station.locate"); }
    public static String coordinates(BlockPos pos) {
        return "X "+pos.getX()+"  Y "+pos.getY()+"  Z "+pos.getZ();
    }
    public static Button describe(Button button, BlockPos pos) {
        button.setTooltip(Tooltip.create(Component.literal(coordinates(pos))));
        return button;
    }
}
