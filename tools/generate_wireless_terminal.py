"""Draw the 16 × 16 Wireless Terminal item texture with Pillow."""

from pathlib import Path

from PIL import Image, ImageDraw


def main():
    image = Image.new("RGBA", (16, 16))
    draw = ImageDraw.Draw(image)
    outline, body, bevel = "#20272c", "#323d44", "#505e64"
    metal, screen, screen_edge = "#74838a", "#283f3b", "#365e54"
    teal, bright = "#518779", "#8bc7af"

    # Stub antenna and its mounting block.
    draw.line((12, 2, 12, 5), fill=outline, width=2)
    draw.point((12, 2), fill=metal)
    draw.point((12, 3), fill=bevel)
    draw.rectangle((11, 4, 14, 5), fill=outline)

    # Wide housing with a top lip and a shaded lower edge.
    draw.rectangle((2, 4, 12, 13), fill=outline)
    draw.rectangle((1, 5, 14, 12), fill=outline)
    draw.rectangle((2, 5, 13, 11), fill=body)
    draw.line((2, 5, 12, 5), fill=bevel)
    draw.line((2, 6, 2, 10), fill=bevel)
    draw.line((3, 12, 12, 12), fill=bevel)

    # Recessed widescreen on the left, grip and controls on the right.
    draw.rectangle((3, 6, 10, 11), fill=outline)
    draw.rectangle((4, 7, 9, 10), fill=screen)
    draw.line((4, 7, 9, 7), fill=screen_edge)
    draw.line((5, 8, 7, 8), fill=bright)
    draw.line((5, 9, 8, 9), fill=teal)
    draw.point((9, 10), fill=teal)
    draw.line((11, 6, 11, 11), fill=outline)
    draw.point((12, 7), fill=bright)
    draw.line((12, 9, 13, 9), fill=metal)
    draw.line((12, 11, 13, 11), fill=bevel)

    root = Path(__file__).resolve().parents[1]
    texture = root / "common/src/main/resources/assets/mainframe/textures/item/wireless_terminal.png"
    image.save(texture, optimize=True)


if __name__ == "__main__":
    main()
