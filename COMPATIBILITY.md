# Tested integrations

FTB Teams, FTB Chunks, Jade and the machine mods listed below are optional. Compatibility checks used these versions and exercised the listed capabilities.

## Minecraft 1.21.1

- NeoForge 21.1.266 and Java 21.
- FTB Chunks 2101.1.22, FTB Teams 2101.1.11, FTB Library 2101.1.37 and Architectury 13.0.11. Team and claim changes affect access to connected equipment. Jade 15.10.6 shows device status when you have permission to use the device.
- Applied Energistics 2 19.2.18 with GuideME 21.1.19. A Sensor can read the displayed item stock from the exposed face of an ME Storage Monitor.
- Create 6.0.10. A Sensor reads rotation speed from a kinetic block. An Actuator can operate the redstone input of a Clutch.
- Mekanism 10.7.19.85. Sensors read supported native chemical amounts and energy in joules. Interfaces support sided chemical transfer, filtering, per-tick limits and finite batches. Tests used a pressurized tube carrying hydrogen, including a filter change with material already in transit.
- Pipez 1.2.31 moved items through the interface into a furnace. Tests also transferred FE into Powah 6.2.10 equipment and fluid into a Mekanism tank.

## Minecraft 26.1.2

- NeoForge 26.1.2.126 and Java 25.
- FTB Chunks 26.1.2.9, FTB Teams 26.1.2.5, FTB Library 26.1.2.11 and Jade 26.1.12. Tests covered authorization, team membership changes and reading visibility.
- Applied Energistics 2 26.1.13-beta with GuideME 26.1.17-beta. An attached Sensor read the displayed item's stock from a real ME Storage Monitor.
- Pipez 1.2.31+26.1.2 supplied a furnace through an interface. Ender IO 9.0.7-alpha fluid tanks and Powah 7.0.4-alpha energy cells passed native transaction commit and rollback checks.
- FE forwarding into Ender IO 9.0.7-alpha capacitor banks is disabled. An aborted transfer changed the bank's stored energy in a direct native test. The limitation is specific to those banks and that release.

Create shaft readings and Mekanism chemical readings are available on 1.21.1. On either version, Devices shows the readings available from the block your sensor is attached to. A magic mod with its own resource type needs a separate integration unless it also makes that resource available as an item, fluid or FE.
