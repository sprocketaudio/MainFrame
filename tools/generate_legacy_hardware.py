"""Bake the standalone computers, automation modules and their physical socket faces."""

import json
from generate_assets import (
    ASSETS, GRAPHITE_PANEL, GRAPHITE_RAIL, GRAPHITE_SHADOW, ROOT, blockbench_model, element, model, port_arms, ref, rotations,
    switch_socket, texture, write_json,
)


MATERIALS = {
    "rail": "chassis_rail", "plate": "production_alloy", "metal": "chassis_steel",
    "dark": "chassis_dark", "copper": "production_coil", "glass": "chassis_glass",
    "network": "switch_jack", "display": "display_jack",
}
AXES = {"west": (0, -1), "east": (0, 1), "down": (1, -1), "up": (1, 1),
        "north": (2, -1), "south": (2, 1)}
CENTRES = {"west": (0, 8, 8), "east": (16, 8, 8), "down": (8, 0, 8),
           "up": (8, 16, 8), "north": (8, 8, 0), "south": (8, 8, 16)}


def finishes():
    def crt(d):
        d.rectangle((0, 0, 15, 15), fill="#18292d")
        d.polygon([(0, 0), (15, 0), (15, 2), (2, 6), (0, 6)], fill="#274044")
        d.line((2, 2, 9, 2), fill="#568080")
        d.line((2, 4, 6, 4), fill="#3c6564")
        d.line((2, 11, 4, 12, 2, 13), fill="#8db5a6")
        d.line((6, 13, 9, 13), fill="#789f91")
    texture("terminal", crt)

    def operator_panel(d):
        d.rectangle((0, 0, 15, 15), fill="#2b3032")
        for y in (2, 6, 10):
            for x in range(1, 15, 3):
                d.rectangle((x, y, x + 1, y + 1), fill="#6b7272")
        d.line((4, 13, 10, 13), fill="#8c918b")
    texture("terminal_keys", operator_panel)

    def instrument(d):
        d.rectangle((0, 0, 15, 15), fill="#242c2e")
        d.rectangle((1, 1, 14, 8), fill="#162125")
        for x, y in ((3, 6), (5, 5), (7, 3), (9, 4), (11, 2)):
            d.line((x, y, x, 7), fill="#6fa99a")
        d.line((2, 11, 8, 11), fill="#69726d")
        d.point((12, 11), fill="#cd9766")
    texture("basic_computer", instrument)

    def radio(d):
        d.rectangle((0, 0, 15, 15), fill="#292f31")
        for x in range(3, 14, 2):
            d.line((x, 11 - (x-3)//2, x, 12), fill="#92abaa")
        d.line((2, 3, 6, 3), fill="#b7845e")
    texture("wireless_bridge", radio)

    def flange(d):
        d.rectangle((0, 0, 15, 15), fill="#585e5e")
        d.line((2, 13, 2, 2, 13, 2), fill="#818887")
        for x, y in ((2, 2), (13, 2), (2, 13), (13, 13)):
            d.rectangle((x-1, y-1, x+1, y+1), fill="#383d3e")
            d.point((x, y), fill="#a0a29a")
    texture("resource_interface", flange)

    for name, colours in (("sensor", ("#4f6551", "#788d73", "#a1be89")),
                          ("actuator", ("#74663f", "#a18d57", "#cfb675"))):
        for active in (False, True):
            def face(d):
                d.rectangle((0, 0, 15, 15), fill="#2e3537")
                d.rectangle((1, 2, 14, 13), fill=colours[0])
                d.line((1, 12, 1, 2, 14, 2), fill=colours[1])
                d.rectangle((4, 3, 11, 12), fill="#22292b")
                for x in (2, 13):
                    for y in (4, 11):
                        d.point((x, y), fill="#aaa9a0")
                d.line((6, 3, 9, 3), fill=colours[2] if active else "#505859", width=2)
            texture(name + ("_active" if active else ""), face)
        def casing(d):
            d.rectangle((0, 0, 15, 15), fill=colours[0])
            d.line((0, 14, 0, 0, 15, 0), fill=colours[1])
            d.line((2, 14, 15, 14, 15, 2), fill="#303639")
        texture(name + "_housing", casing)


def box(parts, a, b, material, face=None):
    piece = element(a, b, material)
    if face:
        side, texture_name = face
        piece["faces"][side] = {"texture": "#" + texture_name, "uv": [0, 0, 16, 16]}
    parts.append(piece)


def jack(parts, side, centre, kind="network"):
    """The plug seats on the same plane as the socket mark on the physical housing."""
    axis, sign = AXES[side]
    lo, hi = [v - 1.25 for v in centre], [v + 1.25 for v in centre]
    lo[axis] = hi[axis] = centre[axis] + sign * .008
    parts.append({"from": lo, "to": hi,
                  "faces": {side: {"texture": "#" + kind, "uv": [0, 0, 16, 16]}}})


def export(name, parts, materials=None, editable=False):
    sources = {**MATERIALS, **(materials or {})}
    used = {f["texture"][1:] for p in parts for f in p["faces"].values()}
    textures = {"particle": ref("chassis_rail"), **{k: ref(v) for k, v in sources.items() if k in used}}
    model(name, {"parent": "minecraft:block/block", "textures": textures, "elements": parts})
    if editable:
        write_json(ROOT / "model-source" / (name + ".bbmodel"), blockbench_model(name, textures, parts))


def solid_segment(parts, start, end, radius, mat):
    if start == end:
        return
    a = [min(u, v) - (radius if u == v else 0) for u, v in zip(start, end)]
    b = [max(u, v) + (radius if u == v else 0) for u, v in zip(start, end)]
    parts.append(element(a, b, mat))


def rigid_extension(centre, side):
    """Join a legacy block cable at face centre to the plug seated in its actual socket."""
    axis, sign = AXES[side]
    vertical = 2 if axis == 1 else 1
    across = 3 - axis - vertical
    end = list(CENTRES[side])
    distance = abs(end[axis] - centre[axis])
    pieces = []
    if distance == 0 and list(centre) == end:
        return pieces

    # Stepped plug dimensions match the routed cable plug in WirePicture.
    for start, stop, w, h, finish in ((0, .12, .65, .44, "rail"),
                                       (.12, .49, .52, .35, "metal"),
                                       (.49, .75, .28, .23, "dark")):
        a = list(centre)
        b = list(centre)
        a[axis], b[axis] = sorted((centre[axis] + sign*start, centre[axis] + sign*stop))
        a[vertical] -= h
        b[vertical] += h
        a[across] -= w
        b[across] += w
        pieces.append(element(a, b, finish))
    start = list(centre)
    start[axis] += sign * .75
    bend = list(centre)
    bend[axis] = end[axis] + sign if distance == 0 else end[axis] - sign * min(.25, distance - .75)
    solid_segment(pieces, start, bend, .22, "wire")
    for i in (vertical, across, axis):
        following = list(bend)
        following[i] = end[i]
        solid_segment(pieces, bend, following, .22, "wire")
        bend = following
    return pieces


def horizontal_arms(name, parts, linked_lamp=None):
    horizontal = ("north", "east", "south", "west")
    state = [{"when": {"facing": side}, "apply": rotations(name)["facing=" + side]}
             for side in horizontal]
    for piece in parts:
        if len(piece["faces"]) != 1:
            continue
        face, surface = next(iter(piece["faces"].items()))
        kind = surface["texture"].removeprefix("#")
        if kind not in ("network", "display"):
            continue
        centre = [round((a + b) / 2, 1) for a, b in zip(piece["from"], piece["to"])]
        arm = rigid_extension(centre, face)
        if not arm:
            continue
        arm_name = name + "_arm_" + face
        materials = {"wire": kind + "_cable"}
        if linked_lamp is not None:
            piece = linked_lamp(face, centre, "lamp")
            piece.update({"shade": False, "light_emission": 8})
            arm.append(piece)
            materials["lamp"] = "router_lamp"
        export(arm_name, arm, materials)
        for index, facing in enumerate(horizontal):
            flag = horizontal[(horizontal.index(face) + index) % 4] if face in horizontal else face
            state.append({"when": {"facing": facing, flag: "true"},
                          "apply": rotations(arm_name)["facing=" + facing]})
    write_json(ASSETS / "blockstates" / (name + ".json"), {"multipart": state})


def basic():
    # Low serviceable desktop chassis. The built-in instrument cluster leaves room for the front port.
    p = []
    box(p, [2, 0, 2], [14, 1, 14], "dark")
    box(p, [1, 1, 1], [15, 5, 15], "rail")
    box(p, [1, 5, 2], [15, 12, 15], "plate")
    box(p, [2, 12, 2], [14, 13, 14], "metal")
    box(p, [2, 5, 1], [3, 12, 2], "metal")
    box(p, [13, 5, 1], [14, 12, 2], "metal")
    box(p, [3, 11, 1], [13, 12, 2], "rail")
    box(p, [3, 5, 1], [13, 6, 2], "rail")
    box(p, [4, 6, 1.7], [11, 10.7, 2], "dark", ("north", "instrument"))
    for y in (6.5, 8, 9.5):
        box(p, [11.6, y, 1.65], [12.65, y + .55, 2], "dark")
    jack(p, "west", (1, 8, 8))
    jack(p, "east", (15, 8, 8))
    jack(p, "north", (8, 3, 1))
    jack(p, "up", (8, 13, 8))
    jack(p, "down", (8, 0, 8))
    jack(p, "south", (3.5, 10.25, 15))
    jack(p, "south", (12.5, 10.25, 15), "power")
    export("basic_computer", p, {"instrument": "basic_computer", "power": "power_jack"})
    horizontal_arms("basic_computer", p)


def terminal():
    # A shallow integral keyboard and a separately framed tube distinguish the terminal from a computer.
    p = []
    box(p, [2, 0, 1], [14, 1, 14], "dark")
    box(p, [1, 1, 1], [15, 3, 14], "rail")
    box(p, [2.5, 3, 1.5], [13.5, 3.5, 4.5], "metal", ("up", "keys"))
    box(p, [3, 3, 6], [13, 5, 13], "dark")
    box(p, [1, 5, 6], [15, 14, 15], "plate")
    box(p, [1, 5, 4], [2, 14, 6], "metal")
    box(p, [14, 5, 4], [15, 14, 6], "metal")
    box(p, [2, 13, 4], [14, 14, 6], "rail")
    box(p, [2, 5, 4], [14, 6, 6], "rail")
    box(p, [2, 6, 5], [14, 13, 6], "dark", ("north", "screen"))
    box(p, [2, 14, 5], [14, 15, 14], "metal")
    for side, centre in (("west", (1, 8, 8)), ("east", (15, 8, 8)), ("south", (8, 8, 15))):
        jack(p, side, centre, "display")
    export("terminal", p, {"screen": "terminal", "keys": "terminal_keys"})
    horizontal_arms("terminal", p)


def wireless():
    # Two shielded whip radiators and their copper feed collars sit above the radio chassis.
    p = []
    box(p, [2, 0, 2], [14, 2, 14], "dark")
    box(p, [1, 2, 1], [15, 4, 15], "rail")
    box(p, [1, 4, 2], [15, 10, 15], "plate")
    box(p, [2, 10, 3], [14, 11, 14], "metal")
    box(p, [3, 5, 1.75], [13, 9, 2], "dark", ("north", "radio"))
    for x in (3, 11):
        box(p, [x, 11, 10], [x + 2, 12, 12], "copper")
        box(p, [x + .5, 12, 10.5], [x + 1.5, 16, 11.5], "dark")
        box(p, [x + .4, 14, 10.4], [x + 1.6, 15, 11.6], "metal")
    for side, centre in (("west", (1, 8, 8)), ("east", (15, 8, 8)), ("south", (8, 8, 15))):
        jack(p, side, centre)
    export("wireless_bridge", p, {"radio": "wireless_bridge"})
    horizontal_arms("wireless_bridge", p)


def broadcast():
    name = "group_hub"
    texture("broadcast_jack", lambda d: switch_socket(d, "#be594e", "#ec9c88"))

    def front_panel(draw):
        draw.rectangle((0, 0, 15, 15), fill=GRAPHITE_PANEL)
        draw.line((0, 15, 0, 0, 15, 0), fill=GRAPHITE_RAIL)
        draw.line((1, 15, 15, 15, 15, 1), fill=GRAPHITE_SHADOW)
        draw.rectangle((1, 1, 14, 14), fill="#303436")

    def service_panel(draw, rear=False):
        draw.rectangle((0, 0, 15, 15), fill=GRAPHITE_PANEL)
        draw.line((1, 2, 14, 2), fill=GRAPHITE_RAIL)
        draw.rectangle((1, 3, 14, 12), fill=GRAPHITE_SHADOW)
        draw.line((2, 12, 13, 12), fill="#414646")
        draw.rectangle((2, 4, 13, 10), fill="#333737")
        vents = ((2, 4), (11, 13)) if rear else ((4, 11),)
        for x0, x1 in vents:
            for y in (5, 7, 9):
                draw.line((x0, y, x1, y), fill="#222729")
                draw.line((x0, y+1, x1, y+1), fill="#414646")
        for x in (2, 13):
            draw.point((x, 13), fill="#4a4e4e")

    texture("broadcast_panel", front_panel)
    texture("broadcast_side", service_panel)
    texture("broadcast_rear", lambda draw: service_panel(draw, rear=True))
    layout = json.loads((ASSETS / "construction/switch_ports.json").read_text())[name]
    front = (16 - layout["depth"]) / 2
    back = 16 - front
    left = (16 - layout["width"]) / 2
    right = 16 - left
    height = layout["height"]
    # Centre the fascia vertically on the existing socket grid. The rim sits outside the jacks.
    p = []
    box(p, [left, .5, front], [right, height, front+.25], "case", ("north", "panel"))
    del p[-1]["faces"]["south"]
    body = element([left, .5, front+.25], [right, height-.5, back], "case")
    del body["faces"]["north"]
    for face, finish in (("west", "side"), ("east", "side"), ("south", "rear")):
        body["faces"][face] = {"texture":"#" + finish, "uv":[0,0,16,16]}
    p.extend((body, element([left+.3, height-.5, front+.3], [right-.3, height, back-.3], "lid")))
    for x in (left+1, right-3):
        for z in (front+.6, back-2.6):
            box(p, [x, 0, z], [x+2, .5, z+2], "case")
    for x, y in layout["normal"]:
        jack(p, "north", (x, y, front), "broadcast")
    jack(p, "south", (8, height/2, back))
    export(name, p, {"case":"case", "lid":"switch_plate", "panel":"broadcast_panel",
                     "side":"broadcast_side", "rear":"broadcast_rear",
                     "broadcast":"broadcast_jack"}, editable=True)
    write_json(ASSETS/"models/item/group_hub.json",
               {"parent":ref(name), "display":{"gui":{"rotation":[30,225,0],
                "translation":[0,4.2,0], "scale":[1.15,1.15,1.15]}}})
    for face, centre in (("north", (*layout["normal"][0], front)), ("south", (8, height/2, back))):
        export(name+"_arm_"+face, rigid_extension(centre,face), {"wire": "network_cable"})
    states = []
    for facing, rotation in rotations(name).items():
        direction = facing.split("=")[1]
        if direction in ("up", "down"):
            continue
        states.append({"when":{"facing":direction}, "apply":rotation})
        for face, flag in (("north", "rigid"), ("south", "rear_rigid")):
            states.append({"when":{"facing":direction, flag:"true"},
                           "apply":rotations(name+"_arm_"+face)[facing]})
    write_json(ASSETS/"blockstates/group_hub.json", {"multipart":states})


def peripherals():
    for name in ("sensor", "actuator"):
        for active in (False, True):
            p = []
            box(p, [5, 5, 15.5], [11, 11, 16], "metal")
            box(p, [5, 5, 13.5], [11, 11, 15.5], "housing")
            box(p, [5.25, 5.25, 13], [10.75, 10.75, 13.5], "rail", ("north", "face"))
            for x in (5.55, 9.85):
                for y in (6.1, 9.1):
                    post = element([x, y, 12.55], [x+.6, y+.55, 13], "metal")
                    for hidden in ("north", "south"):
                        post["faces"].pop(hidden)
                    p.append(post)
                box(p, [x, 6.1, 12.1], [x+.6, 9.65, 12.55], "dark")
            jack(p, "north", (8, 8, 13))
            for side, centre in (("west", (5, 8, 14.5)), ("east", (11, 8, 14.5)),
                                 ("down", (8, 5, 14.5)), ("up", (8, 11, 14.5))):
                jack(p, side, centre)
            variant = name + ("_active" if active else "")
            export(variant, p, {"face": variant, "housing": name+"_housing"}, editable=not active)
        write_json(ASSETS / "models/item" / (name + ".json"),
                   {"parent": ref(name), "display": {"gui": {"rotation": [30, 225, 0],
                    "translation": [7.15, -3.8, 0], "scale": [1.6, 1.6, 1.6]}}})


def interface():
    p = []

    def collar(lo, hi, hole_lo, hole_hi, z0, z1, material):
        box(p, [lo, lo, z0], [hi, hole_lo, z1], material)
        box(p, [lo, hole_hi, z0], [hi, hi, z1], material)
        box(p, [lo, hole_lo, z0], [hole_lo, hole_hi, z1], material)
        box(p, [hole_hi, hole_lo, z0], [hi, hole_hi, z1], material)

    # Continuous duct with open, opposing flanges. Pads end exactly on the host face under a mounted module.
    for z0, z1 in ((3, 6), (10, 13)):
        collar(3, 13, 5, 11, z0, z1, "dark")
    for z0, z1 in ((0, 2), (14, 16)):
        collar(1, 15, 4, 12, z0, z1, "flange")
    for z0, z1 in ((2, 3), (13, 14)):
        collar(1, 15, 5, 11, z0, z1, "rail")
    collar(2.5, 13.5, 5, 11, 6, 10, "copper")
    box(p, [0, 5, 5], [3, 11, 11], "plate")
    box(p, [13, 5, 5], [16, 11, 11], "plate")
    box(p, [5, 0, 5], [11, 3, 11], "plate")
    box(p, [5, 13, 5], [11, 16, 11], "plate")
    export("resource_interface", p, {"flange": "resource_interface"})


def panel():
    p = []
    box(p, [0, 0, 13], [16, 16, 16], "plate", ("north", "screen"))
    for side, centre in (("west", (0, 8, 14.5)), ("east", (16, 8, 14.5)),
                         ("up", (8, 16, 14.5)), ("down", (8, 0, 14.5))):
        jack(p, side, centre, "display")
    export("display_panel", p, {"screen": "display_panel"}, editable=True)


def router():
    def face(d):
        d.rectangle((0, 0, 15, 15), fill="#657073")
        d.line((1, 13, 1, 1, 14, 1), fill="#a2a9a7")
        d.line((1, 14, 14, 14, 14, 2), fill="#414b50")
        d.rectangle((5, 4, 10, 11), fill="#4a5659")
        for x in (3, 12):
            d.point((x, 3), fill="#333c41")
            d.point((x, 12), fill="#979f9e")
    texture("network_router", face)

    def ventilation(d):
        d.rectangle((0, 0, 15, 15), fill="#353c40")
        d.line((1, 14, 1, 1, 14, 1), fill="#525c61")
        d.line((1, 14, 14, 14, 14, 2), fill="#272e32")
        for x in (4, 7, 10):
            d.line((x, 4, x, 10), fill="#22292c")
            d.line((x+1, 5, x+1, 11), fill="#495357")
    texture("router_vent", ventilation)
    texture("router_lamp", lambda d: d.rectangle((0, 0, 15, 15), fill="#84b6a5"))

    def socket_panel(parts, side, centre):
        axis, sign = AXES[side]
        lo, hi = [[v-3.5 for v in centre], [v+3.5 for v in centre]]
        lo[1], hi[1] = 2, 7.5
        lo[axis] = hi[axis] = centre[axis] + sign*.009
        parts.append({"from":lo,"to":hi,
                      "faces":{side:{"texture":"#silver","uv":[0,0,16,16]}}})

    def lamp(side, centre, material):
        axis, sign = AXES[side]
        across = 2-axis
        offset = 2.45 if side in ("north", "east") else -2.45
        lo, hi = list(centre), list(centre)
        lo[across] += offset-.48
        hi[across] += offset+.48
        lo[1] += 1.22
        hi[1] += 1.74
        lo[axis] = hi[axis] = centre[axis] + sign*(.04 if material=="lamp" else .02)
        return {"from":lo,"to":hi,"faces":{side:{"texture":"#"+material,"uv":[0,0,16,16]}}}

    p = [element([1, 1.2, 1], [15, 8, 15], "case"),
         element([1.25, 8, 1.25], [14.75, 9, 14.75], "rail")]
    box(p, [3, 9, 3], [13, 9.015, 13], "case", ("up", "vents"))
    for x in (.75, 13.75):
        for z in (.75, 13.75):
            box(p, [x, 1.3, z], [x+1.5, 8.25, z+1.5], "rail")
    for x in (2, 11):
        for z in (2, 11):
            box(p, [x, 0, z], [x+3, 1.2, z+3], "dark")
    for side, centre in (("north", (8, 4.5, 1)), ("east", (15, 4.5, 8)),
                         ("south", (8, 4.5, 15)), ("west", (1, 4.5, 8))):
        socket_panel(p, side, centre)
        # Keep the socket decal just outside the silver panel.
        axis, sign = AXES[side]
        decal = list(centre)
        decal[axis] += sign*.004
        jack(p, side, decal)
        p.append(lamp(side, centre, "dark"))
    export("network_router", p, {"case":"case", "silver":"network_router", "vents":"router_vent"}, editable=True)
    horizontal_arms("network_router", p, linked_lamp=lamp)


def hardware_models():
    finishes()
    basic()
    terminal()
    wireless()
    broadcast()
    peripherals()
    interface()
    panel()
    router()
    port_arms(only={"sensor", "actuator", "display_panel"}, seated_plug=rigid_extension)


if __name__ == "__main__":
    hardware_models()
