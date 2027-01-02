"""Run with Python 3.10+ from the checkout after building both JARs."""
from collections import Counter
from pathlib import Path
import json
import re
from zipfile import ZipFile

root = Path(__file__).resolve().parents[2]
data = Path("data/mainframe")
common = root / "common/src/main/resources" / data
files = sorted((common / "fabrication").rglob("*.json"))
recipes = {}
seen = {}
for path in files:
    recipe = json.loads(path.read_bytes())
    machine = recipe["machine"]
    if machine not in ("industrial_press", "laser_fabricator"):
        continue
    inputs = Counter()
    for ingredient in recipe["ingredients"]:
        inputs[ingredient["item"]] += ingredient["count"]
    signature = machine, tuple(sorted(inputs.items()))
    assert signature not in seen, (seen.get(signature), path)
    seen[signature] = path
    recipes[path.stem] = machine, inputs, recipe.get("min_mips", 0), recipe["work"]


def parts(**amounts):
    return Counter({("minecraft:" if name in vanilla else "mainframe:") + name: n
                    for name, n in amounts.items()})


vanilla = {"diamond", "ender_pearl", "gold_ingot", "iron_ingot", "glass_pane", "redstone", "clock", "compass", "amethyst_shard", "sculk_sensor"}
for station, key, rating, work, scale, count in [
    ("industrial_press", "pressed_advanced_integrated_circuit", 24, 6400, 2, 1),
    ("laser_fabricator", "advanced_integrated_circuit", 40, 3200, 1, 2),
]:
    assert recipes[key] == (station, parts(integrated_circuit=2*scale, conductive_plate=scale, diamond=scale), rating, work)
    row = json.loads(next(p for p in files if p.stem == key).read_bytes())
    assert row["result"] == {"item": "mainframe:advanced_integrated_circuit", "count": count}
assert recipes["cartography_module"] == ("industrial_press", parts(
    silicon_wafer=8, circuit_board=4, amethyst_shard=1), 0, 1600)
assert recipes["recall_augment"] == ("laser_fabricator", parts(
    advanced_integrated_circuit=1, ender_pearl=4, advanced_power_regulator=1), 64, 8000)
assert recipes["blink_augment"] == ("laser_fabricator", parts(
    null_quartz=4, advanced_power_regulator=1, ender_pearl=2), 80, 6400)
for first, second in [
    ("circuit_trace", "hardware_casing"),
    ("circuit_trace", "coolant_pipe"),
    ("circuit_trace", "cooling_fin"),
    ("hardware_casing", "coolant_pipe"),
    ("combustion_fluid_input", "combustion_fluid_output"),
    ("combustion_fluid_input", "combustion_water_feed"),
    ("combustion_fluid_output", "combustion_water_feed"),
    ("ram", "processor"),
    ("dimensional_transposer_null_quartz", "blink_augment"),
]:
    assert not (recipes[first][1] & recipes[second][1]), (first, second)
for app, rating, work, ingredients in [
    ("geological_survey", 16, 1600, parts(resonance_controller=1, graphics_processor=1, optical_lens=16)),
    ("motion_tracking", 32, 3200, parts(sculk_sensor=4, graphics_processor=1, silicon_wafer=16)),
    ("trajectory_prediction", 32, 1600, parts(optical_lens=8, graphics_processor=1, silicon_wafer=16)),
]:
    assert recipes[app + "_module"] == ("laser_fabricator", ingredients, rating, work)
defaults = (root / "common/src/main/java/net/sprocketgames/mainframe/watch/Ability.java").read_text()
tiers = dict(extended_reach=(24, 4), recovery=(32, 4), discharge=(40, 6),
             temporal_acceleration=(48, 8), blink=(80, 6), recall=(64, 8))
for ability, (rating, workload) in tiers.items():
    assert recipes[ability + "_augment"][2] == rating
    assert re.search(rf'{ability.upper()}\("[^"]+",\s*{rating},\s*{workload},', defaults), ability

