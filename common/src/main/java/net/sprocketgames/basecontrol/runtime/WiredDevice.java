package net.sprocketgames.basecontrol.runtime;

import java.util.UUID;
import net.sprocketgames.basecontrol.core.AddressBook;
import net.sprocketgames.basecontrol.core.DeviceLinks;

public interface WiredDevice {
    UUID deviceId();
    UUID ownerId();
    AddressBook addressBook();
    DeviceLinks links();
}
