"""Verify cross-target visor progression and equipment assets. Run from the project root."""
import json
from pathlib import Path
import unittest


ROOT = Path("common/src/main/resources")
DATA = ROOT / "data/mainframe"
ASSETS = ROOT / "assets/mainframe"
VISOR = "optical_visor"
RETIRED = "advanced_optical_visor"


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


class VisorResources(unittest.TestCase):
    def test_recipes(self):
        for version in ("1.21.1", "26.1.2"):
            resources = Path("platform") / version / "src/main/resources"
            folder = resources / "data/mainframe/recipe"
            self.assertFalse((folder / "biological_scanner.json").exists())
            self.assertFalse((folder / f"{RETIRED}.json").exists())
            self.assertFalse((resources / f"assets/mainframe/items/{RETIRED}.json").exists())
            recipe = read(folder / f"{VISOR}.json")
            self.assertEqual(recipe["type"], "minecraft:crafting_shaped")
            self.assertEqual(recipe["result"]["id"], "mainframe:" + VISOR)
            self.assertEqual(recipe["result"].get("count", 1), 1)
            self.assertEqual(recipe["pattern"], ["PCL", "BIS"])
            key = recipe["key"]
            if version == "1.21.1":
                key = {symbol: value["item"] for symbol, value in key.items()}
            components = ["conductive_plate", "integrated_circuit", "optical_lens",
                          "battery_cell", "circuit_trace", "silverspar"]
            self.assertEqual(key, dict(zip("PCLBIS", ("mainframe:" + x for x in components))))

    def test_accessories(self):
        allowed = read(ROOT / "data/curios/tags/item/head.json")["values"]
        self.assertIn("mainframe:" + VISOR, allowed)
        self.assertNotIn("mainframe:" + RETIRED, allowed)
        self.assertFalse((ASSETS / f"models/item/{RETIRED}.json").exists())
        model = read(ASSETS / f"models/item/{VISOR}.json")
        self.assertEqual(model["textures"]["body"], "mainframe:item/" + VISOR)
        self.assertTrue((ASSETS / f"textures/item/{VISOR}.png").is_file())
        lenses = [p for p in model["elements"] if p["faces"]["north"]["uv"] == [9, 0, 10, 1]]
        self.assertEqual(len(lenses), 2)
        for part in model["elements"]:
            for minimum, maximum in zip(part["from"], part["to"]):
                self.assertLess(minimum, maximum)
                self.assertTrue(0 <= minimum < maximum <= 16)
            self.assertEqual(len(part["faces"]), 6)

    def test_software_progression(self):
        expected = [
            ("navigation", 8), ("machine_diagnostics", 8),
            ("biological_analysis", 8), ("structural_analysis", 8),
            ("cartography", 16), ("geological_survey", 16),
            ("threat_analysis", 24), ("motion_tracking", 32),
            ("trajectory_prediction", 40),
        ]
        apps = sorted((read(f) for f in (DATA / "software").glob("*.json")), key=lambda a: a["order"])
        self.assertEqual([(a["id"], a["min_mips"]) for a in apps], expected)
        self.assertLessEqual(sum(a["storage"] for a in apps), 1024)
        self.assertEqual(apps[6]["research"], ["minecraft:zombie"])
        self.assertEqual(apps[6]["requires"], ["biological_analysis"])
        self.assertEqual(apps[7]["requires"], ["threat_analysis"])
        self.assertEqual(apps[5]["requires"], ["cartography"])
        available = set()
        for app in apps:
            self.assertTrue(available.issuperset(app["requires"]))
            available.add(app["id"])
            self.assertLessEqual(app["ram"], 512)
            if app["min_mips"] <= 16:
                base = app["min_mips"] == 8
                self.assertLessEqual(app["install_ram"], 256 if base else 1280)
                self.assertLessEqual(app["vram"], 0 if base else 512)

    def test_module_recipes(self):
        laser = DATA / "fabrication/laser"
        recipes = [read(f) for f in laser.glob("*.json")]
        minimum = {r["result"]["item"]: r.get("min_mips", 0) for r in recipes}
        apps = {f.stem + "_module": read(f) for f in (DATA / "software").glob("*.json")}
        for version in ("1.21.1", "26.1.2"):
            folder = Path("platform") / version / "src/main/resources/data/mainframe/recipe"
            modules = [f for base in (laser, folder) for f in base.glob("*_module.json")]
            self.assertCountEqual([f.stem for f in modules], apps.keys())
            for file in modules:
                recipe = read(file)
                result = recipe["result"]
                self.assertEqual(result.get("item", result.get("id")), "mainframe:" + file.stem)
                if file.parent == laser:
                    for ingredient in recipe["ingredients"]:
                        self.assertLessEqual(minimum.get(ingredient["item"], 0), apps[file.stem]["min_mips"])

    def test_research_bootstrap(self):
        bio = read(DATA / "software/biological_analysis.json")
        nav = read(DATA / "software/navigation.json")
        self.assertFalse(bio["research"])
        self.assertLessEqual(nav["ram"] + bio["ram"], 128)
        self.assertLessEqual(nav["storage"] + bio["storage"], 512)
        for file in (DATA / "biology/organisms").glob("*.json"):
            organism = read(file)
            self.assertNotEqual("entity" in organism, "block" in organism)
            self.assertTrue(0 < organism["scan_fe"] <= 100000)


if __name__ == "__main__":
    unittest.main()
