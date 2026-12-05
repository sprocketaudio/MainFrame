"""Bake the static thermoelectric housing, power socket and cable inventory model."""
from generate_assets import ASSETS, frame, ref, rotations, switch_socket, texture, write_json
from generate_compact_networking import item
from generate_legacy_hardware import box, export, jack


def control_panel(d, lit=False):
    frame(d)
    # Sealed analogue meter and a separate power indicator.
    d.rectangle((2, 3, 10, 11), fill="#172025")
    d.rectangle((3, 4, 9, 9), fill="#bbc1ad")
    for x in (4, 6, 8):
        d.point((x, 5), fill="#555c57")
    d.line((6, 9, 7, 6), fill="#935640")
    d.rectangle((12, 4, 13, 6), fill="#604c2e")
    d.line((12, 4, 12, 5), fill="#d8b66a")
    if lit:
        d.rectangle((12, 4, 13, 5), fill="#ffcf6b")
    d.line((3, 13, 8, 13), fill="#727974")


def contact_plate(d, dark, body, edge, brush):
    d.rectangle((0, 0, 15, 15), fill=dark)
    d.rectangle((1, 1, 14, 14), fill=body)
    d.line((1, 13, 1, 1, 14, 1), fill=edge)
    d.line((4, 6, 10, 6), fill=brush)
    d.line((8, 10, 12, 10), fill=brush)
    for x in (2, 13):
        for y in (2, 13):
            d.point((x, y), fill=dark)


def generate():
    texture("power_jack", lambda d: switch_socket(d, "#b34f49", "#db8e83"))
    texture("generator_meter", control_panel)
    texture("generator_meter_lit", lambda d: control_panel(d, True))
    texture("generator_cold_plate", lambda d: contact_plate(d, "#4a5456", "#939d9c", "#bac1bc", "#889393"))
    texture("generator_hot_plate", lambda d: contact_plate(d, "#75482f", "#b57850", "#dbab7d", "#aa6d48"))

    # Insulating seams around the thermal contacts keep the three silver faces distinct.
    parts = []
    box(parts, [1, 1, 1], [15, 15, 15], "rail")
    box(parts, [2, 0, 2], [14, 1, 14], "copper", ("down", "hot"))
    box(parts, [2, 15, 2], [14, 16, 14], "metal", ("up", "cold"))
    box(parts, [0, 3, 2], [1, 13, 14], "metal", ("west", "cold"))
    box(parts, [15, 3, 2], [16, 13, 14], "metal", ("east", "cold"))
    box(parts, [2, 3, .5], [14, 13, 1], "dark")
    box(parts, [3, 4, .25], [13, 12, .5], "plate", ("north", "meter"))
    jack(parts, "south", (12.5, 12.5, 15), "power")
    name = "thermoelectric_generator"
    export(name, parts, {"cold": "generator_cold_plate", "hot": "generator_hot_plate",
                         "meter": "generator_meter", "power": "power_jack"})
    export(name+"_lit", parts, {"cold": "generator_cold_plate", "hot": "generator_hot_plate",
                                "meter": "generator_meter_lit", "power": "power_jack"})
    facings = rotations(name)
    write_json(ASSETS / "blockstates" / (name + ".json"), {"variants": {
        f"{key},lit={str(lit).lower()}": {**facings[key], "model": ref(name+("_lit" if lit else ""))}
        for key in ("facing=north", "facing=east", "facing=south", "facing=west") for lit in (False,True)}})
    item(name, {"parent": ref(name)})
    from generate_cable_coils import cable_model
    item("power_cable", cable_model(ref("power_cable_jacket"), boot=ref("power_plug")))


if __name__ == "__main__":
    generate()
