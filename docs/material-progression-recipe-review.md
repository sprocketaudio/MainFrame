# 0.2 material progression recipe review

All crafting and fabrication recipes were reviewed against the pre-pass checkout. Ingredients and outputs below are per crafting or processing batch. Names are registry-derived. Existing recipe IDs remain unchanged. Values are provisional pending survival testing.

## Changed recipes

The original material-pass table below is historical; the final patterns in the refinement section supersede it.

| Recipe | Before | After |
| --- | --- | --- |
| power_controller | 4 iron ingot, 1 battery cell, 2 gold ingot, 1 integrated circuit, 1 copper block → 1 power controller | 1 conductive plate, 1 battery cell, 3 iron ingot, 2 gold ingot, 1 integrated circuit, 1 copper block → 1 power controller |
| advanced_power_controller | 4 iron ingot, 2 redstone block, 2 gold block, 1 power controller → 1 advanced power controller | 1 conductive plate, 2 redstone block, 3 iron ingot, 2 gold block, 1 power controller → 1 advanced power controller |
| advanced_power_input | 4 iron ingot, 2 redstone, 2 gold ingot, 1 power input → 1 advanced power input | 1 conductive plate, 2 redstone, 3 iron ingot, 2 gold ingot, 1 power input → 1 advanced power input |
| hardware_connector | 1 copper ingot, 2 iron ingot, 1 hardware casing, 1 redstone → 1 hardware connector | 1 conductive plate, 2 iron ingot, 1 hardware casing, 1 redstone → 1 hardware connector |
| power_input | 2 copper ingot, 2 redstone, 1 hardware casing → 1 power input | 1 conductive plate, 2 redstone, 1 hardware casing, 1 copper ingot → 1 power input |
| network_controller | 4 iron ingot, 1 integrated circuit, 2 redstone, 1 network switch, 1 circuit board → 1 network controller | 1 conductive plate, 1 integrated circuit, 3 iron ingot, 2 redstone, 1 network switch, 1 circuit board → 1 network controller |
| network_router | 2 gold ingot, 1 comparator, 2 redstone, 1 network switch, 2 iron ingot, 1 netherite scrap → 1 network router | 1 conductive plate, 1 comparator, 1 gold ingot, 2 redstone, 1 network switch, 2 iron ingot, 1 netherite scrap → 1 network router |
| communications_array | 1 copper ingot, 2 gold ingot, 1 processor, 2 iron ingot, 1 circuit board → 1 communications array | 1 conductive plate, 2 gold ingot, 1 processor, 2 iron ingot, 1 circuit board → 1 communications array |
| antenna_element | 3 copper ingot, 1 glass → 1 antenna element | 2 copper ingot, 1 glass, 1 conductive plate → 1 antenna element |
| wireless_bridge | 1 amethyst shard, 2 copper ingot, 1 network switch, 1 gold ingot → 1 wireless bridge | 1 amethyst shard, 2 copper ingot, 1 network switch, 1 conductive plate → 1 wireless bridge |
| quantum_antenna | 4 ender pearl, 2 shulker shell, 2 copper ingot, 1 antenna element → 1 quantum antenna | 4 ender pearl, 2 shulker shell, 1 conductive plate, 1 antenna element, 1 copper ingot → 1 quantum antenna |
| material_synthesiser | 4 iron ingot, 3 copper ingot, 1 integrated circuit, 1 repeater → 1 material synthesiser | 4 iron ingot, 1 conductive plate, 2 copper ingot, 1 integrated circuit, 1 repeater → 1 material synthesiser |
| thermal_regulator | 4 iron ingot, 2 copper ingot, 2 silicon wafer, 1 blast furnace → 1 thermal regulator | 4 iron ingot, 1 conductive plate, 2 silicon wafer, 1 blast furnace, 1 copper ingot → 1 thermal regulator |
| resonance_controller | 4 iron ingot, 2 copper ingot, 2 silicon wafer, 1 amethyst shard → 1 resonance controller | 4 iron ingot, 1 conductive plate, 2 silicon wafer, 1 amethyst shard, 1 copper ingot → 1 resonance controller |
| display_panel | 3 glass, 2 copper ingot, 1 redstone, 3 iron ingot → 1 display panel | 3 glass, 2 copper ingot, 1 optical lens, 3 iron ingot → 1 display panel |
| graphics_output | 4 iron ingot, 1 amethyst shard, 2 quartz, 1 copper ingot, 1 redstone → 1 graphics output | 4 iron ingot, 1 optical lens, 2 quartz, 1 copper ingot, 1 redstone → 1 graphics output |
| graphics_controller | 2 glass, 1 processor, 2 redstone, 1 circuit board, 2 iron ingot, 1 silicon wafer → 1 graphics controller | 1 optical lens, 1 processor, 1 glass, 2 redstone, 1 circuit board, 2 iron ingot, 1 silicon wafer → 1 graphics controller |
| advanced_display_bus | 4 ender pearl, 2 display cable, 2 redstone, 1 standard display bus → 1 advanced display bus | 4 ender pearl, 2 display cable, 1 optical lens, 1 standard display bus, 1 redstone → 1 advanced display bus |
| laser_fabricator | 4 iron ingot, 1 silicon wafer, 2 circuit board, 1 amethyst shard, 1 cinderglass → 1 laser fabricator | 4 iron ingot, 1 silicon wafer, 2 circuit board, 1 amethyst shard, 1 optical lens → 1 laser fabricator |
| fibre_cable | 6 glass, 1 amethyst shard, 1 network cable, 1 cinderglass → 32 fibre cable | 6 glass, 1 amethyst shard, 1 network cable, 1 optical lens → 32 fibre cable |
| thermoelectric_generator | 3 copper ingot, 1 thermal conductor, 4 iron ingot, 1 redstone → 1 thermoelectric generator | 3 copper ingot, 1 silverspar, 4 iron ingot, 1 redstone → 1 thermoelectric generator |
| thermal_conductor | 4 copper ingot, 1 iron ingot → 4 thermal conductor | 4 iron ingot, 4 conductive plate, 1 copper block → 1 thermal conductor |
| press/battery_cell | 2 iron nugget, 1 copper ingot, 1 redstone → 4 battery cell (400 work) | 2 iron nugget, 1 copper ingot, 1 conductive plate → 4 battery cell (400 work) |
| press/drive_platter | 6 iron ingot, 2 gold ingot, 1 copper ingot → 2 drive platter (800 work) | 6 iron ingot, 2 gold ingot, 1 conductive plate → 2 drive platter (800 work) |

