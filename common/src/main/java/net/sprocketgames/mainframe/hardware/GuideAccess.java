package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.sprocketgames.mainframe.client.ControlText;

@EventBusSubscriber(modid = "mainframe", value = Dist.CLIENT)
public final class GuideAccess {
    private static final KeyMapping OPEN = TooltipKeys.guideBinding();
    private static Supplier<ItemStack> overlayItem = () -> null;
    private static BooleanSupplier overlayTyping = () -> false;

    private GuideAccess() {}

    public static void register(RegisterKeyMappingsEvent event) {
        event.register(OPEN);
    }

    static BoardLayout forItem(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return "mainframe".equals(id.getNamespace()) ? BoardLayout.forController(id.getPath()) : null;
    }

    static Component shortcutHint(int colour) {
        return (OPEN.isUnbound() ? Component.translatable("mainframe.tooltip.controls.guide_unbound")
                : Component.translatable("mainframe.tooltip.controls.guide", ControlText.bindingName(OPEN)))
                .withColor(colour);
    }

    public static boolean hoveringOverlayItem(){return overlayItem.get()!=null;}

    public static void setItemOverlay(Supplier<ItemStack> hovered, BooleanSupplier typing) {
        overlayItem = hovered;
        overlayTyping = typing;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void keyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (!OPEN.isUnbound() && OPEN.isActiveAndMatches(TooltipKeys.key(event)) && openHovered(event.getScreen(), true)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void mousePressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (OPEN.isActiveAndMatches(InputConstants.Type.MOUSE.getOrCreate(event.getButton())) && openHovered(event.getScreen(), false)) {
            event.setCanceled(true);
        }
    }

    private static boolean openHovered(Screen screen, boolean keyboard) {
        var client = Minecraft.getInstance();
        if (client.player == null || screen != client.screen || screen instanceof BoardGuide) return false;
        if (keyboard && OPEN.getKeyModifier() == KeyModifier.NONE
                && (screen.getFocused() instanceof EditBox || overlayTyping.getAsBoolean())) return false;
        var layout = forItem(hoveredItem(client, screen));
        if (layout == null) return false;
        openReference(layout);
        return true;
    }

    private static ItemStack hoveredItem(Minecraft client, Screen screen) {
        var overlay = overlayItem.get();
        if (overlay != null) return overlay;
        if (!(screen instanceof AbstractContainerScreen<?> container)) return ItemStack.EMPTY;
        var slot = container.getSlotUnderMouse();
        if (slot == null) return ItemStack.EMPTY;
        var window = client.getWindow();
        double x = client.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double y = client.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        int left = container.getGuiLeft() + slot.x;
        int top = container.getGuiTop() + slot.y;
        return x >= left - 1 && x < left + 17 && y >= top - 1 && y < top + 17 ? slot.getItem() : ItemStack.EMPTY;
    }

    public static void openReference(BoardLayout layout) {
        var client = Minecraft.getInstance();
        client.setScreen(new NativeGuide(layout, null, client.screen));
    }
}
