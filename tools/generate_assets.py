"""Draw Base Control's native Minecraft textures and build their block and item models."""

import json
import base64
import uuid
from pathlib import Path

from PIL import Image, ImageDraw


ROOT = Path(__file__).resolve().parents[1]
SHARED = ROOT / "common/src/main/resources"
ASSETS = SHARED / "assets/basecontrol"
MODERN = ROOT / "platform/26.1.2/src/main/resources/assets/basecontrol"
INK = "#172529"
DARK = "#324247"
STEEL = "#596a6c"
LIP = "#859394"
WHITE = "#c8d4c9"
COPPER = "#b7734d"
GOLD = "#e1ae68"
TEAL = "#6acfbd"
GLASS = "#203c40"
BOARD = "#395b51"
FACES = ("down", "up", "north", "south", "west", "east")
HARDWARE = ("cpu_control", "processor", "parallel_unit", "cpu_filler", "cpu_terminal",
            "circuit_trace", "contact_bridge", "ram", "dense_ram", "power_controller",
            "power_contact", "backup_battery", "cooling_fin", "water_cooler", "network_controller", "terminal",
            "graphics_controller", "graphics_capacity", "display_cable", "display_bus", "display_panel",
            "drive_controller", "drive_platter", "communications_array", "antenna_element", "quantum_antenna")
RADIO = ("wireless_access_point", "network_router", "group_hub", "wireless_bridge", "quantum_bridge")
DEVICES = ("basic_computer", "sensor", "actuator", "network_cable", "resource_interface",
           "display_socket", "fibre_cable", *RADIO)


