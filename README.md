# Base Control

Build physical computers, monitor your base and automate equipment in Minecraft. Start with a Basic Computer and grow into a motherboard-based system with processing, RAM, power, cooling, storage and displays.

Base Control supports **NeoForge on Minecraft 1.21.1 and 26.1.2**. See [tested integrations](COMPATIBILITY.md) for the mod versions and capabilities exercised on each target.

## Build a presence light

1. Place a redstone lamp and attach an Actuator to one face. Attach a Sensor to a nearby solid block.
2. Place a Basic Computer between them. Its front faces you when you place it. Connect each peripheral to a separate side with Rigid Network Cable, or mount a Network Switch and patch the computer and peripherals into separate front sockets.
3. Open the computer. Select the sensor, select **Players nearby**, and use **At least 1**. Select the actuator and enable the automation. Walk out of the sensor's range and return to check the lamp.

A Sensor can read redstone or count items in the block it’s attached to. Set an off margin if you want a machine to start at one stock level and stop at another. If the sensor loses its connection, the actuator turns off. A Resource Interface passes items, fluids or energy to the machine behind it. If the computer loses control of the interface, it closes.

A crafted Basic Computer starts with a 64,000 FE reserve. Its enabled rule costs 32 FE per evaluation. Accepting a renewed command from another computer costs the receiving Basic Computer 4 FE. Supply FE to any side to recharge it. Breaking and replacing a Basic Computer preserves its remaining charge. A depleted computer releases its outputs.

## Build a motherboard computer

Place a **Motherboard Controller**, then right-click it. The guide opens before you supply power. Choose Compact for a 2 × 2 × 2 CPU, Expanded for a 3 × 3 × 3 CPU with two RAM banks, or High Performance for a liquid-cooled 4 × 4 × 4 CPU. Drag the model to rotate, right-drag to pan, scroll to zoom and click a part to inspect it. Use **Stage** to isolate a subsystem, **Layer** to see inside the CPU and **Materials** for the shopping list.

Stand at the back-right corner and place the controller while facing into the build area. The board extends forward and left from that spot. **Preview tiles** outlines the footprint so you can check it before spending any tiles. Reopen the controller and choose **Confirm fill** to spend the required tiles. For a custom rectangle, hold Motherboard Tiles and Shift-right-click two corners at the same height. Repeat the second corner to confirm. Ordinary right-click places a single tile. Fills cover up to 32 × 32 per operation. Expand with adjacent fills or single tiles.

**Toggle guide** projects the selected stage. Teal outlines mark missing parts and red outlines mark incorrect placements. Aim at a part to see what to place or which trace edge to isolate. **Custom Motherboard** shows an irregular example and the rules for building your own board. **Use custom layout** clears the active projection. Assemble the CPU and modules above a connected board with one owned controller. Print Circuit Traces and Contact Bridges on the green top faces of motherboard tiles, including raised tiles. A teammate can work on the board where claims permit. The presets bring Rigid Network Cable and Display Cable to the edge of the board. Continue those runs to your peripherals and to a screen or Computer Terminal.

## Build and inspect a CPU

Fill a cube with one CPU Control Unit, at least one Processor, and exterior **CPU Connector** blocks for circuit connections. Use CPU Filler in the remaining positions. The **Computer Terminal** you use as a screen goes outside the cube. Right-click the CPU Control Unit to check the build, or the Computer Terminal to open the desktop. Replace CPU Filler with processing hardware to run more work each tick.

Connect RAM banks to separate exposed CPU Connector faces with Circuit Traces. Circuit Traces run flat across the board. At connected hardware, each end folds up onto a visible copper pad. Open ends stay flat. Each exposed face is an independent port, so several circuits can use the same block. Contact Bridges isolate crossed traces. A bank may extend eight blocks along its longest axis with a cross-section of up to two by two. Use one RAM tier across all banks. Each enabled automation occupies one slot. Both the number of nodes in an automation and the number of group members it operates affect the work the CPU must do.

Put a Power Contact on each of two opposite faces of a Power Controller. Run a separate Circuit Trace from each contact to a different exposed CPU Connector face. The two faces can be on the same block. A Power Contact can also touch an exposed face directly. Supply FE to the controller. An automation computer also needs a separate CPU Connector face for the Network Controller and another for the RAM bank. Attach a Backup Battery directly to a controller for reserve power. With Jade installed, look at the battery to see its stored FE and capacity. Fins and water-fed coolers mount on the exterior of the CPU. Right-click the CPU Control Unit to check the build and its power supply. Attach a Sensor to the CPU to use its readings in an automation.

Connect a Network Controller to another CPU Connector face. It supplies 64 local device addresses, up to the server-wide setting for each network, which defaults to 128. Connect peripherals here. Build a Graphics Controller with adjacent Graphics Memory, run a separate trace to a CPU Connector and connect Display Cable from the Graphics Controller to the Computer Terminal. The powered desktop requires this display route. Existing automations continue to run when the display is disconnected. Each Graphics Memory supports two logical screens. Wall-mounted Display Panels and a Display Bus use this same display network.

## Use the desktop

