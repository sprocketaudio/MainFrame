# MainFrame

![MainFrame Banner](docs/images/mainframe-banner.png)

**A different approach to automation, resource generation and industrial progression.**

MainFrame introduces a world where computing power is a resource in its own right. Build computer systems, develop your technological infrastructure and harness processing power to automate, monitor and operate your base.

Start with a simple computer and progress towards sophisticated modular computing systems, interconnected networks and fully interactive control rooms. Manage processing capacity, memory, power consumption and cooling as your infrastructure grows.

![Multiblock Computer](https://media.forgecdn.net/attachments/2335/750/2026-12-05_00-28-32-png.png)

## Features

- **Modular Computing:** Build and upgrade computers with dedicated hardware, expanding their capabilities as your requirements grow.
- **Interactive Operating System:** Manage your infrastructure through an immersive in-game desktop environment.
- **Intelligent Automation:** Connect sensors and actuators to create automated systems that respond to conditions throughout your base.
- **GPU Mining:** Build dedicated GPU mining systems, manage their power consumption and cooling, and mine digital material signatures.
- **Material Synthesis:** Store mined material signatures on hard drives and convert them into physical resources using the Material Synthesiser. Who needs a pickaxe when you have a data centre?
- **Industrial Processing:** Operate network-connected induction furnaces using available computing capacity instead of conventional fuel.
- **Control Rooms and Monitoring:** Create interactive displays, dashboards and centralised monitoring systems.
- **Networking:** Build interconnected infrastructure with wired and wireless networking, switches and routers.
- **Concealed Wiring:** Route cables through blocks to integrate networks into your buildings without compromising their appearance.
- **Power and Thermal Management:** Generate energy, distribute power and manage the cooling requirements of your computing infrastructure.
- **Integrated Construction Guides:** Explore interactive in-world construction previews to help you build more advanced systems.

![MainFrame OS](https://media.forgecdn.net/attachments/2335/753/2026-12-05_00-31-41-png.png)

## Just the Beginning

MainFrame is designed to grow far beyond its initial release.

The long-term vision is to explore what becomes possible when computing is placed at the heart of industrial gameplay, introducing new ways to automate, generate resources, process materials and manage increasingly sophisticated infrastructure.

Version 0.1 establishes the foundations for that vision. Future updates will expand the computing ecosystem, introduce new applications for processing power and explore new possibilities for interconnected industrial systems.

## Compatibility

| Minecraft Version | Mod Loader | Java |
| ----------------- | ---------- | ---- |
| 1.21.1            | NeoForge   | 21   |
| 26.1.2            | NeoForge   | 25   |

MainFrame supports both singleplayer and multiplayer. See [tested integrations](COMPATIBILITY.md) for supported mod versions and capabilities.

![3D Construction Guides](https://media.forgecdn.net/attachments/2335/788/2026-12-05_00-44-47-png.png)

## Custom mining and synthesis datapacks

To customise which resources can be mined and synthesised, add `data/mainframe/mining/resources.json` to your datapack. The highest-priority pack containing that file replaces the entire catalogue. Copy any entries you want to keep from the [bundled catalogue](common/src/main/resources/data/mainframe/mining/resources.json).

This complete example enables raw copper and raw iron:

```json
{
  "resources": [
    {"item":"minecraft:raw_copper","mining_difficulty":144,"vram_mb":256,"signature_size_mb":1,"synthesis_difficulty":75},
    {"item":"minecraft:raw_iron","mining_difficulty":216,"vram_mb":256,"signature_size_mb":2,"synthesis_difficulty":100}
  ]
}
```

- `item` is the registry ID of the physical output.
- `mining_difficulty` is the GPU work in GFLOP per signature.
- `vram_mb` is the memory the signature reserves on a single Graphics Card.
- `signature_size_mb` is the disk space used per stored signature.
- `synthesis_difficulty` is the CPU work in millions of simulated instructions per item.

Use `{"resources":[]}` to disable every target. Removing a target leaves its stored signatures on disk.

## Feedback and Development

MainFrame is actively developed. Feedback, suggestions and bug reports are welcome as the mod continues to evolve.
