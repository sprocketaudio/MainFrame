# Visor applications and cartridges

Connect the Software Expansion Bay and Device Dock to the same computer network. Place the visor in the dock and open the connected bay containing the cartridge you want to install. Place the cartridge beside its matching application or shift-click it from your inventory. Select the application by name and choose **Install**. Removing a cartridge leaves installed applications on the visor.

When several visors are docked, choose a dock by name. Hover over the dock name to see its coordinates. The visor name and battery appear above it. Each computer remembers your chosen dock. If that dock is empty or disconnected, the bay shows another available visor until your chosen dock is available again.

## Manufacturing

To change the cost of a cartridge, override its recipe in a [world datapack](DATAPACKS.md). For example, copy the [Threat Analysis recipe](common/src/main/resources/data/mainframe/fabrication/laser/threat_analysis_module.json) into `data/mainframe/fabrication/laser/threat_analysis_module.json`. Set `min_mips` to the processing capacity needed to make the cartridge in a Laser Fabricator.

| Cartridge | Minimum processing capacity for manufacturing |
| --- | ---: |
| Geological Survey | 16 MIPS |
| Threat Analysis | 24 MIPS |
| Motion Tracking | 32 MIPS |
| Trajectory Prediction | 40 MIPS |

Any connected computer can install a finished cartridge if the visor has enough storage. You can manufacture a cartridge in your factory and install it at a smaller computer elsewhere.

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

An Optical Visor has 1,024 MB of storage and 512 MB of RAM. Each installed application occupies `storage` MB. While enabled, it also uses `ram` MB and draws `power` FE per second. Turn off an application in the visor menu to free RAM or choose **Uninstall** in the bay to free storage.

Reserve 64 MB on a Disk Platter Bank for each player's first **Backup**. Use **Restore** in the bay to recover records and maps on a replacement visor, then reinstall applications from their cartridges.
