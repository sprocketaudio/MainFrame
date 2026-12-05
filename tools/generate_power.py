"""Build cuboid power modules and their formed indicators from the chassis palette."""
from copy import deepcopy
from generate_assets import ASSETS, MODERN, custom, element, model, ref, texture, write_json
from generate_cpu import cabinet_face as panel, chassis_rails
from generate_panels import CABINET_RECESS, backing_faces, formed_panels, frame_parts
from generate_legacy_hardware import jack

FACES = ("north", "south", "west", "east", "down", "up")


def power_models():
    materials = {name: ref("chassis_" + name) for name in
                 ("rail", "plate", "dark", "contact", "steel", "chip", "light")}
    materials["particle"] = materials["rail"]

    def swatch(name, body, shadow, edge):
        def paint(d):
            d.rectangle((0, 0, 15, 15), fill=body)
            d.line((0, 0, 15, 0), fill=edge)
            d.line((0, 15, 15, 15), fill=shadow)
        texture("supply_" + name, paint)
        materials[name] = ref("supply_" + name)
    swatch("paint", "#bbae55", "#888147", "#cec373")
    swatch("oxide", "#a14e48", "#803d3b", "#c96755")
    swatch("yellow", "#dbcf75", "#b4a950", "#ebe4a3")
    swatch("red", "#d77e64", "#b7624d", "#f0a58b")

    standard = {**materials, "accent": materials["paint"], "indicator": materials["yellow"]}
    advanced = {"accent": materials["oxide"], "indicator": materials["red"]}

    def tiered_model(name, elements):
        custom(name, standard, elements)
        model("advanced_" + name, {"parent": ref(name), "textures": advanced})

    def battery_face(side, details):
        # The complete bays remain visible through inspection glass. Opaque neighbours cull them.
        face = FACES[side]
        pieces = deepcopy(details)
        for piece in pieces:
            for quad in piece["faces"].values():
                quad["cullface"] = face
        tiered_model("battery_face_" + face, pieces)

    for name in ("power_controller", "backup_battery"):
        battery = name == "backup_battery"
        pieces = [*chassis_rails(), element([1, 1, 1], [15, 15, 15], "dark")]
        if battery:
            for face in ("up", "down"):
                pieces[-1]["faces"][face]["texture"] = "#plate"
        else:
            pieces.append(element([2, 15, 3], [14, 15.3, 13], "chip"))
            for x in (3, 11):
                pieces.append(element([x, 15.3, 5], [x+2, 15.8, 11], "steel"))
        lamps = []
        for side in range(4):
            first=len(pieces)
            def add(u, y, u2, y2, depth, key, back=1.1):
                pieces.append(panel(side, u, y, u2, y2, depth, back, key))
            if battery:
                for u in (3, 9):
                    add(u, 4, u+4, 12, .65, "accent")
                    add(u+1, 5, u+3, 11, .42, "chip", .65)
                    for y in (6, 9):
                        add(u+1, y, u+3, y+1, .28, "contact", .42)
            else:
                add(3, 4, 13, 12, .65, "steel")
                add(4, 5, 12, 11, .42, "chip")
                for u, height in ((5, 2), (7, 3), (9, 4)):
                    add(u, 6, u+1.4, 6+height, .28, "accent")
            u, y, u2, y2 = 5, 2.6, 11, 3.45
            add(u, y, u2, y2, .7, "chip")
            lit = panel(side, u, y, u2, y2, .57, .7, "indicator")
            lit["light_emission"] = 5
            lamps.append(lit)
            if battery:
                face=("north","south","west","east")[side]
                battery_face(side, pieces[first:])
                tiered_model("battery_lamp_" + face, [{**lit, "faces": {k: {**v, "cullface":face} for k,v in lit["faces"].items()}}])
        tiered_model(name, pieces)
        tiered_model(name + "_formed", pieces + lamps)
        for block in (name, "advanced_" + name):
            write_json(ASSETS / "blockstates" / (block + ".json"), {"variants": {
                "lit=false": {"model": ref(block)}, "lit=true": {"model": ref(block + "_formed")}}})
            write_json(ASSETS / "models/item" / (block + ".json"), {"parent": ref(block)})
            write_json(MODERN / "items" / (block + ".json"), {
                "model": {"type": "minecraft:model", "model": "mainframe:item/" + block}})

    power_input_models(materials)

    connector_models(materials)
    formed_panels()
    from generate_graphics import electronics
    electronics()


