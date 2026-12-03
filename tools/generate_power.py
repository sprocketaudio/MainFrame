"""Build cuboid power modules and their formed indicators from the chassis palette."""
from copy import deepcopy
from generate_assets import ASSETS, MODERN, custom, element, model, ref, texture, write_json
from generate_cpu import cabinet_face as panel, chassis_rails
from generate_panels import formed_panels, frame_parts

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

    def skin(side, depth, material):
        # A full-width inset surface. Edge faces here would overlap the exterior rails.
        part = panel(side, 0, 0, 16, 16, depth, 16 - depth, material)
        face = FACES[side]
        part["faces"] = {face: part["faces"][face]}
        return part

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
        # A recessed lid with two copper lugs on the battery or service rails on the controller.
        pieces.append(element([2, 15, 3], [14, 15.3, 13], "chip"))
        if battery:
            pieces.append(element([5,15.3,4],[11,15.55,5.5],"accent"))
        for x in (3, 11):
            pieces.append(element([x, 15.3, 5], [x+2, 15.8, 11], "contact" if battery else "steel"))
        if battery:
            battery_face(5, pieces[-4:])
        lamps = []
        for side in range(4):
            first=len(pieces)
            def add(u, y, u2, y2, depth, key):
                pieces.append(panel(side, u, y, u2, y2, depth, 1.1, key))
            if battery:
                for u in (3, 9):
                    add(u, 4, u+4, 12, .65, "accent")
                    add(u+1, 5, u+3, 11, .42, "chip")
                    for y in (6, 9):
                        add(u+1, y, u+3, y+1, .28, "contact")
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

    # The painted collar stands proud of the dark socket well. Show fittings only on exterior faces.
    housing = [*chassis_rails(), element([1, 1, 1], [15, 15, 15], "dark")]
    # Inset sheets span the full width at seams. Recesses remain visible at grazing
    # angles even beside an opaque neighbour, so these six quads must survive face culling.
    custom("power_module_core", materials, [skin(side, 1, "dark") for side in range(6)])
    custom("battery_housing", materials, [
        skin(side, .5 if face == "down" else 1, "plate" if face == "down" else "dark")
        for side, face in enumerate(FACES)
    ])
    item = list(housing)
    sockets = [{"apply":{"model":ref("power_module_core")}}]
    directions = ("down", "up", "north", "south", "west", "east")
    sockets.extend(frame_parts(lambda required: {
        directions[side]: "joined" if joined else "socket|closed" for side, joined in required.items()
    }))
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
        item.extend(fitting)
        name = "power_input_socket_" + str(side)
        custom(name, materials, fitting)
        custom(name + "_lit", materials, [lamp])
        for lit_model, base, key, colour in ((False, name, "paint", "oxide"), (True, name + "_lit", "yellow", "red")):
            advanced_name = "advanced_" + base
            model(advanced_name, {"parent":ref(base), "textures":{key:materials[colour]}})
            for is_advanced, applied in ((False, base), (True, advanced_name)):
                when = {face:"socket", "advanced":str(is_advanced).lower()}
                if lit_model:
                    when["lit"] = "true"
                sockets.append({"when":when, "apply":{"model":ref(applied)}})
    custom("power_input", materials, item)
    write_json(ASSETS/"blockstates/power_input.json", {"multipart":sockets})
    write_json(ASSETS/"models/item/power_input.json", {"parent":ref("power_input")})
    write_json(MODERN/"items/power_input.json", {"model":{"type":"minecraft:model","model":"mainframe:item/power_input"}})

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


    formed_panels()
    from generate_graphics import electronics
    electronics()


if __name__ == "__main__":
    power_models()
