"""Build attachment models, native-pixel textures and their matching local collision boxes."""
import argparse
import json

from PIL import Image, ImageDraw

from generate_assets import ASSETS, ROOT, blockbench_model, element, ref, write_json

TEXTURES = ASSETS / "textures/block"
FACES = {
    "west": (0, False), "east": (0, True),
    "down": (1, False), "up": (1, True),
    "north": (2, False), "south": (2, True),
}


def finish(name, base, light, dark, painter):
    tile = Image.new("RGB", (16, 16), base)
    draw = ImageDraw.Draw(tile)
    draw.line([(0, 14), (0, 0), (14, 0)], fill=light)
    draw.line([(1, 15), (15, 15), (15, 1)], fill=dark)
    painter(draw)
    tile.save(TEXTURES / f"attachment_{name}.png")


def junction(draw):
    draw.rectangle((2, 3, 13, 12), fill="#292929", outline="#383838")
    draw.line((3, 11, 12, 11), fill="#494949")
    for point in ((2, 2), (13, 2), (2, 13), (13, 13)):
        draw.point(point, fill="#797979")


def copper(draw):
    for x in (3, 7, 11):
        draw.line((x, 2, x, 13), fill="#b77b54")
        draw.line((x + 1, 2, x + 1, 13), fill="#754b35")
    draw.line((2, 3, 13, 3), fill="#cf9268")


def oscillator(draw):
    draw.rectangle((2, 2, 13, 13), fill="#292929")
    draw.polygon([(5, 3), (10, 3), (13, 6), (13, 9), (10, 12),
                  (5, 12), (2, 9), (2, 6)], fill="#55505b")
    draw.line([(3, 6), (5, 4), (10, 4), (12, 6)], fill="#8d8296")
    draw.polygon([(6, 5), (9, 5), (11, 7), (11, 8), (9, 10),
                  (6, 10), (4, 8), (4, 7)], fill="#3b3542")
    draw.line((6, 7, 9, 7), fill="#a196a8")
    draw.line((6, 8, 9, 8), fill="#706779")
    draw.point([(2, 2), (13, 2), (2, 13), (13, 13)], fill="#797979")


def cartridge(draw):
    draw.rectangle((2, 2, 13, 13), fill="#203039", outline="#6d6d6d")
    draw.rectangle((3, 8, 12, 12), fill="#999980")
    for point in ((3, 9), (6, 11), (8, 9), (11, 10), (9, 12)):
        draw.point(point, fill="#d0cbb2")
    draw.line((4, 3, 4, 12), fill="#5a777a")
    draw.line((11, 4, 11, 6), fill="#829596")


BODIES = {
    "attachment_connector": [
        ([5, 5, 12], [11, 11, 16], "rail"),
        ([1, 5, 5], [5, 11, 11], "rail"), ([11, 5, 5], [15, 11, 11], "rail"),
        ([5, 1, 5], [11, 5, 11], "rail"), ([5, 11, 5], [11, 15, 11], "rail"),
        ([2.5, 3, 7], [5, 5, 10], "steel"), ([11, 11, 7], [13.5, 13, 10], "steel"),
    ],
    "thermal_regulator": [
        ([5, 3.5, 2], [11, 12.5, 13], "dark"),
        ([4, 3, 3], [12, 5, 12], "rail"), ([4, 11, 3], [12, 13, 12], "rail"),
        ([3, 6, 3], [5, 10, 12], "copper"), ([11, 6, 3], [13, 10, 12], "copper"),
        *[([1.5, 5, z], [3, 11, z + 1], "copper") for z in (4, 7, 10)],
        *[([13, 5, z], [14.5, 11, z + 1], "copper") for z in (4, 7, 10)],
    ],
    "resonance_controller": [
        # Two exposed transducers on low crossmembers, with fittings at the ends.
        ([3, 4.5, 3], [13, 6, 5], "rail"),
        ([3, 4.5, 11], [13, 6, 13], "rail"),
        *[([x, 5.5, 3.5], [x + 3.5, 10.75, 12], "dark") for x in (2, 10.5)],
        *[([x, 6.5, 5], [x + 4, 11.75, 10.5], "oscillator") for x in (1.5, 10.5)],
        *[([x, 5.75, z], [x + 4, 11.25, z + 1], "steel")
          for x in (1.75, 10.25) for z in (4, 11)],
    ],
    "reagent_injector": [
        ([5, 3, 2], [11, 6, 13], "rail"),
        ([4.5, 6, 4], [11.5, 12.5, 11], "cartridge"),
        ([4, 12.5, 3.5], [12, 14.5, 11.5], "junction"),
        ([6, 14.5, 5.5], [10, 15.25, 9], "steel"),
        ([2.5, 3, 5], [5, 5, 10], "steel"), ([11, 3, 5], [13.5, 5, 10], "steel"),
        ([3, 5, 6], [4.5, 6, 9], "rail"), ([11.5, 5, 6], [13, 6, 9], "rail"),
        ([6, 6, 11], [10, 9, 13], "steel"),
    ],
}

