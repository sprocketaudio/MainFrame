"""Generate the Press and Laser visual resources and rotated shape source boxes."""
from PIL import Image, ImageDraw

from generate_assets import ASSETS, MODERN, ROOT, blockbench_model, element, ref, write_json
from generate_item_sprites import generate as item_sprites

TEXTURES = ASSETS / "textures/block"
MACHINES = ("industrial_press", "laser_fabricator")


def panel(base, light, shadow):
    image = Image.new("RGB", (16, 16), base)
    draw = ImageDraw.Draw(image)
    draw.line([(0, 14), (0, 0), (14, 0)], light)
    draw.line([(1, 15), (15, 15), (15, 1)], shadow)
    return image


def textures():
    bed = panel("#292929", "#567180", "#252525")
    draw = ImageDraw.Draw(bed)
    draw.rectangle((2, 2, 13, 13), outline="#494949")
    draw.line((3, 11, 12, 11), "#383838")
    bed.save(TEXTURES / "fabrication_bed.png")
    animation = Image.new("RGB", (16, 16*12))
    for frame in range(12):
        image = bed.copy()
        draw = ImageDraw.Draw(image)
        draw.line((3, 2+frame, 12, 2+frame), "#68a0a7")
        animation.paste(image, (0, 16*frame))
    animation.save(TEXTURES / "fabrication_bed_lit.png")
    write_json(TEXTURES / "fabrication_bed_lit.png.mcmeta", {"animation": {"frametime": 2}})
    for name,color in (("idle","#567180"),("lit","#70a8af")):
        image = panel("#292929", "#6d6d6d", "#252525")
        draw = ImageDraw.Draw(image)
        draw.rectangle((3, 5, 12, 10), fill=color)
        image.save(TEXTURES / f"fabrication_indicator_{name}.png")
    item_sprites({"circuit_board"})


def body(name, active):
    if name=="industrial_press":
        return [
            ([1,0,1],[15,3,16],"frame"), ([3,3,2],[13,4,12],"steel"),
            ([2,3,12],[14,14,16],"frame"), ([3,14,3],[13,16,16],"rail"),
            ([6,9 if active else 11,5],[10,14,9],"steel"),
            ([5,8 if active else 10,4],[11,9 if active else 11,10],"steel"),
            ([2,8,11],[4,11,12],"copper"), ([12,8,11],[14,11,12],"copper"),
            ([10,14.5,2.9],[12.5,15.5,3],"indicator"),
        ]
    return [
        ([0,0,1],[16,2,16],"frame"), ([2,2,2],[14,3,12],"dark"),
        ([1,2,2],[2,4,13],"rail"), ([14,2,2],[15,4,13],"rail"),
        ([2,2,13],[14,14,16],"frame"),
        ([3,14,6],[13,15,16],"rail"), ([3,11,4],[13,14,8],"frame"),
        ([6,9,5],[10,11,7],"steel"), ([7,8.75,5.5],[9,9,6.5],"indicator"),
    ]


def generate():
    textures()
    shapes = {}
    for name in MACHINES:
        variants = {}
        shapes[name] = [lo+hi for active in (False,True) for lo,hi,_ in body(name,active)]
        for active in (False,True):
            suffix = "_lit" if active else ""
            model = name+suffix
            maps = dict(particle=ref("chassis_dark"),frame=ref("chassis_dark"),rail=ref("chassis_rail"),
                        steel=ref("chassis_steel"),copper=ref("chassis_contact"),dark=ref("chassis_dark"),
                        indicator=ref("fabrication_indicator_lit" if active else "fabrication_indicator_idle"),
                        network=ref("switch_jack"),bed=ref("fabrication_bed"+suffix))
            parts = [element(lo,hi,material) for lo,hi,material in body(name,active)]
            if name=="laser_fabricator":
                parts.append({"from":[2,3.015,2],"to":[14,3.015,12],
                              "faces":{"up":{"texture":"#bed","uv":[0,0,16,16]}}})
            parts.append({"from":[2.25,11.25,16.015],"to":[4.75,13.75,16.015],
                          "faces":{"south":{"texture":"#network","uv":[0,0,16,16]}}})
            write_json(ASSETS/"models/block"/f"{model}.json",
                       {"parent":"minecraft:block/block","textures":maps,"elements":parts})
            for i,facing in enumerate(("north","east","south","west")):
                variants[f"facing={facing},lit={str(active).lower()}"]={"model":ref(model),"y":90*i}
            if not active:
                write_json(ROOT/"model-source"/f"{name}.bbmodel",blockbench_model(name,maps,parts))
        write_json(ASSETS/"blockstates"/f"{name}.json",{"variants":variants})
        write_json(ASSETS/"models/item"/f"{name}.json",{"parent":ref(name)})
        write_json(MODERN/"items"/f"{name}.json",{"model":{"type":"minecraft:model","model":f"mainframe:item/{name}"}})
    write_json(ASSETS/"construction/fabrication_shapes.json",shapes)
    preview()


def preview():
    image=Image.new("RGB",(720,322),"#20272c")
    draw=ImageDraw.Draw(image)
    colours={"frame":"#454545","rail":"#494949","dark":"#292929",
             "steel":"#797979","copper":"#ae6f4d","indicator":"#70a8af"}
    for machine,name in enumerate(MACHINES):
        for active in (False,True):
            origin=(95+machine*360+active*166,133)
            def project(point):
                x,y,z=point
                return origin[0]+5*(x+z-16),origin[1]+2*(x-z)-5*y
            parts=sorted(body(name,active),key=lambda box: sum(box[0][::2])*0.5-box[0][1])
            for (x,y,z),(X,Y,Z),material in reversed(parts):
                tone=colours[material]
                for face in (
                    [(x,y,z),(x,y,Z),(x,Y,Z),(x,Y,z)],
                    [(x,y,z),(X,y,z),(X,Y,z),(x,Y,z)],
                    [(x,Y,z),(X,Y,z),(X,Y,Z),(x,Y,Z)],
                ):
                    draw.polygon([project(vertex) for vertex in face],fill=tone,outline="#252525")
            draw.text((origin[0]-63,168),name.replace("_"," ").title(),fill="#d4dacf")
            draw.text((origin[0]-22,185),"Working" if active else "Idle",fill="#a3b0ac")
    for i,(sprite,label) in enumerate((("circuit_board","Electronic Substrate"),
                                       ("silicon_wafer","Logic Wafer"),("integrated_circuit","Integrated Circuit"))):
        with Image.open(ASSETS/"textures/item"/f"{sprite}.png") as source:
            icon=source.convert("RGBA").resize((64,64),Image.Resampling.NEAREST)
        image.paste(icon,(76+240*i,218),icon)
        draw.text((64+240*i,292),label,fill="#d4dacf")
    output=ROOT/".local-build/fabrication-preview.png"
    output.parent.mkdir(exist_ok=True)
    image.save(output)


if __name__ == "__main__":
    generate()
