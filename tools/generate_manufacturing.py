"""Bake the synthesiser and induction furnace from native-pixel machining profiles."""
from itertools import product
from PIL import Image, ImageDraw
from math import cos, tau
from generate_assets import ASSETS, GRAPHITE_PANEL, GRAPHITE_RAIL, MODERN, ROOT, SHARED, model, ref, write_json


def box(cells, material, lo, hi):
    for cell in product(*(range(start, stop) for start, stop in zip(lo, hi))):
        if material:
            cells[cell] = material
        else:
            cells.pop(cell, None)


def service(c):
    # Both machines share a rear expansion bay and a separate surface-mounted network jack.
    box(c, "rail", (1, 0, 2), (15, 2, 15))
    box(c, "alloy", (1, 2, 11), (15, 15, 16))
    box(c, "steel", (5, 5, 15), (11, 11, 16))
    box(c, None, (6, 6, 15), (10, 10, 16))
    box(c, "dark", (6, 6, 14), (10, 10, 15))
    for x in (6, 8):
        box(c, "contact", (x, 6, 14), (x+1, 7, 15))


def synthesiser(active):
    c = {}
    service(c)
    box(c, "alloy", (1, 2, 1), (15, 13, 13))
    box(c, "rail", (2, 13, 2), (14, 14, 12))
    box(c, "dark", (2, 5, 1), (14, 12, 7))
    box(c, None, (3, 6, 1), (13, 11, 7))
    box(c, "steel", (3, 5, 2), (13, 6, 7))
    box(c, "rail", (3, 2, 0), (13, 4, 2))
    box(c, "indicator" if active else "lens", (4, 3, 0), (7, 4, 1))
    for x in (1, 14):
        for z in (5,7,9):
            box(c, "rail", (x,4,z), (x+1,7,z+1))
        box(c, "lens", (x, 9, 3), (x+1, 10, 11))
    return c


def furnace(active):
    c = {}
    service(c)
    box(c, "insulator", (2, 2, 2), (14, 14, 13))
    for z in (4, 7, 10):
        box(c, "coil", (1, 3, z), (15, 15, z+1))
        box(c, "insulator", (2, 4, z), (14, 14, z+1))
    for x in (1,14):
        box(c, "rail", (x,6,3), (x+1,8,12))
    box(c, "rail", (3, 14, 3), (13, 16, 12))
    box(c, "vent", (5, 15, 4), (11, 16, 11))
    box(c, "alloy", (2, 2, 1), (14, 14, 3))
    box(c, "steel", (3, 4, 1), (13, 12, 2))
    box(c, "hearth", (4, 5, 1), (12, 11, 7))
    box(c, None, (4, 5, 1), (12, 11, 6))
    box(c, "dark", (4, 3, 1), (11, 4, 2))
    for x in (5,7,9):
        box(c, "hot" if active else "coil", (x,3,1), (x+1,4,2))
    return c


def skin(cells):
    """Merge coplanar visible pixels. The generated model has no internal quads."""
    planes = {}
    for position, material in cells.items():
        for axis, names in enumerate((("west","east"), ("down","up"), ("north","south"))):
            for step, side in zip((-1,1), names):
                other = list(position)
                other[axis] += step
                if tuple(other) in cells:
                    continue
                offset = position[axis] + (step > 0)
                uv = tuple(position[i] for i in range(3) if i != axis)
                planes.setdefault((axis, offset, side, material), set()).add(uv)
    pieces = []
    for (axis, offset, side, material), pixels in sorted(planes.items()):
        while pixels:
            u,v = min(pixels)
            end, top = u+1, v+1
            while (end,v) in pixels:
                end += 1
            while all((i,top) in pixels for i in range(u,end)):
                top += 1
            pixels.difference_update(product(range(u,end),range(v,top)))
            lo,hi = [u,v], [end,top]
            lo.insert(axis,offset)
            hi.insert(axis,offset)
            face = {"texture":"#"+material}
            if offset in (0,16):
                face["cullface"] = side
            pieces.append({"from":lo,"to":hi,"faces":{side:face}})
    return pieces


PALETTES = {
    "alloy": (GRAPHITE_RAIL,"#494949",GRAPHITE_PANEL), "insulator": ("#625e57","#736e65","#504c49"),
    "coil": ("#ae6f4d","#cf926a","#795142"), "hearth": ("#322e2e","#413634","#272629"),
    "hot": ("#a95d37","#dc9351","#754430"), "field": ("#659a9c","#b8ded5","#4b737e"),
    "jack": ("#283237","#ba8867","#1e272b"), "vent": ("#344245","#586262","#202c31"),
}