## Added press recipes

- 1 Silverspar and 2 Copper → 1 Conductive Plate, 400 work (current recipe).
- 1 Cinderglass and 4 Glass Panes → 1 Optical Lens, 400 work (current recipe).

## Intentionally retained crafting recipes

These retain their current output quantities and ingredients. Bulk structure, plumbing, cooling and glazing stay economical; bootstrap parts stay pre-press; utility and RF components keep materials appropriate to their function. Upgrades such as the Advanced Backup Battery and Advanced Network Switch inherit costs through their existing lower-tier ingredients.

`actuator`, `advanced_backup_battery`, `advanced_network_switch`, `attachment_connector`, `backup_battery`, `basic_computer`, `circuit_board`, `circuit_trace`, `compact_display_bus`, `compact_network_switch`, `concealed_display_cable`, `concealed_network_cable`, `configuration_floppy`, `contact_bridge`, `coolant_pipe`, `coolant_port`, `coolant_reservoir`, `cooling_fin`, `cpu_control`, `display_bus`, `display_cable`, `display_patch_lead`, `display_socket`, `drive_controller`, `freestanding_display_bus`, `freestanding_network_switch`, `group_hub`, `guide_tablet`, `hardware_casing`, `hardware_inspection_casing`, `induction_furnace`, `industrial_press`, `mineral_extractor`, `motherboard_tile`, `network_cable`, `network_switch`, `patch_lead`, `power_cable`, `power_distributor`, `reagent_injector`, `reservoir_glass`, `reservoir_input`, `reservoir_output`, `reservoir_return`, `reservoir_supply`, `resource_interface`, `sensor`, `standard_display_bus`, `tablet`, `terminal`, `wiring_tool`.

## Intentionally retained fabrication recipes

These retain existing batches and work costs. Logic Wafers already consume raw Silverspar; downstream computing components inherit that cost, while ordinary substrate and bulk parts remain accessible.

`laser/dense_ram`, `laser/graphics_capacity`, `laser/graphics_processor`, `laser/integrated_circuit`, `laser/parallel_unit`, `laser/processor`, `laser/ram`, `press/circuit_trace`, `press/coolant_pipe`, `press/cooling_fin`, `press/electronic_substrate`, `press/hardware_casing`, `press/logic_wafer`.

