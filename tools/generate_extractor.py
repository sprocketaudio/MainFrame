"""Bake the Mineral Extractor's native-pixel separation press, model and extraction data."""
import json
import sys
from PIL import Image, ImageDraw
from generate_assets import ASSETS, ROOT, SHARED, blockbench_model, element, ref, write_json

NAME = "mineral_extractor"
TEXTURES = ASSETS / "textures/block"

# Neutral shades from production_alloy and the chassis rail, dark and steel textures.
CASING, CASING_EDGE, CASING_SHADE = "#454545", "#494949", "#383838"
RECESS, RECESS_EDGE, RECESS_SHADE = "#292929", "#2d2d2d", "#252525"
STEEL, STEEL_EDGE, STEEL_SHADE = "#797979", "#858585", "#6d6d6d"


def panel(base, light, shadow):
    image = Image.new("RGB", (16,16), base)
    draw = ImageDraw.Draw(image)
    draw.line([(0,14),(0,0),(14,0)],fill=light)
    draw.line([(1,15),(15,15),(15,1)],fill=shadow)
    return image,draw


def bake_visuals():
    shell, draw = panel(CASING,CASING_EDGE,CASING_SHADE)
    draw.rectangle((2,3,13,12),fill=RECESS,outline=RECESS_SHADE)
    draw.line((3,12,12,12),fill=CASING_EDGE)
    for point in [(2,2),(13,2),(2,13),(13,13)]:
        draw.point(point,fill=STEEL_EDGE)
    shell.save(TEXTURES / "extractor_shell.png")

    rail, draw = panel(CASING,STEEL_SHADE,RECESS_SHADE)
    draw.rectangle((2,2,13,13),fill=RECESS)
    for x in (4,7,10):
        draw.rectangle((x,4,x+1,11),fill=RECESS_SHADE)
        draw.line((x,4,x,10),fill="#567180")
    draw.line((3,12,12,12),fill=STEEL_SHADE)
    rail.save(TEXTURES / "extractor_ribs.png")

    deck, draw = panel(CASING,STEEL,RECESS_SHADE)
    draw.rectangle((2,2,13,13),fill=RECESS,outline=CASING_SHADE)
    for x,y,dx,dy in [(3,3,1,1),(12,3,-1,1),(3,12,1,-1),(12,12,-1,-1)]:
        draw.line([(x+dx*3,y),(x,y),(x,y+dy*3)],fill="#68a0a7")
    for z in (6,9):
        draw.line((5,z,10,z),fill=CASING)
    deck.save(TEXTURES / "extractor_deck.png")

    shutter, draw = panel(RECESS,CASING_EDGE,RECESS_SHADE)
    for x in range(3,14,3):
        draw.line((x,4,x,11),fill=CASING_SHADE)
    draw.line((3,12,12,12),fill=CASING_EDGE)
    shutter.save(TEXTURES / "extractor_shutter.png")

    cap, draw = panel(CASING,STEEL_SHADE,RECESS_SHADE)
    draw.rectangle((3,3,12,12),fill=RECESS,outline=CASING_EDGE)
    draw.line((4,6,11,6),fill=CASING_SHADE)
    draw.line((4,9,11,9),fill=CASING_SHADE)
    for point in ((2,2),(13,2),(2,13),(13,13)):
        draw.point(point,fill=STEEL_EDGE)
    cap.save(TEXTURES / "extractor_cap.png")

    fascia, draw = panel(CASING,STEEL_SHADE,RECESS_SHADE)
    draw.line((3,8,12,8),fill=RECESS_SHADE,width=2)
    draw.line((3,7,5,7),fill="#70a8af")
    draw.line((10,7,12,7),fill="#70a8af")
    fascia.save(TEXTURES / "extractor_trim.png")

    # Front faces and upper faces use the same timing so the jaws read as solid parts.
    travel=(0,1,2,2,1,0,0)
    for top in (False,True):
        name="extractor_jaw_top" if top else "extractor_jaws"
        strip=Image.new("RGBA",(16,16*len(travel)))
        for frame,stroke in enumerate(travel):
            jaw=Image.new("RGBA",(16,16))
            pen=ImageDraw.Draw(jaw)
            for mirrored in (False,True):
                def rect(x0,y0,x1,y1,colour):
                    if mirrored:
                        x0,x1=15-x1,15-x0
                    pen.rectangle((x0,y0,x1,y1),fill=colour)

                nose=4+stroke
                if top:
                    rect(0,4,nose-1,11,"#40525f")
                    rect(nose,4,nose,11,"#6e8591")
                    rect(0,4,nose-1,4,"#71828c")
                    rect(0,11,nose-1,11,"#25333f")
                    rect(nose-1,6,nose-1,9,"#67949f")
                else:
                    rect(0,4,nose-2,11,"#35444e")
                    rect(0,4,nose-2,4,"#73818b")
                    rect(0,11,nose-2,11,"#1b2831")
                    rect(nose-1,3,nose,12,"#647784")
                    rect(nose-1,3,nose,3,"#8d9ba3")
                    rect(nose-1,12,nose,12,"#33434e")
                    for y in (5,8,11):
                        rect(nose,y,nose+1,y,"#90a5af")
                    rect(1,6,max(1,nose-2),6,"#60909a")
            if frame==0:
                jaw.save(TEXTURES / f"{name}.png")
            strip.paste(jaw,(0,16*frame))
        strip.save(TEXTURES / f"{name}_active.png")
        write_json(TEXTURES / f"{name}_active.png.mcmeta",
                   {"animation":{"frametime":2,"frames":[0,1,2,3,4,5,{"index":6,"time":5}]}})

    textures={key:ref("extractor_"+key) for key in ("shell","ribs","deck","shutter","cap","trim","jaws","jaw_top")}
    textures.update(particle=textures["shell"],network=ref("switch_jack"),power=ref("power_jack"))
    parts=[
        element([0,0,0],[16,2.5,16],"shell",{"up":"deck"}),
        element([0,2.5,11],[16,14,16],"shell",{"north":"shutter"}),
        # Stop the outer side panels at the rear casing seam so they share only an edge.
        element([0,2.5,2],[4,15,11],"ribs",{"north":"shell","up":"cap"}),
        element([12,2.5,2],[16,15,11],"ribs",{"north":"shell","up":"cap"}),
        element([.5,15,4],[3.5,16,11],"cap"),
        element([12.5,15,4],[15.5,16,11],"cap"),
        element([4,12,3],[12,14,11],"shell",{"up":"cap"}),
        element([5,14,6],[11,15,12],"cap"),
        # Material leaves through a recessed, ribbed chute below the jaws.
        element([3,2.5,1],[5,5,11],"shell"),
        element([11,2.5,1],[13,5,11],"shell"),
        element([5,2.5,5],[11,3.5,11],"ribs",{"up":"deck"}),
        element([5,2.5,1],[11,3,5],"shell",{"up":"deck"}),
    ]

    def surface(start,end,direction,texture):
        return {"from":start,"to":end,"faces":{direction:{"texture":"#"+texture,"uv":[0,0,16,16]}}}

    parts.extend([
        surface([4.5,12.4,2.99],[11.5,13.65,2.99],"north","trim"),
        surface([4,4.5,5.75],[12,11.5,5.75],"north","jaws"),
        surface([4,10.19,5.75],[12,10.19,9.75],"up","jaw_top"),
        surface([11.25,11.25,16.015],[13.75,13.75,16.015],"south","power"),
        surface([2.25,11.25,16.015],[4.75,13.75,16.015],"south","network"),
    ])
    models=ASSETS/"models/block"
    write_json(models/f"{NAME}.json",{"parent":"minecraft:block/block","render_type":"minecraft:cutout",
                                       "textures":textures,"elements":parts})
    write_json(models/f"{NAME}_lit.json",{"parent":"mainframe:block/"+NAME,
               "textures":{key:ref("extractor_"+key+"_active") for key in ("jaws","jaw_top")}})
    write_json(ROOT/"model-source"/f"{NAME}.bbmodel",blockbench_model(NAME,textures,parts))
    variants={}
    for index,face in enumerate(("north","east","south","west")):
        for lit in (False,True):
            choice={"model":"mainframe:block/"+NAME+("_lit" if lit else "")}
            if index:
                choice["y"]=index*90
            variants[f"facing={face},lit={str(lit).lower()}"]=choice
    write_json(ASSETS/"blockstates"/f"{NAME}.json",{"variants":variants})
    write_json(ASSETS/"models/item"/f"{NAME}.json",{"parent":"mainframe:block/"+NAME})


