package net.sprocketgames.mainframe.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** Localised action phrases for the player's current controls. */
public final class ControlText {
    private ControlText() {}

    public static MutableComponent action(KeyMapping binding, boolean sentenceStart) {
        String form = sentenceStart ? "start." : "";
        var key = binding.getKey();
        String click = clickName(key);
        if (click != null && binding.getKeyModifier() == KeyModifier.NONE)
            return Component.translatable("mainframe.controls." + form + click);
        String verb = key.getType() == InputConstants.Type.MOUSE ? "use_binding" : "press_binding";
        return Component.translatable("mainframe.controls." + form + verb, bindingName(binding));
    }

    public static MutableComponent sneak(KeyMapping binding, boolean sentenceStart) {
        String form = sentenceStart ? "start." : "";
        if (binding.getKey().equals(binding.getDefaultKey()) && binding.getKeyModifier() == KeyModifier.NONE) {
            return Component.translatable("mainframe.controls." + form + "sneak");
        }
        return Component.translatable("mainframe.controls." + form + "sneak_binding", bindingName(binding));
    }

    public static Component bindingName(KeyMapping binding) {
        var key = binding.getKey();
        String click = clickName(key);
        return click == null ? binding.getTranslatedKeyMessage() : binding.getKeyModifier().getCombinedName(key,
                () -> Component.translatable("mainframe.controls.start." + click));
    }

    private static String clickName(InputConstants.Key key) {
        if (key.getType() != InputConstants.Type.MOUSE) return null;
        return switch (key.getValue()) {
            case GLFW.GLFW_MOUSE_BUTTON_LEFT -> "left_click";
            case GLFW.GLFW_MOUSE_BUTTON_RIGHT -> "right_click";
            default -> null;
        };
    }
}
