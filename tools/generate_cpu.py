"""Build the chassis, connected memory trays and six-face coolant fittings."""
import json

from generate_assets import ASSETS, MODERN, SHARED, FACES, custom, element, model, ref, rotations, texture, write_json
from generate_assets import GRAPHITE_PANEL, GRAPHITE_RAIL, GRAPHITE_SHADOW


def cabinet_face(side, u, y, u2, y2, depth, end, key):
    # Rotate the north elevation around Y. Its top and the viewer's left stay consistent.
    corners = [
        ([u, y, depth], [u2, y2, end]),
        ([16-u2, y, 16-end], [16-u, y2, 16-depth]),
        ([depth, y, 16-u2], [end, y2, 16-u]),
        ([16-end, y, u], [16-depth, y2, u2]),
        ([u, depth, y], [u2, end, y2]),
        ([u, 16-end, y], [u2, 16-depth, y2]),
    ]
    start, finish = corners[side]
    return element(start, finish, key)


def chassis_rails():
    rails = []
    for axis in range(3):
        for a in (0, 14):
            for b in (0, 14):
                lo, hi = [a, b], [a+2, b+2]
                lo.insert(axis, 0 if axis == 1 else 2)
                hi.insert(axis, 16 if axis == 1 else 14)
                rails.append(element(lo, hi, "rail"))
    return rails


def cpu_control_models(materials):
    def display_texture(draw):
        # Moulded teal bezel, recessed glass and the button share one 16-pixel atlas.
        draw.rectangle((0, 0, 15, 10), fill="#366763")
        draw.line((0, 10, 0, 0, 15, 0), fill="#76b0a7")
        draw.line((1, 10, 15, 10, 15, 1), fill="#254845")
        draw.rectangle((2, 2, 13, 8), fill="#101f23")
        draw.rectangle((3, 3, 12, 7), fill="#192e32")
        draw.line((4, 4, 7, 4), fill="#223c40")

        draw.rectangle((0, 11, 4, 15), fill="#172326")
        draw.line((0, 15, 0, 11, 4, 11), fill="#596d6b")
        draw.point((2, 12), fill="#9acdc2")
        draw.line((1, 13, 1, 14, 3, 14, 3, 13), fill="#9acdc2")

        draw.rectangle((6, 11, 9, 15), fill="#8ed5c7")
        draw.rectangle((11, 11, 14, 15), fill="#83cd92")

    texture("cpu_control_display", display_texture, base="#172326")
    materials = {**materials, "display": ref("cpu_control_display")}
    base = [*chassis_rails(), element([1, 1, 1], [15, 15, 15], "dark")]
    diagnostics = []
    # The four diagnostics lines share a left edge as seen from outside the block.
    lines = [(11.125-width, y, 11.125, y+.30, [7, 12, 9, 15])
             for y, width in ((9.6, 4.1), (8.65, 5.6), (7.7, 3.4), (6.75, 4.6))]
    status = (4.9, 9.48, 5.4, 10, [12, 12, 14, 15])
    for side, face in enumerate(("north", "south", "west", "east")):
        bezel = cabinet_face(side, 3, 5, 13, 12, .55, 1, "chip")
        bezel["faces"][face] = {"texture": "#display", "uv": [0, 0, 16, 11]}
        button = cabinet_face(side, 6.75, 2.25, 9.25, 4.75, .25, 1, "chip")
        button["faces"][face] = {"texture": "#display", "uv": [0, 11, 5, 16]}
        base.extend((bezel, button))

        for left, bottom, right, top, uv in (*lines, status):
            mark = cabinet_face(side, left, bottom, right, top, .53, .53, "display")
            mark["faces"] = {face: {"texture": "#display", "uv": uv}}
            mark["light_emission"] = 5
            diagnostics.append(mark)

    custom("cpu_control", materials, base)
    custom("cpu_control_lit", materials, base + diagnostics)


