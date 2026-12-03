package net.sprocketgames.mainframe.runtime;

import java.util.UUID;
import net.sprocketgames.mainframe.core.AddressBook;
import net.sprocketgames.mainframe.core.DeviceLinks;

public interface WiredDevice {
    UUID deviceId();
    UUID ownerId();
    AddressBook addressBook();
    DeviceLinks links();
}
