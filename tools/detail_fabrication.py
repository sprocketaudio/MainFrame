"""Paint native-pixel fabrication panels and map them onto the existing model faces."""

import json
from pathlib import Path

from PIL import Image, ImageDraw


ASSETS = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/mainframe"
TEXTURES = ASSETS / "textures/block"
MODELS = ASSETS / "models/block"
ATLAS_SIZE = 32


def paste_panel(atlas, panel, x, y):
    # Pad the UV islands by a pixel so filtered edges sample the same material.
    w, h = panel.size
    atlas.paste(panel.crop((0, 0, 1, h)), (x - 1, y))
    atlas.paste(panel.crop((w - 1, 0, w, h)), (x + w, y))
    atlas.paste(panel.crop((0, 0, w, 1)), (x, y - 1))
    atlas.paste(panel.crop((0, h - 1, w, h)), (x, y + h))
    atlas.putpixel((x - 1, y - 1), panel.getpixel((0, 0)))
    atlas.putpixel((x + w, y - 1), panel.getpixel((w - 1, 0)))
    atlas.putpixel((x - 1, y + h), panel.getpixel((0, h - 1)))
    atlas.putpixel((x + w, y + h), panel.getpixel((w - 1, h - 1)))
    atlas.paste(panel, (x, y))
    return [edge * 16 / ATLAS_SIZE for edge in (x, y, x + w, y + h)]


def top_panel(depth):
    image = Image.new("RGB", (10, depth), "#454545")
    draw = ImageDraw.Draw(image)
    lower = depth - 3
    draw.rectangle((1, 2, 8, lower), fill="#393939")
    draw.rectangle((2, 3, 7, lower - 1), fill="#414141")
    draw.line((2, lower, 7, lower), "#4c4c4c")
    for x in (2, 7):
        for y in (3, lower - 1):
            draw.point((x, y), fill="#5c5c5c")
    return image


def rear_panel(height):
    image = Image.new("RGB", (12, height), "#292929")
    draw = ImageDraw.Draw(image)
    draw.rectangle((2, 5, 9, height - 3), fill="#323232", outline="#202020")
    for y in range(6, height - 3, 2):
        draw.line((4, y, 7, y), "#1e1e1e")
        draw.line((4, y + 1, 7, y + 1), "#393939")
    draw.point((3, 6), fill="#505050")
    draw.point((8, height - 4), fill="#505050")
    return image


def press_faces(atlas):
    front = Image.new("RGB", (10, 2), "#454545")
    draw = ImageDraw.Draw(front)
    draw.line((0, 1, 9, 1), "#393939")
    draw.line((3, 0, 8, 0), "#484848")
    shaft = Image.new("RGB", (4, 3), "#777777")
    draw = ImageDraw.Draw(shaft)
    draw.line((0, 0, 3, 0), "#606060")
    draw.line((0, 1, 0, 2), "#858585")
    draw.line((3, 1, 3, 2), "#686868")
    head = Image.new("RGB", (6, 1), "#707070")
    ImageDraw.Draw(head).line((1, 0, 4, 0), "#858585")
    return (paste_panel(atlas, front, 1, 17), paste_panel(atlas, shaft, 17, 17),
            paste_panel(atlas, head, 17, 23))


def laser_faces(atlas):
    front_uv = []
    for y, lens in ((17, "#435761"), (22, "#70a8af")):
        front = Image.new("RGB", (10, 3), "#292929")
        draw = ImageDraw.Draw(front)
        draw.line((1, 2, 8, 2), "#353535")
        draw.line((1, 1, 4, 1), "#222222")
        draw.line((5, 1, 8, 1), "#1c2225")
        draw.line((6, 1, 7, 1), lens)
        front_uv.append(paste_panel(atlas, front, 1, y))
    emitter = Image.new("RGB", (4, 2), "#797979")
    draw = ImageDraw.Draw(emitter)
    draw.line((0, 1, 3, 1), "#525a5d")
    draw.line((1, 1, 2, 1), "#567180")
    side = Image.new("RGB", (2, 2), "#797979")
    ImageDraw.Draw(side).line((0, 1, 1, 1), "#525f66")
    return front_uv, paste_panel(atlas, emitter, 17, 17), paste_panel(atlas, side, 24, 17)


def map_faces(model_name, texture_name, details):
    path = MODELS / f"{model_name}.json"
    model = json.loads(path.read_text(encoding="utf-8"))
    model["textures"]["detail"] = f"mainframe:block/{texture_name}"
    for origin, end, directions, uv, *material in details:
        part, = (element for element in model["elements"]
                 if element["from"] == origin and element["to"] == end)
        for direction in directions:
            part["faces"][direction].update(texture=material[0] if material else "#detail", uv=uv)
    path.write_text(json.dumps(model, indent=2) + "\n", encoding="utf-8")


def generate():
    press = Image.new("RGB", (ATLAS_SIZE, ATLAS_SIZE), "#414141")
    press_top = paste_panel(press, top_panel(13), 1, 1)
    press_rear = paste_panel(press, rear_panel(11), 16, 1)
    front, shaft, head = press_faces(press)
    press_name = "industrial_press_detail"
    press.save(TEXTURES / f"{press_name}.png")
    press_body = [
        ([3, 14, 3], [13, 16, 16], ("up",), press_top),
        ([2, 3, 12], [14, 14, 16], ("south",), press_rear),
        ([3, 14, 3], [13, 16, 16], ("north",), front),
        ([10, 14.5, 2.9], [12.5, 15.5, 3], ("north",), [2.5, 7, 5, 8], "#indicator"),
    ]
    press_shaft = ([6, 11, 5], [10, 14, 9], ("north", "south", "west", "east"), shaft)
    press_head = ([5, 10, 4], [11, 11, 10], ("north", "south", "west", "east"), head)
    map_faces("industrial_press", press_name, [*press_body, press_shaft, press_head])
    for model in ("industrial_press_frame", "industrial_press_lit"):
        map_faces(model, press_name, press_body)
    map_faces("industrial_press_shaft", press_name, [press_shaft])
    map_faces("industrial_press_head", press_name, [press_head])

    laser = Image.new("RGB", (ATLAS_SIZE, ATLAS_SIZE), "#414141")
    laser_top = paste_panel(laser, top_panel(10), 1, 1)
    laser_rear = paste_panel(laser, rear_panel(12), 16, 1)
    fronts, emitter, sides = laser_faces(laser)
    laser_name = "laser_fabricator_detail"
    laser.save(TEXTURES / f"{laser_name}.png")
    for model, front_uv in zip(("laser_fabricator", "laser_fabricator_lit"), fronts):
        map_faces(model, laser_name, [
            ([3, 14, 6], [13, 15, 16], ("up",), laser_top),
            ([2, 2, 13], [14, 14, 16], ("south",), laser_rear),
            ([3, 11, 4], [13, 14, 8], ("north",), front_uv),
            ([6, 9, 5], [10, 11, 7], ("north", "south"), emitter),
            ([6, 9, 5], [10, 11, 7], ("west", "east"), sides),
        ])


if __name__ == "__main__":
    generate()
