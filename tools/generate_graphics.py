"""Electronic packages, controller faceplates and connected VRAM trays."""
from generate_assets import ASSETS, MODERN, custom, element, ref, texture, write_json
from generate_cpu import cabinet_face, chassis_rails
from generate_panels import backing_faces, frame_parts, masks


def electronics():
    pigments = {"cpu": ("#305c53", "#4d8070", "#669989"),
                "graphics": ("#494259", "#675b79", "#9785af")}

    def board(draw, palette):
        base, line, silkscreen = palette
        draw.rectangle((0,0,15,15), fill=base)
        for y in (2,5,10,13):
            draw.line([(0,y),(3,y),(5,y+1),(10,y+1),(12,y),(15,y)], fill=line)
            draw.point((3,y),fill="#b59268")
        for x,y in ((1,7),(12,3),(9,13),(2,11)):
            draw.rectangle((x,y,x+2,y+1),fill="#222e32")
            draw.point((x+2,y),fill="#a6afa6")
        draw.line((1,1,3,1),fill=silkscreen)
    for family,palette in pigments.items():
        texture("package_"+family,lambda d,p=palette:board(d,p))

    def lid(d):
        d.rectangle((0,0,15,15),fill="#525b60")
        d.rectangle((1,1,14,14),fill="#788382")
        d.line((2,2,11,2),fill="#a1aca5")
        d.line((4,10,10,10),fill="#576664")
        d.line((4,12,8,12),fill="#62716e")
        d.point((13,3),fill="#c3c9be")
    texture("package_spreader",lid)
    def pins(d):
        d.rectangle((0,0,15,15),fill="#30373b")
        for n in (1,3,5,7,9,11,13):
            for a,b in ((n,0),(0,n),(n,14),(14,n)):
                d.rectangle((a,b,a+1,b+1),fill="#a4a79a")
    texture("package_pins",pins)
    materials={k:ref("chassis_"+k) for k in ("rail","dark","steel","chip","light","contact")}
    materials.update({k:ref("package_"+k) for k in ("cpu","graphics","spreader","pins")})
    materials["particle"]=materials["rail"]
    def state(name,data):
        write_json(ASSETS/"blockstates"/(name+".json"),data)
        write_json(ASSETS/"models/item"/(name+".json"),{"parent":ref(name)})
        write_json(MODERN/"items"/(name+".json"),{"model":{"type":"minecraft:model","model":"mainframe:item/"+name}})

    def graphics_carrier(d):
        board(d, ("#52495f", "#71647c", "#9c8da7"))

    def graphics_lid(d):
        d.rectangle((0, 0, 15, 15), fill="#514b5a")
        d.rectangle((1, 1, 14, 14), fill="#766981")
        d.line((2, 2, 12, 2), fill="#998ba1")
        for y in (10, 12):
            d.line((3, y, 7, y), fill="#544e61")

    def controller_display(d):
        d.rectangle((0, 0, 15, 15), fill="#282832")
        d.rectangle((2, 3, 13, 10), outline="#736582")
        d.line((5, 12, 10, 12), fill="#a698af")

    package_materials = materials.copy()
    for label, painter in (("graphics_carrier", graphics_carrier), ("graphics_lid", graphics_lid),
                           ("controller_display", controller_display)):
        texture("package_" + label, painter)
        package_materials[label] = ref("package_" + label)

    output_materials = {**package_materials, "socket": ref("display_jack")}
    faces = ("north", "south", "west", "east", "down", "up")
    face_bits = (2, 3, 4, 5, 0, 1)
    rails = frame_parts()
    backing = backing_faces("package_wall", "chassis_dark", 2)
    for name in ("processor", "parallel_unit", "graphics_processor", "graphics_controller", "graphics_output"):
        cpu = name in ("processor", "parallel_unit")
        face_materials = output_materials if name == "graphics_output" else package_materials
        package = chassis_rails()
        lights = []
        if cpu:
            parts = [{"when": {"joins": "0", "lit": str(lit).lower()},
                      "apply": {"model": ref(name + ("_lit" if lit else ""))}} for lit in (False, True)]
        else:
            parts = [{"when": {"joins": "0"}, "apply": {"model": ref(name)}}]
        parts.extend(rails)
        parts.extend(backing)
        for side, face in enumerate(faces):
            visible = masks(lambda m: not m & (1 << face_bits[side]))
            # Keep the recessed skin inside the frame opening. Extending it under the rails
            # also overlaps the perpendicular faceplates at the same depth.
            skin = cabinet_face(side, 2, 2, 14, 14, 2, 14, "dark")
            skin["faces"] = {face: skin["faces"][face]}
            detail = []

            def layer(u, v, u2, v2, front, back, material):
                piece = cabinet_face(side, u, v, u2, v2, front, back, material)
                piece["faces"][face]["uv"] = [0, 0, 16, 16]
                detail.append(piece)

            if name == "graphics_output":
                # Seat the blue socket below the decorative contacts in the dark recess.
                layer(2, 3, 14, 13, 1.76, 2, "graphics_carrier")
                layer(2.4, 4.7, 13.6, 5.8, .16, 1.76, "steel")
                layer(2.4, 5.8, 3.4, 10.35, .16, 1.76, "steel")
                layer(3.4, 9.75, 4.25, 10.35, .16, 1.76, "steel")
                layer(3.4, 10.35, 13.6, 11.3, .16, 1.76, "steel")
                layer(12.6, 5.8, 13.6, 10.35, .16, 1.76, "steel")
                layer(4.25, 5.8, 12.6, 10.35, 1.55, 1.76, "chip")
                contact_y = 6.5 if face in ("up", "down") else 8.9
                socket_y = 9 if face in ("up", "down") else 7.5
                layer(4.3, contact_y, 11.7, contact_y+1, .10, 1.55, "dark")
                for u in (4.75, 6.25, 7.75, 9.25, 10.75):
                    layer(u, contact_y+.2, u+.55, contact_y+.9, .035, .10, "contact")
                layer(6.75, socket_y-1.25, 9.25, socket_y+1.25, .5, 1.55, "socket")
            elif name == "graphics_controller":
                layer(2.3, 2.3, 13.7, 13.7, 1.45, 2, "rail")
                layer(3.1, 5.0, 12.9, 12.7, .80, 1.45, "steel")
                layer(3.6, 5.5, 12.4, 12.2, .55, .80, "controller_display")
                layer(4.1, 3.25, 8, 4.0, 1.0, 1.45, "graphics_lid")
                layer(10.4, 3.15, 12, 4.1, .82, 1.45, "chip")
            else:
                layer(2.05, 2.05, 13.95, 13.95, 1.5, 2, "cpu" if cpu else "graphics_carrier")
                if name == "parallel_unit":
                    dies = ((2.85, 4, 7.55, 12), (8.45, 4, 13.15, 12))
                elif name == "processor":
                    dies = ((4, 4, 12, 12),)
                else:
                    dies = ((3.25, 4.4, 12.75, 11.6),)
                for index, (u, v, u2, v2) in enumerate(dies):
                    left, right = u-.7, u2+.7
                    if name == "parallel_unit":
                        # The two pin carriers meet at the centre of the board.
                        if index == 0:
                            right = 8
                        else:
                            left = 8
                    layer(left, v-.7, right, v2+.7, 1.05, 1.5, "pins")
                    if name == "parallel_unit":
                        inner_faces = (("east","west"), ("west","east"), ("north","south"),
                                       ("south","north"), ("east","west"), ("east","west"))
                        del detail[-1]["faces"][inner_faces[side][index]]
                    layer(u, v, u2, v2, .62, 1.05, "chip")
                    layer(u+.55, v+.6, u2-.55, v2-.6, .28, .62, "spreader")

            face_model = name + "_face_" + face
            custom(face_model, face_materials, detail)
            package.append(skin)
            package.extend(detail)
            parts.append({"when": {"joins": visible}, "apply": {"model": ref(face_model)}})
            if cpu:
                indicator = cabinet_face(side, 3, 12.85, 5.2, 13.65, 1.22, 1.5, "light")
                lights.append(indicator)
                lamp = name + "_lamp_" + face
                custom(lamp, package_materials, [indicator])
                parts.append({"when": {"lit": "true", "joins": visible}, "apply": {"model": ref(lamp)}})
        custom(name, face_materials, package)
        if lights:
            custom(name + "_lit", package_materials, package + lights)
        state(name, {"multipart": parts})

    # VRAM has two populated PCBs in an open cube, with framing only on the exposed perimeter.
    boards=[]
    for y in (4,10):
        boards.append(element([.5,y,.5],[15.5,y+1,15.5],"graphics"))
        for x in (2,8.5):
            for z in (2,9):
                boards.append(element([x,y+1,z],[x+5,y+2.45,z+4.5],"chip"))
                boards.append(element([x+.5,y+2.45,z+.5],[x+2,y+2.55,z+1],"steel"))
    name="graphics_capacity"
    memory_materials = {**materials, "steel": ref("chassis_inlay")}
    custom(name,memory_materials,boards+chassis_rails())
    custom(name+"_boards",memory_materials,boards)
    state(name,{"multipart":[{"when":{"joins":"0"},"apply":{"model":ref(name)}},
                             {"when":{"joins":"|".join(str(i) for i in range(1,65))},"apply":{"model":ref(name+"_boards")}},
                             *rails]})