def write_json(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")


def texture(name, painter, base=STEEL):
    image = Image.new("RGB", (16, 16), base)
    painter(ImageDraw.Draw(image))
    path = ASSETS / "textures/block" / (name + ".png")
    path.parent.mkdir(parents=True, exist_ok=True)
    image.save(path)


def frame(d):
    d.rectangle((0, 0, 15, 15), fill=DARK)
    d.rectangle((1, 1, 14, 14), fill=STEEL)
    d.line((1, 13, 1, 1, 13, 1), fill=LIP)
    for x, y in ((2, 2), (13, 13)):
        d.point((x, y), fill=INK)


def case(d):
    frame(d)
    d.rectangle((4, 5, 11, 9), fill=DARK)
    for y in (5, 7, 9):
        d.line((4, y, 11, y), fill=INK)
    d.line((4, 10, 11, 10), fill=LIP)


def computer(d):
    frame(d)
    d.rectangle((2, 2, 13, 10), fill=INK)
    d.rectangle((3, 3, 12, 9), fill=GLASS)
    d.line((4, 7, 6, 7, 6, 5, 9, 5), fill=TEAL)
    d.point((10, 5), fill=WHITE)
    d.line((3, 12, 8, 12), fill=INK)
    d.rectangle((11, 12, 12, 12), fill=GOLD)


def chip(d, kind):
    frame(d)
    if kind == "cpu_filler":
        d.rectangle((3, 3, 12, 12), outline=DARK)
        d.line((4, 11, 4, 4, 11, 4), fill=LIP)
    elif kind == "cpu_terminal":
        socket(d, GOLD)
    elif kind == "cpu_control":
        d.rectangle((3, 3, 12, 12), fill=INK)
        d.rectangle((4, 4, 11, 9), fill=GLASS)
        d.line((5, 8, 5, 5, 8, 5), fill=TEAL)
        d.line((7, 11, 10, 11), fill=COPPER)
    elif kind in ("ram", "dense_ram"):
        d.rectangle((2, 3, 13, 12), fill=BOARD)
        for x in (3, 7, 11):
            d.rectangle((x, 5, x + 1, 9), fill=INK)
            d.point((x, 5), fill=LIP)
        for x in range(3, 14, 2):
            d.line((x, 11, x, 13), fill=GOLD)
        if kind == "dense_ram":
            d.line((3, 3, 12, 3), fill=TEAL)
            d.line((3, 8, 12, 8), fill=BOARD)
    else:
        for x in (4, 7, 10):
            d.line((x, 2, x, 13), fill=COPPER)
            d.line((2, x, 13, x), fill=COPPER)
        d.rectangle((4, 4, 11, 11), fill=INK)
        d.rectangle((5, 5, 10, 10), fill=STEEL)
        if kind == "parallel_unit":
            d.line((7, 5, 7, 10), fill=DARK)
        d.point((5, 5), fill=GOLD)


def socket(d, highlight):
    d.rectangle((3, 4, 12, 11), fill=INK)
    d.rectangle((4, 5, 11, 9), fill=DARK)
    for x in (5, 7, 9):
        d.line((x, 8, x, 10), fill=highlight)
    d.line((5, 12, 10, 12), fill=LIP)


def peripheral(d, kind):
    frame(d)
    if kind == "sensor":
        d.ellipse((3, 2, 12, 11), fill=INK)
        d.ellipse((5, 4, 10, 9), fill=GLASS)
        d.line((6, 5, 8, 5), fill=TEAL)
        d.point((6, 6), fill=WHITE)
        d.line((6, 12, 9, 12), fill=COPPER)
    else:
        d.rectangle((3, 3, 12, 11), fill=INK)
        d.polygon(((5, 6), (8, 6), (8, 4), (11, 7), (8, 10), (8, 8), (5, 8)), fill=GOLD)
        d.line((4, 13, 7, 13), fill=COPPER)


def interface(d):
    frame(d)
    socket(d, COPPER)
    d.line((2, 3, 4, 3), fill=TEAL)


def metal_band(d):
    d.rectangle((0, 0, 15, 15), fill=DARK)
    d.line((0, 2, 15, 2), fill=STEEL)
    d.rectangle((5, 0, 7, 15), fill=COPPER)
    d.line((5, 0, 5, 15), fill=GOLD)


def conductor(d):
    d.rectangle((0, 0, 15, 15), fill=COPPER)
    d.line((1, 0, 1, 15), fill=GOLD)
    d.line((14, 0, 14, 15), fill="#754b3b")


def power_part(d, kind):
    frame(d)
    if kind == "power_controller":
        d.rectangle((3, 3, 12, 12), fill=INK)
        d.polygon(((8, 3), (11, 3), (9, 7), (11, 7), (6, 12), (7, 8), (5, 8)), fill=GOLD)
    elif kind == "power_contact":
        d.rectangle((3, 4, 12, 11), fill=DARK)
        for x in (4, 8):
            d.rectangle((x, 5, x + 2, 10), fill=COPPER)
            d.line((x, 5, x + 1, 5), fill=GOLD)
    elif kind == "backup_battery":
        d.rectangle((3, 4, 12, 12), fill=INK)
        d.rectangle((6, 2, 9, 3), fill=LIP)
        for y in (6, 8, 10):
            d.line((5, y, 10, y), fill=TEAL)
    else:
        d.rectangle((3, 3, 12, 12), fill=GLASS)
        d.line((4, 10, 7, 10, 7, 5, 11, 5), fill=TEAL, width=2)
        d.point((5, 9), fill=WHITE)


def module_face(d, kind):
    frame(d)
    if kind == "graphics_controller":
        d.rectangle((3, 4, 12, 10), fill=GLASS, outline=INK)
        d.line((4, 8, 7, 5, 9, 7, 11, 5), fill=TEAL)
        d.line((6, 12, 10, 12), fill=INK)
    elif kind == "graphics_capacity":
        for x in (3, 9):
            d.rectangle((x, 3, x+3, 11), fill=INK)
            d.line((x+1, 4, x+1, 8), fill=TEAL)
        d.line((4, 12, 12, 12), fill=LIP)
    elif kind in ("drive_controller", "drive_platter"):
        d.rectangle((2, 3, 13, 12), fill=INK)
        for y in ((5, 9) if kind == "drive_platter" else (6,)):
            d.line((3, y, 12, y), fill=LIP)
            d.point((11, y+1), fill=GOLD)
        if kind == "drive_controller":
            d.line((4, 10, 6, 10), fill=TEAL)
    elif kind == "communications_array":
        d.arc((2, 2, 13, 13), 184, 355, fill=TEAL)
        d.arc((4, 4, 11, 11), 184, 355, fill=WHITE)
        d.line((7, 7, 7, 12), fill=GOLD)
    elif kind in ("antenna_element", "quantum_antenna"):
        for x in (4, 7, 10):
            d.line((x, 4, x, 12), fill=COPPER if kind == "antenna_element" else TEAL)
        d.line((3, 10, 12, 5), fill=WHITE)
    elif kind == "display_panel":
        d.rectangle((1, 1, 14, 14), fill=GLASS)
        d.line((2, 12, 2, 2, 12, 2), fill=DARK)
        d.point((13, 13), fill=TEAL)
    elif kind == "display_bus":
        d.rectangle((2, 5, 13, 10), fill=INK)
        for x in (3, 6, 9, 12):
            d.line((x, 6, x, 8), fill=TEAL)
    else:
        d.rectangle((0, 0, 15, 15), fill=GLASS)
        d.line((5, 0, 5, 15), fill=TEAL)
        d.line((7, 0, 7, 15), fill=LIP)


def ref(name):
    return "basecontrol:block/" + name


def element(start, end, tex, different=None):
    faces = {face: {"texture": "#" + (different or {}).get(face, tex)} for face in FACES}
    return {"from": start, "to": end, "faces": faces}


def bridge_arm(normal_axis, normal_sign, tangent_axis, tangent_sign, half_width=1.5):
    parts = []
    # The raised route drops in two steps and reaches the edge at normal trace height.
    for start, end, low, high in ((half_width, 4, 2, 3), (4, 5, 1, 3), (5, 6, 0, 2), (6, 8, 0, 1)):
        bounds = [[8 - half_width, 8 + half_width] for _ in range(3)]
        bounds[normal_axis] = [low, high] if normal_sign == 1 else [16 - high, 16 - low]
        bounds[tangent_axis] = [8 + start, 8 + end] if tangent_sign == 1 else [8 - end, 8 - start]
        parts.append(element([v[0] for v in bounds], [v[1] for v in bounds], "metal"))
    return parts


def model(name, data):
    write_json(ASSETS / "models/block" / (name + ".json"), data)


def custom(name, textures, elements):
    model(name, {"parent": "minecraft:block/block", "textures": textures, "elements": elements})
    if name not in {"sensor", "actuator", "contact_bridge", "water_cooler", "cooling_fin", "display_bus", "display_panel",
                    "display_socket"} and not name.endswith(("network_switch", "network_switch_reverse")):
        return
    # Keep editable cuboids and the native texture coordinates together.
    names = list(dict.fromkeys(textures.values()))
    sources = []
    for index, path in enumerate(names):
        png = ASSETS / "textures" / (path.split(":", 1)[1] + ".png")
        source = "data:image/png;base64," + base64.b64encode(png.read_bytes()).decode("ascii")
        sources.append({"id": str(index), "name": png.name, "source": source, "width": 16, "height": 16,
                        "uuid": str(uuid.uuid5(uuid.NAMESPACE_URL, path)), "internal": True})
    cubes = []
    for index, shape in enumerate(elements):
        x, y, z = shape["from"]
        xx, yy, zz = shape["to"]
        uv = {"down": [x, 16-zz, xx, 16-z], "up": [x, z, xx, zz],
              "north": [16-xx, 16-yy, 16-x, 16-y], "south": [x, 16-yy, xx, 16-y],
              "east": [16-zz, 16-yy, 16-z, 16-y], "west": [z, 16-yy, zz, 16-y]}
        cubes.append({"name": name + "_" + str(index + 1), "from": shape["from"], "to": shape["to"],
                      "origin": [8, 8, 8], "box_uv": False,
                      "uuid": str(uuid.uuid5(uuid.NAMESPACE_URL, "basecontrol:" + name + "/" + str(index))),
                      "faces": {side: {"uv": face.get("uv", uv[side]), "texture": names.index(textures[face["texture"][1:]])}
                                for side, face in shape["faces"].items()}})
    write_json(ROOT / "model-source" / (name + ".bbmodel"),
               {"meta": {"format_version": "4.10", "model_format": "java_block", "box_uv": False},
                "name": name, "parent": "minecraft:block/block", "resolution": {"width": 16, "height": 16},
                "elements": cubes, "outliner": [c["uuid"] for c in cubes], "textures": sources})


def cube(name, all_faces):
    model(name, {"parent": "minecraft:block/cube_all", "textures": {"all": ref(all_faces)}})


def rotations(name, default_up=False):
    # Floor-mounted trace models point up; the other directional models point north.
    rotations_by_face = ({"up": (0, 0), "down": (180, 0), "north": (90, 0), "east": (90, 90),
                          "south": (90, 180), "west": (90, 270)} if default_up else
                         {"north": (0, 0), "east": (0, 90), "south": (0, 180), "west": (0, 270),
                          "up": (270, 0), "down": (90, 0)})
    result = {}
    for face, (x, y) in rotations_by_face.items():
        result["facing=" + face] = {"model": ref(name), **({"x": x} if x else {}), **({"y": y} if y else {})}
    return result


def desktop_icons():
    folder = ASSETS / "textures/gui/sprites/desktop"
    folder.mkdir(parents=True, exist_ok=True)
    for name in ("programs", "devices", "monitor", "hardware", "analytics", "edit", "port"):
        image = Image.new("RGBA", (16, 16))
        d = ImageDraw.Draw(image)
        if name == "programs":
            d.polygon(((1, 4), (6, 4), (8, 6), (14, 6), (14, 13), (1, 13)), fill=COPPER, outline=INK)
            d.rectangle((2, 7, 13, 12), fill=GOLD)
            d.line((4, 9, 8, 9), fill=INK)
        elif name in ("devices", "edit"):
            d.line((4, 4, 8, 4, 8, 11, 13, 11), fill=WHITE)
            for x,y in ((2,2),(6,6),(11,9)):
                d.rectangle((x,y,x+3,y+3), fill=GOLD if name=="edit" else TEAL, outline=INK)
        elif name in ("monitor", "analytics"):
            d.rectangle((1,2,14,12), fill=GLASS, outline=LIP)
            if name=="monitor":
                d.line((3,8,6,8,7,5,9,10,10,7,12,7),fill=TEAL)
                d.line((4,14,11,14),fill=LIP)
            else:
                for x,y in ((3,8),(6,6),(9,4)):d.rectangle((x,y,x+1,10),fill=GOLD)
        elif name=="hardware":
            for x in (3,6,9,12):
                d.line((x,1,x,14),fill=GOLD); d.line((1,x,14,x),fill=GOLD)
            d.rectangle((3,3,12,12), fill=STEEL, outline=INK)
            d.rectangle((5,5,10,10), fill=BOARD, outline=TEAL)
        else:
            d.rectangle((1,3,14,12),fill=STEEL,outline=INK)
            socket(d,COPPER)
        image.save(folder / (name + ".png"))


def port_arms():
    dimensions = json.loads((ASSETS / "construction/ports.json").read_text())
    directions = {"west":(0,-1),"east":(0,1),"down":(1,-1),"up":(1,1),"north":(2,-1),"south":(2,1)}
    for name, (depth, inset) in dimensions.items():
        target = ASSETS / "blockstates" / (name+".json")
        states = json.loads(target.read_text())
        if "variants" in states:
            multipart = [{"when":dict(v.split("=") for v in key.split(",")),"apply":value}
                         for key,value in states["variants"].items()]
        else:
            multipart = [p for p in states["multipart"] if "port_" not in p["apply"]["model"]]
        for facing, (axis, sign) in directions.items():
            for face, (side, step) in directions.items():
                if name.endswith("socket") and facing!=face:
                    continue
                centre=[8,8,8]
                centre[axis]=depth/2 if sign==1 else 16-depth/2
                tip=centre[:]
                tip[side]=(depth if sign==1 else 16-depth) if side==axis and sign==step else (
                    (16 if step==1 else 0) if side==axis else (16-inset if step==1 else inset))
                start=[8,8,8]
                start[side]=16 if step==1 else 0
                bend=tip[:]
                if side!=axis:
                    bend[side]=start[side]
                else:
                    bend=start[:]
                parts=[]
                for a,b in ((start,bend),(bend,tip)):
                    if a==b:
                        continue
                    low=[max(0,min(v,w)-(1 if v==w else 0)) for v,w in zip(a,b)]
                    high=[min(16,max(v,w)+(1 if v==w else 0)) for v,w in zip(a,b)]
                    parts.append(element(low,high,"wire"))
                if not parts:
                    continue
                stem="port_"+name+"_"+facing+"_"+face
                wire=ref("display_cable" if name.startswith("display") else "network_cable")
                model(stem,{"textures":{"particle":wire,"wire":wire},"elements":parts})
                multipart.append({"when":{"facing":facing,face:"true"},"apply":{"model":ref(stem)}})
        write_json(target,{"multipart":multipart})


def construction_assets():
    for name in ("motherboard_tile", "motherboard_controller"):
        def pcb(d, controller=name.endswith("controller")):
            d.rectangle((0, 0, 15, 15), fill="#294f49", outline="#345c54")
            for y in (4, 11):
                d.line((0, y, 3, y, 5, y - 2, 10, y - 2, 12, y, 15, y), fill="#436e61")
            for x, y in ((2, 2), (13, 13)):
                d.point((x, y), fill="#b5a378")
            if controller:
                d.rectangle((3, 3, 12, 12), fill=INK, outline=COPPER)
                d.line((5, 8, 7, 6, 10, 8, 7, 10, 5, 8), fill=TEAL)
        texture(name, pcb)
        model(name, {"parent": "minecraft:block/cube_column", "textures": {"side":ref("case"), "end":ref(name)}})
        write_json(ASSETS / "blockstates" / (name+".json"), {"variants":{"":{"model":ref(name)}}})
        write_json(ASSETS / "models/item" / (name+".json"), {"parent":ref(name)})
        write_json(MODERN / "items" / (name+".json"), {"model":{"type":"minecraft:model","model":ref(name)}})
        loot = json.loads((SHARED / "data/basecontrol/loot_table/blocks/cpu_filler.json").read_text())
        loot["pools"][0]["entries"][0]["name"] = "basecontrol:"+name
        write_json(SHARED / "data/basecontrol/loot_table/blocks" / (name+".json"), loot)
        for version in ("1.21.1", "26.1.2"):
            ingredients = {"C":"minecraft:copper_ingot", "T":"minecraft:smooth_stone"} if name.endswith("tile") else {
                "C":"minecraft:comparator", "T":"basecontrol:motherboard_tile"}
            write_json(ROOT / "platform" / version / "src/main/resources/data/basecontrol/recipe" / (name+".json"),
                       {"type":"minecraft:crafting_shaped","category":"redstone",
                        "pattern":["CCC","TTT"] if name.endswith("tile") else ["C","T"],
                        "key": {k:({"item":v} if version=="1.21.1" else v) for k,v in ingredients.items()},
                        "result":{"id":"basecontrol:"+name,"count":12 if name.endswith("tile") else 1}})
    trace_models()


def trace_models():
    directions = {"up":(1,1), "down":(1,-1), "east":(0,1), "west":(0,-1), "south":(2,1), "north":(2,-1)}
    textures = {"metal":ref("trace_metal"), "particle":ref("trace_metal"), "insulator":ref("case")}
    for name in ("circuit_trace", "contact_bridge"):
        bridge = name=="contact_bridge"
        variants = []
        for normal,(axis,sign) in directions.items():
            def slab(side=None, raised=0, surface="metal"):
                bounds=[[6.5,9.5] for _ in range(3)]
                bounds[axis]=[raised,raised+1] if sign==1 else [15-raised,16-raised]
                if side:
                    tangent,delta=directions[side]
                    bounds[tangent]=[8,16] if delta==1 else [0,8]
                return element([v[0] for v in bounds],[v[1] for v in bounds],surface)
            axes=[a for a in range(3) if a!=axis]
            center=name+"_"+normal
            model(center,{"textures":textures,"elements":[slab()]+([slab(raised=1,surface="insulator"),slab(raised=2)] if bridge else [])})
            variants.append({"when":{"facing":normal},"apply":{"model":ref(center)}})
            for side,(tangent,delta) in directions.items():
                if tangent==axis:
                    continue
                arm=center+"_"+side
                parts = bridge_arm(axis, sign, tangent, delta) if bridge and tangent==axes[0] else [slab(side)]
                model(arm,{"textures":textures,"elements":parts})
                edge=("u" if tangent==axes[0] else "v")+("_plus" if delta==1 else "_minus")
                variants.append({"when":{"facing":normal,edge:"1|2"},"apply":{"model":ref(arm)}})
                # Fold the end onto the connected hardware face and terminate it at a copper pad.
                bounds=[[6.5,9.5] for _ in range(3)]
                bounds[tangent]=[15,16] if delta==1 else [0,1]
                bounds[axis]=[0,6] if sign==1 else [10,16]
                strip=element([b[0] for b in bounds],[b[1] for b in bounds],"metal")
                bounds[axis]=[6,10]
                across=3-axis-tangent
                bounds[across]=[5.5,10.5]
                pad=element([b[0] for b in bounds],[b[1] for b in bounds],"metal")
                end="trace_contact_"+normal+"_"+side
                model(end,{"textures":textures,"elements":[strip,pad]})
                variants.append({"when":{"facing":normal,edge:"2"},"apply":{"model":ref(end)}})
        write_json(ASSETS / "blockstates" / (name+".json"),{"multipart":variants})


def trace_item_model(name, bridge):
    parts = [element([6, 0, 0], [10, 1, 16], "metal")]
    if bridge:
        parts.extend([element([4, 1, 5], [12, 2, 11], "insulator"),
                      element([6, 2, 6], [10, 3, 10], "metal")])
        for sign in (-1, 1):
            parts.extend(bridge_arm(1, 1, 0, sign, half_width=2))
    else:
        parts.extend([element([0, 0, 6], [6, 1, 10], "metal"),
                      element([10, 0, 6], [16, 1, 10], "metal")])
    custom(name, {"particle": ref("trace_metal"), "metal": ref("trace_metal"), "insulator": ref("case")}, parts)


def generate():
    desktop_icons()
    disk = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(disk)
    d.polygon(((2, 1), (11, 1), (14, 4), (14, 14), (2, 14)), fill=INK)
    d.polygon(((3, 2), (10, 2), (13, 5), (13, 13), (3, 13)), fill=DARK)
    d.rectangle((5, 2, 10, 6), fill=LIP)
    d.rectangle((8, 2, 9, 5), fill=INK)
    d.rectangle((4, 9, 12, 13), fill=WHITE)
    d.line((5, 10, 11, 10), fill=TEAL)
    d.point((3, 12), fill=GOLD)
    item_dir = ASSETS / "textures/item"
    item_dir.mkdir(parents=True, exist_ok=True)
    disk.save(item_dir / "configuration_floppy.png")
    write_json(ASSETS / "models/item/configuration_floppy.json", {"parent": "minecraft:item/generated",
               "textures": {"layer0": "basecontrol:item/configuration_floppy"}})
    write_json(MODERN / "items/configuration_floppy.json",
               {"model": {"type": "minecraft:model", "model": "basecontrol:item/configuration_floppy"}})
    tablet = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(tablet)
    d.rectangle((2, 1, 13, 14), fill=INK)
    d.rectangle((3, 2, 12, 13), fill=LIP)
    d.rectangle((4, 3, 11, 11), fill=GLASS)
    d.line((5, 9, 7, 9, 7, 6, 10, 6), fill=TEAL)
    d.line((7, 12, 8, 12), fill=INK)
    tablet.save(item_dir / "tablet.png")
    write_json(ASSETS / "models/item/tablet.json", {"parent": "minecraft:item/generated",
               "textures": {"layer0": "basecontrol:item/tablet"}})
    write_json(MODERN / "items/tablet.json", {"model": {"type": "minecraft:model", "model": "basecontrol:item/tablet"}})
    texture("case", case)
    texture("basic_computer", computer)
    texture("resource_interface", interface)
    def switch_face(d):
        frame(d)
        socket(d, TEAL)
        d.point((3, 2), fill=GOLD)
    texture("network_switch", switch_face)
    for name in ("wiring_tool", "patch_lead", "display_patch_lead", "concealed_network_cable", "concealed_display_cable"):
        sprite = Image.new("RGBA", (16, 16))
        pen = ImageDraw.Draw(sprite)
        if name == "wiring_tool":
            pen.line((3, 12, 10, 5), fill=INK, width=4)
            pen.line((3, 12, 9, 6), fill=COPPER, width=2)
            pen.line((8, 5, 10, 2, 11, 4, 14, 3, 12, 7, 9, 7), fill=LIP, width=2)
        elif name.startswith("concealed"):
            accent = TEAL if name == "concealed_display_cable" else COPPER
            pen.line((7, 4, 13, 4, 14, 3), fill=accent, width=2)
            pen.ellipse((1, 3, 13, 14), fill=INK)
            pen.ellipse((2, 4, 12, 13), outline=accent, width=2)
            pen.ellipse((4, 5, 10, 11), outline=STEEL)
            pen.ellipse((6, 7, 8, 9), fill=LIP)
        else:
            pen.line((3, 4, 3, 10, 6, 13, 10, 13, 13, 10, 13, 5), fill=INK, width=3)
            pen.line((3, 4, 3, 10, 6, 12, 10, 12, 13, 9, 13, 5), fill=TEAL if name.startswith("display") else COPPER)
            for x in (2, 12):
                pen.rectangle((x, 2, x+2, 5), fill=STEEL, outline=LIP)
                pen.point((x+1, 2), fill=GOLD)
        sprite.save(item_dir / (name + ".png"))
        write_json(ASSETS / "models/item" / (name + ".json"), {"parent": "minecraft:item/generated",
                   "textures": {"layer0": "basecontrol:item/" + name}})
        write_json(MODERN / "items" / (name + ".json"), {"model": {"type": "minecraft:model", "model": "basecontrol:item/" + name}})
    for kind in RADIO:
        def radio_face(d, role=kind):
            frame(d)
            if role in ("group_hub", "network_router"):
                for x in (3, 7, 11):
                    d.rectangle((x, 7, x+2, 10), fill=INK)
                    d.point((x+1, 8), fill=COPPER if role=="group_hub" else TEAL)
                d.line((3, 4, 12, 4), fill=GOLD if role=="network_router" else DARK)
            else:
                tint = "#c899d5" if role=="quantum_bridge" else TEAL
                d.arc((2, 2, 13, 13), 208, 333, fill=tint)
                d.arc((4, 5, 11, 12), 206, 337, fill=WHITE)
                d.rectangle((7, 9, 8, 11), fill=tint)
                if role != "wireless_access_point":
                    d.line((4, 12, 11, 12), fill=GOLD)
        texture(kind, radio_face)
        cube(kind, kind)
    texture("network_cable", metal_band)
    texture("trace_metal", conductor)
    for name in ("sensor", "actuator"):
        texture(name, lambda d, role=name: peripheral(d, role))
        def active_face(d, role=name):
            peripheral(d, role)
            d.rectangle((3, 10, 5, 12), fill=INK)
            d.line((4, 11, 5, 11), fill=TEAL if role=="sensor" else GOLD)
            d.point((4, 10), fill=WHITE)
        texture(name + "_active", active_face)
    for name in HARDWARE:
        if name in ("graphics_controller", "graphics_capacity", "display_cable", "display_bus", "display_panel",
                    "drive_controller", "drive_platter", "communications_array", "antenna_element", "quantum_antenna"):
            texture(name, lambda d, kind=name: module_face(d, kind))
            cube(name, name)
            continue
        if name == "network_controller":
            model(name, {"parent": "minecraft:block/cube_column", "textures": {
                "side": ref("network_switch"), "end": ref("cpu_terminal")}})
            continue
        if name == "terminal":
            model(name, {"parent": "minecraft:block/orientable", "textures": {
                "front": ref("basic_computer"), "side": ref("cpu_filler"), "top": ref("cpu_filler")}})
            continue
        if name in ("power_controller", "power_contact", "backup_battery", "water_cooler"):
            texture(name, lambda d, kind=name: power_part(d, kind))
            cube(name, name)
        elif name not in ("circuit_trace", "contact_bridge", "cooling_fin"):
            texture(name, lambda d, kind=name: chip(d, kind))
            cube(name, name)
    custom("cooling_fin", {"particle": ref("case"), "rim": ref("case")}, [
        element([1, 1, 14], [15, 15, 16], "rim"),
        *[element([x, 2, 9], [x + 1, 14, 14], "rim") for x in (2, 5, 8, 11, 13)]])
    custom("water_cooler", {"particle": ref("case"), "rim": ref("case"), "plate": ref("water_cooler")}, [
        element([1, 1, 12], [15, 15, 16], "rim", {"north": "plate"}),
        element([3, 5, 9], [6, 10, 12], "plate"), element([10, 5, 9], [13, 10, 12], "plate")])
    model("basic_computer", {"parent": "minecraft:block/orientable", "textures": {
        "front": ref("basic_computer"), "side": ref("case"), "top": ref("case")}})
    def display_socket(d):
        frame(d)
        socket(d, TEAL)
    texture("display_socket", display_socket)
    custom("display_socket", {"face": ref("display_socket"), "rim": ref("case"), "particle": ref("case")},
           [element([3, 3, 14], [13, 13, 16], "rim", {"north": "face"})])
    model("resource_interface", {"parent": "minecraft:block/orientable", "textures": {
        "front": ref("resource_interface"), "side": ref("case"), "top": ref("case")}})
    for name in ("sensor", "actuator"):
        custom(name, {"front": ref(name), "rim": ref("case"), "particle": ref("case")}, [
            element([1, 1, 14], [15, 15, 16], "rim"),
            element([2, 2, 13], [14, 14, 14], "rim", {"north": "front"})])
        model(name + "_active", {"parent": ref(name), "textures": {"front": ref(name + "_active")}})
    for name, bridge in (("circuit_trace", False), ("contact_bridge", True)):
        trace_item_model(name, bridge)
    cable = {"wire": ref("network_cable"), "particle": ref("network_cable")}
    center = element([5, 5, 5], [11, 11, 11], "wire")
    connector = element([6, 6, 0], [10, 10, 5], "wire")
    custom("network_cable_core", cable, [center])
    custom("network_cable_arm", cable, [connector])
    custom("network_cable", cable, [center, connector, element([6, 6, 11], [10, 10, 16], "wire")])
    display_wire = {"wire": ref("display_cable"), "particle": ref("display_cable")}
    custom("display_cable_core", display_wire, [center])
    custom("display_cable_arm", display_wire, [connector])
    custom("display_cable", display_wire, [center, connector, element([6, 6, 11], [10, 10, 16], "wire")])
    def fibre(d):
        d.rectangle((0, 0, 15, 15), fill="#302a40")
        d.line((5, 0, 5, 15), fill="#c899d5")
        d.line((7, 0, 7, 15), fill=WHITE)
    texture("fibre_cable", fibre)
    fibre_wire = {"wire": ref("fibre_cable"), "particle": ref("fibre_cable")}
    custom("fibre_cable_core", fibre_wire, [center])
    custom("fibre_cable_arm", fibre_wire, [connector])
    custom("fibre_cable", fibre_wire, [center, connector, element([6, 6, 11], [10, 10, 16], "wire")])
    for name, depth in (("display_panel", 3), ("display_bus", 6)):
        custom(name, {"particle": ref("case"), "rim": ref("case"), "face": ref(name)}, [
            element([0, 0, 16-depth], [16, 16, 16], "rim", {"north": "face"})])
    for name in (*DEVICES, *HARDWARE):
        if name in ("network_cable", "display_cable", "fibre_cable"):
            arms = rotations(name + "_arm")
            state = {"multipart": [{"apply": {"model": ref(name + "_core")}}] + [
                {"when": {face: "true"}, "apply": arms["facing=" + face]} for face in FACES]}
        elif name in ("basic_computer", "terminal"):
            state = {"variants": {key:value for key,value in rotations(name).items() if key not in ("facing=up","facing=down")}}
        elif name in ("sensor", "actuator"):
            base = {key + ",lit=false": val for key,val in rotations(name).items()}
            active = {key + ",lit=true": val for key,val in rotations(name + "_active").items()}
            state = {"variants": {**base, **active}}
        elif name in ("resource_interface", "circuit_trace", "contact_bridge", "cooling_fin", "water_cooler",
                      "display_bus", "display_panel", "display_socket"):
            state = {"variants": rotations(name, name in ("circuit_trace", "contact_bridge"))}
        else:
            state = {"variants": {"": {"model": ref(name)}}}
        write_json(ASSETS / "blockstates" / (name + ".json"), state)
        write_json(ASSETS / "models/item" / (name + ".json"), {"parent": ref(name)})
        write_json(MODERN / "items" / (name + ".json"),
                   {"model": {"type": "minecraft:model", "model": "basecontrol:item/" + name}})


def display_bus_side_arms(name, inset_x, inset_y, depth):
    # Each arm bridges an adjacent rigid connector to the casing in local north-facing coordinates.
    side_by_facing = {
        "north": ("west", "east", "down", "up"),
        "east": ("north", "south", "down", "up"),
        "south": ("east", "west", "down", "up"),
        "west": ("south", "north", "down", "up"),
        "up": ("west", "east", "north", "south"),
        "down": ("west", "east", "south", "north"),
    }
    parts = []
    for slot in range(4):
        axis = slot // 2
        inset = inset_x if axis == 0 else inset_y
        joint = max(1, inset + 0.5)
        edge = 0
        if slot % 2 == 1:
            edge, joint = 16, 16 - joint
        row = [7, 7, 7]
        upper = [9, 9, 9]
        row[axis], upper[axis] = min(edge, joint), max(edge, joint)
        bend_low, bend_high = list(row), list(upper)
        bend_low[axis], bend_high[axis] = joint - 0.75, joint + 0.75
        bend_low[2], bend_high[2] = 8, depth + 0.25
        model = name + "_side_" + str(slot)
        wire = ref("display_cable")
        custom(model, {"wire": wire, "particle": wire}, [
            element(row, upper, "wire"), element(bend_low, bend_high, "wire"),
        ])
        for facing, sides in side_by_facing.items():
            parts.append({"when": {"facing": facing, sides[slot]: "true"},
                          "apply": rotations(model)["facing=" + facing]})
    return parts


def switch_assets():
    def faceplate(d, reverse=False, accent=COPPER):
        frame(d)
        d.rectangle((2, 2, 13, 13), fill=DARK)
        if reverse:
            d.line((5, 5, 10, 5, 10, 10, 5, 10, 5, 5), fill=accent)
            d.line((3, 12, 12, 12), fill=accent)

    def jack(d, rim=COPPER, contacts=GOLD):
        d.rectangle((0, 0, 15, 15), fill=INK)
        d.rectangle((1, 1, 14, 14), fill=rim)
        d.line((2, 13, 2, 2, 13, 2), fill=contacts)
        d.polygon(((3, 4), (12, 4), (12, 10), (10, 10), (10, 12), (5, 12), (5, 10), (3, 10)), fill="#111819")
        for x in (5, 8, 11):
            d.line((x, 5, x, 7), fill=contacts)

    texture("switch_plate", faceplate)
    texture("switch_reverse_plate", lambda d: faceplate(d, True))
    texture("switch_jack", jack)
    texture("display_jack_plate", faceplate)
    texture("display_reverse_plate", lambda d: faceplate(d, True, "#418aa4"))
    texture("display_jack", lambda d: jack(d, "#336d83", "#87c9d4"))
    layouts = json.loads((ASSETS / "construction/switch_ports.json").read_text(encoding="utf-8"))
    layouts.update({display: layouts[network] for display, network in (
        ("compact_display_bus", "compact_network_switch"),
        ("standard_display_bus", "network_switch"),
        ("advanced_display_bus", "advanced_network_switch"),
    )})
    for name, layout in layouts.items():
        display = name.endswith("display_bus")
        cable = "display_cable" if display else "network_cable"
        jack_texture = "display_jack" if display else "switch_jack"
        z = 16 - layout["depth"]
        inset_x = (16 - layout["width"]) / 2
        inset_y = (16 - layout["height"]) / 2
        parts = []
        for mode in ("normal", "reverse"):
            reverse = mode == "reverse"
            model_name = name + "_reverse" if reverse else name
            if display:
                plate = "display_reverse_plate" if reverse else "display_jack_plate"
            else:
                plate = "switch_reverse_plate" if reverse else "switch_plate"
            casing = element([inset_x, inset_y, z], [16-inset_x, 16-inset_y, 16], "rim", {"north": "plate"})
            casing["faces"]["north"]["uv"] = [0, 0, 16, 16]
            sockets = [{"from": [x-1.25, y-1.25, z-.03], "to": [x+1.25, y+1.25, z],
                        "faces": {"north": {"texture": "#jack", "uv": [0, 0, 16, 16]}}}
                       for x, y in layout[mode]]
            custom(model_name, {"plate": ref(plate), "rim": ref("case"), "particle": ref("case"),
                                "jack": ref(jack_texture)}, [casing, *sockets])
            parts += [{"when": {"facing": key.split("=")[1], "reversed": str(reverse).lower()}, "apply": value}
                      for key, value in rotations(model_name).items()]
            arm_name = name + "_arm_reverse" if reverse else name + "_arm"
            x, y = layout[mode][0]
            bend = z * .55
            arm = [element([x-1, y-1, bend-.9], [x+1, y+1, z-.04], "wire")]
            if (x,y) != (8,8):
                arm += [element([7, 7, 0], [9, 9, bend+.9], "wire"),
                        element([min(x,8)-.98, min(y,8)-.98, bend-.89],
                                [max(x,8)+.98, max(y,8)+.98, bend+.89], "wire")]
            else:
                arm[0]["from"][2] = 0
            custom(arm_name, {"wire": ref(cable), "particle": ref(cable)}, arm)
            parts += [{"when": {"facing": key.split("=")[1], "rigid": "true", "reversed": str(reverse).lower()}, "apply": value}
                      for key, value in rotations(arm_name).items()]
        if display:
            parts += display_bus_side_arms(name, inset_x, inset_y, z)
            loot = json.loads((SHARED / "data/basecontrol/loot_table/blocks/display_bus.json").read_text(encoding="utf-8"))
            loot["pools"][0]["entries"][0]["name"] = "basecontrol:" + name
            write_json(SHARED / "data/basecontrol/loot_table/blocks" / (name + ".json"), loot)
        write_json(ASSETS / "blockstates" / (name + ".json"), {"multipart": parts})
        write_json(ASSETS / "models/item" / (name + ".json"), {"parent": ref(name)})
        write_json(MODERN / "items" / (name + ".json"),
                   {"model": {"type": "minecraft:model", "model": "basecontrol:item/" + name}})


if __name__ == "__main__":
    generate()
    construction_assets()
    port_arms()
    switch_assets()
