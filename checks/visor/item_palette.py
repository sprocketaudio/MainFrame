"""Rebuild physical wearable items from the original full-brightness sprites."""
from io import BytesIO
from pathlib import Path
from subprocess import check_output

from PIL import Image

SOURCE = "9a918647514dc091ff51028de99158f5baf85ee4"
ROOT = Path(__file__).resolve().parents[2]
ITEM = ROOT / "common/src/main/resources/assets/mainframe/textures/item"
APPS = ("navigation", "machine_diagnostics", "biological_analysis", "structural_analysis",
        "cartography", "geological_survey", "threat_analysis", "motion_tracking", "trajectory_prediction")


AUGMENT_BACKING = {(24, 41, 46): (20, 64, 68), (33, 46, 53): (22, 50, 55)}


def tone(image, augment, watch=False):
    result = image.copy()
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = image.getpixel((x, y))
            if not a:
                continue
            if augment and (r, g, b) in AUGMENT_BACKING:
                result.putpixel((x, y), (*AUGMENT_BACKING[r, g, b], a))
                continue
            if watch:
                if x == 14:
                    scale = .80
                elif g - r > 50 and g >= 100:
                    scale = .85
                elif max(r, g, b) >= 90:
                    scale = .92
                else:
                    continue
            elif r > b and (y >= 26 or (augment and x in (3, 4, 27, 28))):
                scale = .80
            elif 6 <= x <= 25 and 5 <= y <= 21 and max(r, g, b) >= 100:
                scale = .85
            elif max(r, g, b) >= 90:
                scale = .92
            else:
                continue
            result.putpixel((x, y), (round(r * scale), round(g * scale), round(b * scale), a))
    return result


def generate():
    files = [ITEM / f"{app}_module.png" for app in APPS]
    files += [ITEM / "dummy_cartridge.png", *sorted(ITEM.glob("*_augment.png"))]
    files.append(ITEM / "smart_watch.png")
    for file in files:
        path = file.relative_to(ROOT).as_posix()
        data = check_output(["git", "show", f"{SOURCE}:{path}"], cwd=ROOT)
        original = Image.open(BytesIO(data)).convert("RGBA")
        watch = file.stem == "smart_watch"
        assert original.size == ((16, 16) if watch else (32, 32))
        updated = tone(original, file.stem.endswith("_augment"), watch)
        current = Image.open(file).convert("RGBA")
        if current == updated:
            yield original, updated
            continue
        if current != original:
            raise ValueError(f"Artwork changed since source revision: {path}")
        updated.save(file)
        yield original, updated


def transparent_glyphs():
    sheet = ITEM.parent / "font/augments.png"
    image = Image.open(sheet).convert("RGBA")
    for y in range(image.height):
        for x in range(image.width):
            if image.getpixel((x, y)) == (24, 41, 46, 255):
                image.putpixel((x, y), (0, 0, 0, 0))
    image.save(sheet)


if __name__ == "__main__":
    list(generate())
    transparent_glyphs()
