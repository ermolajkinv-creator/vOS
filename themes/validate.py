#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Офлайн-проверка тем V Theme Store версии 1."""

import argparse
import json
from pathlib import Path
import re
import sys
import unicodedata


LIMIT = 32768
RANGES = {
    "version": (1, 1),
    "wallpaper": (0, 11),
    "glass": (0, 100),
    "columns": (4, 6),
    "clock": (0, 1),
    "weight": (200, 800),
    "appearance": (0, 6),
    "lockRefraction": (0, 100),
}
NUMBER_DEFAULTS = {"appearance": 0, "lockRefraction": 72}
REQUIRED = (set(RANGES) - NUMBER_DEFAULTS.keys()) | {"name", "accent", "themedIcons"}
CLOCK_FIELDS = ("dial", "lockDial")
FIELDS = REQUIRED | {"glassEnabled", "frosted", *NUMBER_DEFAULTS, *CLOCK_FIELDS}
# Порядок совпадает с ClockDesign.encode(). Три значения RGB идут без решётки.
DIAL = (
    ("layout", 0, 5), ("family", 0, 7), ("effect", 0, 3),
    ("opacity", 20, 100), ("weight", 200, 800), ("width", 25, 96),
    ("height", 8, 75), ("x", 0, 100), ("y", 0, 100),
    ("color", None, None), ("minuteColor", None, None),
    ("lockWidth", 25, 151), ("rounded", 0, 1), ("italic", 0, 1),
    ("lockColor", None, None),
)


def decode_dial(raw, field="dial"):
    """Проверяет строку часов и приводит её к тому же виду, что и vOS."""
    if type(raw) is not str or len(raw) > 100:
        raise ValueError(f"Для {field} нужна строка длиной до 100 символов")
    values = raw.split(",")
    if len(values) != len(DIAL):
        raise ValueError(f"В {field} должно быть 15 параметров через запятую")
    for i, (key, low, high) in enumerate(DIAL):
        value = values[i]
        if low is None:
            if not re.fullmatch(r"[0-9A-Fa-f]{6}", value):
                raise ValueError(f"В {field} для {key} нужен цвет RRGGBB без знака #")
            values[i] = value.upper()
        else:
            if not re.fullmatch(r"[0-9]{1,3}", value) or not low <= int(value) <= high:
                raise ValueError(f"В {field} для {key} нужно целое число от {low} до {high}")
            values[i] = str(int(value))
    return ",".join(values)