Open a powered **Computer Terminal**, then choose an app from **Start**.

- **Control** contains **Automation** and **Devices**.
- **Monitoring** contains **Monitor**, **Analytics** and **Display Manager**.
- **System** contains **Hardware**, **Processes** and **Settings**.
- **Help** opens directly from Start. The **?** beside Maximise opens the article for the current app or selection in a separate window.

Drag a title bar to move its window or drag the lower-right corner to resize it. Restore a minimised app from the taskbar. Scroll across the taskbar when it fills up. Your terminal remembers the layout for each computer. Use **Settings** to change colours or choose **Reset layout** to restore default window sizes and positions.

In **Hardware**, select a category to see the installed parts, their readings and upgrade options. Check **CPU** for available work and thermal throttling. Open **Processes** to see which workloads use CPU time, RAM and power, or filter by **Waiting** and hover over a status to see why. Expand a group to inspect individual workloads. Click a column heading to sort, or right-click to choose which resource columns to show.

### Build and manage automations

In **Automation**, create an automation and click **Add Node +**. The first dropdown in the sidebar changes the selected node's type. Choose a sensor in **Sensor input** and an actuator in **Output**. Use **Disconnect input** to remove a link. If two inputs are connected, choose the source to disconnect. **Remove node** asks for confirmation before removing the node and its attached links from the draft. Drag nodes to arrange them, drag the background to pan and scroll over the graph to zoom. When nodes extend off-screen, drag the scrollbar at the right or bottom edge of the graph to reach them. Scroll over the settings column to reach additional controls. **Save** stores a disabled draft. **Save & Enable** checks the edited graph and starts it in one click. If validation fails, the running automation keeps its previous settings.

- **Sensor input** can count a specific item in a chest, including one that is currently empty. Select **Item count**, type part of its registry name in **Search types** and the matches open as you type. Click a match, or use the arrow keys and Enter to select it. **All types** counts everything the sensor can read from that side. Selecting an item counts every stack with that registry ID, even if its name or other item data differs. Fluid and supported chemical tanks offer the same selector. The AE2 monitor reading always follows the stock selected on that monitor.
- **Capacity** tells you how much a battery or tank can hold. **Battery charge (%)** and **Fluid level (%)** tell you how full it is, to two decimal places. On 1.21.1, Mekanism chemical tanks also support these readings. If you choose a fluid or chemical, the count includes empty tanks that can accept it. A group combines all the matching tanks, so larger tanks count more. An empty tank reads 0%. If the sensor can’t read the tank, or its capacity is zero, there’s no percentage to show.
- **Compare** accepts counts in whole units and percentages in percentage points. An **Off margin** of 10 on **At least 100** keeps the condition on until the value reaches 90. Set the margin to zero to use the same threshold in both directions.
- **Delay** can delay turning on or turning off. For a hallway light, connect a presence comparison to **Delay turning off** and enter **15** seconds. Returning cancels the countdown. Losing the sensor releases the output immediately. Select **Ticks** for precise timing. Changing units preserves the duration.
- **Output** offers **Transfer profiles** when the actuator controls a Resource Interface. Choose **When on** or **When off**, set the gate to open or closed and choose **Any item**, **Allow listed** or **Block listed** on item destinations. Search for an item to add it. Click a listed item to remove it. Each profile holds up to 32 types. An empty allow-list passes no items. An empty block-list passes every item permitted by the interface's other limits. Both profiles may be open. For example, allow just gold while on, and gold and iron while off. Lost input, authority or control closes the gate. Item lists only affect item transfer.
- **Recorded change** compares two readings on your hard drive. In **Analytics**, start recording the sensor, measurement and resource you want. To spot a battery losing 5,000 FE, select **Stored energy (FE)**, set **Look back** to **10** seconds, then connect **Compare** set to **At most −5000**. The node looks through the last 256 readings and uses the closest reading at or before the time you chose. Its status shows how far apart the two readings are. If a reading is too old or the history has a gap, the automation can’t use the result.

To remove an automation, open it under **Automation**, choose **Delete automation**, then confirm with **Delete**. Deleting an enabled automation releases the outputs it controls.

Use a Configuration Floppy in either hand and click the **Save to disk** or **Load from disk** icon in the Automation library. Imported automations keep their names and folders and start disabled. Choose the sensors and actuators in the new room before enabling them.

### Inspect and configure equipment

Open **Start → Control → Devices**. Search by device name, attached block, mod ID or reading. Select a device to see where it is, which side it’s on and which automations use it. **Locate Device** outlines it in the world for 30 seconds. In **Live preview**, choose what to measure. You can filter items, fluids and chemicals by name or registry ID. In **Settings**, rename the device or change how often a sensor takes a reading.

For an actuator attached to a Resource Interface, open **Settings → Interface**. Select a resource and type its per-tick or batch limit, then click **Apply**. Use the steppers to move through the presets or enter **0** for Unlimited. On item transfers, use **Match held item** to filter what passes through.

