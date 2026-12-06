"""Generate extractor art, models and extraction data."""
import json
from PIL import Image, ImageDraw
from generate_assets import ASSETS, MODERN, ROOT, SHARED, element, ref, write_json

NAME="mineral_extractor"
for finish, light in (("idle","#639499"),("active","#9be4d7"),("ribs","#70929b")):
    image=Image.new("RGB",(16,16),"#263641")
    draw=ImageDraw.Draw(image)
    for x in (2,5,8,11):
        draw.rectangle((x,2,x+1,13),fill="#426169")
        draw.line((x,4,x,10),fill=light)
    image.save(ASSETS/"textures/block"/f"extractor_{finish}.png")

def renamed(path):
    return json.loads(path.read_text().replace("induction_furnace",NAME))

models=ASSETS/"models/block"
for suffix in ("","_lit","_inventory","_window"):
    model=renamed(models/f"induction_furnace{suffix}.json")
    tex=model.get("textures",{})
    if "coil" in tex:
        tex["coil"]=ref("extractor_ribs")
        tex["chamber"]=ref("extractor_active" if suffix=="_lit" else "extractor_idle")
    if suffix!="_window":
        for x in (2.25,12.25):
            model["elements"].append(element([x,4,.35],[x+1.5,12,1],"steel"))
            model["elements"].append(element([x,7,.15],[x+1.5,9,.35],"coil"))
    write_json(models/f"{NAME}{suffix}.json",model)
for rel in ("blockstates","models/item"):
    write_json(ASSETS/rel/f"{NAME}.json",renamed(ASSETS/rel/"induction_furnace.json"))
write_json(MODERN/"items"/f"{NAME}.json",renamed(MODERN/"items/induction_furnace.json"))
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
