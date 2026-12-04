"""Build the freestanding junctions and the four exposed cable inventory models."""

import json
from math import hypot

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


def strand(a, b, z, thickness):
    """Use straight and 45-degree pieces accepted by both model formats."""
    x, y = ((a[i] + b[i]) / 2 for i in (0, 1))
    dx, dy = b[0] - a[0], b[1] - a[1]
    half = thickness / 2
    length = hypot(dx, dy) / 2 + half * .28
    hx, hy = (length, half) if dx else (half, length)
    piece = element([x - hx, y - hy, z - half], [x + hx, y + hy, z + half], "jacket")
    if dx and dy:
        assert abs(abs(dx) - abs(dy)) < 1e-9
        piece["rotation"] = {"origin": [x, y, z], "axis": "z", "angle": 45 if dx * dy > 0 else -45}
    return piece


def coil(thickness, winding=1):
    # The front turn winds into a second turn behind it. Leave both ends loose.
    outline = [(3, 9), (3, 11), (6, 14), (10, 14), (13, 11),
               (13, 6), (10, 3), (6, 3), (3, 6), (3, 9)]
    parts = []
    half = thickness / 2
    def tighten(point):
        return tuple(8 + (axis - 8) * winding for axis in point)

    for z, points in ((6.7, [(1.5, 6), (1.5, 7.5)] + outline),
                      (8.4, outline + [(5, 11), (9, 11)])):
        points = [tighten(point) for point in points]
        parts.extend(strand(a, b, z, thickness) for a, b in zip(points, points[1:]))
    x, y = tighten(outline[0])
    parts.append(element([x - half, y - half, 6.7], [x + half, y + half, 8.4], "jacket"))
    # The two graphite boots and exposed metal tips point in different directions.
    connectors = [
        element([.7, 4.5, 5.9], [2.3, 6.2, 7.5], "boot"),
        element([.45, 3.2, 5.7], [2.55, 4.5, 7.7], "metal"),
        element([.85, 2.4, 6.05], [2.15, 3.2, 7.35], "contact"),
        element([8.9, 10.2, 7.6], [10.6, 11.8, 9.2], "boot"),
        element([10.6, 10, 7.4], [12, 12, 9.4], "metal"),
        element([12, 10.35, 7.75], [12.85, 11.65, 9.05], "contact"),
    ]
    for connector, (x, y) in zip(connectors, [(1.5, 6)] * 3 + [(9, 11)] * 3):
        end_x, end_y = tighten((x, y))
        for key in ("from", "to"):
            connector[key][0] += end_x - x
            connector[key][1] += end_y - y
        parts.append(connector)
    return {"parent": "minecraft:block/block", "textures": {
        "particle": "#jacket", "boot": ref("case"), "metal": ref("panel_metal"), "contact": ref("trace_metal")},
        "elements": parts, "display": {
            "gui": {"rotation": [15, -19, -11], "translation": [.45, -.1, 0], "scale": [1, 1, 1]},
            "firstperson_righthand": {"rotation": [0, -24, 12], "translation": [1.4, 1.6, .4], "scale": [.75] * 3},
            "firstperson_lefthand": {"rotation": [0, 24, -12], "translation": [1.4, 1.6, .4], "scale": [.75] * 3},
            "thirdperson_righthand": {"rotation": [10, 72, 0], "translation": [0, 2.5, .5], "scale": [.65] * 3},
            "thirdperson_lefthand": {"rotation": [10, -72, 0], "translation": [0, 2.5, .5], "scale": [.65] * 3}}}


def generate_networking():
    junctions()
    write_json(ASSETS / "models/item/cable_coil.json", coil(1.35))
    write_json(ASSETS / "models/item/patch_lead_coil.json", coil(.8, .80))
    for name, jacket in (("network_cable", "cut_copper"), ("display_cable", "oxidized_cut_copper"),
                         ("fibre_cable", None), ("patch_lead", "cut_copper"),
                         ("display_patch_lead", "oxidized_cut_copper")):
        parent = "patch_lead_coil" if name.endswith("patch_lead") else "cable_coil"
        item(name, {"parent": "mainframe:item/" + parent,
                    "textures": {"jacket": ref(name) if jacket is None else "minecraft:block/" + jacket}})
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
