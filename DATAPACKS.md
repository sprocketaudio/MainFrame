# MainFrame datapacks

This guide covers MainFrame on NeoForge for Minecraft 1.21.1 and 26.1.2. You can add materials to the Material Catalogue, change the cost of mining and synthesis, and customise what the manufacturing machines produce. See [Production Orders](MANUFACTURING_ORDERS.md) to choose which components the computer makes and which recipes require manual selection.

For the Advanced Computer and Optical Visor, see [cartridge manufacturing and visor applications](SOFTWARE.md), [visor settings and biological research](VISOR.md) and [cartography and survey limits](CARTOGRAPHY.md).

### Advanced Computer hardware

The settings under `[advancedComputer]` control the built-in processor and memory. Every Advanced Computer has slots for one Processor, two RAM blocks, one Graphics Processor, two Graphics Memory blocks and one Disk Platter Bank.

| Setting | Default | Allowed values |
| --- | ---: | ---: |
| `baseMips` | 16 | 2 to 16 |
| `baseRamMb` | 256 | 128 to 2,048 |

With the default settings, fitting a Processor raises the Advanced Computer from 16 to 24 MIPS. If your server already has `baseMips = 8`, set it to `16` to use the new default.

If you change `baseMips`, check the minimum processing requirements in your manufacturing recipes. The extra Processor adds 8 MIPS, each RAM block adds 1,024 MB and each Graphics Memory block adds 512 MB.

## Finding a datapack example

