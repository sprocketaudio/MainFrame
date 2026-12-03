"""Bake the radio receiver, mast sections and their mounting hardware."""
from PIL import Image, ImageDraw

from generate_assets import ASSETS, ROOT, blockbench_model, model, ref, write_json
from generate_peripherals import Panel, surface


def receiver():
    panel = Panel()
    panel.rect((2, 2, 13, 13), 1.75, "#354951")
    # A graduated tuning scale behind a raised bezel, with a fixed dial pointer.
    panel.rect((3, 3, 12, 5), .75, "#748084")
    panel.rect((4, 3, 11, 4), 1.25, "#223236")
    for x in (4, 6, 8, 10):
        panel.draw.point((x, 4), fill="#c3c2a7")
    panel.draw.line((7, 3, 7, 4), fill="#d89467")
    panel.rect((6, 6, 9, 9), .35, "#919b96")
    panel.rect((7, 7, 8, 8), 0, "#505d5f")
    for x in (3, 11):
        panel.rect((x, 7, x+1, 9), 1, "#546970")
    panel.rect((3, 11, 8, 12), 1.25, "#242e31")
    for x in (4, 6, 8):
        panel.rect((x, 11, x, 12), .65, "#b17b59")
    panel.rect((10, 11, 12, 12), .9, "#18292b")
    panel.draw.point((11, 11), fill="#80adab")
    return panel


def mounting_flange():
    panel = Panel()
    panel.rect((2, 2, 13, 13), 1.75, "#37484d")
    # The square foot seats on raised keys around a stepped feedthrough.
    for x in (3, 11):
        for y in (3, 11):
            panel.rect((x, y, x+1, y+1), 1, "#738084")
            panel.draw.point((x, y), fill="#a3aca9")
    panel.rect((5, 4, 10, 11), .65, "#839091")
    panel.rect((4, 5, 11, 10), .65, "#839091")
    panel.rect((5, 5, 10, 10), 0, "#59686b")
    panel.rect((6, 6, 9, 9), .5, "#b7beb3")
    panel.rect((7, 7, 8, 8), 1.5, "#29383a")
    return panel


def export(name, materials, parts, editable=False):
    model(name, {"parent": "minecraft:block/block", "ambientocclusion": False,
                 "textures": materials, "elements": parts})
    if editable:
        write_json(ROOT / "model-source" / (name + ".bbmodel"), blockbench_model(name, materials, parts))


def array_model():
    name = "communications_array"
    side = receiver()
    lamp = side.art.copy()
    lamp.putpixel((12, 11), (151, 195, 185))
    strip = Image.new("RGB", (16, 32))
    strip.paste(side.art, (0, 0))
    strip.paste(lamp, (0, 16))
    folder = ASSETS / "textures/block"
    strip.save(folder / (name + ".png"))
    write_json(folder / (name + ".png.mcmeta"), {"animation": {
        "frames": [{"index": 0, "time": 45}, {"index": 1, "time": 5}]}})
    flange = mounting_flange()
    flange.art.save(folder / "antenna_flange.png")
    materials = {"side": ref(name), "end": ref("antenna_flange"), "wall": ref("chassis_dark"),
                 "particle": ref("chassis_rail")}
    parts = []
    for face in ("north", "south", "west", "east"):
        parts.extend(surface(side, face, "side"))
    for face in ("up", "down"):
        parts.extend(surface(flange, face, "end"))
    export(name, materials, parts, editable=True)


def mast_texture():
    # Each material has a four-pixel-wide strip with a drawn edge highlight.
    image = Image.new("RGB", (16, 16))
    pen = ImageDraw.Draw(image)
    finishes = [
        ("#818e91", "#b5bfbe", "#9aa7a8", "#768388"),  # galvanised mast
        ("#ac6946", "#d29b72", "#be8157", "#9d613f"),  # copper dipole
        ("#3a484d", "#657579", "#516267", "#3c494d"),  # steel casting
        ("#96a39d", "#d8d5bc", "#bbc2b3", "#919c96"),  # ceramic spacer
    ]
    for i, finish in enumerate(finishes):
        for offset, colour in enumerate(finish):
            x = 4*i + offset
            pen.line((x, 0, x, 15), fill=colour)
    image.save(ASSETS / "textures/block/antenna_element.png")


