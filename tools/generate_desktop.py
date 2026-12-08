"""Build the native-pixel desktop sprites and Minecraft nine-slice metadata."""
from pathlib import Path
import json
import sys
from PIL import Image, ImageDraw

DEST = Path(__file__).resolve().parents[1] / "common/src/main/resources/assets/mainframe/textures/gui/sprites/desktop"
DEST.mkdir(parents=True, exist_ok=True)


def bevel(name, size, light, dark):
    image = Image.new("RGBA", (size, size))
    pen = ImageDraw.Draw(image)
    last = size - 1
    pen.rectangle((0, 0, last, last), outline="#101b20")
    pen.line([(1, last-1), (1, 1), (last-1, 1)], fill=light)
    pen.line([(2, last-1), (last-1, last-1), (last-1, 2)], fill=dark)
    image.save(DEST / (name + ".png"))
    scaling = {"type":"nine_slice", "width":size, "height":size, "border":2}
    (DEST / (name + ".png.mcmeta")).write_text(json.dumps({"gui":{"scaling":scaling}}, indent=2)+"\n")


def glyph(name, rows, palette=None):
    if palette is None:
        palette = {"#":"#dceade", "+":"#83b5ab", "*":"#edb06a", ".":"#24383d","!":"#d95938","o":"#aa672e"}
    image = Image.new("RGBA", (len(rows[0]), len(rows)))
    for y, row in enumerate(rows):
        for x, char in enumerate(row):
            if char in palette:
                image.putpixel((x, y), tuple(bytes.fromhex(palette[char][1:])) + (255,))
    image.save(DEST / (name + ".png"))


def control_icons():
    # The restart sprite is hand-maintained and intentionally excluded.
    icons = {
        "close": ["            ", "            ", "            ", "   #    #   ", "    #  #    ", "     ##     ", "     ##     ", "    #  #    ", "   #    #   ", "            ", "            ", "            "],
        "help_button": ["            ", "            ", "    ####    ", "   #    #   ", "        #   ", "       #    ", "      #     ", "      #     ", "            ", "      #     ", "            ", "            "],
        "minimise": ["            ", "            ", "            ", "            ", "            ", "            ", "            ", "            ", "   ######   ", "            ", "            ", "            "],
        "maximise": ["            ", "            ", "            ", "   ######   ", "   #    #   ", "   #    #   ", "   #    #   ", "   #    #   ", "   ######   ", "            ", "            ", "            "],
        "restore": ["            ", "            ", "    #####   ", "    #   #   ", "   #####    ", "   #   ##   ", "   #   #    ", "   #   #    ", "   #####    ", "            ", "            ", "            "],
        "check": ["            ", "            ", "            ", "        #   ", "       #    ", "      #     ", "   # #      ", "    #       ", "            ", "            ", "            ", "            "],
    }
    for name, rows in icons.items():
        glyph(name, rows)
    glyph("batch_confirm", icons["check"])
    glyph("batch_confirm_disabled", icons["check"], {"#": "#829590"})


control_icons()
if __name__ == "__main__" and sys.argv[1:] == ["--batch-icons"]:
    sys.exit()


bevel("frame", 9, "#8aa49d", "#32444a")
bevel("raised", 7, "#758e89", "#25393b")
bevel("inset", 7, "#223133", "#68817a")
bevel("panel", 7, "#526868", "#1a282e")
glyph("grip", ["      +","       ","    + +","       ","  + + +","       ","+ + + +"])
glyph("settings", ["            "," .+..+..+.  ","  +  #  +   "," ### # +++  "," +++ # +++  ","  +  #  +   ","  + ### +   ","  + +++ +   ","  +  +  +   "," .+..+..+.  ","            ","            "])