def unique_fields(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Повтор поля {ascii(key)}")
        result[key] = value
    return result


def validate(data):
    """Проверяет байты .vts и возвращает тему с очищенными краями имени."""
    if len(data) > LIMIT:
        raise ValueError("Размер превышает 32768 байт")
    try:
        theme = json.loads(data.decode("utf-8"), object_pairs_hook=unique_fields)
    except UnicodeDecodeError as error:
        raise ValueError("Ожидается UTF-8") from error
    except json.JSONDecodeError as error:
        raise ValueError(f"Ошибка JSON, строка {error.lineno}, столбец {error.colno}") from error
    except RecursionError as error:
        raise ValueError("Слишком глубокая вложенность JSON") from error

    if type(theme) is not dict:
        raise ValueError("Ожидается один объект JSON")
    missing = REQUIRED - theme.keys()
    if missing:
        raise ValueError("Пропущены поля " + ", ".join(sorted(missing)))
    extra = theme.keys() - FIELDS
    if extra:
        raise ValueError("Неизвестные поля " + ", ".join(map(ascii, sorted(extra))))

    for field, default in NUMBER_DEFAULTS.items():
        theme.setdefault(field, default)
    for field in CLOCK_FIELDS:
        if field in theme:
            theme[field] = decode_dial(theme[field], field)
    for key, (low, high) in RANGES.items():
        value = theme[key]
        # bool в Python наследуется от int, но в JSON это отдельный тип.
        if type(value) is not int or not low <= value <= high:
            raise ValueError(f"Поле {key} принимает целые числа от {low} до {high}")
    if theme["weight"] % 50:
        raise ValueError("Значение weight должно быть кратно 50")
    theme.setdefault("glassEnabled", True)
    theme.setdefault("frosted", False)
    for key in ("themedIcons", "glassEnabled", "frosted"):
        if type(theme[key]) is not bool:
            raise ValueError(f"Поле {key} принимает только true или false")
    accent = theme["accent"]
    if type(accent) is not str or not re.fullmatch(r"#[0-9A-Fa-f]{6}", accent):
        raise ValueError("Для accent нужен цвет #RRGGBB")

    theme["accent"] = accent.upper()
    name = theme["name"]
    if type(name) is not str:
        raise ValueError("Поле name должно быть строкой")
    for ch in name:
        if (unicodedata.category(ch) in {"Cc", "Cs"} or
                0x202A <= ord(ch) <= 0x202E or 0x2066 <= ord(ch) <= 0x2069):
            raise ValueError(f"В имени запрещён символ U+{ord(ch):04X}")
    name = name.strip()
    if not 1 <= len(name) <= 40:
        raise ValueError("Длина имени без краевых пробелов должна быть от 1 до 40")
    theme["name"] = name
    return theme


def self_test():
    good = dict(version=1, name="Лёд", accent="#D3aa00", wallpaper=0,
                glass=0, columns=4, clock=0, weight=200, themedIcons=False)

    def encode(theme):
        return json.dumps(theme, ensure_ascii=True).encode("ascii")

    raw = encode(good)
    full = raw.ljust(LIMIT)
    if validate(full) != dict(good, accent="#D3AA00", glassEnabled=True, frosted=False,
                              appearance=0, lockRefraction=72):
        raise RuntimeError("Ошибка проверки граничного размера")
    edge = dict(good, name=" 🪷" + "я" * 39 + " ", wallpaper=11, glass=100,
                columns=6, clock=1, weight=800, themedIcons=True)
    if validate(encode(edge))["name"] != edge["name"].strip():
        raise RuntimeError("Ошибка подсчёта символов имени")

    for enabled in (True, False):
        parsed = validate(encode(dict(good, glassEnabled=enabled, glass=87)))
        if parsed["glassEnabled"] is not enabled or parsed["glass"] != 87:
            raise RuntimeError("Ошибка переключателя жидкого стекла")

    valid_count = 4
    for frosted in (True, False):
        parsed = validate(encode(dict(good, frosted=frosted, glassEnabled=False)))
        if parsed["frosted"] is not frosted or parsed["glassEnabled"]:
            raise RuntimeError("Настройка матового стекла не сохранилась")
        valid_count += 1
    frost = validate(encode(dict(good, appearance=0, wallpaper=5, glass=58,
                                 frosted=True, glassEnabled=True)))
    if (frost["appearance"], frost["wallpaper"], frost["glass"],
            frost["glassEnabled"], frost["frosted"]) != (0, 5, 58, True, True):
        raise RuntimeError("Ошибка проверки параметров матового стекла")
    valid_count += 1
    for mode in range(7):
        parsed = validate(encode(dict(good, appearance=mode)))
        if parsed["appearance"] != mode or any(key in parsed for key in CLOCK_FIELDS):
            raise RuntimeError("У темы без dial изменился режим или появились часы")
        valid_count += 1
    # Толщина внутри dial не привязана к шагу 50 поля weight в объекте темы.
    sample = "005,4,0,100,701,58,57,50,18,ffe5b3,d5cdff,77,1,0,ffdbab"
    dial = "5,4,0,100,701,58,57,50,18,FFE5B3,D5CDFF,77,1,0,FFDBAB"
    for field, other in (("dial", "lockDial"), ("lockDial", "dial")):
        parsed = validate(encode(dict(good, **{field: sample})))
        if parsed[field] != dial or other in parsed:
            raise RuntimeError(f"Ошибка нормализации отдельного поля {field}")
        valid_count += 1
    lock = "3,0,2,95,490,47,73,50,12,F5FCFF,BAD6FC,83,1,0,DAEEFF"
    for value in (0, 68, 72, 100):
        for source in (good, dict(good, lockDial=lock)):
            parsed = validate(encode(dict(source, lockRefraction=value)))
            if parsed["lockRefraction"] != value or parsed.get("lockDial") != source.get("lockDial"):
                raise RuntimeError("Ошибка проверки lockRefraction")
            valid_count += 1
    parsed = validate(encode(dict(good, dial=sample, lockDial=lock.lower())))
    if (parsed["dial"], parsed["lockDial"]) != (dial, lock) or validate(encode(parsed)) != parsed:
        raise RuntimeError("Ошибка сохранения двух независимых циферблатов")
    valid_count += 1
    for bound in (1, 2):
        edge_dial = ",".join(str(item[bound]) if item[bound] is not None
                             else ("000000" if bound == 1 else "FFFFFF") for item in DIAL)
        parsed = validate(encode(dict(good, dial=edge_dial, lockDial=edge_dial)))
        if any(parsed[field] != edge_dial for field in CLOCK_FIELDS):
            raise RuntimeError("Ошибка граничных значений часов")
        valid_count += 1
    for mode, wallpaper, accent, face in (
        (1, 6, "#B19AFF", "5,4,0,100,700,58,57,50,18,FFE5B3,D5CDFF,77,1,0,FFDBAB"),
        (2, 7, "#E53D38", "0,5,0,100,500,78,21,4,18,FFFFFF,FF5449,65,0,0,FFFFFF"),
    ):
        parsed = validate(encode(dict(good, appearance=mode, wallpaper=wallpaper,
                                      accent=accent, dial=face)))
        if (parsed["appearance"], parsed["wallpaper"], parsed["accent"],
                parsed["glassEnabled"], parsed.get("dial")) != (mode, wallpaper, accent, True, face):
            raise RuntimeError(f"Ошибка проверки параметров оформления для режима {mode}")
        valid_count += 1
    invalid = [b'{"glassEnabled":true,"glassEnabled":false,' + raw[1:],
               b'{"frosted":true,"frosted":false,' + raw[1:],
               b'{"appearance":1,"appearance":2,' + raw[1:],
               b'{"lockRefraction":0,"lockRefraction":72,' + raw[1:],
               encode(dict(good, lockdial=lock)),
               encode(dict(good, glassEnabled=False, glass=101)),
               full + b" ", b"\xff", b"\xef\xbb\xbf" + raw, b"[]", b"null",
               raw + raw, b'{"version":1,' + raw[1:], b"[" * 2000 + b"]" * 2000,
               encode(dict(good, url="https://example.invalid"))]
    for field in good:
        invalid.append(encode({k: v for k, v in good.items() if k != field}))
    for field, (low, high) in RANGES.items():
        for value in (low - 1, high + 1, str(low), float(low), True, None):
            invalid.append(encode(dict(good, **{field: value})))
    for field, bad in {
        "name": ["", "  ", "\u00a0", "я" * 41, "a\n", "а\u0085", "\ud800",
                 "а\u202e", "а\u2069", 1],
        "accent": ["#FFF", "#00ABCDFF", "#AAFFG0", "aabbcc", 123456],
        "weight": [225],
        "lockRefraction": [{}, [], "72", False, 72.0],
        "themedIcons": [0, 1, "true", None],
        "glassEnabled": [0, 1, "true", "false", None],
        "frosted": [0, 1, "true", "false", None],
    }.items():
        for value in bad:
            invalid.append(encode(dict(good, **{field: value})))
    for field in CLOCK_FIELDS:
        pair = encode({field: dial})[1:-1]
        invalid.append(b"{" + pair + b"," + pair + b"," + raw[1:])
        for value in (None, 1, True, [], {}, "", dial + ",", dial.rsplit(",", 1)[0], "1" * 101):
            invalid.append(encode(dict(good, **{field: value})))
    for i, (_, low, high) in enumerate(DIAL):
        bad = (["#AA55CC", "FFF", "FFFFFF00", "GG0000", ""] if low is None
               else [str(low-1), str(high+1), "0000", " 1", "1.0", "１", ""])
        for value in bad:
            parts = dial.split(",")
            parts[i] = value
            for field in CLOCK_FIELDS:
                invalid.append(encode(dict(good, **{field: ",".join(parts)})))
    for number, payload in enumerate(invalid, 1):
        try:
            validate(payload)
        except ValueError:
            continue
        raise RuntimeError(f"Принят недопустимый пример №{number}")
    print(f"Самопроверка пройдена. Проверено случаев — {len(invalid) + valid_count}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--self-test", action="store_true", help="сначала проверить валидатор")
    parser.add_argument("paths", nargs="*", type=Path, help="файлы .vts или каталоги")
    args = parser.parse_args()
    if args.self_test:
        self_test()
    files = set()
    for path in args.paths or [Path(__file__).resolve().parent]:
        if path.is_dir():
            files.update(path.rglob("*.vts"))
        else:
            files.add(path)
    if not files:
        parser.error("В указанном каталоге нет файлов .vts")
    failed = False
    for path in sorted(files):
        try:
            if path.suffix != ".vts" or not path.is_file():
                raise ValueError("Ожидается обычный файл с расширением .vts")
            with path.open("rb") as stream:
                validate(stream.read(LIMIT + 1))
            print(f"OK  {path}")
        except (ValueError, OSError) as error:
            print(f"Ошибка  {path} — {error}", file=sys.stderr)
            failed = True
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
