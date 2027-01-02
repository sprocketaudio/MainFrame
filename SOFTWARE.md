# Visor applications and cartridges

Connect the Software Expansion Bay and Device Dock to the same computer network. Place the visor in the dock and open the connected bay containing the cartridge you want to install. Place the cartridge beside its matching application or shift-click it from your inventory. Select the application by name and choose **Install**. Removing a cartridge leaves installed applications on the visor.

When several visors are docked, choose a dock by name. Hover over the dock name to see its coordinates. The visor name and battery appear above it. Each computer remembers your chosen dock. If that dock is empty or disconnected, the bay shows another available visor until your chosen dock is available again.

A powered Basic Computer supports installation and removal. Connect the dock to power for charging. Once you retrieve the visor, you can use enabled applications away from the computer. Backup and Restore require an accessible Disk Platter Bank.

## Manufacturing

Craft Navigation with a Compass, a Clock and four Logic Wafers. Use an Industrial Press for 3D Cartography with eight Logic Wafers, four Electronic Substrates and an Amethyst Shard.

The Laser Fabricator makes the other cartridges. Machine Diagnostics, Biological Analysis and Structural Analysis have no minimum CPU rating. The table lists the minimum ratings for the other four.

| Cartridge | Minimum processing capacity for manufacturing |
| --- | ---: |
| Geological Survey | 16 MIPS |
| Threat Analysis | 24 MIPS |
| Motion Tracking | 32 MIPS |
| Trajectory Prediction | 32 MIPS |

Any connected computer can install a finished cartridge if the visor has enough storage. You can manufacture a cartridge in your factory and install it at a smaller computer elsewhere.

## FrameBit

The Communications Array uses one Advanced Integrated Circuit. At 24 MIPS the Industrial Press makes one from four Integrated Circuits, two Conductive Plates and two Diamonds for 6,400 Work. At 40 MIPS the Laser Fabricator makes two from half those materials for 3,200 Work.

Fit the array and an Antenna Element to a powered modular computer. Open the array, put FrameBit or a Wireless Terminal in the input slot and collect the paired device from the output.

With FrameBit in your main hand, right-click to open its three augment slots. Use the settings button to choose a Recall Pad, change when the ability HUD appears or reduce visual effects.

If you have Curios installed, equip FrameBit in the watch slot. Otherwise, put it in your offhand.

Hold the FrameBit Ability Wheel key, point at an augment and release the key to use it. To cancel, move the pointer back to the centre before you release the key. As an ability cools down, its icon fills with colour from the bottom. To use a slot without opening the wheel, bind Activate Augment 1, 2 or 3 in Minecraft's Controls.

Press the Inspect FrameBit key and scroll between the two pages. The battery icon shows how much charge the watch has left. On the first page, compare the CPU rating with CPU Free to see how much processing time is available. Stored shows how much energy the computer holds in FE. For abilities that draw power continuously, check how many FE/t are available under Spare.

On the second page, MIN shows the CPU rating an ability needs. If you see BUSY, the number beside it tells you how many MIPS you need free. With the default settings, Recall needs a computer rated at 64 MIPS but only uses 8 MIPS and 1,600 FE when you activate it. If the CPU is busy, wait until at least 8 MIPS are free. If you lose the signal, check your distance from the Communications Array and make sure the computer is loaded and powered.

The minimum rating applies when you manufacture the augment and, by default, when you use it. The workload is the amount of CPU capacity you need free when you activate the ability or keep it running.

| FrameBit augment | Minimum rating | Workload |
| --- | ---: | --- |
| Extended Reach | 24 MIPS | 4 MIPS while active |
| Recovery | 32 MIPS | 4 MIPS on activation |
| Discharge | 40 MIPS | 6 MIPS on activation |
| Temporal Acceleration | 48 MIPS | 8 MIPS while active |
| Recall | 64 MIPS | 8 MIPS on activation |
| Blink | 80 MIPS | 6 MIPS on activation |

You can make Recall with four Ender Pearls before you visit the End. To return from another dimension, you need a Quantum Antenna and the server must allow the trip. Make Blink with four Null Quartz from the End, an Advanced Power Regulator and two Ender Pearls.

## Changing cartridge recipes

To change the cost of a cartridge, override its recipe in a [world datapack](DATAPACKS.md). For example, copy the [Threat Analysis recipe](common/src/main/resources/data/mainframe/fabrication/laser/threat_analysis_module.json) into `data/mainframe/fabrication/laser/threat_analysis_module.json`. Set `min_mips` to the processing capacity needed to make the cartridge in a Laser Fabricator.

For the 3D Cartography recipe in the Industrial Press, use the data pack ID `mainframe:laser/cartography_module`.

## Visor resources

Both Minecraft versions read [application definitions](common/src/main/resources/data/mainframe/software) from `data/mainframe/software/`. To change how much RAM Navigation uses, copy `navigation.json` into the same location in your pack and change `ram`. Keep the file name and application ID together.

```json
{
  "id": "navigation",
  "name": "Navigation",
  "description": "Follow waypoints, retrace your steps and find your last death location.",
  "order": 0,
  "storage": 48,
  "ram": 48,
  "power": 1
}
```

The bay uses `name` and `description` for the application list and details. Lower `order` values appear first. Use an existing ID so the visor can run the application.

You can write plain text as shown above or use the bundled translation keys. For Navigation, set `name` to `translate:software.mainframe.navigation` and `description` to `translate:software.mainframe.navigation.description`. To translate another application, replace `navigation` with its ID. Supply the matching keys without the `translate:` prefix in your resource pack under `assets/mainframe/lang/`.

An Optical Visor has 1,024 MB of storage and 512 MB of RAM. Each installed application occupies `storage` MB. While enabled, it also uses `ram` MB and draws `power` FE per second. Turn off an application in the visor menu to free RAM or choose **Uninstall** in the bay to free storage.

Reserve 64 MB on a Disk Platter Bank for each player's first **Backup**. Use **Restore** in the bay to recover records and maps on a replacement visor, then reinstall applications from their cartridges.