def power_input_models(materials):
    # The painted collar stands proud of the dark socket well. Show fittings only on exterior faces.
    port_materials = {**materials, "power": ref("power_jack")}
    housing = [*chassis_rails(), element([1, 1, 1], [15, 15, 15], "dark")]
    item = list(housing)
    advanced_item = list(housing)
    directions = ("down", "up", "north", "south", "west", "east")
    def socket_condition(required):
        return {directions[side]: "joined" if joined else "socket|closed" for side, joined in required.items()}

    sockets = backing_faces("power_module_core", "chassis_dark", CABINET_RECESS, condition=socket_condition)
    sockets.extend(frame_parts(socket_condition))
    advanced_sockets = list(sockets)
    for side, face in enumerate(FACES):
        fitting = [panel(side,3,3,13,13,.84,1.08,"plate"),
                   panel(side,4,4,12,5,.32,.86,"paint"), panel(side,4,11,12,12,.32,.86,"paint"),
                   panel(side,4,5,5,11,.32,.86,"paint"), panel(side,11,5,12,11,.32,.86,"paint"),
                   panel(side,5,5,11,11,.75,.86,"chip")]
        for u in (6,8,10):
            fitting.append(panel(side,u,7,u+.65,9.5,.57,.76,"contact"))
        fitting.append(panel(side,11,2.4,13,3,.7,1.05,"paint"))
        lamp = panel(side,11,2.4,13,3,.63,.7,"yellow")
        lamp["light_emission"] = 4
        def socket_pair(height):
            pieces = []
            for u in (3.45, 12.55):
                mount = panel(side, u-1.4, height-1.4, u+1.4, height+1.4, .24, 1, "rail")
                pieces.append(mount)
                centre = [(lo + hi) / 2 for lo, hi in zip(mount["from"], mount["to"])]
                axis = {"north": 2, "south": 2, "west": 0, "east": 0, "down": 1, "up": 1}[face]
                centre[axis] = mount["from" if face in ("north", "west", "down") else "to"][axis]
                jack(pieces, face, centre, "power")
            return pieces
        standard = fitting + socket_pair(8)
        # Leave the existing status lens clear below the advanced sockets.
        advanced = fitting + socket_pair(12.55) + socket_pair(4.5)
        if face in ("up", "down"):
            standard = [rotate_input_face(piece) for piece in standard]
            advanced = [rotate_input_face(piece) for piece in advanced]
            lamp = rotate_input_face(lamp)
        item.extend(standard)
        advanced_item.extend(advanced)
        name = "power_input_socket_" + str(side)
        custom(name, port_materials, standard)
        custom(name + "_lit", materials, [lamp])
        model("advanced_"+name, {"parent":ref(name), "textures":{"paint":materials["oxide"]},
                                 "elements":advanced})
        model("advanced_"+name+"_lit", {"parent":ref(name+"_lit"), "textures":{"yellow":materials["red"]}})
        sockets.append({"when": {face: "socket"}, "apply": {"model": ref(name)}})
        sockets.append({"when": {face: "socket", "lit": "true"}, "apply": {"model": ref(name + "_lit")}})
        advanced_sockets.append({"when":{face:"socket"}, "apply":{"model":ref("advanced_"+name)}})
        advanced_sockets.append({"when":{face:"socket","lit":"true"}, "apply":{"model":ref("advanced_"+name+"_lit")}})
    custom("power_input", port_materials, item)
    write_json(ASSETS/"blockstates/power_input.json", {"multipart":sockets})
    write_json(ASSETS/"models/item/power_input.json", {"parent":ref("power_input")})
    write_json(MODERN/"items/power_input.json", {"model":{"type":"minecraft:model","model":"mainframe:item/power_input"}})
    model("advanced_power_input", {"parent": ref("power_input"), "textures": {"paint": materials["oxide"]},
                                   "elements": advanced_item})
    write_json(ASSETS/"blockstates/advanced_power_input.json", {"multipart": advanced_sockets})
    write_json(ASSETS/"models/item/advanced_power_input.json", {"parent": ref("advanced_power_input")})
    write_json(MODERN/"items/advanced_power_input.json", {"model": {"type": "minecraft:model",
                                                                    "model": "mainframe:item/advanced_power_input"}})

def rotate_input_face(piece):
    # Turn both horizontal fittings a quarter turn around the block centre.
    x0, y0, z0 = piece["from"]
    x1, y1, z1 = piece["to"]
    sides = {"north": "east", "east": "south", "south": "west", "west": "north"}
    faces = {sides.get(side, side): dict(face) for side, face in piece["faces"].items()}
    for side, angle in (("up", 90), ("down", 270)):
        if side in faces:
            faces[side]["rotation"] = angle
    return {**piece, "from": [16-z1, y0, x0], "to": [16-z0, y1, x1], "faces": faces}


def connector_models(materials):
    multipart = [{"apply": {"model": ref("hardware_connector")}}]
    for pole, suffix in ((1, "minus"), (2, "plus")):
        marks = []
        for side in range(6):
            tint = "yellow" if pole == 2 else "light"
            marks.append(panel(side, 8.5, 11.5, 12.5, 14, .76, 1, "chip"))
            marks.append(panel(side, 9, 12.5, 12, 13, .62, .76, tint))
            if pole == 2:
                marks.append(panel(side, 10.25, 11.75, 10.75, 12.5, .62, .76, tint))
                marks.append(panel(side, 10.25, 13, 10.75, 13.75, .62, .76, tint))
        mark_model = "hardware_connector_" + suffix
        custom(mark_model, materials, marks)
        multipart.append({"when": {"pole": str(pole)}, "apply": {"model": ref(mark_model)}})
    write_json(ASSETS / "blockstates/hardware_connector.json", {"multipart": multipart})


if __name__ == "__main__":
    power_models()
