"""Bake the repeating PCB as one drawing so traces cross tile boundaries."""
import json
from pathlib import Path

from PIL import Image, ImageDraw


def motherboard_assets():
    root = Path(__file__).resolve().parents[1]
    assets = root / "common/src/main/resources/assets/mainframe"
    textures = assets / "textures/block"
    master = Image.new("RGB", (128, 128), "#24433f")
    draw = ImageDraw.Draw(master)

    def route(points, colour):
        for dx in (-128, 0, 128):
            for dz in (-128, 0, 128):
                draw.line([(x + dx, z + dz) for x, z in points], fill=colour)

    # Several parallel lanes share bends and cross the repeat boundary.
    for shift, colour in ((0, "#33554e"), (3, "#305149"), (6, "#39594f")):
        route([(x, z + shift) for x, z in [
            (0, 15), (27, 15), (34, 8), (72, 8), (84, 20),
            (108, 20), (113, 15), (128, 15)]], colour)
    for shift in (0, 4):
        route([(x, z + shift) for x, z in [
            (0, 92), (18, 92), (33, 77), (64, 77), (76, 89),
            (90, 89), (98, 97), (116, 97), (121, 92), (128, 92)]], "#34544d")
    for x in (9, 12, 103):
        route([(x, 0), (x, 37), (x + 9, 46), (x + 9, 64),
               (x, 73), (x, 128)], "#2b4c46")
    for x, z, length in ((17, 38, 19), (48, 45, 23), (78, 60, 14),
                         (24, 106, 25), (73, 113, 18), (108, 52, 17)):
        for lane in (0, 3, 6):
            route([(x, z + lane), (x+length, z+lane), (x+length+5, z+lane-5)], "#35554d")
            px, pz = (x + length + 5) % 128, z + lane - 5
            draw.point((px, pz), fill="#667363")
        route([(x+5, z), (x+12, z-7), (x+12, z-13)], "#35554d")
        draw.rectangle((x+11,z-15,x+13,z-13), fill="#496256")
        draw.point((x+12,z-14), fill="#223d39")
    master.save(root / "model-source/motherboard_surface.png")
    models = assets / "models/block/pcb"
    models.mkdir(exist_ok=True)
    (textures / "pcb").mkdir(exist_ok=True)
    for z in range(8):
        for x in range(8):
            name = f"tile_{8*z+x}"
            tile = master.crop((16*x, 16*z, 16*x+16, 16*z+16))
            tile.save(textures / "pcb" / (name + ".png"))
            if x == z == 0:
                tile.save(textures / "motherboard_tile.png")
            model = {"parent": "mainframe:block/motherboard_tile",
                     "textures": {"top": "mainframe:block/pcb/" + name}}
            (models / (name + ".json")).write_text(json.dumps(model, indent=2) + "\n")


if __name__ == "__main__":
    motherboard_assets()
