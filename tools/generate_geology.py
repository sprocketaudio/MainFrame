"""Generate the MainFrame geology assets and data, or verify them with --check."""
import json
import random
import sys
from io import BytesIO
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
SHARED = "common/src/main/resources"
MODERN = "platform/26.1.2/src/main/resources"
CHECK = "--check" in sys.argv
files = {}


def data(path, value):
    files[path] = (json.dumps(value, indent=2) + "\n").encode()


def png(path, image):
    stream = BytesIO()
    image.save(stream, format="PNG")
    files[path] = stream.getvalue()


def stone(base, seed):
    randomizer = random.Random(seed)
    image = Image.new("RGB", (16, 16))
    for y in range(16):
        for x in range(16):
            shade = randomizer.choice((-13,-7,-3,0,0,4,8,12))
            image.putpixel((x,y), tuple(c+shade for c in base))
    return image


materials = [
    ("palestone","mineral_flux","Palestone","Mineral Flux",(167,170,151),("#7a897e","#aab6a3","#e0e0b7"),False),
    ("silverspar_deposit","silverspar","Silverspar Deposit","Silverspar",(167,170,151),("#536870","#9bc0c5","#d6edf0"),True),
    ("cinderstone","cinder_salts","Cinderstone","Cinder Salts",(65,47,49),("#58302c","#ab5536","#e99855"),False),
    ("cinderglass_deposit","cinderglass","Cinderglass Deposit","Cinderglass",(65,47,49),("#502648","#bd6643","#ffbd62"),True),
]
lang = {}
for index, (block,item,block_name,item_name,base,colors,rare) in enumerate(materials):
    asset = f"{SHARED}/assets/mainframe"
    image = stone(base,index//2)
    draw = ImageDraw.Draw(image)
    if index < 2:
        for y in (3,10,14):
            draw.line([(0,y),(4,y-1),(8,y-1),(12,y+1),(15,y)], fill="#90988b", width=1)
    else:
        for x,y in ((2,2),(9,5),(3,11),(12,13)):
            draw.polygon([(x-2,y),(x,y-1),(x+3,y),(x+1,y+2)], fill="#493639")
    if rare:
        for x,y in ((4,5),(11,10),(5,13)):
            draw.polygon([(x-2,y+2),(x-1,y-2),(x+1,y-3),(x+2,y),(x,y+2)],fill=colors[0])
            draw.line([(x-1,y+1),(x,y-2),(x+1,y-2)],fill=colors[1],width=2)
            draw.point((x,y-2),fill=colors[2])
    png(f"{asset}/textures/block/{block}.png",image)
    sprite = Image.new("RGBA",(16,16))
    draw = ImageDraw.Draw(sprite)
    points = [(2,11),(4,8),(6,7),(8,3),(11,4),(13,7),(12,11),(9,13),(4,13)]
    draw.polygon(points,fill=colors[0])
    draw.polygon([(4,10),(7,8),(8,4),(11,5),(12,7),(9,11),(6,12)],fill=colors[1])
    draw.line([(5,9),(7,8),(8,5),(10,5)],fill=colors[2],width=1)
    if not rare:
        draw.rectangle((2,12,3,13),fill=colors[1])
        draw.point((13,11),fill=colors[2])
    png(f"{asset}/textures/item/{item}.png",sprite)
    data(f"{asset}/blockstates/{block}.json",{"variants":{"":{"model":f"mainframe:block/{block}"}}})
    data(f"{asset}/models/block/{block}.json",{"parent":"minecraft:block/cube_all","textures":{"all":f"mainframe:block/{block}"}})
    data(f"{asset}/models/item/{block}.json",{"parent":f"mainframe:block/{block}"})
    data(f"{asset}/models/item/{item}.json",{"parent":"minecraft:item/generated","textures":{"layer0":f"mainframe:item/{item}"}})
    for name in (block,item):
        data(f"{MODERN}/assets/mainframe/items/{name}.json",{"model":{"type":"minecraft:model","model":f"mainframe:item/{name}"}})
    lang[f"block.mainframe.{block}"] = block_name
    lang[f"item.mainframe.{item}"] = item_name
    silk = {"condition":"minecraft:match_tool","predicate":{"predicates":{"minecraft:enchantments":[{"enchantments":"minecraft:silk_touch","levels":{"min":1}}]}}}
    drops = {
        "type":"minecraft:item","name":f"mainframe:{item}","functions":[
            {"function":"minecraft:apply_bonus","enchantment":"minecraft:fortune","formula":"minecraft:ore_drops"} if rare
            else {"function":"minecraft:set_count","count":2},
            {"function":"minecraft:explosion_decay"},
        ],
    }
    data(f"{SHARED}/data/mainframe/loot_table/blocks/{block}.json",{
        "type":"minecraft:block","pools":[{"rolls":1,"entries":[{"type":"minecraft:alternatives","children":[
            {"type":"minecraft:item","name":f"mainframe:{block}","conditions":[silk]},drops
        ]}]}],
    })

for tag, blocks in {
    "mineable/pickaxe":[row[0] for row in materials],
    "needs_iron_tool":["silverspar_deposit","cinderglass_deposit"],
}.items():
    path=f"{SHARED}/data/minecraft/tags/block/{tag}.json"
    existing=ROOT/path
    prior=json.loads(existing.read_text()) if existing.exists() else {"replace":False,"values":[]}
    prior["values"]=list(dict.fromkeys(prior["values"]+[f"mainframe:{block}" for block in blocks]))
    data(path,prior)

for rock, biome, count, low, high in [
    ("palestone","overworld",1,-24,48),("cinderstone","nether",10,28,38),
]:
    name=f"{rock}_formation"
    key=f"mainframe:{name}"
    data(f"{SHARED}/data/mainframe/worldgen/configured_feature/{name}.json",{"type":key,"config":{}})
    data(f"{SHARED}/data/mainframe/worldgen/placed_feature/{name}.json",{"feature":key,"placement":[
        ({"type":"minecraft:rarity_filter","chance":5} if biome=="overworld" else {"type":"minecraft:count","count":count}),
        {"type":"minecraft:in_square"},
        {"type":"minecraft:height_range","height":{"type":"minecraft:uniform","min_inclusive":{"absolute":low},"max_inclusive":{"absolute":high}}},
        {"type":"minecraft:biome"},
    ]})
    data(f"{SHARED}/data/mainframe/neoforge/biome_modifier/{name}.json",{
        "type":"neoforge:add_features","biomes":f"#minecraft:is_{biome}","features":key,"step":"underground_ores",
    })

for relative, expected in files.items():
    path=ROOT/relative
    if CHECK:
        if path.suffix==".json":
            assert json.loads(path.read_bytes()) == json.loads(expected), relative
        else:
            assert Image.open(path).tobytes() == Image.open(BytesIO(expected)).tobytes(), relative
    else:
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_bytes(expected)
language=ROOT/f"{SHARED}/assets/mainframe/lang/en_us.json"
text=language.read_text(encoding="utf-8")
if CHECK:
    entries=json.loads(text)
    assert all(entries.get(key)==value for key,value in lang.items())
    for target in ("1.21.1","26.1.2"):
        entry="net/sprocketgames/mainframe"
        if target=="26.1.2":
            entry+="/platform"
        assert "Geology.register(" in (ROOT/f"platform/{target}/src/main/java/{entry}/Mainframe.java").read_text()
    print(f"Verified {len(files)} geology resources and both registration entry points")
elif not all(key in json.loads(text) for key in lang):
    new={key:value for key,value in lang.items() if key not in json.loads(text)}
    body=json.dumps(new,ensure_ascii=False,indent=2)[2:-2]
    language.write_text(text.replace("{\n","{\n"+body+",\n",1),encoding="utf-8")
