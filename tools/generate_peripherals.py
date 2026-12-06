"""Bake the recessed routing panel, drive backplane and platter cartridges."""
from PIL import Image, ImageDraw

from generate_assets import ASSETS, FACES, GRAPHITE_SHADOW, ROOT, blockbench_model, model, ref, write_json


class Panel:
    """Pixel-grid machining depths measured inward from one face of the housing."""

    def __init__(self):
        self.art = Image.open(ASSETS / "textures/block/chassis_rail.png").convert("RGB")
        self.draw = ImageDraw.Draw(self.art)
        self.depth = Image.new("F", (16, 16), 0)
        self.cut = ImageDraw.Draw(self.depth)
        self.rect((2, 2, 13, 13), 1.75, GRAPHITE_SHADOW)

    def rect(self, bounds, depth, colour):
        self.draw.rectangle(bounds, fill=colour)
        self.cut.rectangle(bounds, fill=depth)


def network():
    p = Panel()
    p.rect((2, 2, 13, 13), 1.75, "#3c5045")
    # A rigid cable has a four-pixel square cross-section. The jack lip meets it at the block edge.
    p.rect((5, 4, 10, 11), 0, "#858585")
    p.rect((4, 5, 11, 10), 0, "#858585")
    p.rect((5, 5, 10, 10), .55, "#aa6844")
    p.draw.line((5, 5, 10, 5), fill="#df9b67")
    p.draw.line((5, 6, 5, 9), fill="#c68453")
    p.draw.line((5, 10, 10, 10), fill="#774b35")
    p.rect((6, 6, 9, 9), 2.5, "#182324")
    for x in (6, 7, 8):
        p.draw.point((x, 7), fill="#c89a65")
    for y in (4, 7):
        p.rect((2, y, 3, y+1), 1.0, "#242f2f")
    p.draw.line((2, 4, 3, 4), fill="#a3d98c")
    p.draw.point((2, 7), fill="#699765")
    for y in (5, 8, 11):
        p.draw.line((12, y, 13, y-1), fill="#748b71")
    p.rect((5, 12, 10, 13), 1.05, "#263132")
    for x in (6, 8, 10):
        p.draw.point((x, 12), fill="#9daaa0")
    return p


def backplane():
    p = Panel()
    p.rect((2, 2, 13, 13), 1.75, "#555a50")
    for y in (3, 6, 9):
        p.draw.line([(7, y), (9, y), (11, y+2), (13, y+2)], fill="#808574")
    # Two keyed bus headers on the left, a controller package and a bank index on the right.
    for y in (3, 8):
        p.rect((3, y, 6, y+3), .55, "#a49f88")
        p.rect((4, y+1, 5, y+2), 1.25, "#242e30")
        p.draw.point((4, y+1), fill="#b5aa87")
    p.rect((8, 4, 12, 9), 1.15, "#83877a")
    p.rect((8, 5, 12, 8), .6, "#30383a")
    p.draw.line((9, 6, 11, 6), fill="#68706b")
    p.draw.point((9, 7), fill="#a7ab98")
    p.rect((8, 11, 12, 12), .8, "#c2baa3")
    p.draw.line((9, 11, 9, 12), fill="#515751")
    p.draw.point((11, 12), fill="#515751")
    return p


def cartridges():
    p = Panel()
    for y in (3, 8):
        p.rect((2, y, 13, y+4), 1.25, "#182629")
        p.rect((3, y, 12, y+3), .85, "#757575")
        p.draw.line((3, y, 10, y), fill="#898989")
        p.rect((4, y+1, 9, y+2), .35, "#b7b39f")
        p.draw.line((5, y+2, 8, y+2), fill="#686e64")
        p.rect((11, y+1, 12, y+2), .55, "#514c42")
        p.draw.point((11, y+1), fill="#b09772")
    return p


def spindle():
    p = Panel()
    # Stepped circular platter, central spindle and a parked pickup arm in the corner.
    disk = [(6, 3), (10, 3), (12, 5), (12, 9), (9, 12), (5, 12), (3, 10), (3, 6)]
    p.draw.polygon(disk, fill="#929a96")
    p.cut.polygon(disk, fill=.95)
    p.draw.arc((4, 4, 11, 11), 170, 260, fill="#d2d5c4")
    p.draw.arc((3, 3, 12, 12), 2, 83, fill="#adb7af")
    p.draw.arc((5, 5, 10, 10), 290, 75, fill="#727f7b")
    p.rect((7, 7, 8, 8), .35, "#566463")
    p.draw.point((7, 7), fill="#d4d5c4")
    p.rect((11, 10, 13, 12), .5, "#706f61")
    p.draw.line((12, 11, 10, 9), fill="#ccbfa2")
    p.rect((10, 9, 11, 10), .4, "#beb296")
    return p


# On each face U points right, V down and D into the block.
def point(face, u, v, d):
    return {"north": (16-u, 16-v, d), "south": (u, 16-v, 16-d),
            "east": (16-d, 16-v, 16-u), "west": (d, 16-v, u),
            "up": (u, 16-d, v), "down": (u, d, 16-v)}[face]


