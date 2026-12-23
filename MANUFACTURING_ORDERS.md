# Production Orders in data packs

When a player orders Logic Wafers, the computer can schedule the Industrial Press to make the Electronic Substrates for the full batch. The press can also make Paper from Sugar Cane, but the default plan asks the player to supply the Paper for the substrate. A pack can change which ingredients the computer makes and which recipes it chooses for them.

## Choose which ingredients the computer can make

The item tag `mainframe:manufacturing_intermediates` lists the ingredients the computer can order as part of another job. MainFrame includes components made by the Industrial Press and Laser Fabricator. Players can order any product made by the Industrial Press or Laser Fabricator. If a recipe calls for glass, the player supplies it even if a furnace is connected to the computer.

To let the computer make Paper for Electronic Substrate, add `data/mainframe/tags/item/manufacturing_intermediates.json` to your data pack.

```json
{
  "replace": false,
  "values": [
    "minecraft:paper"
  ]
}
```

Use `"replace": false` to keep the components already in the tag. If you use `"replace": true`, include every component you want the computer to make for other jobs.

## Choose recipes and specify what players must supply

Place the following example in `data/example/manufacturing_orders/electronics.json`. It gives the standard Logic Wafer recipe priority over alternatives added by the pack and requires players to supply Circuit Traces whenever another recipe needs them.

```json
{
  "rules": [
    {
      "recipe": "mainframe:press/logic_wafer",
      "rank": "preferred"
    }
  ],
  "supply_manually": [
    "mainframe:circuit_trace"
  ]
}
```

You can omit either `rules` or `supply_manually`. Each entry in `supply_manually` accepts an item ID or an item tag prefixed with `#` and takes precedence over the intermediate tag.

Every rule needs a `rank` and at least one selector. A recipe must match all the selectors in a rule.

| Selector | Accepted values |
| --- | --- |
| `recipe` | A recipe ID such as `mainframe:press/logic_wafer` |
| `machine` | `industrial_press` or `laser_fabricator` |
| `stage` | `pressing` or `fabrication` |
| `input` | An item ID or tag such as `#c:ingots`. Any accepted ingredient can match, including alternatives. |
| `output` | An item ID or tag such as `#mainframe:manufacturing_intermediates` |

Use `preferred` to favour a recipe, `normal` for ordinary selection or `manual_only` to require a player to choose it. Changing a recipe's rank never adds its output to the intermediate tag. If all recipes for an ingredient require manual selection, the computer asks the player to supply it.

The computer always requires manual selection for recipes that accept tools, armour, damageable items or items with a maximum stack size of one. The same applies to both directions of a reversible conversion between two items, such as packing nuggets into ingots and unpacking those ingots into nuggets.

MainFrame also recognises recycling, salvage, scrapping and dismantling in recipe IDs, such as `example:recycling/books`. For custom recycling recipes that use other names and accept stackable ingredients, add a `manual_only` rule.

When every recipe for a product requires manual selection, the player must expand the job and choose a recipe before creating the order. This also applies when repeating an order. Players cannot save these recipes as computer preferences.

MainFrame reads files in alphabetical order by namespace and path, then applies the rules in each file from top to bottom. The last matching rule sets the rank, subject to the safeguards above. When two packs use the same namespace and path, Minecraft loads the file from the higher priority pack. MainFrame logs a warning and skips a malformed rules file.