| I want to... | Where to start |
| --- | --- |
| Add a material to the Synthesiser | [Make Packed Ice from a new signature family](#add-packed-ice-to-the-material-catalogue) |
| Change the cost or yield of an existing recipe | [Override a bundled definition](#override-a-bundled-definition) |
| Set hardware requirements or lock a recipe behind progression | [Family and route settings](#family-and-route-settings) |
| Hide a material until discovery | [Discovery and recipe previews](#discovery-and-recipe-previews) |
| Add an Industrial Press or Laser Fabricator recipe | [Fabrication](#fabrication) |
| Change how ores are processed | [Metal recovery and mineral extraction](#metal-recovery-and-mineral-extraction) |
| Track successful synthesis or production | [Production tracking](#production-tracking) |
| Update a 0.2 pack | [Upgrading an older pack](#upgrading-an-older-pack) |

## Add Packed Ice to the Material Catalogue

In MainFrame, players mine digital signatures and store them on Material Data platters. A **family** defines the signature they mine. A **route** tells the Material Synthesiser how to turn those signatures into a particular block. Several routes can draw from the same stock of signatures.

This example adds a family called Frost and a recipe that turns two Frost signatures into four Packed Ice. If you'd prefer to use the existing Hydric family, skip `frost.json` and change `example:family/frost` to `mainframe:family/hydric` in the route.

### 1. Set up your pack

Create this folder inside your world's `datapacks` directory. On a server, use the server's world folder. If you distribute the pack as a ZIP, put `pack.mcmeta` and `data` at the top level of the archive.

```text
frost_pack/
  pack.mcmeta
  data/
    example/
      material_evolution/
        families/
          frost.json
        routes/
          packed_ice.json
```

Choose the `pack.mcmeta` for your Minecraft version. The MainFrame JSON files are the same on both versions.

**Minecraft 1.21.1**

```json
{
  "pack": {
    "description": "Frost signatures and Packed Ice for MainFrame",
    "pack_format": 48
  }
}
```

**Minecraft 26.1.2**

```json
{
  "pack": {
    "description": "Frost signatures and Packed Ice for MainFrame",
    "min_format": [101, 1],
    "max_format": 101
  }
}
```

### 2. Define the Frost family

Save this as `data/example/material_evolution/families/frost.json`.

```json
{
  "name": "Frost",
  "icon": "minecraft:snowball",
  "mining_work": 150,
  "vram_mb": 256,
  "signature_mb": 1
}
```

MainFrame derives the family ID `example:family/frost` from the namespace `example` and the filename `frost.json`. Notice that the folder is called `families` but the ID uses `family/`.

Mining one Frost signature takes 3,000 GPU Work (`150 × 20`) and reserves 256 MB of VRAM on one Graphics Card. The finished signature takes up 1 MB on a Material Data platter.

### 3. Add the Packed Ice route

Save this as `data/example/material_evolution/routes/packed_ice.json`.

```json
{
  "output": "minecraft:packed_ice",
  "unlock": {"type": "known"},
  "signature_mb": 2,
  "synthesis_work": 200,
  "simulation": {
    "family": "example:family/frost",
    "family_signatures": 2,
    "attachments": [],
    "calibration": "none",
    "cpu_work": 100,
    "gpu_work": 2400,
    "yield": 4
  }
}
```

The route has the ID `example:material/packed_ice`. Each batch needs 100 CPU Work to prepare, 2,400 GPU Work to simulate and another 200 CPU Work for each of the four blocks. That comes to **900 CPU Work and 2,400 GPU Work** once you've mined the two signatures.

### 4. Check it in game

1. Open the world or run `/reload` with permission to use commands. Check `/datapack list enabled` for `frost_pack`.
2. Open **Material Catalogue** in MainFrame OS and search for **Packed Ice**. Check that the recipe shows two Frost signatures and a batch of four blocks.
3. Mine two Frost signatures on a modular computer with a Graphics Card and Material Data storage. In the Material Synthesiser, disable any attached modules because this recipe uses an empty `attachments` list.
4. Run a fixed order for four Packed Ice. The Synthesiser should use both signatures and produce four blocks in one batch.

## Override a bundled definition

To change an existing recipe, copy its JSON into your pack at **the same namespace and path**. Minecraft loads the complete file from the highest-priority pack at that path. You only need to copy the files you want to change.

For example, copy [the Clay route](common/src/main/resources/data/mainframe/material_evolution/routes/clay.json) to `data/mainframe/material_evolution/routes/clay.json`. Change `simulation.yield` from `12` to `8` and reload. One Geological signature will now produce eight Clay blocks. The CPU cost of materialising the batch also falls because `synthesis_work` applies to each block.

To change mining costs for every recipe using Geological signatures, override [the Geological family](common/src/main/resources/data/mainframe/material_evolution/families/geological.json) instead. The bundled value of `120` for `mining_work` costs 2,400 GPU Work per signature.

Use your own namespace for new definitions. Giving a second route the same output as an existing route creates a conflict and MainFrame skips **both** routes. Keep the original filename when you mean to replace a route.

## Family and route settings

Browse the [bundled families](common/src/main/resources/data/mainframe/material_evolution/families) and [synthesis routes](common/src/main/resources/data/mainframe/material_evolution/routes) for working examples. Use lowercase namespaced IDs such as `minecraft:packed_ice` and positive whole numbers for costs and quantities. Keep each definition within 64 KB. MainFrame accepts up to 4,096 families and 4,096 routes across all loaded packs.

### Families

| Field | What it controls |
| --- | --- |
| `name` | The family name players see in MainFrame OS, up to 80 characters. |
| `icon` | A registered item ID. You can omit this when you supply `sprite`. |
| `sprite` | An optional 16 x 16 GUI sprite ID. For `example:signature/frost`, put the artwork in `assets/example/textures/gui/sprites/signature/frost.png` in a client resource pack. MainFrame uses its own signature artwork if the file is missing. |
| `mining_work` | Multiply by 20 to get the GPU Work needed for one signature. The largest accepted value is 107,374,182. |
| `vram_mb` | The VRAM a mining job must reserve on a single Graphics Card, from 1 to 1,000,000 MB. |
| `signature_mb` | The space each mined signature occupies on a Material Data platter, from 1 to 1,024 MB. |

A complete [40 MIPS Packed Ice example](examples/synthesis-routes/data/example/material_evolution/routes/packed_ice.json) and its [signature family](examples/synthesis-routes/data/example/material_evolution/families/frost.json) are included for pack authors.

### Synthesis routes

| Field | What it controls |
| --- | --- |
| `output` | A registered block with an item form. Only one active route may produce each block. |
| `unlock` | When players discover the material. Omitting this field makes it available from the start. |
| `signature_mb` | The size of a material-specific signature, from 1 to 1,024 MB. This field is required even when the recipe only uses family signatures. The family file sets the storage cost of mined signatures. |
| `synthesis_work` | CPU Work per output block, from 1 to 1,000,000. |
| `simulation.family` | The full ID of a loaded family, such as `mainframe:family/metallic`. |
| `simulation.family_signatures` | The number of signatures consumed per batch, from 1 to 4,096. |
| `simulation.cpu_work` | CPU Work to prepare the whole batch, from 1 to 1,000,000. |
| `simulation.gpu_work` | GPU Work for the whole batch, from 1 to 107,374,182. Enter the amount directly because the multiplier of 20 only applies to `mining_work`. |
| `simulation.min_mips` | Optional minimum rated CPU capacity of the connected computer, from 1 to 4,096 MIPS. Omit this field to keep the route available at its existing computer tier. |
| `simulation.yield` | The number of blocks produced per batch, from 1 to 1,024. |
| `simulation.attachments` | The exact set of modules that must be enabled on the Synthesiser. Use `[]` for a recipe that needs no modules. |
| `simulation.calibration` | Use `none` without a Dimensional Transposer, or `nether` or `end` with one. |
| `recovery` | How the block can be processed afterwards. See [recovery recipes](#metal-recovery-and-mineral-extraction) for when this is required. |

### Attachments and calibration

The supported attachment names are `thermal_regulator`, `resonance_controller`, `compression_unit`, `field_modulator` and `dimensional_transposer`. List each one once. Players can leave extra attachments fitted if they disable them in the machine's settings.

Synthesis still pays both CPU and GPU work and shares graphics throughput with mining. Mining still reserves VRAM on its assigned card.

When updating an existing pack, remove `simulation.vram_mb` and choose a `simulation.min_mips` value if you want a CPU requirement. MainFrame logs a warning and ignores the old field. There is no conversion between MB and MIPS. Legacy signature redemption continues to use its existing rules.

A Field Modulator uses 32 FE/t while the Synthesiser works, regardless of how many recipes you enable. It can store 4,096 FE. Once the buffer fills, an idle machine draws no more power.

A Dimensional Transposer needs a Nether Star for `nether` or Dragon's Breath for `end`. The calibration item stays in the Transposer between batches. The [End Stone route](common/src/main/resources/data/mainframe/material_evolution/routes/end_stone.json) shows how to combine it with other attachments.

### Unlock conditions

Replace the `unlock` object in a route with one of these options.

| When the material becomes available | Value of `unlock` |
| --- | --- |
| From the start | `{"type":"known"}` |
| After acquiring Ice | `{"type":"item_acquisition","items":["minecraft:ice"]}` |
| After earning the Stone Age advancement | `{"type":"advancement","advancement":"minecraft:story/mine_stone"}` |
| After processing eight Sand in an Induction Furnace | `{"type":"processing","machines":["mainframe:induction_furnace"],"inputs":["minecraft:sand"],"required":8}` |

The `processing` rule counts input items processed by `mainframe:induction_furnace` or `mainframe:mineral_extractor`. The `inputs` and `items` lists accept up to 32 item IDs or item tags, such as `#minecraft:logs`. If you supply a resource pack, you can set `requirement` to a translation key of up to 160 characters. MainFrame uses the translated explanation when the key is available.

## Discovery and recipe previews

These settings are available from MainFrame 0.3.3 onwards. To make a rare metal more expensive, give it a higher `family_signatures` cost within Metallic. Players can spend the same stock on either metal, and the Catalogue shows the family they actually need to mine.

For example, save this route as `data/example/material_evolution/routes/ringing_metal.json`. Replace the example mod and block IDs with ones from your pack. The output must be a registered block with an item. For an ore, include the [recovery definition](#metal-recovery-and-mineral-extraction) as well.

```json
{
  "requires_mod": "example",
  "output": "example:ringing_metal_block",
  "visibility": "undiscovered",
  "discovery_hint": "example.discovery.foundry",
  "recipe_visibility": "discovered",
  "unlock": {
    "type": "processing",
    "machines": ["mainframe:induction_furnace"],
    "inputs": ["minecraft:raw_iron"],
    "required": 8
  },
  "signature_mb": 4,
  "synthesis_work": 600,
  "simulation": {
    "family": "mainframe:family/metallic",
    "family_signatures": 8,
    "attachments": ["compression_unit"],
    "calibration": "none",
    "cpu_work": 400,
    "gpu_work": 6400,
    "min_mips": 40,
    "yield": 1
  }
}
```

Add the hint to `assets/example/lang/en_us.json` in your resource pack.

```json
{
  "example.discovery.foundry": "The foundry records mention a metal which continued to vibrate long after the last hammer had fallen."
}
```

You can also write a sentence directly in `discovery_hint` (up to 512 characters). If a translation key is missing, the tooltip omits it to avoid giving away the answer.

| `visibility` | What players see before discovery |
| --- | --- |
| `locked` (default) | The normal icon, lock and unlock requirements. |
| `undiscovered` | A question mark and optional hint in the usual family and attachment row. Searching for the material will not find it. |
| `hidden` | No catalogue entry or synthesis preview. |

Personal discoveries and discoveries from the player's current research party reveal the route. If the player leaves the party, the catalogue reflects what they know personally. Mining families are public, so use an existing family to avoid revealing a secret through its name or artwork.

### JEI recipes

Add `recipe_visibility` at the top level of a synthesis, fabrication, mineral extraction or metal recovery file.

| Value | MainFrame recipe previews |
| --- | --- |
| `always` (default) | Show the recipe unless it would reveal an undiscovered or hidden material. |
| `discovered` | Show the recipe once the player discovers the material. |
| `mystery` | Show a question mark with an optional hint until discovery. Ingredient and output lookups cannot find the anonymous card. A hidden synthesis route has no card until discovery. |
| `never` | Omit the recipe even after discovery. |

Synthesis uses the route's own unlock rule. For other machines, add `"discovery": "example:material/ringing_metal"` alongside `"recipe_visibility": "discovered"` to use the same discovery. If you omit the reference, MainFrame looks for a route matching the recovery input, then the output. Without a matching route, a discovery requirement cannot be met.

Viewer settings control recipe previews only. A player may need to process an item to discover its synthesis recipe. Other mods can still list the item, its uses or their own recipes in JEI or EMI. Configure those separately in your pack.

You can add `requires_mod` to a family, route, fabrication or recovery file. MainFrame skips the file when the named mod is absent. Put the condition on each dependent file so an optional route never refers to a missing family or processing recipe.

## Fabrication

Industrial Press and Laser Fabricator recipes go under `data/<namespace>/fabrication/`. For example, save this as `data/example/fabrication/press/snow_block.json` to let the Industrial Press turn four Snowballs into one Snow Block for 100 CPU Work.

```json
{
  "machine": "industrial_press",
  "ingredients": [
    {"item": "minecraft:snowball", "count": 4}
  ],
  "result": {"item": "minecraft:snow_block", "count": 1},
  "work": 100
}
```

- Set `machine` to `industrial_press` or `laser_fabricator`. The `press` and `laser` subfolders in the [bundled recipes](common/src/main/resources/data/mainframe/fabrication) help organise the files. The `machine` field decides which machine offers the recipe.
- Use one to three ingredient entries. Each needs a `count` and either an `item` or a `tag`. For example, `{"tag":"minecraft:planks","count":2}` accepts two matching planks. Leave off the `#` here. A tag must resolve to between 1 and 128 items.
- The result needs a single item ID and a count. All input and output counts must fit a normal stack of the item, up to 64.
- Set `work` to the CPU Work for one batch, from 1 to 1,000,000. You can add `"min_mips": 40` alongside `work` to require a modular computer rated at 40 MIPS or more. Omit `min_mips` to allow Basic Computers to run the recipe.

After reloading, open **Choose recipe** on the Industrial Press and search for **Snow Block**.

## Metal recovery and mineral extraction

A synthesis route creates a block. A separate processing recipe determines what the player gets from that block. For example, the [Diamond Ore route](common/src/main/resources/data/mainframe/material_evolution/routes/diamond_ore.json) points to the [Mineral Extractor recipe](common/src/main/resources/data/mainframe/mineral_extraction/diamond_ore.json) through this `recovery` object.

```json
{
  "machine": "mineral_extractor",
  "output": "minecraft:diamond",
  "modes": ["standard", "precision", "assisted"]
}
```

Put this object under the `recovery` key alongside `simulation` in the route. MainFrame requires it for block IDs whose path ends in `_ore` or `_deposit`, and for `ancient_debris`. The machine must already have a matching recipe for the block, the stated output and every listed mode. Always include `standard`. The JSON name for Enhanced mode is `assisted`.

| Processing mode | Induction Furnace | Mineral Extractor |
| --- | --- | --- |
| Standard | Ordinary smelting or a `base` batch | `base` batch |
| Precision | Thermal Regulator | Resonance Controller |
| Enhanced | Thermal Regulator and Reagent Injector | Resonance Controller and Reagent Injector |

### Mineral Extractor

To change how many Diamonds a batch produces, copy the bundled recipe to `data/mainframe/mineral_extraction/diamond_ore.json` and edit the relevant `outputs` value. These are the bundled quantities.

```json
{
  "input": "minecraft:diamond_ore",
  "output": "minecraft:diamond",
  "reagent": "mainframe:cinder_salts",
  "base":     {"inputs": 1, "outputs": 1, "reagent": 0, "work": 200},
  "precision": {"inputs": 1, "outputs": 3, "reagent": 0, "work": 400},
  "assisted": {"inputs": 1, "outputs": 5, "reagent": 2, "work": 800}
}
```

Each row describes one batch. The top-level `reagent` names the item and the number in each row says how many the machine consumes. The Enhanced recipe above uses one Diamond Ore and two Cinder Salts to produce five Diamonds for 800 CPU Work. If a custom recipe omits the Enhanced batch, a fully upgraded Extractor uses Precision. If the recipe has an Enhanced batch, the machine waits for the reagent.

For a new input, put your recipe in `data/<namespace>/mineral_extraction/`. The input must be a block item in the [extractable mineral ores tag](common/src/main/resources/data/mainframe/tags/item/extractable_mineral_ores.json). The output must be outside that tag. Include `base` and `precision`, and add `assisted` if the recipe supports Enhanced processing.

### Induction Furnace

The Induction Furnace starts with Minecraft smelting recipes. To add Precision and Enhanced recovery for a metal, provide a matching smelting recipe and add a definition under `data/<namespace>/metal_recovery/` with the same input and output. The input must belong to the [recoverable raw metals tag](common/src/main/resources/data/mainframe/tags/item/recoverable_raw_metals.json).

The [Raw Iron recipe](common/src/main/resources/data/mainframe/metal_recovery/iron.json) uses ordinary smelting for Standard mode. The [Iron Ore recipe](common/src/main/resources/data/mainframe/metal_recovery/iron_ore.json) supplies its own `base` batch. Both require `precision` and `assisted` batches.

### Tags and batch limits

To let the Mineral Extractor accept a block from another mod, append it to `data/mainframe/tags/item/extractable_mineral_ores.json`. Replace `examplemod:crystal_ore` with a block item that exists in your pack.

```json
{
  "replace": false,
  "values": ["examplemod:crystal_ore"]
}
```

Use `recoverable_raw_metals.json` for furnace inputs and `solid_reagents.json` for additional reagents in the same folder. Both machines require a top-level reagent from [the solid reagents tag](common/src/main/resources/data/mainframe/tags/item/solid_reagents.json), even when an extraction recipe omits the Enhanced batch.

- Each batch consumes 1 to 64 inputs, produces 1 to 64 outputs and costs 1 to 1,000,000 CPU Work. Standard and Precision use zero reagent. Enhanced requires 1 to 64.
- Keep one recipe per input in each recovery folder. Duplicate definitions for the same input cause MainFrame to skip the conflicting recipes. Inputs assigned to the Mineral Extractor are excluded from the Induction Furnace.

## Upgrading an older pack

MainFrame 0.2 used `data/mainframe/mining/resources.json` for individual mining targets. In 0.3, define families and routes for new production. Keep your old file available for worlds with stored signatures so MainFrame can read the original material definitions.

When migrating a custom material, you can add two optional lists to its route.

- `old_targets` lists the old mining target IDs whose jobs should move to this route's family.
- `old_stock` lists the old item IDs that count towards discovering this material when MainFrame can identify the platter owner. It also provides a fallback for mining jobs without an explicit `old_targets` mapping.

For example, the [Iron Ore route](common/src/main/resources/data/mainframe/material_evolution/routes/iron_ore.json) lists Raw Iron under `old_stock`. An old Raw Iron signature can unlock the Iron Ore route, but redeeming that signature still produces one Raw Iron. New Iron Ore batches use Metallic signatures.

An ID can occur in both lists on the same route, but two routes cannot claim the same old target or the same old stock. Back up the world before changing mappings and check the Migration Report in Notifications for jobs that need attention.

## Troubleshooting

| What you see | What to check |
| --- | --- |
| Minecraft doesn't list the pack | Check the metadata for your version and make sure the ZIP opens directly to `pack.mcmeta` and `data/`. |
| The pack loads but a material is missing | Search the server log for `Ignoring material definition` or `Ambiguous output`. Check the output ID, family ID and any required recovery recipe. |
| The material appears in the catalogue but the Synthesiser doesn't offer it | Check the unlock condition, enabled attachments and Transposer calibration. Disable any extra modules and check that the computer can access the signatures. |
| A manufacturing recipe is missing | Search the log for `Ignoring invalid fabrication recipe`, `Ignoring mineral extraction recipe` or `Ignoring metal recovery recipe`. Check the input tags and stack sizes. |
| A change appears to have no effect | Check the pack order and the exact namespace and filename. Run `/reload` and reopen the machine window. |

## Production tracking

MainFrame 0.3.5 tracks production across all dimensions of a world. Counts are cumulative and start when the feature is installed. Pack scripts can associate UUIDs with teams and apply their own thresholds and rewards.

### Advancement criterion

Copy [the example advancement](examples/production-tracking/data/example/advancement/synthesise_packed_ice.json) to `data/example/advancement/synthesise_packed_ice.json` in a datapack for either target. Set `conditions.item` to the exact output item ID of your synthesis route. The criterion is `mainframe:synthesised_item`. It checks the player who operated the synthesis run, including when a machine belongs to another player. MainFrame evaluates recorded outputs again on login so a run that finished while its operator was offline can grant the criterion. Vanilla advancement progress prevents granting a completed criterion twice. An optional vanilla `player` condition is evaluated when the criterion fires.

### Server API

Use `net.sprocketgames.mainframe.hardware.ProductionTracking` from the logical server thread.

- `hasSynthesised(ServerLevel, UUID player, String outputItem)` checks for a past successful synthesis by that operator. The player may be offline. Party mastery, discovering the material and acquiring the item through any other means are independent.
- `count(ServerLevel, Metric, UUID operator, UUID owner, String item)` returns a Java `long`. A null filter matches every value in its column. Supplying both UUIDs selects the intersection. Sum one dimension of attribution at a time when aggregating team progress so each operation is counted once.

| Metric | Unit and attribution |
| --- | --- |
| `CONTROL_CHANGES` | Accepted automatic changes to actuator signals or transfer profiles, machine permission or recipe permission. The operator issued the command and the owner owns the controlled endpoint. Omit the item filter. A Broadcast Hub counts the member changes it applies. |
| `MANUFACTURED_ITEMS` | Items committed by fabrication, smelting or recovery. The operator is the last player who added or enabled the job, with machine-owner fallback for older and implicit jobs. |
| `SYNTHESISED_ITEMS` | Items committed by the Material Synthesiser or Bio-Synthesiser (Coming Soon). The operator is the saved run operator and the owner owns the machine. |
| `AUTOMATIC_EXPORT_ITEMS` | Items successfully pushed from a machine into an adjacent inventory under an active automatic machine or recipe command. The operator issued that command and the owner owns the exporting machine. Manual collection, external extraction and failed insertions earn no credit. |

Copy [the optional KubeJS example](examples/production-tracking/kubejs/server_scripts/mainframe_production.js) into your instance's `kubejs/server_scripts` directory to query these counters on login. The datapack criterion and Java API are provided directly by MainFrame.

Counters and machine state use Minecraft's regular world saves. The advancement history begins with outputs committed from 0.3.5 onwards. Older mastery records retain their original scope.

## Add a biological discovery

Players can already collect profiles with Biological Analysis. The chamber, catalogue and JEI routes described below are part of Bio-Simulation and Bio-Synthesis (Coming Soon). They won’t appear in 0.4.

If you want players to scan a fox before they can make sweet berries, create `data/example/biology/organisms/fox.json` in your pack. The fox joins the Livestock family, so a player who already has a cow chamber can use the signatures on that drive.

```json
{
  "family": "mainframe:bio_family/livestock",
  "entity": "minecraft:fox",
  "scan_ticks": 40,
  "scan_fe": 500,
  "products": [
    { "item": "minecraft:sweet_berries", "count": 2, "signatures": 1, "work": 120 }
  ]
}
```

Press **R** on Sweet Berries in JEI to check the scan target and the minimum clear space inside the chamber. Until you scan a fox, the Bio-Synthesiser cannot make the berries. To keep the discovery out of JEI, the Biological Catalogue and the machine until then, add `"hide_until_scanned": true` alongside `"entity"`. This only hides the MainFrame route. Other mods can still list the item and their own recipes.

For a plant, replace `"entity"` with `"block"`. Use `"mature": true` for a crop that uses Minecraft's CropBlock growth stages or for an animal that must be an adult. Give each target one definition. To change a bundled entry, override its original path, for example `data/mainframe/biology/organisms/cow.json`. To exclude it altogether, replace the contents with `{"excluded": true}`.

For an optional mod, the following example uses the grizzly bear from Alex's Mobs on installations that register `alexsmobs:grizzly_bear`. Put it in `data/example/biology/organisms/grizzly_bear.json`. MainFrame skips the file if the named mod is absent.

```json
{
  "requires_mod": "alexsmobs",
  "family": "mainframe:bio_family/livestock",
  "entity": "alexsmobs:grizzly_bear",
  "hide_until_scanned": true,
  "scan_ticks": 80,
  "scan_fe": 1000,
  "scale": 0.85,
  "products": [
    {
      "item": "minecraft:honey_bottle",
      "count": 1,
      "input": "minecraft:glass_bottle",
      "input_count": 1,
      "signatures": 3,
      "work": 300,
      "attachments": ["compression_unit", "field_modulator"]
    }
  ]
}
```

The player puts an empty bottle in Supply and enables the Compression Unit and Field Modulator. If the product omits `attachments`, the player must disable both modules. You can use one extra ingredient per product and specify up to 32 products per scan. For milk, use `minecraft:bucket` as the input and `minecraft:milk_bucket` as the output. Use distinct outputs if you want different costs, as the machine identifies each row by its output item.

### Set the chamber size and costs

To create a new family, save this example as `data/example/biology/families/orchard.json` and refer to it as `example:bio_family/orchard` in your organism files.

```json
{
  "side": 3,
  "height": 5,
  "ram_mb": 64,
  "work": 220,
  "fluid_mb": 20,
  "signature_mb": 2,
  "bonus_percent": 5,
  "bonus_cap": 25,
  "environment": "minecraft:grass_block",
  "fluid": "mainframe:synaptic_fluid",
  "sprite": "example:desktop/bio_signature/orchard"
}
```

Give the family a name with the translation key `mainframe.family.example.bio_family.orchard` and place the 16 × 16 icon at `assets/example/textures/gui/sprites/desktop/bio_signature/orchard.png` in your resource pack. You can adjust the projection with `scale`, `offset_x`, `offset_y` and `offset_z` in each organism file.

Each Orchard instance needs a 3 × 3 footprint with five clear blocks above the floor. A 6 × 3 × 5 interior fits two instances and uses 128 MB of RAM when both are active. Extra height never adds a second layer. The chamber accepts up to 20 × 20 × 12 clear blocks.

For each signature the chamber spends 220 CPU Work and 20 mB of fluid, then uses 2 MB of Biological Data storage. Each additional discovery adds 5% to the work rate until the bonus reaches 25%. A family can specify another registered fluid for the hatch. Supply it through a pipe, since a Synaptic Cell always contains 1,000 mB of Synaptic Fluid.

### Vanilla coverage

The bundled definitions cover field crops, flowers and fungi, eight tree types, farm animals, aquatic life, arthropods, undead and other hostile mobs, Nether and End creatures, the Wither, Warden and Ender Dragon. See [the scan definitions](common/src/main/resources/data/mainframe/biology/organisms) for the exact list. Villager trades, player characters, pets without a production recipe and modded creatures have no default recipes. Boss scans do not grant Nether Stars, Dragon Eggs, Elytra or other unique rewards.

After `/reload`, check the server log for rejected definitions and search for your output in the Biological Catalogue. Test a hidden route with a player outside the party that already discovered it.
