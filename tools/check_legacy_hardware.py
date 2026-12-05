"""Verify legacy device models in the shared resources or either packaged mod."""

import argparse
from itertools import product
import json
from math import cos, radians, sin
import struct
from pathlib import Path
from zipfile import ZipFile


ASSETS = "assets/mainframe/"
HORIZONTAL = ("north", "east", "south", "west")
ALL = (*HORIZONTAL, "up", "down")
CENTRES = {"west": (0, 8, 8), "east": (16, 8, 8), "north": (8, 8, 0),
           "south": (8, 8, 16), "up": (8, 16, 8), "down": (8, 0, 8)}
RADIO = {"west": (1, 8, 8), "east": (15, 8, 8), "south": (8, 8, 15)}
MODULE = {"west": (5, 8, 14.5), "east": (11, 8, 14.5), "up": (8, 11, 14.5),
          "down": (8, 5, 14.5), "north": (8, 8, 13)}
PANEL = {"up": (8, 16, 14.5), "down": (8, 0, 14.5), "west": (0, 8, 14.5), "east": (16, 8, 14.5)}


def check(read, version):
    def data(path):
        return json.loads(read(ASSETS + path + ".json"))

    def validate_model(name):
        model = data("models/block/" + name)
        for res in model["textures"].values():
            texture = res.removeprefix("mainframe:")
            header = read(ASSETS + "textures/" + texture + ".png")
            assert header.startswith(b"\x89PNG\r\n\x1a\n"), (name, res)
            width, height = struct.unpack(">II", header[16:24])
            assert width == (32 if texture == "block/quantum_crystal_tip" else 16) and height % width == 0, (name, res, width, height)
        for element in model["elements"]:
            assert all(a <= b for a, b in zip(element["from"], element["to"])), (name, element)
            for face in element["faces"].values():
                assert face["texture"][1:] in model["textures"], (name, face)
        return model

    expected = {
        "basic_computer": {"network": {"west": (1, 8, 8), "east": (15, 8, 8),
                                       "up": (8, 13, 8), "down": (8, 0, 8), "north": (8, 3, 1),
                                       "south": (3.5, 10.2, 15)}},
        "terminal": {"display": RADIO},
        "wireless_bridge": {"network": RADIO},
        "group_hub": {"network": {"south": (8, 4, 12)}},
        "network_router": {"network": {"north": (8, 4.5, 1), "east": (15, 4.5, 8),
                                        "south": (8, 4.5, 15), "west": (1, 4.5, 8)}},
        "sensor": {"network": MODULE}, "actuator": {"network": MODULE},
        "display_panel": {"display": PANEL}, "resource_interface": {},
    }
    dimensions = data("construction/ports")
    assert dimensions["sensor"] == dimensions["actuator"] == [3, 5]
    assert dimensions["display_panel"] == [3, 0]
    for name, families in expected.items():
        block = validate_model(name)
        points = {}
        for el in block["elements"]:
            for side, surface in el["faces"].items():
                family = surface["texture"][1:]
                if family in ("network", "display"):
                    centre = tuple(round((a + b) / 2, 1) for a, b in zip(el["from"], el["to"]))
                    assert side not in points.setdefault(family, {}), (name, side)
                    points[family][side] = centre
                    assert surface["uv"] == [0, 0, 16, 16]
        assert points == families, (name, points, families)
        if name == "group_hub":
            layouts = data("construction/switch_ports")
            layout = layouts[name]
            switch = layouts["freestanding_network_switch"]
            size = [layout[dimension] for dimension in ("width", "height", "depth")]
            assert size[0]*size[1]*size[2] < switch["width"]*switch["height"]*switch["depth"]
            assert max(size)-min(size) <= 2 and layout["freestanding"] and not layout["reverse"]
            depth = (16 - layout["depth"]) / 2
            sockets = [(side, tuple(round((a + b) / 2, 1) for a, b in zip(e["from"], e["to"])))
                       for e in block["elements"] for side, face in e["faces"].items()
                       if face["texture"] == "#broadcast"]
            assert sockets == [("north", (x, y, depth)) for x, y in layout["normal"]]
            assert len(sockets) == 4 and len({x for _, (x, _, _) in sockets}) == len({y for _, (_, y, _) in sockets}) == 2
            assert block["textures"]["case"] == data("models/block/freestanding_junction")["textures"]["case"]
            assert block["textures"]["lid"] == data("models/block/freestanding_network_switch")["textures"]["lid"]
            panel = block["elements"][0]
            assert panel["faces"]["north"]["texture"] == "#panel"
            side = block["elements"][1]["faces"]
            assert side["west"]["texture"] == side["east"]["texture"] == "#side"
            assert side["south"]["texture"] == "#rear"
            for el in block["elements"]:
                if el["faces"].get("north", {}).get("texture") != "#broadcast":
                    continue
                for axis in (0, 1):
                    rim = (panel["to"][axis] - panel["from"][axis]) / 16
                    assert panel["from"][axis] + rim < el["from"][axis]
                    assert el["to"][axis] < panel["to"][axis] - rim
            gui = data("models/item/" + name)["display"]["gui"]
            assert gui["rotation"] == [30, 225, 0]
            pitch, yaw, roll = map(radians, gui["rotation"])
            assert roll == 0
            corners = (point for el in block["elements"] for point in product(*zip(el["from"], el["to"])))
            projected = []
            for x, y, z in corners:
                rotated_z = -sin(yaw) * (x-8) + cos(yaw) * (z-8)
                projected.append((cos(pitch) * (y-8) - sin(pitch) * rotated_z)
                                 * gui["scale"][1] + gui["translation"][1])
            assert abs((min(projected) + max(projected)) / 2) < .5
            assert max(map(abs, projected)) < 8
        assert data("models/item/" + name)["parent"] == "mainframe:block/" + name
        if version == "26.1.2":
            assert data("items/" + name)["model"]["model"] in ("mainframe:item/" + name, "mainframe:block/" + name)
        state = data("blockstates/" + name)
        parts = state.get("multipart", ())
        for link in list(state.get("variants", {}).values()) + [p["apply"] for p in parts]:
            data("models/" + link["model"].split(":")[1])
        if name in ("terminal", "wireless_bridge", "basic_computer", "network_router"):
            assert {p["when"]["facing"] for p in parts if len(p["when"]) == 1} == set(HORIZONTAL)
            for i, facing in enumerate(HORIZONTAL):
                states = [p for p in parts if p["when"]["facing"] == facing]
                for face in set().union(*(set(faces) for faces in families.values())):
                    if name == "basic_computer" and face == "down":
                        continue  # A rigid cable below the housing already touches the socket.
                    world_face = HORIZONTAL[(HORIZONTAL.index(face) + i) % 4] if face in HORIZONTAL else face
                    arm = next(p["apply"] for p in states if p["when"].get(world_face) == "true")
                    assert arm["model"].endswith("_arm_" + face) and arm.get("y", 0) == i * 90
                    elements = validate_model(arm["model"].split("/")[-1])["elements"]
                    assert len(elements) >= 3
                    if name == "network_router":
                        assert sum(e.get("light_emission") == 8 for e in elements) == 1
        if name in ("sensor", "actuator"):
            for model in (block, validate_model(name + "_active")):
                grips = [e for e in model["elements"] if e["to"][2] == 12.55]
                posts = [e for e in model["elements"] if e["from"][2] == 12.55]
                assert len(grips) == 2 and len(posts) == 4
                for post in posts:
                    assert "north" not in post["faces"] and "south" not in post["faces"]
                    assert any(post["from"][0] == grip["from"][0] and post["to"][0] == grip["to"][0]
                               and grip["from"][1] <= post["from"][1] <= post["to"][1] <= grip["to"][1]
                               for grip in grips)
            for facing in ALL:
                for lit in ("true", "false"):
                    assert any(p["when"] == {"facing": facing, "lit": lit} for p in parts)
        if name in ("sensor", "actuator", "display_panel"):
            for facing in ALL:
                flags = [p for p in parts if p["when"]["facing"] == facing and "_"+facing+"_" in p["apply"]["model"]]
                assert len(flags) == (4 if name == "display_panel" else 5)
                for arm in flags:
                    assert len(validate_model(arm["apply"]["model"].split("/")[-1])["elements"]) >= 3
        if name == "resource_interface":
            assert len(state["variants"]) == 6
            # No solid covers the passage through either end or the centre of the transfer gate.
            assert not any(e["from"][0] < 8 < e["to"][0] and e["from"][1] < 8 < e["to"][1]
                           for e in block["elements"])
            for face, axis, depth in (("west", 0, 0), ("east", 0, 16), ("down", 1, 0), ("up", 1, 16)):
                assert any(depth in (e["from"][axis], e["to"][axis]) and
                           e["from"][1-axis] <= 5 and e["to"][1-axis] >= 11 and
                           e["from"][2] <= 5 and e["to"][2] >= 11 for e in block["elements"]), face

    crystal = validate_model("quantum_crystal_active")
    assert set(crystal["textures"]) == {"particle", "gem", "tip"}
    assert len(crystal["elements"]) == 9 and all(e["light_emission"] == 15 for e in crystal["elements"])
    assert all(e["light_emission"] == 12 for e in validate_model("quantum_emitters_active")["elements"])
    assert data("models/item/fibre_cable")["textures"]["jacket"] == "mainframe:block/fibre_cable"
    assert data("models/item/fibre_cable")["parent"] == data("models/item/network_cable")["parent"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("version", choices=("1.21.1", "26.1.2"))
    parser.add_argument("jar", type=Path, nargs="?")
    args = parser.parse_args()
    if args.jar:
        with ZipFile(args.jar) as jar:
            check(jar.read, args.version)
    else:
        root = Path(__file__).resolve().parents[1]
        def read(path):
            native = root / "platform" / args.version / "src/main/resources" / path
            return (native if native.exists() else root / "common/src/main/resources" / path).read_bytes()
        check(read, args.version)
    print(f"{args.version}: legacy hardware sockets, blockstates, rigid arms, mounting pads and item models passed")


if __name__ == "__main__":
    main()