Open **Start → Help** to search measurements, controls, all nine automation nodes, worked examples and hardware requirements. From a measurement, choose **Find connected devices** to list connected devices that support that exact reading. Browse Sensors by what you want to measure, or open Automation Examples for illustrated farm, generator, lighting and sorting setups. A sensor can report zero on an empty inventory. If you see **Unavailable**, the sensor couldn’t get a reading. Check its cable and the side of the block it’s attached to. With Jade installed, holding a Sensor or Actuator while pointing at a block shows what you can read or control on that side.

## Log readings and display dashboards

Build a solid rectangular drive with one **Hard Drive Controller** and at least one **Disk Platter Bank**, then trace it to a CPU Connector. All connected Disk Platter Banks share a recording pool, with 1,024 readings per bank. When the pool fills, new readings replace the oldest. A removed bank keeps its readings. Logging schedules stay with the computer.

1. In **Start → Monitoring → Analytics**, open **Logging → Add logger**. Choose the sensor, measurement and interval, then select **Start logging**. Choose a resource type when you want a separate series for one item or fluid. Pause a logger to keep its history without recording new readings.
2. Open **Charts → New chart** to plot a logged measurement or a saved dataset on mounted storage. Add more series, change the time range or open **Statistics**. **Storage** shows how many readings each dataset holds.
3. In **Monitor**, select **New dashboard** and add widgets for live readings, bars, gauges or status indicators, then click **Save**. A **History chart** widget uses a saved chart from Analytics. Live readings work without a hard drive.
4. Connect a **Display Panel** to the display network. Open **Display Manager**, select the panel, choose an **Assigned dashboard** and click **Save**. You can change its scaling and brightness, or cycle through a playlist. With an empty hand, right-click an empty part of the panel for a larger view. Sneak and right-click to open its settings.

## Connect rooms

- Rigid copper supports point-to-point runs up to 128 blocks. Fibre supports longer runs up to 1,024 blocks. Use an exposed switch for a branch.
- Establish long cable runs while the route is loaded. A recorded passive section can carry a signal through sleeping chunks while the computer and peripherals are loaded. Claims still apply along the run. A new branch, cut or missing endpoint requires the connection to be checked again.
- Mount Compact, Standard or Advanced Network Switches on walls, floors or ceilings. In normal mode they have 2, 6 or 12 front sockets and one rear connection. In reverse mode they have one front socket and 2, 6 or 12 rear connections. With an empty offhand, Shift-right-click the casing with the Wiring Tool to reverse a fully disconnected switch.
- Patch the computer to a reversed switch and run different concealed colours to normal switches in other rooms. Each room can then patch several devices into its switch. A computer, device or another switch can use any free front socket. With a Network Patch Lead, aim at a socket to highlight it. Right-click it and then the other endpoint to connect up to eight blocks. A rigid cable highlights the one socket it fits. Right-click there to place it. With an empty offhand, Shift-right-click a plugged socket with the Wiring Tool to remove that lead.
- Hold Concealed Network Cable in your offhand and the Wiring Tool in your main hand. Hold Ctrl and scroll to choose a colour. Right-click each solid block along the run to install cable. Keep the reel in your offhand and right-click the switch to connect that colour to the matching wire behind it. This uses no extra cable. Shift-right-click the switch with that reel and colour selected to disconnect it. Shift-right-click a wired wall block to remove the selected segment. Use the same steps with Concealed Display Cable and a Display Bus. Compact, Standard and Advanced Display Buses have two, six and twelve front sockets. Use Display Patch Leads in the blue sockets. With the cables disconnected and your offhand empty, Shift-right-click the casing with the Wiring Tool to swap the front and rear capacities. A Display Bus can also split rigid Display Cable.
- A Group Hub uses its top face for the network. Its other five faces serve members that share one address. A Wireless Access Point pairs with up to eight nearby Sensors or Actuators, each with its own address.
- Pair two bridges with the Wiring Tool to extend a computer's network. Two Quantum Bridges can span dimensions while both ends are loaded. Pair two Network Routers to share observations and controls between independent Basic or assembled computers. Sneak and use a router with an empty hand to toggle its master designation.
- At an advanced output, master router instructions take precedence over ordinary local automations, which take precedence over ordinary routed automations. Automation priority breaks ties within the same authority level. Losing the link releases the remote instruction.

Pair a **Tablet** by using it on the CPU Control Unit. A traced Communications Array with antenna elements provides the working range. Quantum antenna hardware allows cross-dimensional access while the computer is loaded.

If Base Control reports that it can’t read your world’s wiring version, use the version that saved it.

## Building from source

Each directory under `platform` has an independent Gradle build. Use JDK 21 for 1.21.1 and JDK 25 for 26.1.2. Both builds compile the shared Java core and use the same block models and textures. On Windows, run the appropriate command from the repository root.

```powershell
.\tools\build-local.ps1 1.21.1 build
.\tools\build-local.ps1 26.1.2 build
```

Set `JAVA_HOME` to the matching JDK before running each command. The Windows wrapper keeps writable Gradle caches, temporary files and generated output inside this repository. Python with Pillow can regenerate the native-pixel textures, game models and editable Blockbench files using `python tools/generate_assets.py`.
