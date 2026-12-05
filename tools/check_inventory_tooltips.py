"""Check inventory and JEI tooltip coverage without starting either game client."""

import json
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "common/src/main/resources/assets/mainframe"
LANG = json.loads((ASSETS / "lang/en_us.json").read_text(encoding="utf-8"))
PREFIX = "mainframe.tooltip."


def validate():
    # Include recipe outputs even when they are hidden from the Creative menu.
    catalogue = (ROOT / "common/src/main/java/net/sprocketgames/mainframe/MainframeItems.java").read_text()
    ordered = re.search(r"ORDER = List\.of\((.*?)\);", catalogue, re.S)
    items = set(re.findall(r'"([a-z0-9_]+)"', ordered.group(1)))
    for version in ("1.21.1", "26.1.2"):
        resources = ROOT / "platform" / version / "src/main/resources"
        for recipe in (resources / "data/mainframe/recipe").glob("*.json"):
            result = json.loads(recipe.read_text(encoding="utf-8")).get("result")
            if isinstance(result, dict):
                result = result.get("id") or result.get("item")
            if isinstance(result, str) and result.startswith("mainframe:"):
                items.add(result.removeprefix("mainframe:"))
    definitions = ROOT / "platform/26.1.2/src/main/resources/assets/mainframe/items"
    items.update(file.stem for file in definitions.glob("*.json"))
    summaries = {key.removeprefix(PREFIX + "purpose.") for key in LANG if key.startswith(PREFIX + "purpose.")}
    if items != summaries:
        raise ValueError(f"Missing item purposes: {items - summaries}. Unknown item purposes: {summaries - items}.")
    for item in sorted(items):
        name = LANG.get("block.mainframe." + item) or LANG.get("item.mainframe." + item)
        summary = LANG[PREFIX + "purpose." + item]
        if not name or len(summary.split()) < 4 or not summary.endswith(".") or summary == name:
            raise ValueError(f"Missing name or incomplete purpose for {item}: {summary}")
        if not (ASSETS / f"models/item/{item}.json").is_file():
            raise ValueError(f"Missing item model for {item}")
    for section in ("expand", "usage", "controls"):
        if not LANG.get(PREFIX + section):
            raise ValueError(f"Missing tooltip label: {section}")
    for item in ("battery_cell", "circuit_board", "integrated_circuit", "silicon_wafer"):
        if "mainframe.hint." + item in LANG or PREFIX + "controls." + item in LANG:
            raise ValueError(f"Crafting component {item} has an unnecessary expansion")
    source = (ROOT / "common/src/main/java/net/sprocketgames/mainframe/hardware/InventoryTooltips.java").read_text()
    controls = re.findall(r'controls\.add\("([a-z_]+)"\)', source) + ["patch", "route"]
    for control in controls:
        if not LANG.get(PREFIX + "controls." + control):
            raise ValueError(f"Missing shared tooltip control: {control}")
    for item in ("graphics_capacity", "graphics_processor", "network_cable", "fibre_cable", "patch_lead",
                 "display_cable", "display_patch_lead", "power_controller", "advanced_power_controller",
                 "backup_battery", "advanced_backup_battery", "drive_platter", "wireless_bridge",
                 "network_controller", "antenna_element"):
        if "%1$s" not in LANG[PREFIX + "purpose." + item]:
            raise ValueError(f"{item} must use its live hardware rating")
    if "%2$s" not in LANG[PREFIX + "purpose.graphics_capacity"]:
        raise ValueError("Graphics Memory must also show its display connections")
    print(f"Validated inventory names and purposes for {len(items)} items on both versions, "
          "shared controls, hardware ratings and summary-only crafting materials.")


if __name__ == "__main__":
    validate()
