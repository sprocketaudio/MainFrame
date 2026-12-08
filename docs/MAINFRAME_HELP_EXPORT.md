# MainFrame Help export

9 categories, 16 progression chapters and 99 standard reference articles. 10 additional reference articles are available across optional integrations for 109 reference articles total.

- Minecraft 1.21.1: 109 reference articles with all supported integrations enabled (Applied Energistics 2, Mekanism, Create).
- Minecraft 26.1.2: 101 reference articles with all supported integrations enabled (Applied Energistics 2).

Player-facing English follows the Help catalogue and keeps the order of individual article sections. Interface notes describe controls, conditions and live data. Optional articles appear only when their provider is installed. Equipment icons are represented by their display labels and registry IDs.

> **Interface:** The sidebar starts with collapsed categories for a new player. **Search Help** searches chapters and reference articles. **No matches** appears when no results match. The title-bar × closes the window in MainFrame OS or returns to Minecraft from the Guide Tablet.

## Contents

- [Getting started](#help-category-getting-started)
  - [1. Finding Help](#help-chapter-help-discovery)
  - [2. First steps](#help-chapter-first-steps)
  - [3. Induction furnaces](#help-chapter-furnaces)
  - [4. Generating power](#help-chapter-power)
  - [5. Basic automation](#help-chapter-basic-automation)
  - [6. Wiring and networking](#help-chapter-wiring)
  - [7. Manufacturing electronics](#help-chapter-electronics)
  - [8. Essential and optional hardware](#help-chapter-hardware)
  - [9. Building a modular computer](#help-chapter-modular-computer)
  - [10. Connecting peripherals](#help-chapter-peripherals)
  - [11. Using MainFrame OS](#help-chapter-operating-system)
  - [12. GPU mining](#help-chapter-gpu-mining)
  - [13. Material synthesis](#help-chapter-material-synthesis)
  - [14. Advanced automation](#help-chapter-advanced-automation)
  - [15. Monitoring and optimisation](#help-chapter-monitoring)
  - [16. Beyond the foundations](#help-chapter-beyond-foundations)
- [Computing hardware](#help-category-computing-hardware)
  - [Basic Computer](#help-start-first)
  - [Build a modular computer](#help-start-board)
  - [CPU hardware](#help-hardware-cpu)
  - [RAM banks](#help-hardware-ram)
  - [Graphics Cards](#help-hardware-graphics)
  - [Connect a terminal or display](#help-hardware-displays)
- [Power and cooling](#help-category-power-and-cooling)
  - [Power generation](#help-power-generation)
  - [Power cabinets](#help-hardware-power)
  - [Cooling and coolant circuits](#help-hardware-cooling)
  - [Coolant capacity (mB)](#help-input-coolant-capacity)
  - [Coolant volume (mB)](#help-input-coolant-volume)
  - [Coolant level (%)](#help-input-coolant-fill)
  - [Coolant circulation (mB/t)](#help-input-coolant-circulation)
  - [Coolant temperature (°C)](#help-input-coolant-temperature)
  - [Heat absorbed (mHU/t)](#help-input-coolant-heat)
- [Wiring and networking](#help-category-wiring-and-networking)
  - [Network, display and power cabling](#help-hardware-cables)
  - [Network controllers and addresses](#help-hardware-network)
  - [Freestanding switches and display buses](#help-hardware-freestanding)
  - [Run cable inside a wall](#help-hardware-concealed)
  - [Broadcast Hub](#help-hardware-broadcast)
  - [Extend a network wirelessly](#help-hardware-wireless)
  - [Network Router](#help-hardware-router)
  - [Remote tablet access](#help-tablet)
  - [Ownership and multiplayer access](#help-start-access)
- [Production](#help-category-production)
  - [Induction Furnace](#help-production-induction-furnace)
  - [Industrial Press](#help-production-industrial-press)
  - [Laser Fabricator](#help-production-laser-fabricator)
  - [Manufacturing](#help-app-manufacturing)
  - [Mining](#help-app-mining)
  - [Hard drives and platter allocation](#help-production-partitions)
  - [Material Synthesiser](#help-production-material-synthesiser)
  - [Machine item delivery](#help-production-io)
  - [Iron and copper production](#help-production-line)
- [Automation](#help-category-automation)
  - [Mount Sensors and Actuators](#help-hardware-devices)
  - [Redstone output](#help-redstone)
  - [Resource Interface control](#help-gate)
  - [Sensor input](#help-node-sensor)
  - [Compare](#help-node-threshold)
  - [AND](#help-node-and)
  - [OR](#help-node-or)
  - [NOT](#help-node-not)
  - [Delay](#help-node-delay)
  - [Repeating timer](#help-node-clock)
  - [Recorded change](#help-node-trend)
  - [Output](#help-node-action)
  - [Presence lighting](#help-example-light)
  - [Run a fuel-burning generator on demand](#help-example-generator)
  - [Stock-controlled tree farm](#help-example-stock)
  - [Prioritise production with filters](#help-example-filter)
  - [Repeating machinery cycle](#help-example-cycle)
  - [Warn about a falling energy reserve](#help-example-fall)
  - [Players nearby](#help-input-player-nearby)
  - [Redstone signal](#help-input-redstone-input)
  - [Item count](#help-input-item-count)
  - [Items transferred / 20 ticks](#help-input-item-flow)
  - [ME monitor stock](#help-input-ae2-monitor-items)
  - [Stored energy (FE)](#help-input-stored-fe)
  - [Energy capacity (FE)](#help-input-fe-capacity)
  - [Battery charge (%)](#help-input-fe-percent)
  - [Energy transferred / 20 ticks (FE)](#help-input-energy-flow)
  - [Stored energy (J)](#help-input-mekanism-joules)
  - [Stored fluid (mB)](#help-input-stored-fluid)
  - [Fluid capacity (mB)](#help-input-fluid-capacity)
  - [Fluid level (%)](#help-input-fluid-percent)
  - [Fluid transferred / 20 ticks (mB)](#help-input-fluid-flow)
  - [Stored chemical](#help-input-mekanism-chemical)
  - [Chemical capacity (mB)](#help-input-chemical-capacity)
  - [Chemical level (%)](#help-input-chemical-percent)
  - [Chemical transferred / 20 ticks](#help-input-mekanism-chemical-flow)
  - [Rotation speed (RPM)](#help-input-create-rpm)
  - [CPU work (MIPS)](#help-input-cpu-work)
  - [CPU utilisation (%)](#help-input-cpu-utilisation)
  - [CPU temperature (°C)](#help-input-cpu-temperature)
  - [CPU supply (FE/t)](#help-input-cpu-supply)
  - [Battery discharge (FE/t)](#help-input-cpu-backup-draw)
  - [Available device addresses](#help-input-cpu-free-addresses)
  - [Installed RAM (MB)](#help-input-ram-installed)
  - [Reserved RAM (MB)](#help-input-ram-reserved)
  - [Free system RAM (GB)](#help-input-cpu-free-rules)
  - [Effective GPU capacity (GFLOPS)](#help-input-gpu-effective-capacity)
  - [GPU work (GFLOPS)](#help-input-gpu-work)
  - [GPU utilisation (%)](#help-input-gpu-utilisation)
  - [GPU capacity loss (%)](#help-input-gpu-throttling)
  - [Peak GPU temperature (°C)](#help-input-gpu-peak-temperature)
  - [Installed VRAM (MB)](#help-input-vram-installed)
  - [Reserved VRAM (MB)](#help-input-vram-reserved)
  - [Installed storage (MB)](#help-input-storage-installed)
  - [Occupied storage (MB)](#help-input-storage-occupied)
  - [Free recording space (MB)](#help-input-cpu-free-storage)
  - [Stored signatures (MB)](#help-input-stored-signatures)
  - [Mining work (GFLOPS)](#help-input-mining-work)
  - [Working manufacturing jobs](#help-input-manufacturing-jobs)
  - [Buffered manufacturing inputs](#help-input-manufacturing-inputs)
  - [Buffered manufacturing outputs](#help-input-manufacturing-outputs)
- [MainFrame OS](#help-category-mainframe-os)
  - [Hardware](#help-app-hardware)
  - [Devices](#help-app-devices)
  - [Interface](#help-app-port)
  - [Automation](#help-app-programs)
  - [Editor](#help-app-edit)
  - [Display Manager](#help-app-displays)
  - [Settings](#help-app-settings)
  - [Help](#help-app-help)
- [Monitoring and diagnostics](#help-category-monitoring)
  - [Processes](#help-app-processes)
  - [Dashboards](#help-app-monitor)
  - [Analytics](#help-app-analytics)
  - [Troubleshoot a computer](#help-start-faults)
- [Mod integrations](#help-category-integrations)
  - [Applied Energistics 2](#help-integration-ae2)
  - [Create](#help-integration-create)
  - [Mekanism](#help-integration-mekanism)
- [Documentation audit](#documentation-audit)

<a id="help-category-getting-started"></a>
## Getting started

<a id="help-chapter-help-discovery"></a>
### Finding Help

MainFrame lets you build your own computers and use their processing capacity to operate an industrial workshop. The Getting started chapters explain what to build first, how to expand your workshop and how the different systems fit together.

When you hover over an item in your inventory or JEI, its tooltip explains what it does. Hold Shift to reveal more information about its use, construction requirements and controls. Items with an interactive construction guide also show a shortcut in their tooltip. Use that shortcut while hovering over the item to explore example builds, individual layers and materials lists before you start placing blocks.

The Guide Tablet gives you access to Help wherever you are, without a computer, network connection or power supply. You can read the same documentation through Help in MainFrame OS. When a machine or application has a Help button or a question mark (?), use it for a detailed explanation of that interface.

Expand Getting started in the left sidebar to choose a chapter, or browse the other categories for reference articles about particular equipment and applications. You can keep several categories open and use Search Help to find a topic directly. The sidebar and article scroll separately, so you can move through a long article while keeping its place in the menu visible.

Help remembers the article you were reading and which categories you had open when you close it. Computer readings and shortcuts to connected devices are available when you open Help through MainFrame OS; the Guide Tablet lets you read the documentation without connecting to a computer.

<a id="help-chapter-first-steps"></a>
### First steps

The Basic Computer is the easiest way to get started with MainFrame. It comes charged when crafted and has its own control console, so you can use it without building a motherboard or connecting an external terminal.

Start by building an Induction Furnace and connecting it to the Basic Computer with a Network Patch Lead. Hold the lead, aim at an orange socket on the computer and right-click when its outline appears, then right-click the furnace's orange network socket. The furnace can then smelt materials using the computer's processing capacity instead of fuel. The same computer can operate a Mineral Extractor, Industrial Press or Laser Fabricator as your workshop grows. You can also connect a Sensor and an Actuator to run a simple automation while the furnace is working.

Right-click the computer to open its console. Status shows the remaining charge, power input, consumption and processing utilisation, while Devices lists the equipment connected to the computer. The Basic Computer has 4 MIPS of processing capacity, shared between manufacturing and automation, and supports one automation rule.

Before the charge runs out, build a power source to keep your workshop running. As your requirements grow, you will be able to replace the Basic Computer with a modular computer of your own design.

<a id="help-chapter-furnaces"></a>
### Induction furnaces

The Induction Furnace processes ordinary smelting recipes, including compatible recipes from other mods. It does not need coal, fuel or a separate energy supply, but it must be connected to a powered computer through its orange network socket.

Open the furnace and place a smeltable material in the New material slot, or shift-click the material from your inventory. The furnace automatically creates a production row for the corresponding output, or adds the materials to an existing row. Collect the finished items from its output slot as you would in an ordinary inventory.

You can click a resource name to change its production settings, such as priority or the number of items to produce in a batch. The row remains available until you remove it, so you do not need to configure the same resource again every time the furnace runs out of materials.

If production is too slow, look at the computer's processing utilisation. Increasing its processing capacity allows it to work faster, while adding more furnaces allows it to process more materials at once. The furnace's Help page explains these two ways of expanding production in more detail.

<a id="help-chapter-power"></a>
### Generating power

The Thermoelectric Generator is a simple way to provide your first renewable source of power. It generates Forge Energy (FE) from a difference in temperature, so it works best when the bottom is hot and its cooling surfaces remain much colder.

Place the generator directly above lava and attach a Cooling Fin to its top, leaving the outward face exposed to air. Connect the red socket on the rear of the generator to the red power socket on the Basic Computer using a Power Cable. Right-click the generator to inspect its temperatures, energy reserve and generation rate, then compare its output with the computer's consumption in Status.

As your workshop grows, you can increase generation by adding Cooling Fins to the sides, using ice or extending the cooling surfaces with Thermal Conductors. Thermal Conductors can also transfer heat from a lava source to the bottom of the generator, giving you more freedom when arranging the equipment.

MainFrame accepts conventional FE supplies from other mods, so you can use an existing power system instead. A modular computer receives power through a power cabinet, which you will learn about when building your first motherboard.

<a id="help-chapter-basic-automation"></a>
### Basic automation

A Sensor measures a condition in the world, while an Actuator lets a computer respond to that condition by controlling an attached block. The Basic Computer can run one automation rule, which makes it a useful controller for a small workshop or farm.

For a simple example, attach an Actuator to a redstone lamp and a Sensor to a nearby block, then connect both devices to the computer using network cables. You can right-click either device to open its settings and give it a name that makes it easy to identify later.

Open Automation on the Basic Computer and select Configure automation. Under When, choose the Sensor and select Players nearby as the reading, then set the condition to At least and the threshold to 1. Leave Reset margin at 0. Under Then, choose the lamp's Actuator, select Emit redstone signal with a Signal strength of 15 and choose Turn off for when the condition is false.

Enable the rule and step into the Sensor's detection range. The lamp should switch on when someone approaches and switch off when nobody remains in range. The same approach can control more useful equipment, such as starting a farm when its storage runs low. Open Help on the Automation page to learn about thresholds, reset margins and output behaviour.

<a id="help-chapter-wiring"></a>
### Wiring and networking

MainFrame connects equipment through sockets, with each cable running from one socket to another. These are point to point connections: cables cannot branch or merge along their route. To connect several devices, use a Network Switch for networking or a Display Bus for displays, with a separate cable between each pair of sockets.

Orange or copper sockets carry network connections, teal sockets carry display connections and bright red sockets carry power. The darker red sockets on a Broadcast Hub connect its Sensors and Actuators. Power Cables connect a power output directly to a power input and cannot be distributed through Network Switches or Display Buses.

Network Switches and Display Buses normally use the single socket at the rear for the incoming connection and the sockets on the front for connected equipment. Connect the incoming network or display cable at the rear, then run separate cables from the front sockets to your devices.

Wall-mounted switches and buses can be reversed, while freestanding versions have a fixed socket layout. To reverse a wall-mounted unit, disconnect all of its cables, then sneak and right-click the casing away from the sockets. This swaps the single socket and the bank of sockets between the front and rear, allowing you to choose which connections run through the wall.

For nearby equipment, use a Network Patch Lead or Display Patch Lead. Hold the lead and right-click the first socket, then right-click the destination to connect them. Each connection uses one lead and can span up to eight blocks. The lead finds its own short route around nearby obstructions where space allows.

For longer connections or a route you want to lay out yourself, use Network Cable, Display Cable or Power Cable. These support routes up to 128 blocks long, while Fibre Network Cable supports network routes up to 1,024 blocks. Right-click the first socket, pin bends against floors or walls with further right-clicks and finish by connecting the destination. The preview shows the remaining distance and the number of cable items required. Completing a routed connection uses one cable item per block of route length, rounded up.

Right-click in the air to cancel an unfinished run. To remove an exposed cable, sneak and right-click one of its occupied sockets.

To hide network or display cables inside walls and floors, hold the Wiring Tool in your main hand and the matching concealed cable in your offhand. Sneak and scroll to choose a colour, then right-click the solid blocks along the route. Different colours can run through the same block without joining. Use the wiring overlay to find and connect the rear sockets of compatible wall equipment, and sneak and right-click a wired block away from the sockets to remove a cable segment.

The Wiring Tool can also separate adjoining Circuit Trace arms on a motherboard. Refer to the cable and Wiring Tool tooltips for their controls, and browse Wiring and networking for more information about concealed connections, reversible switches, Wireless Bridges and Network Routers.

<a id="help-chapter-electronics"></a>
### Manufacturing electronics

Manufacturing provides the electronic components needed for a modular computer. You can craft Electronic Substrates by hand, allowing you to build the Basic Computer and Industrial Press before you have a production line.

Connect an Industrial Press to the Basic Computer using their orange network sockets. Open the press and choose the Logic Wafer recipe. It uses two Electronic Substrates, one Silverspar and one Redstone to produce four Logic Wafers. Silverspar comes from the deposits embedded within underground Palestone formations. Place the ingredients in the slots shown by the recipe, or shift-click them from your inventory.

To make Integrated Circuits, press Cinderglass into an Optical Lens, then build a Laser Fabricator using the lens and a Logic Wafer. Cinderglass deposits are found within Cinderstone formations around Nether lava lakes. The fabricator can run from the Basic Computer, so a modular computer is not needed to make the components for one. Its Integrated Circuit recipe combines two Logic Wafers, two Gold Nuggets and two Circuit Traces to produce four chips.

Logic Wafers and Integrated Circuits are used throughout processors, memory and controllers. The press also makes bulk construction parts, while the fabricator offers more efficient batches of processors and memory. Both machines share the computer's processing capacity, so keep an eye on its power and CPU readings as the workshop grows.

Motherboard Tiles remain a common construction material. Three Copper Ingots, three Smooth Stone and one Electronic Substrate make 32 tiles, allowing you to build a large board without spending your Silverspar on its foundations.

<a id="help-chapter-hardware"></a>
### Essential and optional hardware

A CPU, at least one RAM bank and a working power cabinet are enough for MainFrame OS to start. For your first working modular computer, include a Graphics Card to connect a terminal and a Network Controller to connect production machines and other peripherals.

A basic display card needs a Graphics Controller, Graphics Memory, a Hardware Connector and a Graphics Output. Connect its Hardware Connector to the CPU with a motherboard trace, then run a display lead or cable from its Graphics Output to a Computer Terminal. Adding Graphics Processors gives the card the processing capacity needed for GPU mining, extending its role beyond displaying the desktop.

A Network Controller connects the computer to production machines, Sensors, Actuators and other peripherals through its orange sockets. Attach it to a Hardware Connector with its own trace to the CPU. Each controller provides 64 device addresses, and additional controllers increase the computer's address capacity up to the server's network limit. Network Switches give you more sockets to connect equipment, while Network Controllers provide the address capacity to use it. Open Networking in Hardware to check the available addresses.

Other hardware becomes useful as you take on new tasks. A hard drive stores recorded readings and mined signatures, with individual Disk Platter Banks assigned to Reporting or Material Data. Ordinary automations are saved by the computer without a hard drive, so you can add storage when you begin recording data or mining resources.

A Communications Array with antenna elements allows a paired Tablet to open the desktop remotely, while a Quantum Antenna allows access across dimensions. Backup Batteries keep the computer running when its incoming power falls short.

Cooling requirements depend on how you build the CPU and Graphics Cards and how much work they perform. Start with exposed cooling surfaces and Cooling Fins, then consider Thermal Conductors and circulating water when larger assemblies become difficult to cool. The individual construction guides show how to build each of these assemblies.

<a id="help-chapter-modular-computer"></a>
### Building a modular computer

A modular computer is built from individual hardware assemblies connected by Circuit Traces on a motherboard. You can extend it as your requirements grow, rather than replacing it with a predefined tier of computer. Before crafting all the parts, open the construction guide for a CPU Control Unit or Motherboard Tile and look at the Starter computer example. Its construction stages and materials list show a complete working layout.

Begin by placing Motherboard Tiles edge to edge on the same level, leaving space for the CPU, memory, power and additional hardware. Build a filled CPU cube at least two blocks on each side, with one CPU Control Unit on the surface, at least one Processor and enough exterior Hardware Connectors to attach its circuits. Hardware Casing fills unused positions, while Parallel Processing Units improve the performance of neighbouring Processors.

Build a RAM bank with a Hardware Connector at one end, then construct a power cabinet around a Power Controller with two Hardware Connectors on opposite horizontal sides and a matching exterior Power Input. Run Circuit Traces from each assembly to the CPU, giving each independent circuit its own CPU connector face. The two power poles must reach separate CPU contacts without joining one another. Use the Wiring Tool to isolate neighbouring trace arms or a Contact Bridge where independent circuits need to cross.

Right-click the CPU Control Unit to open MainFrame BIOS and inspect System Diagnostics, even before the operating system can start. Once the CPU has a valid structure, memory and sufficient power, it can boot. With the graphics and networking hardware installed, you are ready to connect a terminal and bring your equipment online.

<a id="help-chapter-peripherals"></a>
### Connecting peripherals

Once the motherboard and its hardware are ready, supply power to the cabinet through a matching Power Input and connect a Computer Terminal to the Graphics Output with a display cable. Right-click the terminal to open the desktop. If it does not open, check System Diagnostics in BIOS and make sure the Graphics Card has an available display connection.

Connect your production machines, Sensors and Actuators to the Network Controller using their orange sockets. A Network Switch gives you additional sockets when several devices need to share a connection, while a Broadcast Hub lets you group compatible Sensors or Actuators. Open Devices to check that the equipment has been recognised and to inspect or configure its settings. Giving devices descriptive names makes them much easier to find when building automations or managing production.

Remember that network cables carry connections between the computer and its equipment, not physical items or fluids. Use the machine's configured item faces, automatic export or compatible transport equipment to move materials between machines. A Resource Interface allows an automation to control compatible transfers by allowing, stopping or filtering them.

To build a control room, connect Display Panels to a Graphics Output using display cables and Display Buses. You can later assign dashboards to those panels in Display Manager, independently of the Computer Terminal you use to operate the desktop.

<a id="help-chapter-operating-system"></a>
### Using MainFrame OS

The desktop is where you operate the computer and the infrastructure you have built around it. Open the Start menu to find the available applications, and use their Help pages whenever you want to learn more about a particular tool.

Hardware shows the installed assemblies and their performance, while Processes shows the workloads sharing the computer's resources. Devices lets you inspect and configure connected equipment. Automation is where you create and manage control rules, and Mining and Manufacturing provide the controls for digital mining and connected production machines.

The Dashboards application lets you design interactive dashboards from live readings, controls and saved charts. Analytics records readings over time and lets you build charts from them, provided at least one Disk Platter Bank is assigned to Reporting. Display Manager assigns your dashboards to physical Display Panels around the base.

Use Settings to customise the desktop, restore the default window layout or back up the computer configuration to a Configuration Floppy through Backup &amp; Restore. A configuration backup is not a copy of the resources or recorded readings on your platters. The Help application provides the same chapters and reference articles as the Guide Tablet.

<a id="help-chapter-gpu-mining"></a>
### GPU mining

GPU mining allows your computer to generate digital material signatures through simulated computation, rather than extracting resources directly from the world. Those signatures are stored on a hard drive until you are ready to turn them into items using a Material Synthesiser.

To start mining, build a Graphics Card with at least one Graphics Processor and enough Graphics Memory for the resources you want to mine.

Mining also needs a hard drive to store its signatures. Build a filled cuboid containing one Hard Drive Controller and one or more Disk Platter Banks, then connect it to the CPU through a traced Hardware Connector.

New platters are assigned to Reporting by default. Open the Mining application and choose Manage platters, then change the assignment of an empty Disk Platter Bank to Material Data using the dropdown in its row. You can also manage your platters through Hardware or Analytics.

Open Mining and choose Add Signature, then select a resource. Mining begins once an enabled target has the computing resources and storage it needs. Try Raw Iron or Raw Copper when building your first mining rig, and use the progress and estimated production rate to see how quickly your hardware is working.

Graphics Processors determine how much GPU work can be performed, while Graphics Memory provides VRAM for mining targets. Each target needs its required memory on a single Graphics Card. If mining slows down or waits, check the available VRAM, storage, power and temperatures in Hardware or Processes. Adding more processing hardware can increase throughput, but only if the computer can supply and cool it adequately.

<a id="help-chapter-material-synthesis"></a>
### Material synthesis

Mining a signature does not immediately give you a physical resource. The Material Synthesiser uses the connected computer's CPU capacity to convert stored signatures into items, which can then be collected or transferred to other equipment.

Connect a Material Synthesiser to the modular computer that holds your mined signatures. Open the machine and choose Add output to select a resource you want to produce. The machine can continue processing stored signatures even while GPU mining is paused, provided there is enough CPU capacity and space in its output buffer.

Raw metals such as iron and copper still need smelting. You can connect an Induction Furnace to the same computer and use item transport or automatic export to deliver the raw materials from the synthesiser to the furnace. The furnace creates production rows as it receives compatible materials, making it possible to run the whole production line automatically.

Both machines share the processing capacity of the computer supporting them. More CPU capacity allows them to perform work faster, while additional machines provide more production capacity. Use the Manufacturing application to manage connected production equipment, and open its Help pages for information about CPU allocation, production settings and item transfer.

<a id="help-chapter-advanced-automation"></a>
### Advanced automation

A modular computer can run many automations at once, provided it has enough memory and processing capacity. Instead of being limited to a single When and Then rule, you can connect nodes in a visual editor to combine readings, conditions, timers and outputs.

Open Automation and create a new automation. A simple rule might use a Sensor input node to read the number of items in a barrel, a Compare node to decide whether stock is low and an Output node to operate the Actuator controlling the farm. You can extend that rule with AND, OR, NOT and Delay nodes, or use a Repeating timer to operate equipment at regular intervals.

Choose the devices and settings for each node, then connect them so the output receives the condition that should control it. Save the automation while you work, or use Save &amp; Enable to validate it and start running it. You can organise your saved automations into folders as your workshop grows.

The Automation reference section describes each node and includes practical examples for lighting, stock control, power management and resource transfers. Once you understand the basic nodes, you can combine them to suit your own equipment rather than relying on a predefined automation.

<a id="help-chapter-monitoring"></a>
### Monitoring and optimisation

As your computer takes on more work, use Hardware to understand how its physical design affects performance. Compare rated and effective processing capacity, check memory and storage allocations, and inspect power delivery and temperatures. A processor running at full utilisation is not necessarily a problem, but a workload waiting for resources may indicate that the computer needs an upgrade.

Processes shows which workloads are running and what is holding others up. Check the affected hardware before deciding what to add. A faster CPU cannot help a job that is waiting for VRAM, and adding more Graphics Processors may do little if the card is already throttling because of heat. In that case, improving the cooling arrangement may be more effective than adding hardware.

Use Dashboards to display the live readings and controls that matter to your workshop. If you want to see how performance changes over time, assign a Disk Platter Bank to Reporting and use Analytics to log measurements and create charts. You can display those charts and other dashboard widgets on physical Display Panels to build a control room for your factory.

The individual hardware and application Help pages explain the available measurements and what they mean. Experiment with different layouts and compare their sustained performance to discover which arrangement works best for your particular workloads.

<a id="help-chapter-beyond-foundations"></a>
### Beyond the foundations

You now have the foundations for building your own industrial computing facility. MainFrame currently lets you generate and distribute power, build modular computers, smelt and synthesise resources, automate equipment, record data and design interactive control rooms.

The next step is up to you. You might build a dedicated mining rig, a computer to manage your farms or a central system that coordinates production across your base. As your requirements grow, you can specialise your computers, extend their networks and improve their performance through the way you design and cool their hardware.

MainFrame is still in early development, with plans to expand material processing, manufacturing and the range of industrial technologies supported by its computers. These systems will build on the computing infrastructure you have learned to construct, rather than replace it.

<a id="help-category-computing-hardware"></a>
## Computing hardware

<a id="help-start-first"></a>
### Basic Computer

The Basic Computer supplies processing capacity to connected Induction Furnaces, Mineral Extractors, Industrial Presses and Laser Fabricators, and can run one automation. It comes charged when crafted and can be recharged by a Thermoelectric Generator or another Forge Energy (FE) source. Open its Help page for instructions on manufacturing, power and basic automation.

#### Build a presence light

Mount an Actuator on a redstone lamp and attach a Sensor to a nearby block. Connect each device to an orange network socket on the Basic Computer. Right-click either device if you want to give it a name.

Open Automation on the computer and choose Configure automation. Select your Sensor and choose Players nearby as the reading, then set the condition to At least with a threshold of 1 and a Reset margin of 0. Under Then, select the lamp's Actuator, choose Emit redstone signal, set Signal strength to 15 and choose Turn off for when the condition is false. Enable the rule and step within range of the Sensor.

#### Where to go next

Open Status to compare the available charge, power supply and processing utilisation, or Devices to inspect the connected equipment. When you are ready to upgrade, use the construction guide shortcut shown in the tooltip for a CPU Control Unit or Motherboard Tile to explore complete modular computer layouts.

<a id="help-start-board"></a>
### Build a modular computer

Open the construction guide for a CPU Control Unit or Motherboard Tile to explore example computer layouts and their materials. A formed CPU, a RAM bank and a working power cabinet are sufficient to boot MainFrame OS. Add a Graphics Card with a Graphics Output and Computer Terminal to operate the desktop, and a Network Controller to connect external equipment.

> **Interface:** **Open construction guide** opens Starter computer (compact) in the construction guide.

#### Construction

A motherboard can be any continuous shape and has no fixed dimensions. Lay Motherboard Tiles edge to edge on the same level beneath the hardware. Extend any edge to fit another assembly or turn a corner. A connected board serves one CPU. Keep the area loaded and avoid joining the boards of two computers. To preview or fill a layout around a placed CPU Control Unit, open its construction guide from MainFrame BIOS.

#### Connect the hardware

Place Circuit Traces on Motherboard Tiles between Hardware Connectors. Give each circuit its own exposed connector face on the CPU. Take the two power circuits to separate CPU contacts. Route traces separately or use a Contact Bridge at a crossing. The Wiring Tool lets you isolate a trace arm.

#### Start the desktop

Supply FE to the cabinet through a power input that matches its controller, using Power Cables or a conventional FE supply. Right-click the CPU Control Unit to open BIOS and check System Diagnostics. Run a Display Patch Lead or Display Cable from the Graphics Output to a Computer Terminal, then right-click the terminal to open the desktop. Connect peripheral equipment to the Network Controller separately.

<a id="help-hardware-cpu"></a>
### CPU hardware

Right-click the CPU Control Unit to open MainFrame BIOS. Inspect construction, connected hardware and boot status even when MainFrame OS is offline. Select Construction guide in BIOS to preview or fill a layout around the placed CPU.

> **Interface:** **Open construction guide** opens Starter computer (compact) in the construction guide.

#### Construction

Build a filled cube from 2 × 2 × 2 to 15 × 15 × 15. Include exactly one CPU Control Unit on the surface, at least one Processor anywhere in the cube, and at least one Hardware Connector on the surface.
You can fill unused spaces with either Hardware Casing or transparent Hardware Inspection Casing at any CPU size.

#### Motherboard and power

Support the whole footprint with one continuous surface of Motherboard Tiles. Each exposed Hardware Connector face carries an independent circuit.

To power the CPU, connect the two Hardware Connectors on opposite horizontal sides of the Power Controller or Advanced Power Controller to separate CPU connector faces. Supply FE through an exterior power input that matches the controller.

#### Components

Processors provide the computer's processing capacity, which can be increased by placing Parallel Processing Units against their faces. Thermal Conductors transfer heat between adjacent components, while Cooling Fins release heat into the surrounding air and internal Coolant Pipes carry it away through circulating water.

#### Processing Capacity

Processing capacity is measured in MIPS, or millions of simulated CPU instructions per second. Each Processor supplies 8 MIPS of rated capacity. One adjacent Parallel Processing Unit raises that to 12 MIPS, two to 15 MIPS and six to 20 MIPS. Add the ratings of the Processors in your CPU to find its maximum capacity.

#### Reading CPU utilisation

CPU utilisation shows how much of the available processing capacity is being used by the system and its workloads. Heat can reduce that capacity through thermal throttling, leaving work waiting when demand exceeds the available processing time. A cool Processor with one adjacent Parallel Processing Unit supplies 12 MIPS, so a workload using 4 MIPS consumes one third of that capacity.

#### Heat and passive cooling

The CPU generates heat even while idle, with additional heat produced under load. Effective processing capacity begins to fall when the hottest working Processor or Parallel Processing Unit exceeds 70 °C.

Exposed surfaces release heat into the surrounding air, while internal components transfer heat to neighbouring blocks. Use Thermal Conductors to carry heat towards exposed Cooling Fins or internal Coolant Pipes. Thermal protection shuts down the CPU at 145 °C, allowing it to restart once the temperature falls to 105 °C.

#### Liquid cooling

Run coolant from a Reservoir Circulation Supply through an outward-facing Coolant Port Casing, along the internal pipes and back through a second port to the Reservoir Circulation Return. Coolant requires a complete circuit to circulate. When assemblies are connected in series, each receives coolant from the previous assembly, which may have warmed or cooled the water. Open Cooling in Hardware to compare the temperatures throughout the circuit.

#### Formation and boot diagnostics

MainFrame OS starts automatically once the CPU is correctly assembled and has sufficient power and at least 128 MB of installed RAM. BIOS remains accessible even when the operating system cannot start.

Expand warnings and errors in System Diagnostics to inspect the affected hardware. Where a location is available, hover over Locate to view its coordinates or click it to highlight the block for 30 seconds. Hardware warnings can indicate reduced performance or unavailable functionality, while missing system memory, insufficient power and structural conflicts prevent startup.

<a id="help-hardware-ram"></a>
### RAM banks

RAM holds the operating system and running workloads. Additional RAM lets more workloads run at once, while a faster CPU reduces processing delays.

> **Interface:** **Open construction guide** opens Single RAM bank (bank\_single) in the construction guide.

#### Construction

Place one to eight matching RAM blocks in a straight horizontal row with their blades along the row. Fit a Hardware Connector at an end and trace it to the CPU. Banks ending on different faces can share that connector. Keep each bank on the motherboard and use a single RAM type within it.

#### Useful upgrades

Each RAM block supplies 1 GB and each Dense RAM block supplies 4 GB. The computer supports up to eight banks. The OS reserves 128 MB before allocating RAM to applications and automations.

<a id="help-hardware-graphics"></a>
### Graphics Cards

A Graphics Card provides display output and processing capacity for GPU mining.

> **Interface:** **Open construction guide** opens Display card (graphics\_desktop) in the construction guide.

#### Examples from this pack

- Graphics Controller · mainframe:graphics\_controller
- Graphics Processor · mainframe:graphics\_processor
- Graphics Memory · mainframe:graphics\_capacity
- Graphics Output · mainframe:graphics\_output

#### Construction

Build a filled cuboid containing one exterior Graphics Controller, at least one Graphics Memory block and an exterior Hardware Connector. The card must fit within 12 × 12 × 3 blocks in any orientation, and each computer supports up to four cards. Connect the Hardware Connector to the CPU using a motherboard trace. If the card will drive a Computer Terminal or Display Panel, install an exterior Graphics Output and connect it to the display network. A card used exclusively for mining does not require a Graphics Output.

#### Components

Group Graphics Processors together, build a separate memory bank, or spread both across the card. Every Graphics Processor, Graphics Memory block and output needs a face-to-face path back to the Graphics Controller through adjoining graphics electronics.
Across a cooling layer, leave a Graphics Processor or Graphics Memory block as a bridge. Pipes, thermal conductors, casing and inspection glass cannot carry this connection.

#### Processing Capacity

Each Graphics Processor contributes 16 GFLOPS of rated throughput. Mining shares effective processing capacity between targets. Each Graphics Memory block adds 512 MB of VRAM to this card and supports 2 displays.

#### Heat and passive cooling

Exposed surfaces and Cooling Fins provide passive cooling, while Thermal Conductors transfer heat towards fins or internal Coolant Pipes. Connect a liquid cooling circuit through outward-facing Coolant Port Casings, either as a parallel branch or in series with other hardware. GPU processing capacity decreases above 70 °C, with thermal protection suspending processing at 145 °C until the temperature falls to 105 °C.

<a id="help-hardware-displays"></a>
### Connect a terminal or display

Use a Computer Terminal for the desktop and a Display Panel for dashboards. Both receive their connection from an exterior Graphics Output on a formed Graphics Card.

#### How to use it

Connect the Computer Terminal to a Graphics Output, either directly or through a Display Bus, using compatible display cabling. Although the terminal has sockets on its sides and rear, only one can be connected at a time. A Basic Computer has its own control console and cannot drive an external terminal.

#### Useful upgrades

Branch display cabling at a Display Bus and allow a display slot for each logical screen. Assign a saved dashboard to a panel in Display Manager. Connecting a panel to an ordinary Network Switch will not provide a display signal.

<a id="help-category-power-and-cooling"></a>
## Power and cooling

<a id="help-power-generation"></a>
### Power generation

The Thermoelectric Generator produces Forge Energy (FE) from the temperature difference between its hot and cold sides. It does not consume fuel or require a computer.

> **Interface:** **Open construction guide** opens Basic generator (generator\_basic) in the construction guide.

#### Building your first generator

Craft a Thermoelectric Generator using raw Silverspar, then place it directly above lava. Attach a Cooling Fin to its top or either side, leaving the fin exposed to the surrounding air. You can also carry heat from lava to the bottom of the generator using Thermal Conductors.

Hold a Power Cable and right-click the red socket on the rear of the generator, then connect it to a red input socket on a Basic Computer, Power Input or Advanced Power Input. Pin bends along the route where needed.

#### Improving generation

Increasing the temperature difference between the hot and cold sides improves generation, up to a maximum of 64 FE/t per generator.

Attach additional Cooling Fins to the top and sides of the generator, or use Thermal Conductors to extend the cooling surfaces and support more fins. Each Thermal Conductor requires four Conductive Plates, four Iron Ingots and a Copper Block.

Packed Ice and Blue Ice can provide stronger cooling than the same number of directly attached Cooling Fins. Larger arrangements using Thermal Conductors and multiple exposed Cooling Fins can provide greater sustained generation.

#### Power cables

Power Cables carry Forge Energy (FE) along routes up to 128 blocks long. Each route connects one power output to one power input without branching, using one cable item per block of its length, rounded up.

MainFrame also supports conventional FE cables and power sources from other mods.

<a id="help-hardware-power"></a>
### Power cabinets

A power cabinet receives FE and supplies the computer. Backup Batteries keep it running when the incoming supply falls short.

> **Interface:** **In-line cabinet construction guide** opens In-line cabinet (power\_basic) in the construction guide.

> **Interface:** **Advanced cabinet construction guide** opens Advanced cabinet (power\_advanced) in the construction guide.

#### Construction

Place a Power Controller or Advanced Power Controller between two Hardware Connectors on opposite horizontal sides. Run each pole along a separate Circuit Trace to a different connector face on the CPU. Build the cabinet as a filled cuboid.

A standard cabinet requires at least one exterior Power Input, while an advanced cabinet requires at least one exterior Advanced Power Input. If you install batteries, use Backup Batteries in standard cabinets and Advanced Backup Batteries in advanced cabinets.

#### How to use it

Connect Power Cables to the red sockets or supply FE through an exposed face using conventional energy cables. A standard controller accepts and delivers up to 256 FE/t, while an advanced controller supports up to 1,024 FE/t. All inputs on the same cabinet share its throughput limit. Open Hardware and select Power to compare incoming supply, power draw and backup charge.

<a id="help-hardware-cooling"></a>
### Cooling and coolant circuits

Heat travels between neighbouring components and from exposed surfaces to the air. A cool exterior can hide a hot processor inside. Watch the hottest component and the sustained capacity in the CPU or Graphics tab under load.

> **Interface:** **Open construction guide** opens Single section (tank\_small) in the construction guide.

#### Reach the hottest parts

Give a small CPU or Graphics Card exposed faces, then add Cooling Fins where air can reach them. In a dense assembly, place Thermal Conductors between Processors and a fin or internal coolant pipe. Shorter thermal paths improve heat transfer. Leave a path for the graphics electronics when routing pipes through a card.

#### Build a continuous circuit

Fill the reservoir through a Reservoir Fluid Input, then run a Coolant Pipe from a Reservoir Circulation Supply to an outward-facing Coolant Port Casing. Connect the internal pipes to a second port and route the outlet back to a Reservoir Circulation Return. In a series circuit, coolant leaving one assembly flows directly into the next. Parallel circuits distribute coolant between separate branches before the water mixes again on the return path.

#### Read the loop

Open Hardware and choose Cooling. Compare supply and return temperatures for the circuit, then inlet, outlet and Heat to coolant for each assembly. A positive value means the water carries heat away. A negative value means the hardware absorbs heat from warmer water. Zero means there is no net transfer.

#### Manage the reservoir

Circulation returns the same water to the tank. Under sustained load, check temperatures after the reservoir has warmed up. To carry heat out of the system, extract Hot Water through a Reservoir Fluid Output when it reaches the export temperature and supply fresh water through the input. The output keeps the circuit's operating reserve.

<a id="help-input-coolant-capacity"></a>
### Coolant capacity (mB)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Total water capacity of the formed tank.

#### What works

Attach a Sensor to any block of a formed Coolant Reservoir.

#### Examples from this pack

- Coolant Reservoir · mainframe:coolant\_reservoir
- Reservoir Glass · mainframe:reservoir\_glass

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Compare capacity before and after expanding a tank.

<a id="help-input-coolant-volume"></a>
### Coolant volume (mB)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Water stored across the whole reservoir.

#### What works

Attach a Sensor to any block of a formed Coolant Reservoir.

#### Examples from this pack

- Coolant Reservoir · mainframe:coolant\_reservoir
- Reservoir Glass · mainframe:reservoir\_glass

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Start a fill pump when water runs low.

<a id="help-input-coolant-fill"></a>
### Coolant level (%)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Percentage of reservoir capacity occupied by water.

#### What works

Attach a Sensor to any block of a formed Coolant Reservoir.

#### Examples from this pack

- Coolant Reservoir · mainframe:coolant\_reservoir
- Reservoir Glass · mainframe:reservoir\_glass

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Keep a tank half full.

<a id="help-input-coolant-circulation"></a>
### Coolant circulation (mB/t)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Water driven around connected cooling circuits per tick.

#### What works

Attach a Sensor to any block of a formed Coolant Reservoir.

#### Examples from this pack

- Coolant Reservoir · mainframe:coolant\_reservoir
- Reservoir Glass · mainframe:reservoir\_glass

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Detect a stopped loop.

<a id="help-input-coolant-temperature"></a>
### Coolant temperature (°C)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Temperature of the mixed water, in degrees Celsius. An empty tank has no temperature reading.

#### What works

Attach a Sensor to any block of a formed Coolant Reservoir.

#### Examples from this pack

- Coolant Reservoir · mainframe:coolant\_reservoir
- Reservoir Glass · mainframe:reservoir\_glass

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Enable extraction once the water is hot enough.

<a id="help-input-coolant-heat"></a>
### Heat absorbed (mHU/t)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Net heat returned to the tank, in milli-Heat Units per tick (mHU/t). The CPU inspector shows Heat Units per tick (1 HU/t = 1,000 mHU/t).

#### What works

Attach a Sensor to any block of a formed Coolant Reservoir.

#### Examples from this pack

- Coolant Reservoir · mainframe:coolant\_reservoir
- Reservoir Glass · mainframe:reservoir\_glass

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Compare heat transfer at idle and under load. A cooler assembly can absorb heat from a warmer loop.

<a id="help-category-wiring-and-networking"></a>
## Wiring and networking

<a id="help-hardware-cables"></a>
### Network, display and power cabling

Patch leads, routed cables and concealed wiring all connect compatible sockets. Choose a patch lead for nearby equipment, a routed cable for longer exposed runs or concealed cable for connections through solid blocks.

#### Connection rules

All MainFrame cables are point-to-point connections between two sockets, with no direct branching or merging along the route. Use a Network Switch to split or combine network connections, or a Display Bus for display connections. Separate Graphics Controllers cannot share the same display network. Connect independent computer networks to separate sockets on a Network Router.

Power Cables connect one power output to one power input. They cannot be branched through Network Switches or Display Buses.

Multiple concealed cable colours can occupy the same block without connecting to one another. Wall-mounted switches and buses can be reversed when fully disconnected, allowing multiple sockets on either the exposed or concealed side.

> **Interface:** Two wiring diagrams compare a cable branching directly at a junction with the same branch split by a switch.

- Direct branch is invalid
- Branch through a switch
  - Switch

#### Find a compatible socket

Network sockets are usually orange or copper, Broadcast Hub member sockets are darker red, display sockets are teal, and power sockets are bright red. Aim directly at the socket you want to connect until its outline appears.

#### Connect a patch lead

Use a Network Patch Lead or Display Patch Lead on the first socket and then on the destination. Each lead is a single item that connects sockets up to eight blocks apart and can follow a short route around nearby obstructions when there is enough clearance.

#### Route a longer cable

Network Cable, Display Cable and Power Cable support routes up to 128 blocks long, while Fibre Network Cable supports up to 1,024 blocks. Right-click the first socket, then pin any necessary bends against floors or walls before connecting the destination socket. The placement preview highlights obstructions and shows how many cables you need. Completing a route uses one cable per block of its length, rounded up, from your inventory. Removing the connection returns the cable items paid for that connection.

#### Cancel or disconnect

Right-click in the air to cancel an unfinished cable run. To disconnect an exposed cable, sneak and right-click its occupied socket. For concealed wall connections, select the matching cable colour with the Wiring Tool, then sneak and right-click the occupied rear socket in the wiring overlay.

<a id="help-hardware-network"></a>
### Network controllers and addresses

A Network Controller connects a modular computer to Sensors, Actuators and other peripherals. Displays use their own cable route from a Graphics Output.

> **Interface:** **Open construction guide** opens Wired controller (network\_socket) in the construction guide.

#### Construction

Place a Hardware Connector against the Network Controller, then run a dedicated trace to a free CPU connector face. Each controller adds 64 device addresses, subject to the server's network limit.

#### How to use it

Connect network cables to the controller's orange sockets, using Network Switches to distribute connections. Open Devices to inspect connected peripherals, or select Networking in Hardware to check available addresses. To share readings and controls between independent computers, connect their networks to a Network Router.

<a id="help-hardware-freestanding"></a>
### Freestanding switches and display buses

Distribute an exposed network or display connection to four devices.

#### How to use it

Place the unit facing you. Connect the incoming cable to the single rear socket, then connect devices to the four front sockets. Both units work without a supporting block.

#### What works

Use a Network Patch Lead, Network Cable or Fibre Network Cable with the switch. Use a Display Patch Lead or Display Cable with the bus.

#### Examples from this pack

- Freestanding Network Switch · mainframe:freestanding\_network\_switch
- Freestanding Display Bus · mainframe:freestanding\_display\_bus

<a id="help-hardware-concealed"></a>
### Run cable inside a wall

Concealed Network Cable and Concealed Display Cable carry a connection through solid blocks. The Wiring Tool shows the path and the rear sockets on the face where a wall-mounted switch or bus is attached.

#### Lay the route

Hold the Wiring Tool in your main hand and the matching concealed cable reel in your offhand. Sneak and scroll to choose a colour, then right-click each solid block along the route. Keep the colour consistent for the whole run. Different colours can share a block and stay separate, so each rear socket can carry an independent connection through the same wall.

#### Connect a rear socket

With the Wiring Tool in your main hand and the matching cable reel in your offhand, right-click a free rear socket when it highlights. If the block does not contain a cable of the selected colour, a short plug stub will appear. Use the Wiring Tool beside the socket to install the matching cable. To remove a concealed cable segment, sneak and use the Wiring Tool on the wired block away from its sockets.

#### Reverse a wall switch or bus

Disconnect all cables, then sneak and use the casing away from the sockets. You can do this with either hand full or empty. This swaps the single connection and the bank of two, six or twelve sockets between front and rear. Freestanding switches and buses have a fixed layout.

<a id="help-hardware-broadcast"></a>
### Broadcast Hub

A Broadcast Hub groups Sensors or Actuators on a single network branch. Select it to read the group or operate its Actuators together. The hub itself uses no network address.

#### Examples from this pack

- Broadcast Hub · mainframe:group\_hub
- Sensor · mainframe:sensor
- Actuator · mainframe:actuator

#### How to use it

Connect the central rear socket to the network. Each red front socket accepts one Sensor or Actuator. For a grouped reading, choose a measurement that all the connected Sensors support.

#### Try this

Mount an Actuator on each redstone lamp and connect each one to a separate red socket on the Broadcast Hub. Select the hub in the automation's Output node to switch all the lamps together.

<a id="help-hardware-wireless"></a>
### Extend a network wirelessly

Use a pair of Wireless Bridges to join two wired sections of one computer's network across a gap.

#### How to use it

Cable a bridge into each section. Right-click each bridge, or select it in Devices, and set both to the same positive whole-number frequency. Both must have the same owner, be loaded in the same dimension and be within 1024 blocks of each other.

#### A device is missing

Use a different frequency for each nearby pair of Wireless Bridges, as sharing a frequency with a third bridge in range prevents the link from forming. If the connection fails, check the remote bridge and connection status in Devices. Avoid creating network loops or connecting independent computers through Wireless Bridges. Clear the frequency to disconnect the bridge.

<a id="help-hardware-router"></a>
### Network Router

A Network Router allows computers to read Sensors and control Actuators on other connected networks, subject to access permissions. Each computer retains its own processing capacity, memory, storage and device addresses. Both computers must be online for remote readings and controls to work.

#### Examples from this pack

- Network Router · mainframe:network\_router
- Network Cable · mainframe:network\_cable

#### How to use it

Connect each computer's network to a separate socket on the same Network Router. All four sockets are bidirectional, and connections are established automatically when the cables are attached.

#### Settings

If two computers attempt to control the same Actuator, the computer that owns the output takes priority.

<a id="help-tablet"></a>
### Remote tablet access

The Tablet opens the desktop of a paired modular computer from a distance. It is different from the Guide Tablet, which opens Help without connecting to a computer.

> **Interface:** **Open construction guide** opens Local antenna (array\_local) in the construction guide.

#### What you need

With the Tablet in your main hand and your offhand empty, sneak and right-click the CPU Control Unit to pair it. Use the paired Tablet while aiming into the air to open the desktop. The computer needs power, working graphics and a connected Communications Array, and must remain loaded. The Tablet uses the same computer and access permissions as the terminal.

- Wireless Terminal · mainframe:tablet
- Communications Array · mainframe:communications\_array

#### Construction

Build a filled cuboid with one Communications Array and at least one Antenna Element or Quantum Antenna. One Quantum Antenna is allowed per assembly. Place a Hardware Connector against the array or an antenna and run a dedicated trace to the CPU.

#### Useful upgrades

Each antenna block adds 64 blocks of range, up to 16384 blocks from the array. A Quantum Antenna also allows access from another dimension while the computer is loaded.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-start-access"></a>
### Ownership and multiplayer access

Equipment belongs to the player who placed it. Wired connections and remote access still respect ownership and claims.

#### Share a workshop

Where FTB Teams is installed, teammates can use compatible equipment. FTB Chunks protection also applies if installed. An authorised player needs permission to interact with the computer and devices, and permission to build along a cable route.

#### Remote connections

Keep the computer and any devices you want to access loaded. Tablet pairing and router connections do not load chunks or grant additional access permissions. If a connection stops at a claim boundary, check permissions on both sides.

<a id="help-category-production"></a>
## Production

<a id="help-production-induction-furnace"></a>
### Induction Furnace

The Induction Furnace processes ordinary smelting recipes, including recipes added by other mods, without requiring fuel. Each completed operation produces the recipe's normal output.

#### How to use it

Place smeltable materials into the New material input slot, or shift-click them from your inventory. The furnace automatically creates or populates a production row for the corresponding output.

Click a resource name to configure its production settings, including priority and batch quantity. Select Fixed batch to stop production after a specified quantity has been produced.

Production rows remain available until you remove them, even after they run out of materials. To remove a row, empty its input and output slots, click the resource name to open its production settings, then choose Remove and confirm. You can insert materials and collect items even while the connected computer is offline.

#### Power and processing

The furnace requires a network connection to a powered Basic Computer or modular computer. It does not require its own FE supply.

The furnace shares the computer's processing capacity with its other workloads. CPU allocation is automatic by default. Choose Limited in Settings to restrict the furnace to a percentage of the computer's effective processing capacity.

#### Expanding production

Processing speed: Increase your computer's processing capacity by adding Processors or optimising its CPU layout. Upgrade from a Basic Computer to a modular computer for greater performance.

Production capacity: Connect additional Induction Furnaces to process more materials simultaneously. Ensure your computer has sufficient processing capacity to support the additional workloads.

<a id="help-production-industrial-press"></a>
### Industrial Press

The Industrial Press forms Silverspar into Conductive Plates, Cinderglass into Optical Lenses, and Electronic Substrates, Silverspar and Redstone into Logic Wafers, and produces larger batches of useful construction parts and components. A Basic Computer can operate the press while you prepare the hardware for your first modular computer.

#### How to use it

Connect the orange socket on the rear of the press to a powered computer, then open the press and choose a recipe. A production row appears with a slot for each ingredient and a separate output slot. Hover over an ingredient slot to see how much the recipe needs.

Place the required materials in those slots, or shift-click matching items from your inventory. The press begins work when all ingredients are available and the output slot has enough room for a complete batch. Collect the finished items from the output slot. The row remains until you remove it, and all its buffered items must be collected before removal.

#### Power and processing

The press shares its computer's processing capacity and uses the computer's power supply. It does not need fuel or a separate power connection. Open Settings to limit its CPU allocation or configure item transfers.

Recipes consume their ingredients and produce their complete output together when a batch finishes. Fixed batch quantities are rounded up to a whole recipe batch. A blocked output pauses production without consuming more materials.

<a id="help-production-laser-fabricator"></a>
### Laser Fabricator

The Laser Fabricator uses Cinderglass optics to make Integrated Circuits from Logic Wafers, Gold Nuggets and Circuit Traces. It also offers efficient batch recipes for processors and memory, making it useful as your computing infrastructure grows.

#### How to use it

Connect the orange socket on the rear of the fabricator to a powered computer, then open it and choose a recipe. Supply the ingredients shown in the production row, either through their slots or by shift-clicking matching items from your inventory. Hover over the slots to check the quantities needed for each batch.

The fabricator starts when all ingredients are available and its output slot can hold the complete result. Collect the finished components from that slot, or configure item transfers in Settings. Remove a production row only after collecting all of its remaining ingredients and output.

#### Power and processing

A Basic Computer can operate the Laser Fabricator, so you can make the Integrated Circuits needed to build your first modular computer. The fabricator shares its host computer's processing capacity and power supply, and needs no separate power connection.

Use Fixed batch to make a limited quantity or Unlimited to keep producing while materials are available. Fixed batch quantities are rounded up to a whole recipe batch. Ingredients are consumed together when each complete batch finishes.

<a id="help-app-manufacturing"></a>
### Manufacturing

Select a connected machine by name in the sidebar. The Induction Furnace and Mineral Extractor create production rows when compatible materials are supplied. Use Choose recipe on an Industrial Press or Laser Fabricator to select a recipe and see its ingredients. The Material Synthesiser uses Add output to select an item to produce from stored signatures. Use the controls in each production row to change its priority, batch quantity or enabled state, and use Settings to configure CPU allocation and item transfers.

#### What you need

Right-click a machine to open its production controls and move items between its buffers and your inventory. The inventory remains accessible even if the connected computer is offline. For production, connect the orange network socket on the rear of the machine to a suitable powered computer.

- Material Synthesiser · mainframe:material\_synthesiser
- Induction Furnace · mainframe:induction\_furnace
- Industrial Press · mainframe:industrial\_press
- Laser Fabricator · mainframe:laser\_fabricator

#### Item transfers

In Settings, choose each face's item access and add any items that face should accept. An empty filter allows any item. Put a furnace input against a synthesiser output and enable automatic export on the synthesiser. When one destination fills, other outputs can still run.

#### Estimated workload

Manufacturing machines share the computer's available processing capacity with its other workloads. Open a machine's Settings to choose automatic CPU allocation or limit its share. The Basic Computer can operate an Induction Furnace, Mineral Extractor, Industrial Press or Laser Fabricator within its shared 4 MIPS capacity. The Material Synthesiser requires a modular computer and accessible stored signatures.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-mining"></a>
### Mining

Choose Add Signature, then choose the resource. The target starts enabled. Select its row to pause it, change its priority or assign a specific Graphics Card. A Material Synthesiser turns completed signatures into items.

#### What you need

Connect a Graphics Card with at least one Graphics Processor and enough memory for the target, along with a hard drive containing at least one Disk Platter Bank. Open Manage platters in the Mining application and assign an empty platter to Material Data.

- Graphics Processor · mainframe:graphics\_processor
- Disk Platter Bank · mainframe:drive\_platter

#### Useful upgrades

Each active mining target reserves VRAM on a single Graphics Card while it can operate. A target must wait if no individual card has sufficient free VRAM, even when enough memory is available across several cards. Add Graphics Memory to run more mining targets simultaneously, or Graphics Processors to increase production speed.

#### Progress and storage

Progress shows the GPU work completed so far, while the estimated production rate shows how many signatures the computer can produce per minute at its current throughput. Pausing a target keeps its progress. If mining is waiting for storage, check the warning above the signature table and use Manage platters to inspect or change your storage allocation.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-production-partitions"></a>
### Hard drives and platter allocation

A hard drive consists of one Hard Drive Controller and one or more Disk Platter Banks in a filled cuboid, connected to the CPU by a traced Hardware Connector. Platters assigned to Reporting store recorded readings, while Material Data platters store resource signatures. You can open Manage platters from Hardware, Mining or the Storage section of Analytics to view and configure your connected platters.

> **Interface:** **Open construction guide** opens Starter drive (drive\_small) in the construction guide.

#### How to use it

New platters are assigned to Reporting by default. To change a platter's assignment, use the dropdown in its row in Manage platters. A platter can only be reassigned while it is empty.

Select a platter and choose Locate to highlight its physical location in the world. To delete its contents, choose Clear readings or Clear signatures, depending on its current assignment. Clearing a platter permanently deletes its stored data, whereas removing the physical block preserves both its contents and assignment.

<a id="help-production-material-synthesiser"></a>
### Material Synthesiser

A Material Synthesiser turns a stored signature into one physical item. It shares the connected computer’s processing capacity.

#### How to use it

Choose Add output and select a resource from the catalogue. Take items from its output slot, connect item transport or enable automatic export to move them to an adjacent inventory.

#### Production and processing

The Material Synthesiser can continue using stored signatures from accessible Material Data platters even while GPU mining is paused. If a recipe's output buffer fills, only that recipe pauses. Select Limited in Settings to restrict the combined CPU allocation of all recipes.

<a id="help-production-io"></a>
### Machine item delivery

The Material Synthesiser and Induction Furnace transfer items through their front, top, bottom and side faces. In Settings, configure each face to match the inventories or transport equipment connected to it. Furnace faces can accept input, provide output, do both or be disabled, while synthesiser faces can provide output or be disabled. When viewed from behind, the smaller socket at the upper left is reserved for the network connection.

#### How to use it

Open Settings to configure item access and any filters for the faces you want to use. To feed a furnace from a synthesiser, connect the synthesiser's output face to a furnace input face with item transport, or place those faces against one another and enable automatic export on the synthesiser. Use Add output on the synthesiser to choose the resource to produce; the furnace creates its production row when compatible smeltable materials arrive.

#### Buffers and automatic export

Each recipe has its own buffer. Automatic export cycles through eligible slots and faces. A full destination leaves the items in their source buffer until space opens.

<a id="help-production-line"></a>
### Iron and copper production

Assign an empty Disk Platter Bank to Material Data. Enable the Raw Iron and Raw Copper signatures with Automatic card selection. In the bundled catalogue, each needs 256 MB of VRAM. Both fit on a card with 512 MB free or on separate cards with room for one each.

#### How to use it

Choose Add output on the Material Synthesiser and configure both raw metals. Enable item output on the side facing the Induction Furnace, position one of the furnace's input faces against it and enable automatic export on the synthesiser. The furnace sets up Iron Ingot and Copper Ingot production as it receives the raw metals.

- Raw Iron · minecraft:raw\_iron
- Raw Copper · minecraft:raw\_copper

#### Try this

If iron fills its output buffer, copper can still run. Take the iron or attach item transport to free its buffer. Batch counts track finished items even after extraction.

<a id="help-category-automation"></a>
## Automation

<a id="help-hardware-devices"></a>
### Mount Sensors and Actuators

A Sensor detects nearby players or reads the block behind its mounting face. An Actuator applies an automation's output to its attached block. Their exposed orange sockets provide alternative cable entry points for a single network connection.

#### How to use it

Mount a Sensor on an inventory, tank, battery or other supported block, or place it where you want to detect nearby players. The chosen side matters on machines with separate inputs and outputs. Mount an Actuator on a lamp to control it with redstone, or on a side pad of a Resource Interface to control transfers. Connect the devices to the network and right-click them to open their settings. To adjust player detection, right-click the Sensor and choose Detection range, or select the Sensor in MainFrame OS under Devices and open Settings.

#### Settings

Give Sensors and Actuators descriptive names so you can identify them in Devices and when configuring automations. Select the appropriate devices in the automation editor and configure its condition before enabling it. On a Resource Interface, the output can switch between transfer profiles, provided the resource openings remain clear.

<a id="help-redstone"></a>
### Redstone output

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

An Actuator can control a redstone lamp, piston or other compatible block. On the Basic Computer, set the signal strength from 0 to 15 in Automation.

#### What works

Lamps, pistons and other blocks you can power with redstone. If a machine has a redstone setting, set it to run when powered.

#### Examples from this pack

- Actuator · mainframe:actuator
- Redstone Lamp · minecraft:redstone\_lamp
- Piston · minecraft:piston

#### How to use it

Mount the Actuator on the block you want to control. On a Basic Computer, choose it under Then and configure the redstone output. On a modular computer, select it in an Output node and connect that node to the condition that should activate it.

#### Try this

Put an Actuator on the hopper that feeds your furnace. When the output chest holds a stack of iron ingots, power the hopper to pause the ore feed.

<a id="help-gate"></a>
### Resource Interface control

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Use an Actuator to open or close a Resource Interface. You can also filter which items get through.

#### What works

Place the Resource Interface between your transport and its destination. Mount the Actuator on one of the four pads around the middle and connect its Network Cable. The two openings carry resources.

#### Examples from this pack

- Actuator · mainframe:actuator
- Resource Interface · mainframe:resource\_interface

#### How to use it

Choose the Actuator in an Output node. Under When on and When off, pick what the interface should let through.

#### Try this

If you’re short on gold, let only gold ingots through. Once you have enough, let iron through as well.

<a id="help-node-sensor"></a>
### Sensor input

Read a number from a Sensor, such as the number of logs in a barrel.

#### Settings

Choose the Sensor and what to measure. For item, fluid and chemical counts, you can also choose a particular resource.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Oak logs
2. **Compare** · At most 499 *(Incoming from node 1)*
3. **Output** · Tree farm *(Incoming from node 2)*

#### Try this

Feed the barrel’s oak log count into Compare to decide when to run your tree farm.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-node-threshold"></a>
### Compare

Check whether a reading is at least or at most the value you set.

#### Settings

Choose At least or At most and enter the value that activates the output. Use Reset margin to set how far the reading must move back before the output switches off.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Oak logs
2. **Compare** · At most 499 *(Incoming from node 1)*
3. **Output** · Tree farm *(Incoming from node 2)*

#### Try this

With At most 499 and a Reset margin of 100, the farm starts at 499 logs or fewer and stops at 599 or more.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-node-and"></a>
### AND

Switch on only while both conditions are true.

#### Settings

Connect one condition to each of the two inputs.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Battery %
2. **Sensor input** · Coal count
3. **Compare** · At most 25% *(Incoming from node 1)*
4. **Compare** · At least 1 *(Incoming from node 2)*
5. **AND** · Both true *(Incoming from node 3, 4)*
6. **Output** · Generator *(Incoming from node 5)*

#### Try this

Run a fuel-burning generator from another mod only when the battery is low and there is coal in the fuel chest.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-node-or"></a>
### OR

Switch on when either condition is true.

#### Settings

Connect one condition to each input. Both readings must be available, even if one condition is already true.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Water tank %
2. **Sensor input** · Battery %
3. **Compare** · At most 25% *(Incoming from node 1)*
4. **Compare** · At most 25% *(Incoming from node 2)*
5. **OR** · Either true *(Incoming from node 3, 4)*
6. **Output** · Lamp *(Incoming from node 5)*

#### Try this

Light a warning if the water tank is low or the battery is low.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-node-not"></a>
### NOT

Turn on when the input is off and turn off when the input is on.

#### Settings

The NOT node takes one condition and produces a result only when its input is available.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Energy flow
2. **Compare** · At least 1 FE *(Incoming from node 1)*
3. **NOT** · No power flow *(Incoming from node 2)*
4. **Output** · Lamp *(Incoming from node 3)*

#### Try this

Turn on a warning light when a machine stops receiving power.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-node-delay"></a>
### Delay

Wait before switching on or off.

#### Settings

Choose whether to delay switching on or switching off. Enter the delay in seconds or ticks. If the input changes back before the delay is up, the wait starts over.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Players nearby
2. **Compare** · At least 1 *(Incoming from node 1)*
3. **Delay** · Off after 15 s *(Incoming from node 2)*
4. **Output** · Lamp *(Incoming from node 3)*

#### Try this

Delay turning off by 15 seconds so the lights stay on when someone steps out briefly.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-node-clock"></a>
### Repeating timer

Switch on for part of each repeating cycle.

#### Settings

Set Repeat every to the length of the cycle. Set On for to the time the output should stay on. You can enter both times in seconds or ticks.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Repeating timer** · 2 s on / 10 s
2. **Output** · Piston *(Incoming from node 1)*

#### Try this

Set Repeat every to 10 seconds and On for to 2 seconds to make a piston push cobblestone out of a generator. Enabling the timer can start it partway through a cycle.

#### When a reading is missing

Timers use world time and run without a Sensor while the computer has power.

<a id="help-node-trend"></a>
### Recorded change

Measure the change in a recorded reading. Negative values indicate a decrease.

#### Settings

Record a Sensor reading in Analytics first. In Recorded change, choose the same Sensor, reading and resource, then set how far back to look.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Recorded change** · FE over 10 s
2. **Compare** · At most −5000 *(Incoming from node 1)*
3. **Output** · Lamp *(Incoming from node 2)*

#### Try this

To warn when a battery loses 5,000 FE, look back 10 seconds and set Compare to At most −5000. If you record less often, the two readings may be farther apart.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-node-action"></a>
### Output

Tell an Actuator what to do when its input is on or off.

#### Settings

Choose an Actuator and connect a condition. Each Actuator shows the block it controls. For a Resource Interface, choose which transfers to allow under When on and When off.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Gold ingots
2. **Compare** · At most 16 *(Incoming from node 1)*
3. **Output** · Transfer profiles *(Incoming from node 2)*

#### Try this

When gold is low, allow only gold through an interface. When stock recovers, allow iron too.

#### When a reading is missing

If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.

<a id="help-example-light"></a>
### Presence lighting

Turn the lights on when someone walks in. Leave them on for 15 seconds after the last player leaves.

#### Equipment

A Sensor in the room, a lamp and a networked Actuator on the lamp.

- Sensor · mainframe:sensor
- Actuator · mainframe:actuator
- Redstone Lamp · minecraft:redstone\_lamp

#### Settings

Choose Players nearby in Sensor input. Set Compare to At least 1. In Delay, choose Delay turning off and enter 15 seconds. Select the lamp’s Actuator in Output.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Players nearby
2. **Compare** · At least 1 *(Incoming from node 1)*
3. **Delay** · Off after 15 s *(Incoming from node 2)*
4. **Output** · Lamp *(Incoming from node 3)*

#### What happens

The light comes on when someone enters. If anyone returns within 15 seconds, it stays on.

<a id="help-example-generator"></a>
### Run a fuel-burning generator on demand

Run a fuel-burning generator from another mod when your battery needs charging and coal is available.

#### Equipment

A battery, a coal container and a Sensor on each. Attach an Actuator to a compatible fuel-burning generator from another mod and configure the generator to run on a redstone signal.

- Coal · minecraft:coal
- Sensor · mainframe:sensor
- Actuator · mainframe:actuator

#### Settings

For the battery, compare Battery charge (%) with At most 25%. For the fuel container, compare Item count for Coal with At least 1. Connect both Compare nodes to AND, then connect AND to an Output node and select the generator's Actuator.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Battery %
2. **Sensor input** · Coal count
3. **Compare** · At most 25% *(Incoming from node 1)*
4. **Compare** · At least 1 *(Incoming from node 2)*
5. **AND** · Both true *(Incoming from node 3, 4)*
6. **Output** · Generator *(Incoming from node 5)*

#### What happens

The generator runs at 25% charge or below while coal is available. It stops when charge rises above 25% or the coal runs out.

<a id="help-example-stock"></a>
### Stock-controlled tree farm

Run the farm when the log barrel is getting low.

#### Equipment

A barrel for oak logs, a Sensor on the barrel and an Actuator on a tree farm set to run on a redstone signal.

- Barrel · minecraft:barrel
- Oak Log · minecraft:oak\_log
- Sensor · mainframe:sensor
- Actuator · mainframe:actuator

#### Settings

In Sensor input, choose Item count and Oak Log. In Compare, choose At most 499 and set Reset margin to 100. Select the farm’s Actuator in Output.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Oak logs
2. **Compare** · At most 499 *(Incoming from node 1)*
3. **Output** · Tree farm *(Incoming from node 2)*

#### What happens

The farm starts at 499 logs or fewer. Once running, it keeps cutting until the barrel holds at least 599 logs.

<a id="help-example-filter"></a>
### Prioritise production with filters

Send only gold while your stock is low. Let iron through once you have enough gold.

#### Equipment

A Sensor on your gold storage and an Actuator on the Resource Interface that feeds the line.

- Resource Interface · mainframe:resource\_interface
- Gold Ingot · minecraft:gold\_ingot
- Iron Ingot · minecraft:iron\_ingot

#### Settings

Count gold ingots and set Compare to At most 16. In Output, choose Allow transfers and Allow listed for both profiles, then list only Gold Ingot under When on and both Gold Ingot and Iron Ingot under When off.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Sensor input** · Gold ingots
2. **Compare** · At most 16 *(Incoming from node 1)*
3. **Output** · Transfer profiles *(Incoming from node 2)*

#### What happens

At 16 gold ingots or fewer, only gold can pass. Above 16, both items can pass. If the Sensor reading goes missing, the gate closes.

<a id="help-example-cycle"></a>
### Repeating machinery cycle

Give a machine a regular pulse without building a redstone clock.

#### Equipment

A piston or redstone-controlled machine and a networked Actuator.

- Actuator · mainframe:actuator
- Piston · minecraft:piston

#### Settings

In Repeating timer, set Repeat every to 10 seconds and On for to 2 seconds. Connect the timer to Output and select the piston’s Actuator.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Repeating timer** · 2 s on / 10 s
2. **Output** · Piston *(Incoming from node 1)*

#### What happens

The piston extends for two seconds, then stays retracted for eight seconds before the cycle repeats.

<a id="help-example-fall"></a>
### Warn about a falling energy reserve

Detect a sudden power drain even when the battery is still mostly full.

#### Equipment

A Sensor on the battery, recording storage and an Actuator on a warning lamp.

- Hard Drive Controller · mainframe:drive\_controller
- Disk Platter Bank · mainframe:drive\_platter
- Redstone Lamp · minecraft:redstone\_lamp

#### Settings

Record Stored energy (FE) in Analytics. In Recorded change, choose that battery reading and look back 10 seconds. Set Compare to At most −5000 and select the lamp’s Actuator in Output.

#### Node connections

> **Interface:** The diagram shows signal flow from the numbered source nodes to each downstream node.

1. **Recorded change** · FE over 10 s
2. **Compare** · At most −5000 *(Incoming from node 1)*
3. **Output** · Lamp *(Incoming from node 2)*

#### What happens

Once the drive has recorded both readings, the lamp comes on if the battery has lost at least 5,000 FE between them.

<a id="help-input-player-nearby"></a>
### Players nearby

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Count nearby players in each direction from the Sensor, including above and below. Detection range defaults to 6 blocks and can be set from 1 to 32 blocks. Spectators are ignored.

#### What works

Put the Sensor in the area where you want to count players.

#### Examples from this pack

- Sensor · mainframe:sensor
- Stone · minecraft:stone

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Keep workshop lights on while someone is inside.

<a id="help-input-redstone-input"></a>
### Redstone signal

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure the redstone signal at the attached block, from 0 to 15.

#### What works

Blocks that give off a redstone signal on the side touching the Sensor.

#### Examples from this pack

- Block of Redstone · minecraft:redstone\_block

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Use a lever to put a production line in maintenance mode.

<a id="help-input-item-count"></a>
### Item count

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Count the items in the block the Sensor is attached to. Choose an item to count just that type. On machines with separate inputs and outputs, the side you use matters.

#### What works

Chests, barrels and machines with item slots. If a machine has separate inputs and outputs, put the Sensor on the side you want to read.

#### Examples from this pack

- Chest · minecraft:chest
- Barrel · minecraft:barrel
- Basic Energy Cube · mekanism:basic\_energy\_cube *(requires Mekanism)*

> **Interface:** The following section appears only with Mekanism installed.

#### Inside an Energy Cube

An Energy Cube has two item slots for charging and discharging items. To count them, enable item input, output or both on the side touching the Sensor. To check the battery charge, choose Battery charge (%).

#### How to use it

In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.

#### Try this

Start your tree farm when the barrel has fewer than 500 oak logs.

<a id="help-input-item-flow"></a>
### Items transferred / 20 ticks

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Count the items that passed through the Resource Interface in the last 20 ticks (one game second).

#### What works

A MainFrame Resource Interface on the line you want to measure.

#### Examples from this pack

- Resource Interface · mainframe:resource\_interface

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Turn on a warning light if items are waiting to be processed but nothing has passed through the interface for 10 seconds.

<a id="help-input-ae2-monitor-items"></a>
### ME monitor stock

> **Interface:** Requires Applied Energistics 2 on Minecraft 1.21.1, 26.1.2.

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Count the items in your ME network that match the one shown on the ME Storage Monitor.

#### What works

An ME Storage Monitor on an active AE2 network you have permission to use.

#### Examples from this pack

- ME Storage Monitor · ae2:storage\_monitor *(requires Applied Energistics 2)*

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Start smelting glass when the ME network runs low on glass.

<a id="help-input-stored-fe"></a>
### Stored energy (FE)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how much energy the battery or machine holds, in FE.

#### What works

Modded batteries and machines with an energy buffer (FE).

#### Examples from this pack

- Power Controller · mainframe:power\_controller
- Basic Energy Cube · mekanism:basic\_energy\_cube *(requires Mekanism)*

#### How to use it

Place a Sensor on the battery or machine and check its reading in Devices under Live preview. If the machine has side settings, use a side that accepts or supplies FE.

#### Try this

Switch on a redstone-controlled generator from another mod when your battery reserve drops below 20,000 FE.

<a id="help-input-fe-capacity"></a>
### Energy capacity (FE)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how much energy the battery or machine can hold, in FE.

#### What works

Modded batteries and machines with an energy buffer (FE).

#### Examples from this pack

- Power Controller · mainframe:power\_controller
- Basic Energy Cube · mekanism:basic\_energy\_cube *(requires Mekanism)*

#### How to use it

Place a Sensor on the battery or machine and check its reading in Devices under Live preview. If the machine has side settings, use a side that accepts or supplies FE.

#### Try this

Compare your battery bank’s capacity with the amount of energy your base uses overnight.

<a id="help-input-fe-percent"></a>
### Battery charge (%)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how full the battery is. For a group, the Sensor adds up the charge and capacity of all the batteries. There’s no reading if the bank has no capacity.

#### What works

Modded batteries and machines with an energy buffer (FE).

#### Examples from this pack

- Power Controller · mainframe:power\_controller
- Basic Energy Cube · mekanism:basic\_energy\_cube *(requires Mekanism)*

#### How to use it

Place a Sensor on the battery or machine and check its reading in Devices under Live preview. If the machine has side settings, use a side that accepts or supplies FE.

#### Try this

Switch on a redstone-controlled generator from another mod when your battery charge falls to 25%.

<a id="help-input-energy-flow"></a>
### Energy transferred / 20 ticks (FE)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure how much energy passed through the Resource Interface in the last 20 ticks, in FE.

#### What works

A MainFrame Resource Interface on the line you want to measure.

#### Examples from this pack

- Resource Interface · mainframe:resource\_interface

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Monitor the power going into your factory to see how much it draws while running.

<a id="help-input-mekanism-joules"></a>
### Stored energy (J)

> **Interface:** Requires Mekanism on Minecraft 1.21.1.

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how much energy a Mekanism machine holds, in joules (J).

#### What works

Mekanism batteries and machines that store energy. Choose a side with energy input or output enabled.

#### Examples from this pack

- Basic Energy Cube · mekanism:basic\_energy\_cube *(requires Mekanism)*

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Turn on a generator when your Energy Cube drops below 10,000 J.

<a id="help-input-stored-fluid"></a>
### Stored fluid (mB)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how much fluid the tanks hold, in millibuckets (mB). One bucket is 1,000 mB.

#### What works

Tanks and machines that hold fluid. On a machine with several tanks, attach the Sensor to the side for the tank you want.

#### How to use it

In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.

- Water · minecraft:water
- Lava · minecraft:lava

#### Try this

Open a water supply while a tank holds less than two buckets.

<a id="help-input-fluid-capacity"></a>
### Fluid capacity (mB)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how much of the selected fluid the tanks can hold. This includes empty tanks that can accept it.

#### What works

Tanks and machines that hold fluid. On a machine with several tanks, attach the Sensor to the side for the tank you want.

#### How to use it

In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.

- Water · minecraft:water
- Lava · minecraft:lava

#### Try this

Before you move a lava tank, check the receiving tanks’ lava capacity and how much lava they already hold. The difference tells you how much you can drain into them.

<a id="help-input-fluid-percent"></a>
### Fluid level (%)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check the tank level for the fluid you chose. For grouped tanks, this shows how full they are overall. If none can hold that fluid, there’s no reading.

#### What works

Tanks and machines that hold fluid. On a machine with several tanks, attach the Sensor to the side for the tank you want.

#### How to use it

In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.

- Water · minecraft:water
- Lava · minecraft:lava

#### Try this

Stop the pump when the water tank is 90% full.

<a id="help-input-fluid-flow"></a>
### Fluid transferred / 20 ticks (mB)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure how much fluid passed through the Resource Interface in the last 20 ticks, in millibuckets (mB).

#### What works

A MainFrame Resource Interface on the line you want to measure.

#### Examples from this pack

- Resource Interface · mainframe:resource\_interface

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Watch how much water your boiler receives to see whether the supply can keep up.

<a id="help-input-mekanism-chemical"></a>
### Stored chemical

> **Interface:** Requires Mekanism on Minecraft 1.21.1.

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how much chemical the tanks hold, in millibuckets (mB).

#### What works

Mekanism tanks and machines that store chemicals. Choose a side set up for chemicals.

#### Examples from this pack

- Basic Chemical Tank · mekanism:basic\_chemical\_tank *(requires Mekanism)*

#### How to use it

In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.

- Oxygen · mekanism:oxygen *(requires Mekanism)*

#### Try this

Start oxygen production when your reserve falls below 4,000 mB.

<a id="help-input-chemical-capacity"></a>
### Chemical capacity (mB)

> **Interface:** Requires Mekanism on Minecraft 1.21.1.

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how much of the selected chemical the tanks can hold. This includes empty tanks that can accept it.

#### What works

Mekanism tanks and machines that store chemicals. Choose a side set up for chemicals.

#### Examples from this pack

- Basic Chemical Tank · mekanism:basic\_chemical\_tank *(requires Mekanism)*

#### How to use it

In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.

- Oxygen · mekanism:oxygen *(requires Mekanism)*

#### Try this

Compare Chemical capacity with Stored chemical for the same tanks and selected chemical. Subtract the stored amount from the capacity to find how much room is available for the next batch.

<a id="help-input-chemical-percent"></a>
### Chemical level (%)

> **Interface:** Requires Mekanism on Minecraft 1.21.1.

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check the tank level for the chemical you chose. For grouped tanks, this shows how full they are overall. If none can hold that chemical, there’s no reading.

#### What works

Mekanism tanks and machines that store chemicals. Choose a side set up for chemicals.

#### Examples from this pack

- Basic Chemical Tank · mekanism:basic\_chemical\_tank *(requires Mekanism)*

#### How to use it

In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.

- Oxygen · mekanism:oxygen *(requires Mekanism)*

#### Try this

Start making oxygen again when the tank drops to 25%.

<a id="help-input-mekanism-chemical-flow"></a>
### Chemical transferred / 20 ticks

> **Interface:** Requires Mekanism on Minecraft 1.21.1.

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure how much chemical passed through the Resource Interface in the last 20 ticks, in millibuckets (mB).

#### What works

A MainFrame Resource Interface on the line you want to measure.

#### Examples from this pack

- Resource Interface · mainframe:resource\_interface

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Turn on a warning light if your ore line stops receiving oxygen and the machine’s oxygen tank is nearly empty.

<a id="help-input-create-rpm"></a>
### Rotation speed (RPM)

> **Interface:** Requires Create on Minecraft 1.21.1.

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure shaft speed in revolutions per minute (RPM).

#### What works

Create shafts and machines with a shaft connection. Attach the Sensor to the shaft end.

#### Examples from this pack

- Shaft · create:shaft *(requires Create)*

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Sound an alarm when the shaft driving your mill stops.

<a id="help-input-cpu-work"></a>
### CPU work (MIPS)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Shows the CPU work recorded at the time of the sample, expressed in MIPS. The reading includes the operating system and the work carried out by the computer's active workloads.

#### What works

Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.

#### Examples from this pack

- CPU Control Unit · mainframe:cpu\_control

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Check the CPU workload before and after you switch on a second farm.

<a id="help-input-cpu-utilisation"></a>
### CPU utilisation (%)

Shows the share of available CPU processing capacity used by the operating system and its workloads, based on recent activity. Compare utilisation with CPU temperature and processing capacity in Hardware when investigating work that is waiting.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the source named System · followed by your CPU's name, then select this measurement. The computer provides the reading directly, so you do not need to mount a Sensor on the CPU.

#### Try this

Record CPU utilisation before and after enabling another production machine to see how its workload affects the computer.

<a id="help-input-cpu-temperature"></a>
### CPU temperature (°C)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure CPU temperature in degrees Celsius. Open Hardware to compare the hottest component with the average across the assembly.

#### What works

Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.

#### Examples from this pack

- CPU Control Unit · mainframe:cpu\_control

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Turn on a warning lamp before the CPU gets hot enough to slow down.

<a id="help-input-cpu-supply"></a>
### CPU supply (FE/t)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure the energy reaching the computer each tick, in FE/t. Open Power in Hardware to compare the supply with the computer's demand and battery draw.

#### What works

Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.

#### Examples from this pack

- CPU Control Unit · mainframe:cpu\_control

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Watch how much power your computer receives as you enable more automations.

<a id="help-input-cpu-backup-draw"></a>
### Battery discharge (FE/t)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure how much energy the backup batteries supplied in the last tick, in FE.

#### What works

Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.

#### Examples from this pack

- CPU Control Unit · mainframe:cpu\_control

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Turn on an emergency lamp when the computer starts using backup power.

<a id="help-input-cpu-free-addresses"></a>
### Available device addresses

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Check how many more devices you can add to this computer’s network.

#### What works

Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.

#### Examples from this pack

- CPU Control Unit · mainframe:cpu\_control

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Check how many addresses are free before you wire another room. Four Sensors and two Actuators need six addresses if you connect them individually.

<a id="help-input-ram-installed"></a>
### Installed RAM (MB)

Shows the installed capacity of the selected RAM bank, in MB. Select the other RAM banks separately to inspect their capacities.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named RAM bank, then select Installed RAM. Each bank has its own source, allowing you to inspect its capacity separately.

#### Try this

Display the capacity of each RAM bank on a dashboard to keep track of your computer's memory expansion.

<a id="help-input-ram-reserved"></a>
### Reserved RAM (MB)

Shows the system RAM reserved across the computer, in MB. This includes the operating system and the memory allocated to workloads such as automations, logging, dashboards, queries and production.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose System · Other, then select this measurement. This source provides readings for the computer you are using without requiring a mounted Sensor.

#### Try this

Watch this reading as you enable automations or open dashboards to see how much memory their workloads reserve.

<a id="help-input-cpu-free-rules"></a>
### Free system RAM (GB)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure free system RAM in whole GB. Hardware shows the exact MB allocation for smaller workloads.

#### What works

Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.

#### Examples from this pack

- CPU Control Unit · mainframe:cpu\_control

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Show the free RAM on a monitor in your control room.

<a id="help-input-gpu-effective-capacity"></a>
### Effective GPU capacity (GFLOPS)

Shows the processing capacity currently available on the selected Graphics Card after performance limits have been applied, in GFLOPS. Thermal throttling can reduce this below the card's rated capacity.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.

#### Try this

Compare effective capacity with the card's rated capacity in Hardware while testing different cooling arrangements.

<a id="help-input-gpu-work"></a>
### GPU work (GFLOPS)

Shows the latest sampled processing rate of the selected Graphics Card, in GFLOPS. Use it alongside Effective GPU capacity to see how much of the card's available processing power is being used.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.

#### Try this

Watch the reading while enabling or pausing mining targets assigned to that Graphics Card.

<a id="help-input-gpu-utilisation"></a>
### GPU utilisation (%)

Shows the percentage of the selected Graphics Card's effective processing capacity being used. Compare it with Effective GPU capacity to see how much processing power the card can currently deliver. The percentage is unavailable when the card has no effective processing capacity.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.

#### Try this

Monitor utilisation while adding mining targets to find out whether that Graphics Card has spare processing capacity.

<a id="help-input-gpu-throttling"></a>
### GPU capacity loss (%)

Shows the percentage of the selected Graphics Card's rated processing capacity that is currently unavailable. Compare it with the card's temperature and effective capacity when investigating reduced performance.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.

#### Try this

Record this reading alongside the card's temperature while the computer is running to see how cooling affects the available processing capacity.

<a id="help-input-gpu-peak-temperature"></a>
### Peak GPU temperature (°C)

Shows the current temperature of the hottest component in the selected Graphics Card, in degrees Celsius. This reading is available on cards with at least one Graphics Processor, and you can record it in Analytics to follow changes over time.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.

#### Try this

Use a warning lamp to indicate when the selected Graphics Card is becoming too hot, and compare its temperature with effective processing capacity while improving the cooling.

<a id="help-input-vram-installed"></a>
### Installed VRAM (MB)

Shows the installed graphics memory on the selected Graphics Card, in MB. Compare it with Reserved VRAM on the same card to see how much memory remains available.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.

#### Try this

Check each card separately when a mining target is waiting for memory, because spare memory across several cards cannot be combined for one target.

<a id="help-input-vram-reserved"></a>
### Reserved VRAM (MB)

Shows the graphics memory reserved by workloads on the selected Graphics Card, in MB. Each mining target must fit its memory reservation on one card.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.

#### Try this

Compare Reserved VRAM with Installed VRAM for the same Graphics Card before enabling another mining target.

<a id="help-input-storage-installed"></a>
### Installed storage (MB)

Shows the total storage capacity of the selected Disk Platter Bank, in MB. The bank has the same capacity whether it is assigned to Reporting or Material Data.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Disk Platter, then select this measurement. Each of these sources represents one Disk Platter Bank.

#### Try this

Compare this capacity with the bank's occupied space when deciding whether to add another Disk Platter Bank.

<a id="help-input-storage-occupied"></a>
### Occupied storage (MB)

Shows the storage space used on the selected Disk Platter Bank, in MB. A Reporting bank stores recorded readings, while a Material Data bank stores resource signatures.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Disk Platter, then select this measurement. Each of these sources represents one Disk Platter Bank.

#### Try this

Compare Occupied storage with Installed storage for the same bank to see how much room remains.

<a id="help-input-cpu-free-storage"></a>
### Free recording space (MB)

> **Interface:** MainFrame OS only. **Find connected devices** opens Devices filtered to this capability.

Measure the remaining space for readings in MB. Each reading uses 1 MB of Reporting storage.

#### What works

Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.

#### Examples from this pack

- CPU Control Unit · mainframe:cpu\_control

#### How to use it

Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.

#### Try this

Light a warning lamp when your hard drive has room for fewer than 100 more readings.

<a id="help-input-stored-signatures"></a>
### Stored signatures (MB)

Shows the total storage space occupied by resource signatures across the accessible Material Data platters connected to this computer, in MB.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose System · Other, then select this measurement. This source provides readings for the computer you are using without requiring a mounted Sensor.

#### Try this

Monitor the reading while mining adds signatures and the Material Synthesiser consumes them to see whether stored resources are accumulating.

<a id="help-input-mining-work"></a>
### Mining work (GFLOPS)

Shows the latest sampled GPU processing rate delivered to all mining targets on this computer, in GFLOPS. The reading combines their activity across the computer's Graphics Cards.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose System · Other, then select this measurement. This source provides readings for the computer you are using without requiring a mounted Sensor.

#### Try this

Track mining work over time to see how changes to power, cooling or active targets affect the computer's total mining performance.

<a id="help-input-manufacturing-jobs"></a>
### Working manufacturing jobs

Shows how many jobs on the selected manufacturing machine are currently reporting Working, so you can monitor its activity alongside the items waiting in its input and output buffers.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named manufacturing machine, then select this measurement. Choose each machine separately when comparing activity across your production line.

#### Try this

Use the reading to check how many jobs that machine is actively processing while you adjust its CPU allocation or supply materials.

<a id="help-input-manufacturing-inputs"></a>
### Buffered manufacturing inputs

Shows the total number of items held in the input buffers of the selected manufacturing machine. It adds the item quantities across that machine's production jobs.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named manufacturing machine, then select this measurement. Choose each machine separately when comparing activity across your production line.

#### Try this

Watch the reading while supplying an Induction Furnace to see whether materials are being processed or building up in its input buffers.

<a id="help-input-manufacturing-outputs"></a>
### Buffered manufacturing outputs

Shows the total number of finished items held in the output buffers of the selected manufacturing machine. It adds the item quantities across that machine's production jobs.

#### How to use it

In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named manufacturing machine, then select this measurement. Choose each machine separately when comparing activity across your production line.

#### Try this

Use the reading to spot finished products accumulating while you adjust item collection from that machine.

<a id="help-category-mainframe-os"></a>
## MainFrame OS

<a id="help-app-hardware"></a>
### Hardware

Select a category to inspect its capacity and live readings. Expand an assembly to see its components, faults and location. CPU and Graphics show the load and thermal effects on each device. Cooling shows the path taken by the water.

The RAM section shows how much system memory is reserved by the operating system and its workloads, along with the memory still available. Expand an individual RAM bank to inspect its memory type, module count and capacity.

The Storage section shows the total capacity and occupied space across your connected hard drives, along with the allocation of storage to different tasks. Expand an individual hard drive to inspect its platter assignments and storage usage, or choose Manage platters to change how empty platters are allocated.

The Graphics section shows the combined performance of your Graphics Cards. Expand an individual card to compare its rated and effective processing capacity, memory usage and temperatures. If high temperatures are reducing performance, improve cooling before adding more Graphics Processors.

#### What you need

Open Hardware on a powered computer to check its readings.

#### Useful upgrades

Add cooling if the CPU gets too hot, RAM if memory is full, or Processors if work is backing up.

#### Warnings and faults

An amber triangle marks a warning, such as thermal throttling. Red marks an error, such as an invalid assembly or a thermal shutdown. Expand the affected assembly to see which reading needs attention. Full utilisation alone is normal.

#### Your computer now

> **Interface:** MainFrame OS only. Values depend on the current computer. Angle-bracketed terms below stand for live values.

- CPU &lt;temperature&gt; °C
- CPU &lt;temperature&gt; °C · Warm
- CPU &lt;temperature&gt; °C · Throttling
- CPU work &lt;used&gt; / &lt;capacity&gt; MIPS
- RAM &lt;used&gt; / &lt;capacity&gt;
- Storage &lt;used&gt; / &lt;capacity&gt;
- No hard drive installed

- Current CPU temperature.
- Check the CPU’s cooling before it begins to throttle.
- Improve CPU cooling to restore performance lost through thermal throttling.
- If automations are waiting for CPU time, their processing requirements exceed the available CPU capacity.
- The OS reserves 128 MB. Each active automation needs 16 MB plus 4 MB per node.
- Shows how much storage space is occupied across all connected platters, regardless of their assignment.
- Unavailable *(temperature unavailable)*

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-devices"></a>
### Devices

View and configure the devices connected to your computer. Select a Sensor and open Settings to change its Detection range. You can change the same setting by right-clicking the Sensor in the world.

#### What you need

Connect Sensors, Actuators and other peripherals to the computer's Network Controller. Use Network Switches when more connections are needed, or a pair of Wireless Bridges set to the same frequency to extend one network. You can inspect or configure connected devices in Devices and open the settings of a Sensor or Actuator directly in the world.

- Network Controller · mainframe:network\_controller
- Sensor · mainframe:sensor
- Actuator · mainframe:actuator

#### Useful upgrades

In Hardware, check Networking for free addresses. If the server’s limit permits, add another Network Controller to expand this computer’s network. To use devices on another computer, cable both networks to the same Network Router.

#### Estimated workload

Live previews follow the Sensor's polling interval, with larger inventories requiring more processing time to count.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-port"></a>
### Interface

Set a transfer limit, batch size or item filter for a Resource Interface.

#### What you need

In Devices, select the Actuator attached to the Resource Interface. Open Settings to rename the interface or change its transfer limits.

- Resource Interface · mainframe:resource\_interface

#### Useful upgrades

Transfer speed depends on the connected transport system and how much the receiving machine accepts.

#### Estimated workload

Editing a filter uses little CPU time.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-programs"></a>
### Automation

Open a saved automation to edit its nodes or enable it from the library. As your factory grows, use folders to organise related automations and scroll through the list to find them. To back up your computer configuration, use Backup &amp; Restore in Settings.

#### What you need

An enabled automation uses 16 MB plus 4 MB per node. You can save automations without a hard drive.

- RAM · mainframe:ram

#### Useful upgrades

Add RAM to enable more automations, up to 128. Add a Processor if enabled automations are waiting for CPU time.

#### Estimated workload

Browsing the automation library uses little CPU time, while running automations require additional processing capacity, particularly when monitoring several devices.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-edit"></a>
### Editor

Start with a Sensor input, connect it to Compare, then connect Compare to an Output. Choose the named Sensor and Actuator in Node settings. Choose Save to store the automation in the library, or Save &amp; Enable to check it and start running it.

#### What you need

Select the devices and make sure enough RAM is available to run the automation.

- RAM · mainframe:ram

#### Useful upgrades

Each added node needs another 4 MB while the automation is running.

#### Estimated workload

Editing uses little CPU time, but larger automations need more processing time once enabled.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-displays"></a>
### Display Manager

Choose a display and assign a saved dashboard. Use Fit to show the whole dashboard, or Fill to cover the screen. To rotate through several dashboards, turn on Cycle dashboards and add them in the order you want. Save when you’re happy with the preview.

#### What you need

Connect the panel to a Graphics Output using compatible display cabling, either directly or through a Display Bus. Enable Touch controls to interact with dashboard controls. Right-click an empty part of the panel for a larger view, or sneak and right-click with both hands empty to open its settings.

#### Useful upgrades

Each Graphics Memory block supports two logical displays. Add memory if the card has run out of display connections.

#### Estimated workload

Displays showing the same dashboard share its memory allocation.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-settings"></a>
### Settings

Use Settings to choose desktop colours, restore the default window layout or save and restore the computer configuration through Backup &amp; Restore.

#### What you need

Open Settings from the Start menu on the Computer Terminal.

#### Useful upgrades

Insert a Configuration Floppy into the inventory slot in Backup &amp; Restore and save the computer's configuration before replacing its CPU Control Unit. Restoring a backup replaces the current computer settings without affecting the resources or recordings stored on its platters.

#### Estimated workload

Changing the desktop colours has no effect on running automations.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-help"></a>
### Help

Expand Getting started in the left sidebar and choose a chapter to learn how to build your first computer and develop your workshop. The other categories contain reference articles about equipment, applications and individual readings. You can keep several categories open or use Search Help to find a topic directly, while the article and sidebar scroll independently.

#### Opening Help

Open Help from the Start menu in MainFrame OS, or use a Guide Tablet to read the same documentation wherever you are. The Guide Tablet works without power, a network connection or a paired computer. Help remembers your selected article and expanded categories when you close it, so you can continue reading when you return.

#### Computer readings and shortcuts

When you open Help through MainFrame OS, some articles include live readings or shortcuts to connected equipment. These use the computer you are currently accessing. The Guide Tablet provides the documentation without those live controls.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-category-monitoring"></a>
## Monitoring and diagnostics

<a id="help-app-processes"></a>
### Processes

Use Processes to see which workloads are running and what is holding others up. Expand an application or hardware group to inspect individual workloads.

#### What you need

Open Processes on the desktop. Choose Waiting to narrow the list and hover over a status for the reason. Click a column heading to sort or right-click a heading to choose which resource columns to show.

#### Useful upgrades

If work is waiting, check the affected resource in Hardware. Additional RAM lets more workloads run at once, while more CPU or GPU capacity speeds up processing.

#### Estimated workload

The resource columns describe the monitored workloads. A busy processor can be working normally at full utilisation.

#### Your computer now

> **Interface:** MainFrame OS only. Values depend on the current computer. Angle-bracketed terms below stand for live values.

- CPU &lt;temperature&gt; °C
- CPU &lt;temperature&gt; °C · Warm
- CPU &lt;temperature&gt; °C · Throttling
- CPU work &lt;used&gt; / &lt;capacity&gt; MIPS
- RAM &lt;used&gt; / &lt;capacity&gt;
- Storage &lt;used&gt; / &lt;capacity&gt;
- No hard drive installed

- Current CPU temperature.
- Check the CPU’s cooling before it begins to throttle.
- Improve CPU cooling to restore performance lost through thermal throttling.
- If automations are waiting for CPU time, their processing requirements exceed the available CPU capacity.
- The OS reserves 128 MB. Each active automation needs 16 MB plus 4 MB per node.
- Shows how much storage space is occupied across all connected platters, regardless of their assignment.
- Unavailable *(temperature unavailable)*

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-monitor"></a>
### Dashboards

Build a dashboard from live readings, saved charts and controls.

#### What you need

Select the CPU or another installed device to display its readings, or choose System · Other for additional computer-wide measurements. External measurements require a connected Sensor. To display a chart on a dashboard, first save it in Analytics and retain its recorded readings on a connected hard drive.

#### Useful upgrades

A live dashboard needs 32 MB plus 8 MB per widget. Several viewers and panels can share that allocation.

#### Estimated workload

A dashboard uses CPU time while it is visible in a window or on an online Display Panel. Close or minimise its last active view to release the reserved RAM. Dashboard controls do not send commands while editing or previewing a display.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-app-analytics"></a>
### Analytics

In Logging, choose Add logger, select a source and measurement, then set the interval and start logging. In Charts, choose a recording, paused logger or retained historical measurement. Adding a historical series leaves logging as it was. Open Series settings to show its min/max range when investigating spikes.

#### What you need

Connect a hard drive with at least one Disk Platter Bank assigned to Reporting so that Analytics can retain readings. Use Manage platters in the Storage section to inspect your storage allocation or assign an empty platter to Reporting.

Logging reserves 16 MB plus 4 MB for each distinct active data source, while a range query needs 32 MB plus 1 MB per eight time bins, up to 56 MB.

- Hard Drive Controller · mainframe:drive\_controller
- Disk Platter Bank · mainframe:drive\_platter

#### Useful upgrades

Each Disk Platter Bank assigned to Reporting adds space for 1,024 readings. When the Reporting partition fills, new readings replace the oldest. A removed platter retains its own data.

#### Estimated workload

Each write costs one CPU step and occupies 1 MB of logical disk space. Old readings are replaced according to the retention settings. Longer queries can take several ticks.

> **Interface:** MainFrame OS only. **Hardware** opens Hardware.

<a id="help-start-faults"></a>
### Troubleshoot a computer

Start at the CPU if the desktop will not open. When the computer is online, Hardware shows which assembly or reading needs attention. Hover over a warning, then expand the affected assembly.

#### Start the desktop

Open BIOS at the CPU Control Unit. Check that the whole CPU is supported and filled, the RAM bank has a traced end connector, and the power cabinet supplies both CPU contacts. If the OS is online but the terminal is blank, follow the display cable back to a connected Graphics Output and check the card has a free display connection.

#### A device is missing

Check the cable connections at both ends and make sure you are using compatible sockets. Network sockets are usually orange or copper, display sockets are teal, and power sockets are bright red. The darker red Broadcast Hub sockets are reserved for Sensors and Actuators. Concealed cables must use the same colour throughout their route. For network devices, check Networking in Hardware for devices waiting for an address. Make sure the connected equipment is loaded and accessible.

#### A workload is waiting

Open Processes and choose Waiting, then inspect the status of the workload. Check CPU work and RAM in Hardware. For mining, check the available VRAM on the assigned Graphics Card and any storage warnings in the Mining application. Use Manage platters to inspect Material Data storage or assign additional empty platters. For manufacturing, check the job's input, output space and CPU allocation.

<a id="help-category-integrations"></a>
## Mod integrations

> **Interface:** With no supported integrations loaded, the expanded category displays: No additional mod-specific readings are available in this pack. You can still find standard item, fluid and energy readings in the Automation reference section.

<a id="help-integration-ae2"></a>
### Applied Energistics 2

> **Interface:** Requires Applied Energistics 2 on Minecraft 1.21.1, 26.1.2.

Check how many of an item are in your ME network.

#### Readings added by this mod

> **Interface:** Each entry opens that reading's reference article in the reading pane.

- [ME monitor stock](#help-input-ae2-monitor-items)

#### What works

An ME Storage Monitor on an active network you have permission to use.

#### How to use it

Set the monitor to the item you want to count. Attach a Sensor and choose ME monitor stock. For example, start smelting glass when fewer than 64 remain.

<a id="help-integration-create"></a>
### Create

> **Interface:** Requires Create on Minecraft 1.21.1.

Measure the speed of a rotating shaft in RPM.

#### Readings added by this mod

> **Interface:** Each entry opens that reading's reference article in the reading pane.

- [Rotation speed (RPM)](#help-input-create-rpm)

#### What works

Create shafts and machines with an exposed shaft end.

#### How to use it

Attach a Sensor to a shaft end and choose Rotation speed (RPM). A reading of zero means the shaft has stopped.

<a id="help-integration-mekanism"></a>
### Mekanism

> **Interface:** Requires Mekanism on Minecraft 1.21.1.

Read the energy in a machine, the contents of a chemical tank or the chemical passing through a Resource Interface.

#### Readings added by this mod

> **Interface:** Each entry opens that reading's reference article in the reading pane.

- [Stored energy (J)](#help-input-mekanism-joules)
- [Stored chemical](#help-input-mekanism-chemical)
- [Chemical capacity (mB)](#help-input-chemical-capacity)
- [Chemical level (%)](#help-input-chemical-percent)
- [Chemical transferred / 20 ticks](#help-input-mekanism-chemical-flow)

#### What works

Energy Cubes, chemical tanks and other Mekanism machines that store energy or chemicals.

#### How to use it

For an Energy Cube, choose Stored energy (J). For a chemical tank, choose Stored chemical and pick a chemical. If there’s no reading, check the machine’s side settings.

## Documentation audit

This section records editorial and implementation findings. It does not change the player-facing text above.

### Coverage and localisation

Validated 125 unique article and chapter IDs. Reference articles follow catalogue ranks. New unranked entries follow the ranked entries in title and ID order. The chapters retain their explicit progression order.

No missing, empty, or unresolved translations detected in the rendered catalogue and its exported controls.

### Conditional differences

The full catalogue above shows the superset. Version-specific additions come from each platform's provider gate. Existing common articles also change in these cases:

- Item count (input.item\_count) has conditional equipment examples or sections ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Stored energy (FE) (input.stored\_fe) has conditional equipment examples or sections ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Energy capacity (FE) (input.fe\_capacity) has conditional equipment examples or sections ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Battery charge (%) (input.fe\_percent) has conditional equipment examples or sections ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).

### Repeated player-facing paragraphs

These exact repeats occur in more than one article. Shared measurement instructions can be intentional. Titles below the excerpt identify the affected article IDs.

- Attach a Sensor to any block of a formed Coolant Reservoir.  
  [input.coolant\_capacity](#help-input-coolant-capacity), [input.coolant\_volume](#help-input-coolant-volume), [input.coolant\_fill](#help-input-coolant-fill), [input.coolant\_circulation](#help-input-coolant-circulation), [input.coolant\_temperature](#help-input-coolant-temperature), [input.coolant\_heat](#help-input-coolant-heat) · mainframe.help.works.reservoir ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Select your Sensor in Devices, then open Live preview. To use the reading in an automation, select it in a Sensor input node.  
  [input.coolant\_capacity](#help-input-coolant-capacity), [input.coolant\_volume](#help-input-coolant-volume), [input.coolant\_fill](#help-input-coolant-fill), [input.coolant\_circulation](#help-input-coolant-circulation), [input.coolant\_temperature](#help-input-coolant-temperature), [input.coolant\_heat](#help-input-coolant-heat), [input.player\_nearby](#help-input-player-nearby), [input.redstone\_input](#help-input-redstone-input), [input.item\_flow](#help-input-item-flow), [input.ae2\_monitor\_items](#help-input-ae2-monitor-items), [input.energy\_flow](#help-input-energy-flow), [input.mekanism\_joules](#help-input-mekanism-joules), [input.fluid\_flow](#help-input-fluid-flow), [input.mekanism\_chemical\_flow](#help-input-mekanism-chemical-flow), [input.create\_rpm](#help-input-create-rpm), [input.cpu\_work](#help-input-cpu-work), [input.cpu\_temperature](#help-input-cpu-temperature), [input.cpu\_supply](#help-input-cpu-supply), [input.cpu\_backup\_draw](#help-input-cpu-backup-draw), [input.cpu\_free\_addresses](#help-input-cpu-free-addresses), [input.cpu\_free\_rules](#help-input-cpu-free-rules), [input.cpu\_free\_storage](#help-input-cpu-free-storage) · mainframe.help.use.sensor ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- If the Sensor loses its connection, the automation can’t use its reading. The Actuator turns off or closes its Resource Interface.  
  [node.sensor](#help-node-sensor), [node.threshold](#help-node-threshold), [node.and](#help-node-and), [node.or](#help-node-or), [node.not](#help-node-not), [node.delay](#help-node-delay), [node.trend](#help-node-trend), [node.action](#help-node-action) · mainframe.help.missing.signal ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- In Devices, open the Sensor’s Live preview. Count everything or search for a specific resource. For an automation, choose the resource in Sensor input.  
  [input.item\_count](#help-input-item-count), [input.stored\_fluid](#help-input-stored-fluid), [input.fluid\_capacity](#help-input-fluid-capacity), [input.fluid\_percent](#help-input-fluid-percent), [input.mekanism\_chemical](#help-input-mekanism-chemical), [input.chemical\_capacity](#help-input-chemical-capacity), [input.chemical\_percent](#help-input-chemical-percent) · mainframe.help.use.select ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- A MainFrame Resource Interface on the line you want to measure.  
  [input.item\_flow](#help-input-item-flow), [input.energy\_flow](#help-input-energy-flow), [input.fluid\_flow](#help-input-fluid-flow), [input.mekanism\_chemical\_flow](#help-input-mekanism-chemical-flow) · mainframe.help.works.flow ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Modded batteries and machines with an energy buffer (FE).  
  [input.stored\_fe](#help-input-stored-fe), [input.fe\_capacity](#help-input-fe-capacity), [input.fe\_percent](#help-input-fe-percent) · mainframe.help.works.energy ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Place a Sensor on the battery or machine and check its reading in Devices under Live preview. If the machine has side settings, use a side that accepts or supplies FE.  
  [input.stored\_fe](#help-input-stored-fe), [input.fe\_capacity](#help-input-fe-capacity), [input.fe\_percent](#help-input-fe-percent) · mainframe.help.use.energy ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Tanks and machines that hold fluid. On a machine with several tanks, attach the Sensor to the side for the tank you want.  
  [input.stored\_fluid](#help-input-stored-fluid), [input.fluid\_capacity](#help-input-fluid-capacity), [input.fluid\_percent](#help-input-fluid-percent) · mainframe.help.works.fluids ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Mekanism tanks and machines that store chemicals. Choose a side set up for chemicals.  
  [input.mekanism\_chemical](#help-input-mekanism-chemical), [input.chemical\_capacity](#help-input-chemical-capacity), [input.chemical\_percent](#help-input-chemical-percent) · mainframe.help.works.chemicals ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- Attach a Sensor to any block in the CPU assembly to read measurements for the whole computer.  
  [input.cpu\_work](#help-input-cpu-work), [input.cpu\_temperature](#help-input-cpu-temperature), [input.cpu\_supply](#help-input-cpu-supply), [input.cpu\_backup\_draw](#help-input-cpu-backup-draw), [input.cpu\_free\_addresses](#help-input-cpu-free-addresses), [input.cpu\_free\_rules](#help-input-cpu-free-rules), [input.cpu\_free\_storage](#help-input-cpu-free-storage) · mainframe.help.works.computer ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- In a Sensor input node, an Analytics logger or a dashboard widget, choose System · Other, then select this measurement. This source provides readings for the computer you are using without requiring a mounted Sensor.  
  [input.ram\_reserved](#help-input-ram-reserved), [input.stored\_signatures](#help-input-stored-signatures), [input.mining\_work](#help-input-mining-work) · mainframe.help.input.mining\_work.how, mainframe.help.input.ram\_reserved.how, mainframe.help.input.stored\_signatures.how ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Graphics Card, then select this measurement. The reading belongs to that card, so choose the same source when comparing its processing capacity, temperature and memory.  
  [input.gpu\_effective\_capacity](#help-input-gpu-effective-capacity), [input.gpu\_work](#help-input-gpu-work), [input.gpu\_utilisation](#help-input-gpu-utilisation), [input.gpu\_throttling](#help-input-gpu-throttling), [input.gpu\_peak\_temperature](#help-input-gpu-peak-temperature), [input.vram\_installed](#help-input-vram-installed), [input.vram\_reserved](#help-input-vram-reserved) · mainframe.help.input.gpu\_effective\_capacity.how, mainframe.help.input.gpu\_peak\_temperature.how, mainframe.help.input.gpu\_throttling.how, mainframe.help.input.gpu\_utilisation.how, mainframe.help.input.gpu\_work.how, mainframe.help.input.vram\_installed.how, mainframe.help.input.vram\_reserved.how ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named Disk Platter, then select this measurement. Each of these sources represents one Disk Platter Bank.  
  [input.storage\_installed](#help-input-storage-installed), [input.storage\_occupied](#help-input-storage-occupied) · mainframe.help.input.storage\_installed.how, mainframe.help.input.storage\_occupied.how ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).
- In a Sensor input node, an Analytics logger or a dashboard widget, choose the System source for the named manufacturing machine, then select this measurement. Choose each machine separately when comparing activity across your production line.  
  [input.manufacturing\_jobs](#help-input-manufacturing-jobs), [input.manufacturing\_inputs](#help-input-manufacturing-inputs), [input.manufacturing\_outputs](#help-input-manufacturing-outputs) · mainframe.help.input.manufacturing\_inputs.how, mainframe.help.input.manufacturing\_jobs.how, mainframe.help.input.manufacturing\_outputs.how ([catalogue](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java)).

### Categories and ordering

- **Automation and the automation editor** (`app.programs`, `app.edit`; `mainframe.help.app.programs`, `mainframe.help.app.edit`) are under MainFrame OS, while node references, Actuator instructions and automation examples are under Automation. This is a reasonable application/reference split, but users searching for all automation material in one category have to cross the boundary. See [category routing](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java#L41).
- **Coolant measurements** (`input.coolant_*`; `mainframe.help.input.coolant_*`) are under Power and cooling, while other computer telemetry is under Automation. Review whether topic grouping or a single measurement reference location is preferable. See [category routing](../common/src/main/java/net/sprocketgames/mainframe/terminal/DesktopReference.java#L41).

### Labels, behaviour and coverage gaps


- **Reference descriptions for 1.21.1 integrations** are conditional, including the Energy Cube example in Item count (`input.item_count`; `mainframe.help.cube.body`). Minecraft 26.1.2 omits Create and Mekanism material, their measurements, and the chemical registry renderer. See the [1.21.1 provider gate](../platform/1.21.1/src/main/java/net/sprocketgames/mainframe/terminal/StationPlatform.java#L14), [26.1.2 provider gate](../platform/26.1.2/src/main/java/net/sprocketgames/mainframe/terminal/StationPlatform.java#L14), and [26.1.2 resource adapter](../platform/26.1.2/src/main/java/net/sprocketgames/mainframe/terminal/NativeResources.java).

### Removed navigation

- `mainframe.help.guide.start`, `mainframe.help.guide.previous`, `mainframe.help.guide.next` and `mainframe.help.related` remain in the [English locale](../common/src/main/resources/assets/mainframe/lang/en_us.json#L759). The current Help renderer does not display them. The general Back label is still used elsewhere and is not a Help navigation control. Explicit integration reading links still appear under **Readings added by this mod**, using `mainframe.help.mod_readings`. See the [Help renderer](../common/src/main/java/net/sprocketgames/mainframe/terminal/StationScreenBase.java#L4965).

### Regenerating the export

Run this in PowerShell from the repository root. The generator uses the compiled Help catalogue and the bundled English locale. The 1.21.1 target has the broadest optional integration classpath for resource names.

~~~powershell
$helpInit = (Resolve-Path tools/help-export.init.gradle).Path
& ./tools/build-local.ps1 -Target 1.21.1 '-I' $helpInit exportHelp checkHelpCatalogue
& ./tools/build-local.ps1 -Target 26.1.2 '-I' $helpInit validateHelpExport checkHelpCatalogue
~~~

`exportHelp` writes this file and checks its article IDs, wording and section order. `validateHelpExport` checks the existing file against the selected target without replacing it. Both commands use Gradle's Java toolchain for that target and run without launching Minecraft. The export uses the actual catalogue and diagrams. If the display rules in the Help renderer change, review the presentation mapping in [HelpExport.java](../tools/HelpExport.java).