def textures():
    for name,(base,light,shadow) in PALETTES.items():
        animated = name in ("hot","field")
        art = Image.new("RGB",(16,32 if animated else 16),base)
        for frame in range(2 if animated else 1):
            tile = Image.new("RGB",(16,16),base)
            pen = ImageDraw.Draw(tile)
            if name in ("coil","vent","hearth","hot"):
                for row in range(1,16,4):
                    pen.line((0,row,15,row),fill=shadow)
                    pen.line((2,row+1,13,row+1),fill=light if not frame else base)
            elif name == "jack":
                for x in (6,8):
                    pen.line((x,8,x,9),fill=light)
            else:
                for x,y in ((2,2),(9,4),(5,10),(13,12),(7,8)):
                    pen.line((x,y,x+1,y),fill=light if (y+frame)%3 else shadow)
            art.paste(tile,(0,16*frame))
        path = ASSETS/"textures/block"/("production_"+name+".png")
        art.save(path)
        if animated:
            write_json(path.with_suffix(".png.mcmeta"), {"animation":{"frametime":5}})


def furnace_heat_frame(frame, count):
    heat = (1 - cos(tau * frame / count)) / 2

    def warm(ember, peak, amount):
        return tuple(round(low + (high - low) * amount) for low, high in zip(ember, peak))

    surface = Image.new("RGB", (16, 16))
    ink = ImageDraw.Draw(surface)
    for y in range(16):
        for x in range(16):
            # The lower chamber and the area behind the coils catch the most heat.
            falloff = (1 - abs(x - 7.5) / 10) * (0.35 + y / 24)
            ink.point((x, y), fill=warm((56, 29, 27), (183, 59, 34), falloff * (0.45 + 0.55 * heat)))
    for row in (3, 7, 11):
        ink.line((1, row + 1, 14, row + 1), fill=warm((101, 37, 28), (184, 61, 31), heat))
        ink.line((1, row, 14, row), fill=warm((141, 49, 29), (237, 102, 44), heat))
        ink.line((2, row, 13, row), fill=warm((191, 73, 38), (255, 174, 85), heat))
    ink.line((3, 14, 12, 14), fill=warm((132, 48, 31), (242, 112, 50), heat))
    return surface


def chamber_textures():
    folder = ASSETS / "textures/block"
    for synth in (True, False):
        name = "synthesis" if synth else "induction"
        glass = Image.new("RGBA", (16,16), (30,76,79,59) if synth else (65,56,60,62))
        edge = ImageDraw.Draw(glass)
        stroke = (137,186,179,132) if synth else (195,185,158,117)
        edge.line((0,0,15,0),fill=(129,155,152,100))
        edge.line((0,1,0,15),fill=(126,151,147,78))
        edge.line((1,4,4,1), fill=stroke)
        edge.line((2,5,4,3), fill=stroke)
        edge.line((14,12,12,14), fill=stroke)
        glass.save(folder/(name+"_glass.png"))
        for active in (False,True):
            count = 24 if active else 1
            strip = Image.new("RGB", (16,16*count))
            for i in range(count):
                if active and not synth:
                    strip.paste(furnace_heat_frame(i, count), (0, 16 * i))
                    continue
                background = ("#254b50" if active else "#183338") if synth else "#372e2e"
                surface = Image.new("RGB", (16,16), background)
                ink = ImageDraw.Draw(surface)
                if synth:
                    for x in (2, 6, 10, 14):
                        ink.line((x,2,x,13), fill="#264145")
                    ink.rectangle((2,13,13,14), fill="#446560")
                    if active:
                        y = round(7.5-4.5*cos(tau*i/count))
                        ink.line((2,y+1,13,y+1),fill="#39726d")
                        ink.line((1,y,14,y),fill="#9ad7c2")
                        ink.point((1,y),fill="#a0d8c4")
                else:
                    for row in (3,7,11):
                        ink.rectangle((1,row,14,row+1), fill="#694636")
                        ink.line((2,row,13,row),fill="#78553d")
                strip.paste(surface,(0,i*16))
            path = folder/(name + ("_on" if active else "_off") + ".png")
            strip.save(path)
            if active:
                write_json(path.with_suffix(".png.mcmeta"),{"animation":{"frametime":3,"interpolate":True}})


def face_panel(lo, hi, side, key, light=0):
    part = {"from":lo, "to":hi, "faces":{side:{"texture":"#"+key,"uv":[0,0,16,16]}}}
    if light:
        part["light_emission"] = light
    return part


