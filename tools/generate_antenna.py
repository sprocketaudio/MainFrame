"""Bake the radio receiver, mast sections and their mounting hardware."""
from PIL import Image, ImageDraw

from generate_assets import ASSETS, ROOT, blockbench_model, model, ref, write_json
from generate_peripherals import Panel, surface


def receiver():
    panel = Panel()
    panel.rect((2, 2, 13, 13), 1.75, "#354951")
    # A graduated tuning scale behind a raised bezel, with a fixed dial pointer.
    panel.rect((3, 3, 12, 5), .75, "#7d7d7d")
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
            panel.rect((x, y, x+1, y+1), 1, "#797979")
            panel.draw.point((x, y), fill="#929292")
    panel.rect((5, 4, 10, 11), .65, "#858585")
    panel.rect((4, 5, 11, 10), .65, "#858585")
    panel.rect((5, 5, 10, 10), 0, "#666666")
    panel.rect((6, 6, 9, 9), .5, "#b7beb3")
    panel.rect((7, 7, 8, 8), 0, "#595959")
    return panel


def export(name, materials, parts, editable=False, cutout=False):
    model(name, {"parent": "minecraft:block/block", "ambientocclusion": False,
                 **({"render_type":"minecraft:cutout"} if cutout else {}),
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
        ("#464646", "#727272", "#5f5f5f", "#474747"),  # steel casting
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
    quantum_model()


def quantum_model():
    from math import cos, sqrt, tau

    folder = ASSETS / "textures/block"
    # Four stock finishes: graphite, brushed neutral metal, ceramic and emitter.
    stock = Image.new("RGB", (16, 16))
    ink = ImageDraw.Draw(stock)
    finishes = [
        ("#333335", "#49494b", "#414143", "#363638"),
        ("#565658", "#808082", "#6c6c6e", "#59595b"),
        ("#172326", "#344547", "#283538", "#1d292d"),
        ("#204240", "#58968a", "#396a63", "#284c49"),
    ]
    for i, finish in enumerate(finishes):
        for j, colour in enumerate(finish):
            ink.line((4*i+j, 0, 4*i+j, 15), fill=colour)
    stock.save(folder / "quantum_antenna.png")

    gem = Image.new("RGB", (16, 16), "#285653")
    ink = ImageDraw.Draw(gem)
    ink.polygon([(0,0),(6,0),(3,10),(0,14)],fill="#193a3e")
    ink.polygon([(6,0),(13,0),(10,5),(7,9),(3,10)],fill="#3c786f")
    ink.polygon([(13,0),(15,0),(15,12),(10,15),(7,9),(10,5)],fill="#20454a")
    ink.polygon([(0,14),(3,10),(7,9),(10,15),(0,15)],fill="#31605e")
    ink.polygon([(9,2),(10,4),(8,8),(5,11),(6,8),(7,4)],fill="#5faaa0")
    ink.line([(9,3),(8,5),(7,7),(6,8)],fill="#9bd2bc")
    ink.line([(2,11),(4,10),(5,10)],fill="#71ada1")
    ink.point((11,2),fill="#9cc9bb")
    gem.save(folder / "quantum_crystal.png")
    tip = gem.convert("RGBA").resize((32,32), Image.Resampling.NEAREST)
    for y in range(32):
        for x in range(32):
            if abs(x-15.5) > (y+1)/2:
                tip.putpixel((x,y), (0,0,0,0))
    tip.save(folder / "quantum_crystal_tip.png")
    frames = Image.new("RGB", (16, 16*12))
    for i in range(12):
        frame = gem.copy()
        glow = (1+cos(tau*i/12))/2
        for y in range(16):
            for x in range(16):
                r, g, b = gem.getpixel((x, y))
                if g>=120:
                    frame.putpixel((x,y),(r+int(8*glow),g+int(15*glow),b+int(12*glow)))
        frames.paste(frame, (0, 16*i))
    frames.save(folder / "quantum_crystal_active.png")
    write_json(folder / "quantum_crystal_active.png.mcmeta", {"animation": {"frametime": 8, "interpolate": True}})

    metal = {"stock": ref("quantum_antenna"), "particle": ref("chassis_rail")}
    body = []
    def beam(lo, hi, finish=0, omit=()):
        body.append(bar(lo, hi, finish, omit))

    # An open gimbal. The upper yoke and lower yoke run on perpendicular axes.
    for start in (2.5, 12):
        beam([2.5,7.25,start], [13.5,8.75,start+1.5])
        beam([start,7.25,4], [start+1.5,8.75,12], 0, ("north","south"))
    beam([2.75,13.25,7], [13.25,14.5,9], 1)
    beam([7,1.5,2.75], [9,2.75,13.25], 1)
    for start in (3, 11.75):
        beam([start,8.75,7.25], [start+1.25,13.25,8.75], 1, ("up","down"))
        beam([7.25,2.75,start], [8.75,7.25,start+1.25], 1, ("up","down"))
    for low, high, finish in ((14.5,15,0), (12.5,13.25,2), (12,12.5,3),
                              (1,1.5,0), (2.75,3.5,2), (3.5,4,3)):
        beam([7,low,7], [9,high,9], finish)
    # Each face has a socket where the matching mast or receiver can seat.
    for start in (2,13.5):
        beam([6.75,7,start], [9.25,9,start+.5], 2)
        beam([start,7,6.75], [start+.5,9,9.25], 2)

    def electronics(active):
        panel = Image.new("RGB", (16,16), "#2c393e")
        pen = ImageDraw.Draw(panel)
        pen.rectangle((0,0,15,15),outline="#647175")
        pen.rectangle((2,2,13,13),fill="#1b262a",outline="#414e50")
        pen.rectangle((5,4,10,11),fill="#283b3d",outline="#567b75")
        pen.line((3,5,4,5,4,3,8,3),fill="#747466")
        pen.line((12,10,11,10,11,12,7,12),fill="#747466")
        pen.rectangle((7,6,8,9),fill="#86b9aa" if active else "#344f4d")
        for x,y in ((1,1),(14,1),(1,14),(14,14)):
            pen.point((x,y),fill="#818b88")
        return panel

    for active in (False,True):
        electronics(active).save(folder / ("quantum_emitter_active.png" if active else "quantum_emitter.png"))

    def surface(lo, hi, face, material, light=0):
        return {"from":lo,"to":hi,"shade":not light,"light_emission":light,
                "faces":{face:{"texture":"#"+material,"uv":[0,0,16,16]}}}

    near, far = 1.99, 14.01
    body.extend([surface([6.75,7,near],[9.25,9,near],"north","panel"),
                 surface([6.75,7,far],[9.25,9,far],"south","panel"),
                 surface([near,7,6.75],[near,9,9.25],"west","panel"),
                 surface([far,7,6.75],[far,9,9.25],"east","panel")])

    def emitter(material, light=0):
        return [surface([7,4.01,7],[9,4.01,9],"up",material,light),
                surface([7,11.99,7],[9,11.99,9],"down",material,light)]

    faces = ("north","east","south","west")
    radius = 2.2
    crystal = [{"from":[8-radius,6.65,8-radius], "to":[8+radius,9.35,8+radius],
                "faces":{f:{"texture":"#gem","uv":[0,0,16,16]} for f in faces}}]
    # Four triangular faces slope inwards from each shoulder to a single point.
    for face, axis, sign in (("north",2,-1),("south",2,1),("west",0,-1),("east",0,1)):
        for direction, hinge in ((1,9.35),(-1,6.65)):
            free = hinge + direction*radius*sqrt(2)
            lo, hi = [8-radius,min(hinge,free),8-radius], [8+radius,max(hinge,free),8+radius]
            pivot = [8,hinge,8]
            pivot[axis] = lo[axis] = hi[axis] = 8+sign*radius
            crystal.append({"from":lo,"to":hi,
                            "rotation":{"origin":pivot,"axis":"x" if axis==2 else "z",
                                        "angle":45*direction*sign*(-1 if axis==2 else 1)},
                            "faces":{face:{"texture":"#tip","uv":[0,0,16,16] if direction==1 else [0,16,16,0]}}})
    gem_material = {"particle":ref("quantum_crystal"), "gem":ref("quantum_crystal"), "tip":ref("quantum_crystal_tip")}
    export("quantum_crystal", gem_material, crystal, cutout=True)
    active = {**gem_material,"gem":ref("quantum_crystal_active")}
    export("quantum_crystal_active", active,
           [{**face,"shade":False,"light_emission":15} for face in crystal], cutout=True)
    metal["panel"] = ref("quantum_emitter")
    export("quantum_antenna_frame", metal, body)
    export("quantum_emitters_idle", {"emitter":ref("quantum_emitter")}, emitter("emitter"))
    export("quantum_emitters_active", {"emitter":ref("quantum_emitter_active")}, emitter("emitter",12))
    export("quantum_antenna", {**gem_material,**metal}, body+emitter("panel")+crystal, editable=True, cutout=True)
    # These connections match the centre line and cross-section of ordinary mast parts.
    export("quantum_antenna_arm", metal, [bar([7.25,7.375,0], [8.75,8.625,2], 1, ("north","south"))])
    export("quantum_antenna_end", metal, [bar([7,15,7], [9,16,9], 1, ("up","down"))])
    variants = [{"apply":{"model":ref("quantum_antenna_frame")}},
                {"when":{"lit":"false"}, "apply":{"model":ref("quantum_crystal")}},
                {"when":{"lit":"false"}, "apply":{"model":ref("quantum_emitters_idle")}},
                {"when":{"lit":"true"}, "apply":{"model":ref("quantum_emitters_active")}}]
    for face, angle in (("down",180), ("up",0)):
        variants.append({"when":{face:"true"}, "apply":{"model":ref("quantum_antenna_end"), "x":angle}})
    for i, face in enumerate(("north","east","south","west")):
        variants.append({"when":{face:"true"}, "apply":{"model":ref("quantum_antenna_arm"), "y":i*90}})
    write_json(ASSETS / "blockstates/quantum_antenna.json", {"multipart":variants})


if __name__ == "__main__":
    antenna_models()