bake_visuals()
if sys.argv[1:] == ["--visuals-only"]:
    sys.exit()


def renamed(path):
    return json.loads(path.read_text().replace("induction_furnace",NAME))


loot=SHARED/"data/mainframe/loot_table/blocks"
write_json(loot/f"{NAME}.json",renamed(loot/"induction_furnace.json"))
for version in ("1.21.1","26.1.2"):
    path=ROOT/f"platform/{version}/src/main/resources/data/mainframe/recipe"
    recipe=renamed(path/"induction_furnace.json")
    recipe["key"]["M"]={"item":"minecraft:piston"} if version=="1.21.1" else "minecraft:piston"
    write_json(path/f"{NAME}.json",recipe)

ores=[]
single_drop_batches=((2,3),(4,9),(2,6))
for name, output, batches in (
    ("coal","coal",single_drop_batches),
    ("diamond","diamond",single_drop_batches),
    ("emerald","emerald",single_drop_batches),
    ("nether_quartz","quartz",single_drop_batches),
    ("redstone","redstone",((1,4),(1,6),(1,8))),
    ("lapis","lapis_lazuli",((1,10),(1,15),(1,20))),
):
    variants=("",) if name=="nether_quartz" else ("","deepslate_")
    for prefix in variants:
        ore=f"{prefix}{name}_ore"
        ores.append(f"minecraft:{ore}")
        stages={
            stage:{"inputs":inputs,"outputs":outputs,"reagent":int(stage=="assisted"),"work":inputs*work}
            for (stage,work),(inputs,outputs) in zip((("base",200),("precision",400),("assisted",800)),batches)
        }
        write_json(SHARED/f"data/mainframe/mineral_extraction/{ore}.json",{
            "input":ores[-1],"output":f"minecraft:{output}","reagent":"mainframe:cinder_salts",
            **stages,
        })
write_json(SHARED/"data/mainframe/tags/item/extractable_mineral_ores.json",{"values":ores})
