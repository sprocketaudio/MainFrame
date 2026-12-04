"""Cached multipart shells. Rails occupy only the perimeter of a connected material."""
from PIL import Image, ImageDraw
from generate_assets import ASSETS, GRAPHITE_PANEL, custom, element, model, ref, rotations, write_json

FACES = {"north": (2,5,4,1,0), "south": (3,4,5,1,0), "east": (5,3,2,1,0),
         "west": (4,2,3,1,0), "up": (1,5,4,3,2), "down": (0,5,4,2,3)}
AXES = ((4,5),(0,1),(2,3))
CABINET_RECESS = 1


def masks(where):
    return "|".join(str(mask+1) for mask in range(64) if where(mask))


def panel_face(name, image, depth, cutout=False):
    image.save(ASSETS/"textures/block"/(name+".png"))
    data={"parent":"minecraft:block/block","textures":{"face":ref(name),"particle":ref(name)},
          "elements":[{"from":[0,0,depth],"to":[16,16,16],"faces":{"north":{"uv":[0,0,16,16],"texture":"#face"}}}]}
    if cutout:data["render_type"]="minecraft:cutout"
    model(name,data)


def join_condition(required):
    return {"joins": masks(lambda mask: all(bool(mask & (1 << side)) == joined for side, joined in required.items()))}


def backing_faces(name, texture, depth, faces=FACES, condition=join_condition):
    """Extend a recessed face to a block boundary only along a joined edge."""
    parts = []
    for edges in range(16):
        joined = [bool(edges & (1 << bit)) for bit in range(4)]
        x0, x1 = (0 if joined[0] else depth), (16 if joined[1] else 16-depth)
        y0, y1 = (0 if joined[2] else depth), (16 if joined[3] else 16-depth)
        key = name if edges == 15 else f"{name}_{edges}"
        model(key, {"parent": "minecraft:block/block", "textures": {"face": ref(texture), "particle": ref(texture)},
                    "elements": [{"from": [x0,y0,depth], "to": [x1,y1,depth],
                                  "faces": {"north": {"uv": [16-x1,16-y1,16-x0,16-y0], "texture": "#face"}}}]})
        facing = rotations(key)
        for face in faces:
            _, x_high, x_low, y_high, y_low = FACES[face]
            required = dict(zip((x_low, x_high, y_low, y_high), joined))
            parts.append({"when": condition(required), "apply": facing["facing=" + face]})
    return parts


def frame_parts(condition=join_condition):
    textures={"rail":ref("chassis_rail"),"particle":ref("chassis_rail")}
    parts=[]
    for axis in range(3):
        cross=[i for i in range(3) if i!=axis]
        for a in (0,1):
            for b in (0,1):
                exposed = {AXES[cross[0]][a]: False, AXES[cross[1]][b]: False}
                # Vertical posts own the corners. A continuous horizontal beam meets its neighbour
                # at the block boundary, or ends against a post at an exposed corner.
                lengths=((0,0),) if axis==1 else ((0,0),(0,1),(1,0),(1,1))
                for before,after in lengths:
                    lo=[0,0,0];hi=[16,16,16]
                    for i,positive in zip(cross,(a,b)):
                        lo[i]=14*positive;hi[i]=lo[i]+2
                    if axis!=1:lo[axis],hi[axis]=2*(1-before),14+2*after
                    key=f"panel_rail_{axis}_{a}{b}_{before}{after}"
                    custom(key,textures,[element(lo,hi,"rail")])
                    required = exposed.copy()
                    if axis != 1:
                        required[AXES[axis][0]] = bool(before)
                        required[AXES[axis][1]] = bool(after)
                    parts.append({"when":condition(required),"apply":{"model":ref(key)}})
    return parts


def formed_panels():
    glass=Image.new("RGBA",(16,16))
    draw=ImageDraw.Draw(glass)
    draw.line((4,8,7,5),fill="#657e80");draw.point((9,4),fill="#51686b")
    panel_face("panel_window",glass,CABINET_RECESS,True)
    metal = Image.new("RGBA", (16, 16), GRAPHITE_PANEL)
    draw = ImageDraw.Draw(metal)
    draw.line((4, 7, 6, 7), fill="#3c3c3c")
    draw.point((12, 12), fill="#343434")
    metal.save(ASSETS/"textures/block/panel_metal.png")
    # Casing, windows, batteries and inputs can share one exterior surface.
    metal_backing = backing_faces("panel_metal", "panel_metal", CABINET_RECESS)
    battery_backing = [
        *backing_faces("power_module_core", "chassis_dark", CABINET_RECESS, ("north","east","south","west")),
        *backing_faces("battery_housing", "chassis_plate", CABINET_RECESS, ("down","up"))]
    for family,colour in ((1,"#74838a"),(2,"#8b7ca8"),(3,"#bbae55"),(4,"#a14e48")):
        for edge in range(4):
            stripe=Image.new("RGBA",(16,16))
            ImageDraw.Draw(stripe).line(((1,4,1,7),(14,4,14,7),(4,1,7,1),(4,14,7,14))[edge],fill=colour)
            panel_face(f"panel_mark_{family}_{edge}",stripe,-.016,True)
    for corner in range(8):
        low = [14 if corner & (1 << axis) else 0 for axis in range(3)]
        custom(f"panel_corner_{corner}", {"particle":ref("chassis_rail"), "rail":ref("chassis_rail")},
               [element(low, [v + 2 for v in low], "rail")])
    rails=frame_parts()
    for block,material in (("hardware_casing","metal"),("hardware_inspection_casing","window"),("backup_battery","battery"),
                           ("advanced_backup_battery","advanced_battery")):
        is_battery = material in ("battery", "advanced_battery")
        if is_battery:
            parts=[{"when":{"joins":"0","lit":str(lit).lower()},"apply":{"model":ref(block+("_formed" if lit else ""))}} for lit in (False,True)]
        else:
            parts=[{"when":{"joins":"0"},"apply":{"model":ref(block)}}]
        parts.extend(rails)
        formed = masks(lambda _: True)
        if is_battery:
            parts.extend(battery_backing)
        elif material == "metal":
            parts.extend(metal_backing)
        for face,(normal,*tangents) in FACES.items():
            visible=masks(lambda m:not m&(1<<normal))
            if is_battery:
                if face not in ("up", "down"):
                    parts.append({"when":{"joins":formed},"apply":{"model":ref(material+"_face_"+face)}})
                if normal>=2:parts.append({"when":{"joins":formed,"lit":"true"},"apply":{"model":ref(material+"_lamp_"+face)}})
                continue
            if material == "window":
                parts.append({"when":{"joins":visible},"apply":rotations("panel_window")["facing="+face]})
            for edge,side in enumerate(tangents):
                edge_masks=masks(lambda m:not m&((1<<normal)|(1<<side)))
                for family in (1,2,3,4):
                    parts.append({"when":{"joins":edge_masks,"family":str(family)},
                                  "apply":rotations(f"panel_mark_{family}_{edge}")["facing="+face]})
        write_json(ASSETS/"blockstates"/(block+".json"),{"multipart":parts})
