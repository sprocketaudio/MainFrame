"""Check English labels used by both Mainframe builds without starting a client."""

import json
import re
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MODULES = ("common", "core", "platform/1.21.1", "platform/26.1.2")
LANG = ROOT / "common/src/main/resources/assets/mainframe/lang/en_us.json"
PUNCTUATION = re.compile(r"[\u2013\u2014]|\\u+201[34]", re.IGNORECASE)
RETIRED_NAMES = re.compile(r"\b(?:MB Controller|Motherboard Controller|Wireless Access Point|Quantum Bridge|UMV)\b", re.I)
DIRECT = re.compile(r'\b(?:translatable|getTranslatedString|actionBar|I18n\.get)\(\s*(?:\w+,\s*)?"((?:(?:block|item|gui)\.)?mainframe\.[\w.]+)"\s*[,)]')
HELPERS = {
    "StationScreenBase": {"tr": "station", "prod": "station.production", "hw": "hardware.ui", "processTitle": "station.process"},
    "DesktopReference": {"text": "help"},
    "BoardGuide": {"tr": "board"},
    "CpuInspection": {"tr": "inspect"},
    "CablePreview": {"message": "wire"},
    "DesktopColourPicker": {"label": "station"},
    "DashboardTemplates": {"label": "station"},
    "DashboardPainter": {"label": "station"},
}


def unique(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate English translation: {key}")
        result[key] = value
    return result


def main():
    english = json.loads(LANG.read_text(encoding="utf-8"), object_pairs_hook=unique)
    errors = []
    for key, value in english.items():
        if not isinstance(value, str) or not value.strip() or value == key:
            errors.append(f"{key}: empty or untranslated")
        elif RETIRED_NAMES.search(value):
            errors.append(f"{key}: refers to retired equipment or an external viewer")
        elif re.search(r"%(?:\d+\$)?s", value) and "%" in re.sub(r"%%|%(?:\d+\$)?s", "", value):
            errors.append(f"{key}: invalid percent escape in formatted text")
    checked = 0
    for module in MODULES:
        for path in (ROOT / module / "src").rglob("*"):
            if path.suffix not in {".java", ".json", ".toml", ".mcmeta", ".txt", ".properties", ".md"}:
                continue
            source = path.read_text(encoding="utf-8")
            for match in PUNCTUATION.finditer(source):
                line = source.count("\n", 0, match.start()) + 1
                errors.append(f"{path.relative_to(ROOT)}:{line}: prohibited punctuation")
            if path.suffix != ".java" or "main" not in path.parts:
                continue
            refs = set(DIRECT.findall(source))
            for helper, family in HELPERS.get(path.stem, {}).items():
                pattern = rf'(?<![\w.]){helper}\(\s*"([\w.]+)"\s*[,)]'
                refs.update(f"mainframe.{family}.{key}" for key in re.findall(pattern, source))
            if path.stem == "StarterRule":
                inputs = re.search(r"enum Input\s*\{([^;]+);", source).group(1).split(",")
                refs.update(f"gui.mainframe.input.{ordinal}" for ordinal in range(len(inputs)))
            if path.stem in {"NetworkConfig", "ControlRoomLimits"}:
                for key in re.findall(r'\.(?:defineInRange|push)\("([\w]+)"', source):
                    refs.update((f"mainframe.configuration.{key}", f"mainframe.configuration.{key}.tooltip"))
            for key in sorted(refs - english.keys()):
                errors.append(f"{path.name}: missing English translation for {key}")
            checked += len(refs)
    if errors:
        raise SystemExit("\n".join(errors))
    print(f"{len(english)} English strings and {checked} source references checked; punctuation scan passed.")


if __name__ == "__main__":
    main()
