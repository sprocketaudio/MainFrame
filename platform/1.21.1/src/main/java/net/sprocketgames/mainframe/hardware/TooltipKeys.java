package net.sprocketgames.mainframe.hardware;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

final class TooltipKeys {
    private TooltipKeys() {}

    static boolean shiftDown() {
        return net.minecraft.client.gui.screens.Screen.hasShiftDown();
    }

    static KeyMapping guideBinding() {
        return new KeyMapping("key.mainframe.construction_guide", KeyConflictContext.GUI, KeyModifier.CONTROL,
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.mainframe.mainframe");
    }

    static InputConstants.Key key(ScreenEvent.KeyPressed event) {
        return InputConstants.getKey(event.getKeyCode(), event.getScanCode());
    }
}