kit = dict(
    communications_array=parts(gold_ingot=2, processor=1, iron_ingot=2, circuit_board=1, advanced_integrated_circuit=1),
    device_dock=parts(conductive_plate=2, battery_cell=2, circuit_board=2, hardware_casing=2, hardware_connector=1),
    optical_visor=parts(conductive_plate=2, glass_pane=2, circuit_trace=1, battery_cell=1, silverspar=1, circuit_board=2),
    software_expansion_bay=parts(hardware_casing=4, circuit_board=2, conductive_plate=2, hardware_connector=1),
    navigation_module=parts(compass=1, clock=1, silicon_wafer=4),
)


def item(value):
    return value if isinstance(value, str) else value["item"]


for version in ("1.21.1", "26.1.2"):
    platform = root / "platform" / version
    with ZipFile(platform / f"build/libs/mainframe-neoforge-{version}-0.4.1.jar") as jar:
        crafting = {"mainframe:" + name.removeprefix("data/mainframe/recipe/").removesuffix(".json")
                    for name in jar.namelist() if name.startswith("data/mainframe/recipe/") and name.endswith(".json")
                    and json.loads(jar.read(name))["type"] in ("minecraft:crafting_shaped", "minecraft:crafting_shapeless")}
        unlocked = {recipe for name in jar.namelist()
                    if name.startswith("data/mainframe/advancement/") and name.endswith(".json")
                    for recipe in json.loads(jar.read(name)).get("rewards", {}).get("recipes", [])
                    if recipe.startswith("mainframe:")}
        for path in jar.namelist():
            if path.startswith("data/mainframe/recipe/") and path.endswith(".json"):
                recipe = json.loads(jar.read(path))
                if recipe["type"] in ("minecraft:smelting", "minecraft:blasting", "minecraft:smoking"):
                    assert recipe["result"]["id"] != "mainframe:cinder_salts", (version, path)

        for metal, flux in (("copper", 4), ("iron", 5), ("gold", 5)):
            for name, amount, yield_count in ((metal, 1, 3), (metal + "_ore", flux, 5),
                                              ("deepslate_" + metal + "_ore", flux, 5)):
                recipe = json.loads(jar.read(f"data/mainframe/metal_recovery/{name}.json"))
                assert recipe["reagent"] == "mainframe:mineral_flux", (version, name)
                enhanced = recipe["assisted"]
                assert (enhanced["inputs"], enhanced["outputs"], enhanced["reagent"]) == (1, yield_count, amount), (version, name)
                assert recipe["precision"]["reagent"] == 0, (version, name)

        for path in jar.namelist():
            if not path.startswith("data/mainframe/mineral_extraction/") or not path.endswith(".json"):
                continue
            recipe = json.loads(jar.read(path))
            ore = Path(path).stem.removeprefix("deepslate_")
            salts = {"diamond_ore": 2, "emerald_ore": 2, "null_quartz_ore": 4}.get(ore, 1)
            assert recipe["reagent"] == "mainframe:cinder_salts", (version, path)
            assert recipe["assisted"] == dict(inputs=1, outputs=5, reagent=salts, work=800), (version, path)
            assert recipe["base"]["reagent"] == recipe["precision"]["reagent"] == 0, (version, path)

        for stone, machine, folder, reagent in (
            ("palestone", "induction_furnace", "metal_recovery", "mainframe:mineral_flux"),
            ("cinderstone", "mineral_extractor", "mineral_extraction", "mainframe:cinder_salts"),
        ):
            route = json.loads(jar.read(f"data/mainframe/material_evolution/routes/{stone}.json"))["recovery"]
            recovery = json.loads(jar.read(f"data/mainframe/{folder}/{stone}.json"))
            assert route["machine"] == machine and recovery["input"] == "mainframe:" + stone
            assert route["output"] == recovery["output"] == recovery["reagent"] == reagent
            for mode, count, cost in (("base", 1, 200), ("precision", 3, 400), ("assisted", 5, 800)):
                assert recovery[mode] == dict(inputs=1, outputs=count, reagent=int(mode == "assisted"), work=cost)

        smelting = {"mainframe:mineral_flux_from_smelting_palestone"}
        assert crafting and crafting | smelting == unlocked, (version, (crafting | smelting) ^ unlocked)
        for recipe in smelting:
            name = recipe.split(":")[1]
            result, stone = name.split("_from_smelting_")
            data_path = "data/mainframe/"
            cook = json.loads(jar.read(data_path + "recipe/" + name + ".json"))
            assert cook["type"] == "minecraft:smelting" and cook["cookingtime"] == 200
            assert item(cook["ingredient"]) == "mainframe:" + stone
            assert cook["result"] == {"id": "mainframe:" + result, "count": 1}
            unlock = json.loads(jar.read(data_path + "advancement/recipes/electronics/" + name + ".json"))
            assert unlock["criteria"]["has_material"]["conditions"]["items"] == [{"items": "mainframe:" + stone}]
            assert unlock["rewards"]["recipes"] == [recipe]
        for path in files:
            assert json.loads(jar.read((data / path.relative_to(common)).as_posix())) == json.loads(path.read_bytes())
        for name, expected in kit.items():
            path = data / "recipe" / (name + ".json")
            obj = json.loads(jar.read(path.as_posix()))
            assert obj == json.loads((platform / "src/main/resources" / path).read_bytes())
            assert obj["result"] == {"id": "mainframe:" + name, "count": 1}
            if "pattern" in obj:
                inputs = [obj["key"][c] for c in "".join(obj["pattern"]) if c != " "]
            else:
                inputs = obj["ingredients"]
            assert Counter(map(item, inputs)) == expected, (version, name)
        # Follow the actual manufacturing outputs, including the laser's Nether gate.
        graph = {}
        for path in files:
            obj = json.loads(path.read_bytes())
            if obj["machine"] not in ("industrial_press", "laser_fabricator"):
                continue
            output = obj["result"]["item"]
            if output in graph and graph[output][0] <= obj.get("min_mips", 0):
                continue
            graph[output] = (obj.get("min_mips", 0),
                [item(i) for i in obj["ingredients"]] + ["mainframe:" + obj["machine"]])

        def chain(name, visited):
            if name in visited or name.startswith("minecraft:"):
                return 0
            visited.add(name)
            if name in graph:
                rating, inputs = graph[name]
            elif name in ("mainframe:silverspar", "mainframe:cinderglass", "mainframe:null_quartz"):
                return 0
            else:
                path = "data/mainframe/recipe/" + name.split(":")[1] + ".json"
                obj = json.loads(jar.read(path))
                rating, inputs = 0, [item(i) for i in obj["key"].values()]
            return max([rating] + [chain(i, visited) for i in inputs])

        for part in ["communications_array", "antenna_element", "tablet", "smart_watch", "recall_pad",
                     "hardware_connector", "processor", "ram", "cpu_control"]:
            visited = set()
            assert chain("mainframe:" + part, visited) <= 24, part
            assert "mainframe:null_quartz" not in visited, part
        for part, threshold in {"communications_array": 24, "wireless_bridge": 24, "advanced_backup_battery": 24,
                                "combustion_controller": 24, "thermoelectric_controller": 24,
                                "wireless_charging_station": 24, "field_modulator": 24, "parallel_unit": 40, "advanced_power_controller": 40,
                                "dense_ram": 40, "matrix_processor": 40}.items():
            assert chain("mainframe:" + part, set()) == threshold, part
        for part in tiers:
            visited = set()
            assert chain("mainframe:" + part + "_augment", visited) == recipes[part + "_augment"][2]
            assert ("mainframe:null_quartz" in visited) == (part == "blink")
        visited = set()
        chain("mainframe:quantum_antenna", visited)
        assert "mainframe:null_quartz" in visited
        print(version, len(seen), "distinct press and laser recipes, visor kit verified")