glyph("help", [" +######+ "," +.++++.+ "," +. ## .+ "," +.  # .+ "," +. #  .+ "," +.    .+ "," +. #  .+ "," +.++++.+ "," +######+ ","          "])
glyph("sensor", ["   +++   "," ++   ++ ","+  +#+  +"," ++   ++ ","   +++   "])
glyph("actuator", ["   **    ","  **     "," ******  ","    **   ","   **    "])
glyph("group", ["   +++   ","    +    "," +++++++ "," +  +  + "," #  #  # "])
glyph("heat_warm", ["          ","          ","          ","     o    ","    o*    ","   o**o   ","   ***o   ","    oo    ","          ","          "])
glyph("heat_hot", ["     !    ","    !!    ","  ! !! !  ","  !!!!!!! "," !!!!!*!! "," !!!***!! ","  !****!  ","  !!**!!  ","   !!!!   ","          "])
diagnostic_triangle = [
    "     #     ",
    "    ###    ",
    "    #.#    ",
    "   ##.##   ",
    "   ##.##   ",
    "  #######  ",
    "  ###.###  ",
    " ######### ",
    "###########",
]
glyph("diagnostic_warning", diagnostic_triangle, {"#": "#ffc774", ".": "#223136"})
glyph("diagnostic_error", diagnostic_triangle, {"#": "#ff9990", ".": "#223136"})
glyph("thermometer", ["   ++    ","   #+    ","   #+    ","   #+    ","  +##+   ","  +##+   ","   ++    "])
glyph("work", [" + + + + ","+#######+"," #+++++# ","+#+   +#+"," #+++++# ","+#######+"," + + + + "])
glyph("ram", ["+++++++++","+#.#.#.#+","+#.#.#.#+","+++++++++"," * * * * "])
glyph("drive", [" +++++++ "," +#####+ "," +#   #+ "," +#   #+ "," +#####+ "," ++++*++ "])

glyph("disk_save", [
    "            ", "     #      ", "     #      ", "   + # +    ",
    "    +#+     ", "     +      ", "  +++++++   ", "  +.....+   ",
    "  +...#.+   ", "  +++++++   ", "            ", "            ",
])
glyph("log_out", [
    "            ", " ++++++     ", " +    +     ", " +      #   ",
    " +       #  ", " +   ###### ", " +       #  ", " +      #   ",
    " +    +     ", " ++++++     ", "            ", "            ",
])
glyph("disk_load", [
    "            ", "     +      ", "    +#+     ", "   + # +    ",
    "     #      ", "     #      ", "  +++++++   ", "  +.....+   ",
    "  +...#.+   ", "  +++++++   ", "            ", "            ",
])

glyph("processes", ["            "," .++++++++. "," +........+ "," +.**.###.+ "," +........+ "," +.++.##..+ "," +........+ "," +.++.###.+ "," +........+ "," .++++++++. ","            ","            "])
glyph("mining", ["            ","   + + +    "," .+++++++.  "," +#+...+#+  ","  +.##..+   "," +#+.#*.#+  ","  +..o*.+   "," .++++*++.  ","   + + *    ","        *   ","            ","            "])

tile = Image.new("RGBA", (16, 16), "#274044")
pen = ImageDraw.Draw(tile)
pen.rectangle((1, 1, 14, 14), fill="#334f52", outline="#4d6e6e")
for x, y, dx, dy in ((0, 0, 1, 1), (15, 0, -1, 1), (0, 15, 1, -1), (15, 15, -1, -1)):
    pen.line((x + 2*dx, y, x, y, x, y + 2*dy), fill="#8abbb1")
tile.save(DEST / "signature_tile.png")
grid = Image.new("RGBA", (16, 16))
pen = ImageDraw.Draw(grid)
for y in (4, 8, 12):
    pen.line((2, y, 13, y), fill=(157, 220, 204, 39))
pen.point((13, 2), fill=(180, 232, 215, 165))
grid.save(DEST / "signature_grid.png")
glyph("manufacturing", ["            ","  +++   ++  ","  +.++  +#  ","  +..++ +#  ","  +...+++#+ ","  +.......+ ","  +.*.*.*.+ ","  +.......+ ","  +#######+ ","  .+++++++. ","            ","            "])
glyph("table_open", ["       ","       "," +++++ ","  +++  ","   +   ","       ","       "])
glyph("table_closed", ["       ","  +    ","  ++   ","  +++  ","  ++   ","  +    ","       "])

glyph("folder", ["            "," ****       "," *+++*****  "," *.......*  "," ********** "," *++++++++* "," *........* "," *........* "," *........* "," ********** ","            ","            "])


def checkbox(checked, state):
    image = Image.new("RGBA", (10, 10))
    pen = ImageDraw.Draw(image)
    edge = {"idle": "#718886", "hover": "#a8c8c0", "disabled": "#455456"}[state]
    pen.rectangle((0, 0, 9, 9), fill="#18272a", outline=edge)
    pen.line((1, 8, 8, 8, 8, 1), fill="#3b5353")
    if checked:
        pen.line([(2, 4), (4, 6), (7, 2)], fill="#69827c" if state=="disabled" else "#b6ded1", width=2)
    image.save(DEST / ("checkbox_" + ("on_" if checked else "off_") + state + ".png"))

for checked in (False, True):
    for state in ("idle", "hover", "disabled"):
        checkbox(checked, state)