def bar(lo, hi, finish, omit=()):
    # Run the finish along the long dimension of a face, including horizontal tubes.
    width, height, depth = (b-a for a, b in zip(lo, hi))
    u = finish * 4
    faces = {}
    for face, span, rise in (("west", depth, height), ("east", depth, height),
                             ("north", width, height), ("south", width, height),
                             ("up", width, depth), ("down", width, depth)):
        if face in omit:
            continue
        side = {"texture": "#stock", "uv": [u, 0, u+4, max(span, rise)]}
        if span > rise:
            side["rotation"] = 90
        if face == "down" and lo[1] == 0 or face == "up" and hi[1] == 16:
            side["cullface"] = face
        faces[face] = side
    return {"from": lo, "to": hi, "faces": faces}


def mast_models():
    mast_texture()
    name = "antenna_element"
    materials = {"stock": ref(name), "particle": ref("chassis_rail")}
    open_ends = ("down", "up")
    body = []
    # Alternate the two dipoles by ninety degrees at a constant half-block pitch.
    for bottom, top in ((2, 3.25), (4.75, 7.25), (8.75, 11.25), (12.75, 14)):
        body.append(bar([7, bottom, 7], [9, top, 9], 0, open_ends))
    for y in (4, 8, 12):
        body.append(bar([6.5, y-.75, 6.5], [9.5, y+.75, 9.5], 2))
    for axis, y, negative, positive in ((0, 4, "west", "east"), (2, 12, "north", "south")):
        for start, end, radius, finish, omit in (
                (.5, 5, .625, 1, (positive,)), (5, 6.5, .75, 3, (negative, positive)),
                (9.5, 11, .75, 3, (negative, positive)), (11, 15.5, .625, 1, (negative,))):
            lo, hi = [8-radius, y-radius, 8-radius], [8+radius, y+radius, 8+radius]
            lo[axis], hi[axis] = start, end
            body.append(bar(lo, hi, finish, omit))

    foot = [bar([4.5, 0, 4.5], [11.5, .75, 11.5], 2),
            bar([6, .75, 6], [10, 2, 10], 0, ("down",))]
    for x in (5, 10):
        for z in (5, 10):
            foot.append(bar([x, .75, z], [x+1, 1.25, z+1], 0, ("down",)))
    cap = [bar([6.75, 14, 6.75], [9.25, 15, 9.25], 2),
           bar([7.25, 15, 7.25], [8.75, 16, 8.75], 0, ("down",))]
    lower = [bar([7, 0, 7], [9, 2, 9], 0, open_ends)]
    upper = [bar([7, 14, 7], [9, 16, 9], 0, open_ends)]
    # Side by side elements share a horizontal bracket at the middle clamp.
    bracket = [bar([7.25, 7.375, 0], [8.75, 8.625, 6.5], 2, ("north", "south"))]
    for suffix, parts in (("mast", body), ("foot", foot), ("cap", cap),
                          ("lower", lower), ("upper", upper), ("bracket", bracket)):
        export("antenna_" + suffix, materials, parts)
    export(name, materials, foot + body + cap, editable=True)
    variants = [{"apply": {"model": ref("antenna_mast")}}]
    for face, end, continuation in (("down", "foot", "lower"), ("up", "cap", "upper")):
        for joined, part in (("false", end), ("true", continuation)):
            variants.append({"when": {face: joined}, "apply": {"model": ref("antenna_" + part)}})
    for rotation, face in enumerate(("north", "east", "south", "west")):
        variants.append({"when": {face: "true"}, "apply": {"model": ref("antenna_bracket"), "y": rotation*90}})
    write_json(ASSETS / "blockstates/antenna_element.json", {"multipart": variants})


def antenna_models():
    array_model()
    mast_models()


if __name__ == "__main__":
    antenna_models()