def hardware_models():
    palette = {
        "rail": GRAPHITE_RAIL, "steel": "#797979", "plate": GRAPHITE_PANEL,
        "dark": GRAPHITE_SHADOW, "contact": "#ac7653", "pcb": "#306658",
        "chip": "#273032", "light": "#94d9c6", "tube": "#477d76",
    }
    # The window inlay and VRAM package markings keep their original finish.
    for name, colour in (palette | {"inlay": "#768781"}).items():
        def paint(draw, tone=colour):
            draw.rectangle((0, 0, 15, 15), fill=tone)
            rgb = tuple(bytes.fromhex(tone[1:]))
            structural = name in ("rail", "plate", "dark")
            shade = tuple(max(0,c-(4 if structural else 9)) for c in rgb)
            gleam = tuple(min(255,c+(4 if structural else 8)) for c in rgb)
            if name == "steel":
                shade, gleam = "#6d6d6d", "#858585"
            if name == "pcb":
                for y in (3,9,13):
                    draw.line([(1,y),(5,y),(7,y-2),(13,y-2)],fill=gleam)
                    draw.point((14,y-2),fill="#927a54")
            elif name != "light":
                draw.line((0,0,15,0),fill=gleam)
                draw.line((0,15,15,15),fill=shade)
                draw.line((3,5,6,5),fill=gleam)
                draw.line((10,11,12,11),fill=shade)
        texture("chassis_" + name, paint)
    materials = {key: ref("chassis_" + key) for key in palette}
    materials["particle"] = materials["rail"]
    from PIL import Image, ImageDraw
    pane = Image.new("RGBA", (16,16))
    ink = ImageDraw.Draw(pane)
    ink.line((2,5,5,2),fill="#86a6a4")
    ink.line((11,13,13,11),fill="#526e70")
    pane.save(ASSETS / "textures/block/chassis_glass.png")
    materials["glass"] = ref("chassis_glass")

    def box(start, end, key):
        return element(start, end, key)

    def mesh(name, pieces):
        custom(name, materials, pieces)

    def state(name, rules):
        write_json(ASSETS / "blockstates" / (name + ".json"), rules)
        write_json(ASSETS / "models/item" / (name + ".json"), {"parent": ref(name)})
        write_json(MODERN / "items" / (name + ".json"),
                   {"model": {"type": "minecraft:model", "model": "mainframe:item/" + name}})

    rails = chassis_rails()

    def face_plate(axis, high, lo, hi, depth, key):
        lower, upper = list(lo), list(hi)
        lower.insert(axis, 15 if high else 1-depth)
        upper.insert(axis, 15+depth if high else 1)
        return box(lower,upper,key)

    cpu_control_models(materials)
    state("cpu_control", {"variants": {"lit=false": {"model": ref("cpu_control")},
                                      "lit=true": {"model": ref("cpu_control_lit")}}})
    for name in ("hardware_casing","hardware_inspection_casing","thermal_conductor","hardware_connector"):
        base = list(rails)
        if name != "hardware_inspection_casing":
            base.append(box([1,1,1],[15,15,15],"plate" if name=="hardware_casing" else "dark"))
        if name == "hardware_inspection_casing":
            base.append(box([1.1,1.1,1.1],[14.9,14.9,14.9],"glass"))
            # A small edge highlight leaves a clear sightline through a row of windows.
            for axis in range(3):
                for high in (False,True):
                    base.append(face_plate(axis,high,[3,12],[6,13],0.25,"steel"))
        for side in range(6):
            if name == "thermal_conductor":
                for left in (3, 7, 11):
                    base.append(cabinet_face(side, left, 2, left+2, 14, .25, 1, "steel"))
        if name == "hardware_connector":
            for side in range(6):
                for u in (3, 7, 11):
                    base.append(cabinet_face(side, u, 5, u + 2, 11, .25, 1, "contact"))
        if name=="hardware_inspection_casing":
            model(name, {"parent":"minecraft:block/block","render_type":"minecraft:cutout",
                         "textures":{**materials, "steel": ref("chassis_inlay")},"elements":base})
        else:
            mesh(name,base)
        if name != "hardware_connector":
            state(name,{"variants":{"":{"model":ref(name)}}})

    # Each step meets the previous surface. Only its front and four shoulders can be seen.
    socket = []
    back = 1
    for inset,depth,key in ((2,.75,"steel"),(3,.55,"dark"),(4,.35,"rail"),(5,.15,"chip")):
        step = box([inset,inset,depth],[16-inset,16-inset,back],key)
        del step["faces"]["south"]
        socket.append(step)
        back = depth
    port = rails+[box([1,1,1],[15,15,15],"plate"), *socket]
    mesh("coolant_port",port)
    state("coolant_port",{"variants":rotations("coolant_port")})

    fin=[box([1,1,14],[15,15,16],"rail"),box([2,3,13],[14,13,14],"steel")]
    for x in (2,5,8,11,13):
        fin.append(box([x,2,10],[x+1,14,14],"steel"))
    mesh("cooling_fin",fin)
    state("cooling_fin",{"variants":rotations("cooling_fin")})

    for name, blades in (("ram",(4,10)),("dense_ram",(2,6,10,14))):
        rules={}
        for start in (False,True):
            for end in (False,True):
                pieces=[box([0,0,0],[16,3,16],"rail")]
                for z in blades:
                    pieces.append(box([int(start),3,z],[16-int(end),13,z+1],"pcb"))
                    for x in (3,8):
                        pieces.append(box([x,6,z+1],[x+4,11,z+1.65],"chip"))
                for present,x in ((start,0),(end,14)):
                    if present:
                        pieces.append(box([x,3,1],[x+2,5,15],"steel"))
                variant=name if start and end else f"{name}_{int(start)}{int(end)}"
                mesh(variant,pieces)
                for along_x in (True,False):
                    entry={"model":ref(variant)}
                    if not along_x:
                        entry["y"]=90
                    key=f"along_x={str(along_x).lower()},start={str(start).lower()},end={str(end).lower()}"
                    rules[key]=entry
        state(name,{"variants":rules})

    # The metal corners carry the tube through the clear inspection window.
    # Reference the game sprites so water inherits resource packs and vanilla frame timing.
    materials["water_still"]="minecraft:block/water_still"
    materials["water_moving"]="minecraft:block/water_flow"

    def liquid(lo,hi,sprite):
        piece=box(lo,hi,sprite)
        for face in piece["faces"].values():
            face["tintindex"]=0
        return piece

    hub=[box([5,5,5],[11,11,11],"rail")]
    arm=[box([5,5,0],[11,11,1],"rail"),box([4,4,1],[12,12,2],"steel")]
    for x in (5,10):
        for y in (5,10):
            arm.append(box([x,y,2],[x+1,y+1,5],"rail"))
    # Map the whole sight glass onto every exposed side. Automatic block-space UVs
    # sampled an empty sliver of the large inspection-window texture on these short arms.
    sight = Image.new("RGBA", (16, 16), (139, 173, 184, 40))
    glints = ImageDraw.Draw(sight)
    glints.line((0, 0, 5, 0), fill=(148, 181, 191, 68))
    glints.point((2, 1), fill=(200, 224, 228, 160))
    glints.point((3, 0), fill=(210, 231, 233, 155))
    glints.line((4, 2, 5, 2), fill=(98, 139, 152, 75))
    sight.save(ASSETS / "textures/block/coolant_pipe_glass.png")
    glass = box([5.2, 5.2, 2], [10.8, 10.8, 5], "sight")
    glass["faces"] = {
        side: {"texture": "#sight", "uv": [0, 0, 6, 3], "rotation": angle}
        for side, angle in (("up", 0), ("down", 180), ("east", 90), ("west", 270))
    }
    glazing = {"sight": ref("coolant_pipe_glass"), "particle": materials["rail"]}
    def glazed_model(name, pieces, textures):
        model(name, {"parent": "minecraft:block/block", "render_type": "minecraft:translucent",
                     "textures": textures, "elements": pieces})

    saddle=[box([5,6,1],[7,10,5],"rail"),box([9,6,1],[11,10,5],"rail"),
            box([3,5,0],[13,11,1],"steel")]
    glazed_model("coolant_pipe", hub+arm+[glass, box([5,5,11],[11,11,16],"rail")], materials | glazing)
    glazed_model("coolant_pipe_glass", [glass], glazing)
    mesh("coolant_pipe_hub",hub)
    parts=[{"when":{"water":"0|1|2"},"apply":{"model":ref("coolant_pipe_hub")}}]
    for value,kind,geometry in ((1,"arm",arm),(2,"saddle",saddle)):
        name="coolant_pipe_"+kind
        model(name,{"parent":"minecraft:block/block","render_type":"minecraft:cutout","textures":materials,"elements":geometry})
        oriented=rotations(name)
        for face in FACES:
            parts.append({"when":{face:str(value),"water":"0|1|2"},"apply":oriented["facing="+face]})
    oriented = rotations("coolant_pipe_glass")
    for face in FACES:
        parts.append({"when": {face: "1", "water": "0|1|2"}, "apply": oriented["facing="+face]})
    for name,side,mode in (("water_still",1,"1|2"),("water_moving",1,"3"),("water_outgoing",2,"3")):
        moving = mode == "3"
        water = liquid([5.65,5.65,2],[10.35,10.35,5],"water_moving" if moving else "water_still")
        # Both ends terminate against opaque fittings.
        for end in ("north", "south"):
            del water["faces"][end]
        if moving:
            # The vanilla sprite advances toward increasing V. Align V along the north arm
            # on each lengthwise face, then rotate the entire arm into its world position.
            for face,angle in (("up",0),("down",180),("east",90),("west",270)):
                water["faces"][face]["rotation"] = (angle + (180 if side==2 else 0)) % 360
        key = "coolant_pipe_" + name
        model(key,{"parent":"minecraft:block/block","render_type":"minecraft:translucent","textures":materials,
                   "elements":[water]})
        oriented=rotations(key)
        for face in FACES:
            parts.append({"when":{face:str(side),"water":mode},"apply":oriented["facing="+face]})
    state("coolant_pipe",{"multipart":parts})

    def single_face(name,lo,hi,face,material):
        water=material=="water_still"
        piece=liquid(lo,hi,material) if water else box(lo,hi,material)
        piece["faces"]={face:piece["faces"][face]}
        model(name,{"parent":"minecraft:block/block","render_type":"minecraft:translucent" if water else "minecraft:cutout","textures":materials,"elements":[piece]})

    water_inset = 1.5
    water_floor = .65
    compass = ("north", "east", "south", "west")

    def water_cap(parts, name, face, y, condition):
        # Rotate six distinct edge arrangements to cover all sixteen neighbour masks.
        shapes = {}
        for mask in range(16):
            turns = [((mask << n) | (mask >> (4-n))) & 15 for n in range(4)]
            canonical = min(turns)
            if canonical not in shapes:
                key = name if canonical == 0 else f"{name}_join_{canonical}"
                lo = [0 if canonical & 8 else water_inset, y, 0 if canonical & 1 else water_inset]
                hi = [16 if canonical & 2 else 16-water_inset, y, 16 if canonical & 4 else 16-water_inset]
                single_face(key, lo, hi, face, "water_still")
                shapes[canonical] = key
            rotation = (-turns.index(canonical) % 4) * 90
            when = dict(condition)
            when.update({side: str(bool(mask & (1 << n))).lower() for n, side in enumerate(compass)})
            apply = {"model": ref(shapes[canonical])}
            if rotation:
                apply.update(y=rotation, uvlock=True)
            parts.append({"when": when, "apply": apply})

    def water_sides(parts, name, bottom, top, condition):
        for left in (False, True):
            for right in (False, True):
                suffix = ("_left" if left else "") + ("_right" if right else "")
                key = name + suffix
                single_face(key, [0 if left else water_inset, bottom, water_inset],
                            [16 if right else 16-water_inset, top, water_inset], "north", "water_still")
                for n, side in enumerate(compass):
                    when = dict(condition)
                    when.update({side: "false", compass[(n-1)%4]: str(left).lower(),
                                 compass[(n+1)%4]: str(right).lower()})
                    parts.append({"when": when, "apply": rotations(key)["facing="+side]})

    for name,material in (("coolant_reservoir","plate"),("reservoir_glass","glass")):
        parts=[]
        axis_faces=(("west","east"),("down","up"),("north","south"))
        for axis in range(3):
            sides=[i for i in range(3) if i!=axis]
            for j in range(4):
                lo=[0,0,0];hi=[16,16,16];when={}
                for bit,index in enumerate(sides):
                    positive=(j>>bit)&1
                    lo[index]=14*positive;hi[index]=lo[index]+2
                    when[axis_faces[index][positive]]="false"
                rail=f"tank_edge_{axis}_{j}"
                mesh(rail,[box(lo,hi,"rail")])
                parts.append({"when":when,"apply":{"model":ref(rail)}})
        shell=name+"_face"
        single_face(shell,[0,0,.15],[16,16,.15],"north",material)
        for face in FACES:
            parts.append({"when":{face:"false"},"apply":rotations(shell)["facing="+face]})
        preview=rails+[box([.15,.15,.15],[15.85,15.85,15.85],material)]
        if material=="glass":
            preview.append(liquid([water_inset,water_floor,water_inset],
                                  [16-water_inset,8,16-water_inset],"water_still"))
        wet = "|".join(map(str,range(1,18)))
        # Adjacent layers meet at the block boundary. Only the exposed floor is recessed.
        water_sides(parts, "tank_water_side_base", 0, water_floor, {"down": "true", "level": wet})
        water_cap(parts, "tank_water_bottom", "down", water_floor, {"down": "false", "level": wet})
        for height in range(1,18):
            surface = 16 if height == 17 else min(height-.1, 15.2)
            water_sides(parts, f"tank_water_side_{height}", water_floor, surface, {"level": str(height)})
            if height < 17:
                water_cap(parts, f"tank_water_top_{height}", "up", surface, {"level": str(height)})
        model(name,{"parent":"minecraft:block/block","render_type":"minecraft:translucent" if material=="glass" else "minecraft:cutout","textures":materials,"elements":preview})
        state(name,{"multipart":parts})
        if material=="glass":
            write_json(MODERN/"items"/(name+".json"),{"model":{"type":"minecraft:model","model":"mainframe:item/"+name,
                       "tints":[{"type":"minecraft:constant","value":0x3f76e4}]}})
    for name,role in (("reservoir_input","in"),("reservoir_supply","supply"),("reservoir_return","return"),("reservoir_output","out")):
        body=rails+[box([1,1,1],[15,15,15],"plate")]
        # The north face carries the socket. The other three sides carry the teal band.
        for axis,high in ((0,False),(0,True),(2,True)):
            body.append(face_plate(axis,high,[3,6],[13,10],.45,"tube"))
        body.extend(socket)
        if role in ("supply","return"):
            band = "light" if role == "supply" else "contact"
            body.append(box([4,3,.03],[12,4,.3],band))
            body.append(box([4,12,.03],[12,13,.3],band))
        else:
            # Arrows point into the central socket on intakes and away on drains.
            for x,offset in ((3,0),(4,1),(5,2)):
                y=10-offset if role=="in" else 7+offset
                body.append(box([x,y,.02],[x+1,y+1,.15],"light" if role=="in" else "contact"))
        mesh(name,body)
        state(name,{"variants":rotations(name)})
    for name in ("hardware_inspection_casing","coolant_pipe","coolant_port","thermal_conductor","coolant_reservoir","reservoir_input","reservoir_output","reservoir_glass","reservoir_supply","reservoir_return"):
        loot=json.loads((SHARED/"data/mainframe/loot_table/blocks/hardware_casing.json").read_text())
        loot["pools"][0]["entries"][0]["name"]="mainframe:"+name
        write_json(SHARED/"data/mainframe/loot_table/blocks"/(name+".json"),loot)


if __name__=="__main__":
    hardware_models()
