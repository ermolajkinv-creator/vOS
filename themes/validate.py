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
    "wallpaper": (0, 4),
    "glass": (0, 100),
    "columns": (4, 6),
    "clock": (0, 1),
    "weight": (200, 800),
}
REQUIRED = set(RANGES) | {"name", "accent", "themedIcons"}
FIELDS = REQUIRED | {"glassEnabled"}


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

    for key, (low, high) in RANGES.items():
        value = theme[key]
        # bool в Python наследуется от int, но в JSON это отдельный тип.
        if type(value) is not int or not low <= value <= high:
            raise ValueError(f"Поле {key} принимает целые числа от {low} до {high}")
    if theme["weight"] % 50:
        raise ValueError("Значение weight должно быть кратно 50")
    theme.setdefault("glassEnabled", True)
    for key in ("themedIcons", "glassEnabled"):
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
    if validate(full) != dict(good, accent="#D3AA00", glassEnabled=True):
        raise RuntimeError("Ошибка проверки граничного размера")
    edge = dict(good, name=" 🪷" + "я" * 39 + " ", wallpaper=4, glass=100,
                columns=6, clock=1, weight=800, themedIcons=True)
    if validate(encode(edge))["name"] != edge["name"].strip():
        raise RuntimeError("Ошибка подсчёта символов имени")

    for enabled in (True, False):
        parsed = validate(encode(dict(good, glassEnabled=enabled, glass=87)))
        if parsed["glassEnabled"] is not enabled or parsed["glass"] != 87:
            raise RuntimeError("Ошибка переключателя жидкого стекла")

    invalid = [b'{"glassEnabled":true,"glassEnabled":false,' + raw[1:],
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
        "themedIcons": [0, 1, "true", None],
        "glassEnabled": [0, 1, "true", "false", None],
    }.items():
        for value in bad:
            invalid.append(encode(dict(good, **{field: value})))
    for number, payload in enumerate(invalid, 1):
        try:
            validate(payload)
        except ValueError:
            continue
        raise RuntimeError(f"Принят недопустимый пример №{number}")
    print(f"Самопроверка пройдена. Проверено случаев — {len(invalid) + 4}")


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