# The plug, collar, connector pads and rear jack faces retain the original coordinates.
PLUG = [
    ([5, 5, -.05], [11, 11, .25], "steel"),
    ([6.25, 6.25, -.8], [9.75, 9.75, 0], "contact"),
]
CONNECTOR_PADS = [
    ([5, 5, 16], [11, 11, 16.25], "steel"),
    ([6, 6, 16.25], [10, 10, 16.28], "contact"),
    ([.75, 5, 5], [1, 11, 11], "steel"), ([15, 5, 5], [15.25, 11, 11], "steel"),
    ([5, 15, 5], [11, 15.25, 11], "steel"), ([5, .75, 5], [11, 1, 11], "steel"),
]

# Each receiving face uses a steel lip over a dark recess and a copper contact.
CONNECTOR_SOCKET_BASES = {
    "west": 1, "east": 15, "up": 15, "down": 1, "south": 16,
}


def socket_box(axis, depth_min, depth_max, rect):
    u, v = [i for i in range(3) if i != axis]
    lo, hi = [0, 0, 0], [0, 0, 0]
    lo[axis], hi[axis] = sorted((depth_min, depth_max))
    lo[u], lo[v], hi[u], hi[v] = rect
    return lo, hi


def connector_sockets():
    rims, inlays = [], []
    opening = (5.75, 5.75, 10.25, 10.25)
    for face, base in CONNECTOR_SOCKET_BASES.items():
        axis, positive = FACES[face]
        direction = 1 if positive else -1
        for rect in minus((5, 5, 11, 11), opening):
            lo, hi = socket_box(axis, base, base + direction * .25, rect)
            rims.append((lo, hi, "steel"))
        for depth, rect, material, uv in (
            (.01, opening, "dark", [6, 6, 10, 10]),
            (.025, (6.25, 6.25, 9.75, 9.75), "contact", [6, 6, 10, 10]),
        ):
            plane = base + direction * depth
            lo, hi = socket_box(axis, plane, plane, rect)
            inlays.append({"from": lo, "to": hi, "faces": {face: {"texture": "#" + material, "uv": uv}}})
    return rims, inlays


def minus(rect, cut):
    u, v, U, V = rect
    x, y, X, Y = max(u, cut[0]), max(v, cut[1]), min(U, cut[2]), min(V, cut[3])
    if X <= x or Y <= y:
        return [rect]
    return [piece for piece in ((u, v, x, V), (X, v, U, V), (x, v, X, y), (x, Y, X, V))
            if piece[0] < piece[2] and piece[1] < piece[3]]


def fitted_face(face, texture, start, end, lo, hi):
    data = {"texture": "#" + texture}
    if texture not in ("cartridge", "oscillator"):
        return data
    # Keep the complete cartridge and oscillator artwork on their exposed casing faces.
    u, v, reverse_u, reverse_v = {
        "north": (0, 1, True, True), "south": (0, 1, False, True),
        "east": (2, 1, True, True), "west": (2, 1, False, True),
        "up": (0, 2, False, False), "down": (0, 2, False, True),
    }[face]
    def span(axis, reverse):
        scale = 16 / (hi[axis] - lo[axis])
        if reverse:
            return (hi[axis] - end[axis]) * scale, (hi[axis] - start[axis]) * scale
        return (start[axis] - lo[axis]) * scale, (end[axis] - lo[axis]) * scale
    left, right = span(u, reverse_u)
    top, bottom = span(v, reverse_v)
    data["uv"] = [left, top, right, bottom]
    return data


