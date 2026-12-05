package net.sprocketgames.mainframe.runtime;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.sprocketgames.mainframe.core.ProgramBook;

public final class ResourcePortName {
    private int number;
    private String custom = "";

    public int number() { return number; }
    public String custom() { return custom; }

    public void restore(int savedNumber, String savedName) {
        number = Math.max(0, savedNumber);
        custom = ProgramBook.validDeviceName(savedName) ? savedName.strip() : "";
    }

    public void ensureNumber(ServerLevel world, Runnable changed) {
        if (number > 0) return;
        number = NativeDeviceNumbers.next(world, "resource_interface");
        changed.run();
    }

    public String displayName() {
        if (!custom.isEmpty()) return custom;
        String type = Component.translatable("block.mainframe.resource_interface").getString();
        return number > 0 ? type + " " + number : type;
    }

    public boolean rename(String label, Runnable changed) {
        String value = label.strip();
        if (!ProgramBook.validDeviceName(value)) return false;
        custom = value;
        changed.run();
        return true;
    }
}