## Starter route

Mine Silverspar, build the raw-Silverspar generator and cool it directly with Cooling Fins or ice. Handcraft Circuit Traces and Electronic Substrates, then build a Basic Computer, Industrial Press and basic network/power cables. Power the computer and connect the press; it makes Conductive Plates and Logic Wafers. Obtain Nether Cinderglass and press it into Optical Lenses to build the Laser Fabricator. The Basic Computer can run both machines. Thermal Conductors are optional manufactured extensions to the cooling arrangement.

This is a source and headless review; in-game recipe discovery, rendering, resource reload and survival balancing require manual verification.

## Intentionally retained ore processing catalogues

All existing metal recovery and mineral extraction batch quantities, reagent requirements, work costs and processing modes are unchanged.

### Metal Recovery (9 data files)

`copper`, `copper_ore`, `deepslate_copper_ore`, `deepslate_gold_ore`, `deepslate_iron_ore`, `gold`, `gold_ore`, `iron`, `iron_ore`.

### Mineral Extraction (12 data files)

`coal_ore`, `deepslate_amethyst_ore`, `deepslate_coal_ore`, `deepslate_diamond_ore`, `deepslate_emerald_ore`, `deepslate_lapis_ore`, `deepslate_redstone_ore`, `diamond_ore`, `emerald_ore`, `lapis_ore`, `nether_quartz_ore`, `redstone_ore`.

## Symmetry and networking refinement

Each row is the final pattern, followed by its ingredient key and output count.

- **power_controller**: `PRP / GQG / PCP`; C = minecraft:copper_block, G = minecraft:gold_ingot, P = mainframe:conductive_plate, Q = mainframe:integrated_circuit, R = mainframe:battery_cell; output 1.

- **advanced_power_controller**: `PRP / GCG / PRP`; C = mainframe:power_controller, G = minecraft:gold_block, P = mainframe:conductive_plate, R = minecraft:redstone_block; output 1.

- **power_input**: ` P  / RHR /  P `; H = mainframe:hardware_casing, P = mainframe:conductive_plate, R = minecraft:redstone; output 1.

- **advanced_power_input**: `CRC / GPG / CRC`; C = mainframe:conductive_plate, G = minecraft:gold_ingot, P = mainframe:power_input, R = minecraft:redstone; output 1.

- **network_controller**: `PQP / RNR / PCP`; C = mainframe:circuit_board, N = mainframe:network_switch, P = mainframe:conductive_plate, Q = mainframe:integrated_circuit, R = minecraft:redstone; output 1.

- **graphics_controller**: `LPL / RCR / IQI`; C = mainframe:circuit_board, I = minecraft:iron_ingot, L = mainframe:optical_lens, P = mainframe:processor, Q = mainframe:silicon_wafer, R = minecraft:redstone; output 1.

- **network_router**: `PQP / RSR / PWP`; P = mainframe:conductive_plate, Q = mainframe:integrated_circuit, R = minecraft:redstone, S = mainframe:network_switch, W = mainframe:silicon_wafer; output 1.

- **quantum_antenna**: `ESE / PAP / ESE`; A = mainframe:antenna_element, E = minecraft:ender_pearl, P = mainframe:conductive_plate, S = minecraft:shulker_shell; output 1.

- **advanced_network_switch**: `PFP / ISI / PFP`; F = mainframe:fibre_cable, I = mainframe:integrated_circuit, P = mainframe:conductive_plate, S = mainframe:network_switch; output 1.

- **advanced_display_bus**: `PCP / LSL / PCP`; C = mainframe:display_cable, L = mainframe:optical_lens, P = mainframe:conductive_plate, S = mainframe:standard_display_bus; output 1.

- **fibre_cable**: `GGG / LCL / GGG`; C = mainframe:network_cable, G = minecraft:glass, L = mainframe:optical_lens; output 32.

- **thermal_regulator**: `IPI / WXW / IPI`; I = minecraft:iron_ingot, W = mainframe:silicon_wafer, X = minecraft:blast_furnace, P = mainframe:conductive_plate; output 1.

- **resonance_controller**: `IPI / WXW / IPI`; I = minecraft:iron_ingot, W = mainframe:silicon_wafer, X = minecraft:amethyst_shard, P = mainframe:conductive_plate; output 1.
