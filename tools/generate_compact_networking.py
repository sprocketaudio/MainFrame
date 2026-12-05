"""Build the freestanding junctions and the four exposed cable inventory models."""

import json
from generate_cable_coils import cable_model, generate as generate_cable_coils

from generate_assets import ASSETS, MODERN, ROOT, SHARED, element, ref, rotations, write_json


def item(name, model):
    write_json(ASSETS / "models/item" / (name + ".json"), model)
    write_json(MODERN / "items" / (name + ".json"),
               {"model": {"type": "minecraft:model", "model": "mainframe:item/" + name}})


def socket(x, y, z, face):
    return {"from": [x - 1.25, y - 1.25, z], "to": [x + 1.25, y + 1.25, z],
            "faces": {face: {"texture": "#jack", "uv": [0, 0, 16, 16]}}}


def junctions():
    layout = json.loads((ASSETS / "construction/switch_ports.json").read_text())["freestanding_network_switch"]
    front = (16 - layout["depth"]) / 2
    back = 16 - front
    height = layout["height"]
    parts = [
        element([0, .5, front], [16, height - .5, back], "case"),
        element([.3, height - .5, front + .3], [15.7, height, back - .3], "lid"),
    ]
    for x in (1, 12.5):
        for z in (front + .6, back - 2.6):
            parts.append(element([x, 0, z], [x + 2.5, .5, z + 2], "case"))
    parts.extend(socket(x, y, front - .01, "north") for x, y in layout["normal"])
    parts.append(socket(8, height / 2, back + .01, "south"))
    write_json(ASSETS / "models/block/freestanding_junction.json", {
        "parent": "minecraft:block/block", "textures": {"case": ref("case"), "particle": ref("case")},
        "elements": parts})
    for family, name in (("network", "freestanding_network_switch"), ("display", "freestanding_display_bus")):
        display = family == "display"
        write_json(ASSETS / "models/block" / (name + ".json"), {
            "parent": ref("freestanding_junction"), "textures": {
                "lid": ref("display_jack_plate" if display else "switch_plate"),
                "jack": ref("display_jack" if display else "switch_jack")}})
        first_x, first_y = layout["normal"][0]
        pieces = [{"when": {"facing": k.split("=")[1]}, "apply": v} for k, v in rotations(name).items()]
        for end, x, y, z0, z1 in (("front", first_x, first_y, 0, front),
                                   ("rear", 8, height / 2, back, 16)):
            # Legacy block cables meet the centre of the adjacent block face.
            mid = (z0 + z1) / 2
            plug_z = z1 if end == "front" else z0
            edge_z = z0 if end == "front" else z1
            arm = [element([x - .6, y - .6, min(mid, plug_z)], [x + .6, y + .6, max(mid, plug_z)], "wire"),
                   element([min(x,8) - .6, y - .6, mid - .55], [max(x,8) + .6, y + .6, mid + .55], "wire"),
                   element([7.4, y - .5, mid - .6], [8.6, 8.6, mid + .6], "wire"),
                   element([7.4, 7.4, min(edge_z, mid)], [8.6, 8.6, max(edge_z, mid)], "wire")]
            model = name + "_" + end + "_arm"
            write_json(ASSETS / "models/block" / (model + ".json"), {
                "parent": "minecraft:block/block", "textures": {"wire": ref(family + "_cable")}, "elements": arm})
            opposite = dict(north="south", south="north", east="west", west="east", up="down", down="up")
            for k, v in rotations(model).items():
                face = k.split("=")[1]
                flag = "rigid" if end == "front" else opposite[face] if display else "rear_rigid"
                pieces.append({"when": {"facing": face, flag: "true"}, "apply": v})
        write_json(ASSETS / "blockstates" / (name + ".json"), {"multipart": pieces})
        item(name, {"parent": ref(name)})
        loot = SHARED / "data/mainframe/loot_table/blocks"
        template = json.loads((loot / "network_switch.json").read_text())
        template["pools"][0]["entries"][0]["name"] = "mainframe:" + name
        write_json(loot / (name + ".json"), template)


def generate_networking():
    junctions()
    cable_items()
    junction_recipes()


def cable_items():
    generate_cable_coils()
    for name, jacket in (("network_cable", "network_cable_jacket"), ("display_cable", "display_cable_jacket"),
                         ("fibre_cable", "fibre_cable"), ("patch_lead", "network_cable_jacket"),
                         ("display_patch_lead", "display_cable_jacket")):
        item(name, cable_model(ref(jacket), patch=name.endswith("patch_lead")))


def junction_recipes():
    for version in ("1.21.1", "26.1.2"):
        recipes = ROOT / "platform" / version / "src/main/resources/data/mainframe/recipe"
        for family, name in (("display", "freestanding_display_bus"), ("network", "freestanding_network_switch")):
            keys = {"C": "mainframe:" + family + "_cable", "B": "mainframe:circuit_board", "I": "minecraft:iron_ingot"}
            if version == "1.21.1":
                keys = {k: {"item": v} for k, v in keys.items()}
            write_json(recipes / (name + ".json"), {"type": "minecraft:crafting_shaped", "category": "redstone",
                       "pattern": ["CCC", "CBC", "I I"], "key": keys, "result": {"id": "mainframe:" + name}})


if __name__ == "__main__":
    generate_networking()