def exterior(solids):
    """Keep exposed faces only, splitting a face when another solid covers part of it."""
    parts = []
    for index, (lo, hi, texture) in enumerate(solids):
        box = element(lo, hi, texture)
        for face, (axis, positive) in FACES.items():
            axes = [i for i in range(3) if i != axis]
            u, v = axes
            at = (hi if positive else lo)[axis]
            original = (lo[u], lo[v], hi[u], hi[v])
            pieces = [original]
            for other, (a, b, _) in enumerate(solids):
                if other == index:
                    continue
                crosses = a[axis] <= at < b[axis] if positive else a[axis] < at <= b[axis]
                same = (b if positive else a)[axis] == at and other < index
                if crosses or same:
                    pieces = [p for piece in pieces for p in minus(piece, (a[u], a[v], b[u], b[v]))]
            if pieces == [original]:
                box["faces"][face] = fitted_face(face, texture, lo, hi, lo, hi)
                continue
            box["faces"].pop(face)
            for x, y, X, Y in pieces:
                start, end = lo.copy(), hi.copy()
                start[axis] = end[axis] = at
                start[u], start[v], end[u], end[v] = x, y, X, Y
                parts.append({"from":start, "to":end, "faces":{face:fitted_face(face, texture, start, end, lo, hi)}})
        if box["faces"]:
            parts.append(box)
    return parts


parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--only", choices=BODIES, help="regenerate just one attachment")
only = parser.parse_args().only
for block, texture, palette, painter in (
    ("attachment_connector", "junction", ("#454545", "#494949", "#383838"), junction),
    ("thermal_regulator", "copper", ("#926140", "#cf9268", "#5c3928"), copper),
    ("resonance_controller", "oscillator", ("#454545", "#797979", "#292929"), oscillator),
    ("reagent_injector", "cartridge", ("#454545", "#797979", "#292929"), cartridge),
):
    if only is None or only == block:
        finish(texture, *palette, painter)

shape_path = ASSETS / "construction" / "attachment_shapes.json"
shapes = json.loads(shape_path.read_text(encoding="utf-8")) if only else {}
for name, body in BODIES.items():
    if only and name != only:
        continue
    solids = [
        ([4.5,4.5,0], [11.5,11.5,2.5], "junction"),
        ([5,6,2], [11,10,14], "dark"),
        ([1.75,11,13], [14.25,14,14], "rail"),
        ([1.75,10.75,14], [5.25,14.25,16], "rail"),
        ([10.75,10.75,14], [14.25,14.25,16], "rail"),
        ([5,6,13], [11,12,15], "rail"),
        *body, *PLUG,
    ]
    if name == "attachment_connector":
        rims, inlays = connector_sockets()
        parts = exterior([*solids, *rims]) + inlays
        solids.extend(CONNECTOR_PADS)
    else:
        parts = exterior(solids)
    for x, key in ((2.25, "network"), (11.25, "power")):
        parts.append({"from":[x,11.25,16.015], "to":[x+2.5,13.75,16.015],
                      "faces":{"south":{"texture":"#"+key,"uv":[0,0,16,16]}}})
    textures = dict(particle=ref("chassis_rail"), rail=ref("chassis_rail"), dark=ref("chassis_dark"),
                    steel=ref("chassis_steel"), contact=ref("chassis_contact"),
                    junction=ref("attachment_junction"), copper=ref("attachment_copper"),
                    oscillator=ref("attachment_oscillator"), cartridge=ref("attachment_cartridge"),
                    network=ref("switch_jack"), power=ref("power_jack"))
    write_json(ASSETS/"models/block"/f"{name}.json",
               {"parent":"minecraft:block/block","textures":textures,"elements":parts})
    write_json(ROOT/"model-source"/f"{name}.bbmodel",blockbench_model(name,textures,parts))
    shapes[name] = [[max(0, value) for value in lo]+[min(16, value) for value in hi]
                    for lo,hi,_ in solids if all(min(16,b)>max(0,a) for a,b in zip(lo,hi))]

write_json(shape_path, shapes)