def machine_cable_arms():
    from generate_assets import element
    # Geometry in the cable cell. North is the direction from its core to the machine.
    # The four plug sections use the switch plug's sleeve, shell, latch and strain relief.
    pieces = [
        ([2.85,12.06,0],[4.15,12.94,.12],"sleeve"),
        ([2.98,12.15,.12],[4.02,12.85,.49],"shell"),
        ([3.22,12.04,.12],[3.78,12.18,.54],"latch"),
        ([3.22,12.27,.49],[3.78,12.73,.75],"sleeve"),
        # Approach the cable core from above, leaving the expansion bay's projection clear.
        ([3.26,12.26,.75],[3.74,12.74,7.75],"wire"),
        ([3.26,12.26,7.75],[7.74,12.74,8.23],"wire"),
        ([7.26,11,7.75],[7.74,12.26,8.23],"wire"),
    ]
    materials = {"wire":ref("production_lead"),"sleeve":ref("chassis_dark"),
                 "shell":ref("chassis_steel"),"latch":ref("chassis_contact"),"particle":ref("network_cable")}
    Image.new("RGB",(16,16),"#b57f50").save(ASSETS/"textures/block/production_lead.png")
    for turns,side in enumerate(("north","east","south","west")):
        parts = []
        for lo,hi,key in pieces:
            for _ in range(turns):
                lo, hi = [16-hi[2],lo[1],lo[0]], [16-lo[2],hi[1],hi[0]]
            parts.append(element(lo,hi,key))
        model("machine_lead_"+side,{"parent":"minecraft:block/block","textures":materials,"elements":parts})


def production_models():
    textures()
    chamber_textures()
    machine_cable_arms()
    mats = {k:ref("production_"+k) for k in PALETTES}
    mats.update({k:ref("chassis_"+v) for k,v in {
        "rail":"rail","dark":"dark","steel":"steel","lens":"light",
        "indicator":"light","contact":"contact","particle":"rail"}.items()})
    for name, machine in (("material_synthesiser",synthesiser),("induction_furnace",furnace)):
        variants = []
        for active in (False,True):
            id_ = name + ("_lit" if active else "")
            elements = skin(machine(active))
            synth = machine == synthesiser
            x,y,top,z = (3,6,11,7) if synth else (4,5,11,6)
            finish = "synthesis" if synth else "induction"
            elements.extend([
                face_panel([x,y,z-.015],[16-x,top,z-.015], "north","chamber",5 if active else 0),
                face_panel([2.25,11.25,16.015],[4.75,13.75,16.015], "south","network")
            ])
            finishes = {**mats,"glass":ref(finish+"_glass"),"network":ref("switch_jack"),
                        "chamber":ref(finish+("_on" if active else "_off")),
                        "lens":ref("chassis_tube")}
            if not synth:
                finishes["power"] = ref("power_jack")
                elements.insert(0, face_panel([11.25,11.25,16.015], [13.75,13.75,16.015], "south", "power"))
            model(id_,{"parent":"minecraft:block/block","ambientocclusion":False,
                       "render_type":"minecraft:cutout","textures":finishes,"elements":elements})
            for rotation,facing in enumerate(("north","east","south","west")):
                facing_model = {"model":ref(id_), **({"y":90*rotation} if rotation else {})}
                variants.append({"when":{"facing":facing,"lit":str(active).lower()},"apply":facing_model})
            if not active:
                glass = face_panel([x,y,1.06],[16-x,top,1.06],"north","glass")
                glazing = {"parent":"minecraft:block/block","render_type":"minecraft:translucent",
                           "textures":{"glass":finishes["glass"],"particle":mats["particle"]},"elements":[glass]}
                model(name+"_window",glazing)
                model(name+"_inventory",{"parent":ref(id_),"render_type":"minecraft:translucent","elements":elements+[glass]})
        for rotation,facing in enumerate(("north","east","south","west")):
            variants.append({"when":{"facing":facing},"apply":{"model":ref(name+"_window"),"y":90*rotation}})
        write_json(ASSETS/"blockstates"/(name+".json"), {"multipart":variants})
        write_json(ASSETS/"models/item"/(name+".json"),{"parent":ref(name+"_inventory")})
        write_json(MODERN/"items"/(name+".json"),{"model":{"type":"minecraft:model","model":"mainframe:item/"+name}})
        write_json(SHARED/"data/mainframe/loot_table/blocks"/(name+".json"),{
            "type":"minecraft:block","pools":[{"rolls":1,"conditions":[{"condition":"minecraft:survives_explosion"}],
            "entries":[{"type":"minecraft:item","name":"mainframe:"+name}]}]})
        ingredients = {"I":"minecraft:iron_ingot","C":"minecraft:copper_ingot",
                       "R":"minecraft:repeater","M":"minecraft:quartz" if machine==synthesiser else "minecraft:furnace"}
        for version in ("1.21.1","26.1.2"):
            keys = {k:{"item":v} if version=="1.21.1" else v for k,v in ingredients.items()}
            write_json(ROOT/"platform"/version/"src/main/resources/data/mainframe/recipe"/(name+".json"),
                       {"type":"minecraft:crafting_shaped","category":"redstone","pattern":["ICI","CMC","IRI"],
                        "key":keys,"result":{"id":"mainframe:"+name,"count":1}})


if __name__ == "__main__":
    production_models()
