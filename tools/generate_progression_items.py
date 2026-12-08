"""Draw MainFrame's manufactured components and Precision Pickaxe textures."""
from pathlib import Path

from PIL import Image, ImageDraw

OUT = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/mainframe/textures/item"


def plate():
    image = Image.new("RGBA", (16, 16))
    draw = ImageDraw.Draw(image)
    draw.rectangle((1, 3, 14, 12), fill="#263238")
    draw.rectangle((2, 4, 13, 10), fill="#9caeb5")
    draw.line((2, 4, 13, 4), fill="#e1e9ea")
    draw.line((2, 6, 10, 6), fill="#b4c4ca")
    draw.line((6, 8, 13, 8), fill="#a8bbc1")
    draw.line((2, 10, 13, 10), fill="#778b96")
    draw.line((2, 11, 13, 11), fill="#50626b")
    for x in (4, 10):
        draw.rectangle((x, 10, x + 1, 12), fill="#905840")
        draw.line((x, 10, x + 1, 10), fill="#dcaa82")
    return image


def substrate():
    image = Image.new("RGBA", (16, 16))
    draw = ImageDraw.Draw(image)
    draw.rectangle((1, 3, 14, 12), fill="#182d31")
    draw.rectangle((2, 4, 13, 10), fill="#245351")
    draw.line((2, 4, 13, 4), fill="#4b7974")
    draw.line((2, 5, 2, 10), fill="#376862")
    draw.line((2, 11, 13, 11), fill="#39635d")
    for x in (4, 7, 10):
        draw.rectangle((x, 9, x + 1, 10), fill="#93674f")
        draw.line((x, 9, x + 1, 9), fill="#c49872")
    return image


def draw_lens(draw, x, y):
    def octagon(inset, color):
        a, b = inset, 11 - inset
        cut = max(1, 3 - inset)
        draw.polygon([(x + i, y + j) for i, j in (
            (a + cut, a), (b - cut, a), (b, a + cut), (b, b - cut),
            (b - cut, b), (a + cut, b), (a, b - cut), (a, a + cut)
        )], fill=color)

    octagon(0, "#253137")
    octagon(1, "#788b92")
    draw.line((x + 3, y + 1, x + 8, y + 1), fill="#c2cdd0")
    draw.line((x + 3, y + 10, x + 8, y + 10), fill="#4a5b64")
    octagon(2, "#15363e")
    octagon(3, "#2d7c83")
    draw.line([(x + 3, y + 5), (x + 4, y + 4), (x + 6, y + 3)], fill="#bdeee4")
    draw.line((x + 6, y + 8, x + 8, y + 7), fill="#5cbab3")
    draw.point((x + 8, y + 5), fill="#3e9497")


def lens():
    image = Image.new("RGBA", (16, 16))
    draw_lens(ImageDraw.Draw(image), 2, 2)
    return image


def pickaxe():
    image = Image.new("RGBA", (16, 16), "#35444c")
    draw = ImageDraw.Draw(image)
    draw.rectangle((2, 2, 13, 13), fill="#263238")
    draw_lens(draw, 2, 2)
    for x, colors in (
        (0, ("#263238", "#39484e", "#516269")),
        (14, ("#56707a", "#74838a", "#9baaaf")),
        (15, ("#376966", "#4b8d88", "#69aaa1")),
    ):
        for y in range(16):
            draw.point((x, y), fill=colors[2 if y in (1, 6, 11) else 0 if y in (4, 9, 14) else 1])
    return image


if __name__ == "__main__":
    for name, render in (
        ("conductive_plate", plate),
        ("electronic_substrate", substrate),
        ("optical_lens", lens),
        ("precision_pickaxe", pickaxe),
    ):
        render().save(OUT / f"{name}.png")