def surface(panel, face, tex):
    depths = panel.depth.load()
    quads = []

    def quad(a, b, normal, material, uv=None):
        corners = zip(point(face, *a), point(face, *b))
        lo, hi = zip(*[(min(x, y), max(x, y)) for x, y in corners])
        side = {"texture": "#" + material, "cullface": face}
        if uv is not None:
            side["uv"] = uv
        quads.append({"from": lo, "to": hi, "faces": {normal: side}})

    used = set()
    for v in range(16):
        for u in range(16):
            if (u, v) in used:
                continue
            d = depths[u, v]
            end = u+1
            while end < 16 and depths[end, v] == d and (end, v) not in used:
                end += 1
            bottom = v+1
            while bottom < 16 and all(depths[x, bottom] == d and (x, bottom) not in used for x in range(u, end)):
                bottom += 1
            used.update((x, y) for x in range(u, end) for y in range(v, bottom))
            quad((u, v, d), (end, bottom, d), face, tex, [u, v, end, bottom])

    # Emit only exposed risers. Adjacent pixels with the same step share one quad.
    for axis in (0, 1):
        def coord(edge, along, depth):
            return (edge, along, depth) if axis == 0 else (along, edge, depth)

        origin = point(face, 0, 0, 0)
        step = point(face, *coord(1, 0, 0))
        world_axis = next(i for i in range(3) if step[i] != origin[i])
        negative, positive = (("west", "east"), ("down", "up"), ("north", "south"))[world_axis]
        for edge in range(1, 16):
            def pair(along):
                return (depths[coord(edge-1, along, 0)[:2]], depths[coord(edge, along, 0)[:2]])
            along = 0
            while along < 16:
                a, b = pair(along)
                end = along+1
                while end < 16 and pair(end) == (a, b):
                    end += 1
                if a != b:
                    forward = (a < b) == (step[world_axis] > origin[world_axis])
                    quad(coord(edge, along, min(a,b)), coord(edge, end, max(a,b)),
                         positive if forward else negative, "wall")
                along = end
    return quads


def network_controller_socket(face):
    # Raise the matching switch jack from the controller's panel plane instead of burying it in the recess.
    def bounds(u0, v0, d0, u1, v1, d1):
        corners = zip(point(face, u0, v0, d0), point(face, u1, v1, d1))
        lo, hi = zip(*[(min(a, b), max(a, b)) for a, b in corners])
        return lo, hi

    floor_lo, floor_hi = bounds(6, 6, 1.75, 9, 9, 1.75)
    floor = {"from": floor_lo, "to": floor_hi, "faces": {face: {
        "texture": "#side", "cullface": face, "uv": [6, 6, 9, 9]
    }}}
    jack_lo, jack_hi = bounds(6.75, 6.75, 0, 9.25, 9.25, 1.75)
    opposite = {"down": "up", "up": "down", "north": "south", "south": "north",
                "west": "east", "east": "west"}[face]
    sides = {side: {"texture": "#jack" if side == face else "#wall",
                    "cullface": side, "uv": [0, 0, 16, 16]}
             for side in (face, *FACES) if side != opposite}
    return [floor, {"from": jack_lo, "to": jack_hi, "faces": sides}]


def network_texture(panel, path):
    # Only the small activity lens changes. Both frames share the same UVs and mesh.
    on = panel.art.copy()
    on.putpixel((2, 7), (139, 186, 128))
    strip = Image.new("RGB", (16, 32))
    strip.paste(panel.art, (0, 0))
    strip.paste(on, (0, 16))
    strip.save(path)


def peripheral_models():
    for name, side, end in (("network_controller", network, network),
                            ("drive_controller", backplane, backplane),
                            ("drive_platter", cartridges, spindle)):
        materials = {"particle": ref("chassis_rail"), "wall": ref("chassis_dark")}
        if name == "network_controller":
            materials["jack"] = ref("switch_jack")
        elements = []
        for key, painter, faces in (("side", side, FACES if side == end else FACES[2:]),
                                    ("end", end, () if side == end else FACES[:2])):
            if not faces:
                continue
            panel = painter()
            texture_name = name if key == "side" else name + "_spindle"
            path = ASSETS / "textures/block" / (texture_name + ".png")
            if name == "network_controller":
                network_texture(panel, path)
                write_json(path.with_suffix(".png.mcmeta"), {"animation": {
                    "frames": [{"index": 0, "time": 38}, {"index": 1, "time": 4}]}})
            else:
                panel.art.save(path)
            materials[key] = ref(texture_name)
            for face in faces:
                elements.extend(surface(panel, face, key))
                if name == "network_controller":
                    elements.extend(network_controller_socket(face))
        model(name, {"parent": "minecraft:block/block", "ambientocclusion": False,
                     "textures": materials, "elements": elements})
        write_json(ROOT / "model-source" / (name + ".bbmodel"), blockbench_model(name, materials, elements))


if __name__ == "__main__":
    peripheral_models()
