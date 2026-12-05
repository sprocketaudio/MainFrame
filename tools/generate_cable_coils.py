"""Generate the held cable meshes for both NeoForge model loaders."""

from math import cos, hypot, pi, sin

from generate_assets import ASSETS, ref, texture, write_json


def generate_jackets():
    # The mesh provides the main shading. Keep the repeatable jacket detail low contrast.
    for name, base in (("network_cable_jacket", (177, 106, 76)),
                       ("display_cable_jacket", (82, 146, 128)),
                       ("power_cable", (176, 83, 78)),
                       ("power_cable_jacket", (187, 70, 76))):
        def paint(draw, base=base):
            for y in range(16):
                for x in range(16):
                    tone = round(3 * cos(2 * pi * x / 16) + 2 * cos(2 * pi * (x + 2 * y) / 16))
                    draw.point((x, y), fill=tuple(channel + tone for channel in base))
        texture(name, paint)


def mesh(thickness, scale):
    sides = 8
    turns = 1.75
    segments = 56
    radius = 5.1 * scale
    pitch = 1.6 * scale
    start = -5 * pi / 6
    end = start + turns * 2 * pi
    # Each profile is joined to the next using the same ring of vertex indices.
    # Both plugs form part of the tube surface and have no internal faces.
    connector = (
        (.29, .80, .70, "boot"),
        (.94, .87, .72, "boot"),
        (1.10, 1.01, .85, "metal"),
        (1.79, 1.01, .85, "metal"),
        (1.94, .64, .58, "contact"),
        (2.41, .64, .58, "contact"),
    )
    profiles = [(start, -distance * scale, wide * scale, deep * scale, material)
                for distance, wide, deep, material in reversed(connector)]
    profiles.extend((start + (end - start) * i / segments, 0, thickness / 2, thickness / 2, "jacket")
                    for i in range(segments + 1))
    profiles.extend((end, distance * scale, wide * scale, deep * scale, material)
                    for distance, wide, deep, material in connector)

    vertices = ["mtllib cable_coils.mtl"]
    slope = pitch / (2 * pi * radius)
    tangent_length = hypot(1, slope)
    for angle, extension, wide, deep, _ in profiles:
        c, s = cos(angle), sin(angle)
        x = 8 + radius * c - extension * s / tangent_length
        y = 8 + radius * s + extension * c / tangent_length
        z = 8 + pitch * ((angle - start) / (2 * pi) - turns / 2) + extension * slope / tangent_length
        for side in range(sides):
            a = (side + .5) * 2 * pi / sides
            across, along = cos(a), sin(a)
            # Bevelled plug faces use the same eight corners as the jacket.
            if extension:
                across *= 1.08
                along *= 1.08
            pos = (x + c * wide * across - slope * s * deep * along / tangent_length,
                   y + s * wide * across + slope * c * deep * along / tangent_length,
                   z - deep * along / tangent_length)
            vertices.append("v " + " ".join(f"{n / 16:.6f}" for n in pos))

    # Wrap the atlas tile around the jacket and repeat it along the length.
    repeat = 8
    for row in range(repeat + 1):
        for side in range(sides + 1):
            vertices.append(f"vt {side / sides:.6f} {row / repeat:.6f}")
    cap_uv = (repeat + 1) * (sides + 1) + 1
    for side in range(sides):
        a = (side + .5) * 2 * pi / sides
        vertices.append(f"vt {.5 + .5 * cos(a):.6f} {.5 + .5 * sin(a):.6f}")

    for ring in range(len(profiles) - 1):
        first, second = profiles[ring], profiles[ring + 1]
        material = second[4] if ring >= len(connector) else first[4]
        vertices.append(f"usemtl {material}")
        row = (ring - len(connector)) % repeat if material == "jacket" else 0
        next_row = row + 1 if material == "jacket" else repeat
        for side in range(sides):
            next_side = (side + 1) % sides
            face = ((ring, side, row, side), (ring, next_side, row, side + 1),
                    (ring + 1, next_side, next_row, side + 1), (ring + 1, side, next_row, side))
            vertices.append("f " + " ".join(f"{r * sides + j + 1}/{v * (sides + 1) + u + 1}"
                                            for r, j, v, u in face))

    vertices.append("usemtl contact")
    for ring, reverse in ((0, True), (len(profiles) - 1, False)):
        # Three quads tile the octagonal plug end, sharing the rim with its sides.
        for face in ((0, 1, 2, 3), (0, 3, 4, 7), (4, 5, 6, 7)):
            order = reversed(face) if reverse else face
            vertices.append("f " + " ".join(f"{ring * sides + side + 1}/{cap_uv + side}" for side in order))
    return "\n".join(vertices) + "\n"


def cable_model(jacket, patch=False, boot=None):
    coil = "patch_lead_coil" if patch else "cable_coil"
    textures = {"jacket": jacket}
    if boot is not None:
        textures["boot"] = boot
    # Declare the loader on the concrete model so both NeoForge versions bake the mesh.
    return {"parent": f"mainframe:item/{coil}", "loader": "neoforge:obj",
            "model": f"mainframe:models/item/{coil}.obj", "flip_v": True,
            "automatic_culling": False, "textures": textures}


def generate():
    generate_jackets()
    folder = ASSETS / "models/item"
    materials = ("jacket", "boot", "metal", "contact")
    (folder / "cable_coils.mtl").write_text("\n".join(
        f"newmtl {name}\nKd 1 1 1\nmap_Kd #{name}\n" for name in materials), encoding="utf-8")
    for name, thickness, scale in (("cable_coil", 1.35, 1), ("patch_lead_coil", .82, .78)):
        (folder / f"{name}.obj").write_text(mesh(thickness, scale), encoding="utf-8")
        write_json(folder / f"{name}.json", {"parent": "minecraft:block/block", "textures": {
            "particle": "#jacket", "boot": ref("case"), "metal": ref("panel_metal"), "contact": ref("trace_metal")},
            "display": {
                "gui": {"rotation": [15, -19, -11]},
                "firstperson_righthand": {"rotation": [0, -24, 12], "translation": [1.4, 1.6, .4], "scale": [.75] * 3},
                "firstperson_lefthand": {"rotation": [0, 24, -12], "translation": [1.4, 1.6, .4], "scale": [.75] * 3},
                "thirdperson_righthand": {"rotation": [10, 72, 0], "translation": [0, 2.5, .5], "scale": [.65] * 3},
                "thirdperson_lefthand": {"rotation": [10, -72, 0], "translation": [0, 2.5, .5], "scale": [.65] * 3}}})
