#!/usr/bin/env python3
"""Independent V06 decoder: compare every runtime word, studyHeadword flag,
and supplemental pronunciation entry with the authoritative JSON sources."""
import io
import json
import struct
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[1] / "app/src/main/assets"
stream = io.BytesIO((ASSETS / "prepared_vocabulary.bin").read_bytes())


def integer():
    return struct.unpack(">i", stream.read(4))[0]


def raw():
    size = integer()
    assert 0 <= size <= 1048576
    return stream.read(size).decode("utf-8")


assert stream.read(8) == b"LINGOV06"
manifest = json.loads((ASSETS / "dictionary_sources.json").read_text(encoding="utf-8"))
inflections = set(json.loads((ASSETS / "inflection_headwords.json").read_text(encoding="utf-8")).keys())
related_raw = json.loads((ASSETS / "related_pronunciations.json").read_text(encoding="utf-8"))
assert raw() == manifest["vocabularySha256"]
count = integer()
strings = [raw() for _ in range(integer())]
assert len(strings) == len(set(strings))


def reference():
    index = integer()
    assert 0 <= index < len(strings)
    return strings[index]


fields = {
    "examples": ("en", "zh"),
    "collocations": ("en", "zh"),
    "derivatives": ("word", "meaningZh"),
    "confusables": ("word", "meaningZh", "note"),
    "wordForms": ("word", "meaningZh"),
    "synonyms": ("word", "meaningZh", "senseEn"),
}
words = sorted(
    json.loads((ASSETS / "vocabulary.json").read_text(encoding="utf-8")),
    key=lambda w: (w["difficulty"], w["rank"], w["id"]),
)
assert len(words) == count
by_id = {w["id"]: w for w in words}
for source in words:
    for name in ("id", "word", "pronunciationUs", "partOfSpeech", "meaningZh"):
        assert reference() == source[name], (source["word"], name)
    assert integer() == source["difficulty"]
    assert integer() == source["rank"]
    for name, keys in fields.items():
        size = integer()
        assert size == len(source.get(name, []))
        for item in source.get(name, []):
            for key in keys:
                assert reference() == item.get(key, ""), (source["word"], name, key)
    assert reference() == source.get("pronunciationUk", "")
    flag = stream.read(1)
    assert flag in (b"\x00", b"\x01")
    assert (flag == b"\x01") == (source["id"] not in inflections), source["word"]

expected_supp = []
for spelling in sorted(related_raw):
    own = by_id.get(spelling)
    needs_us = not (own and own.get("pronunciationUs", "").strip())
    needs_uk = not (own and own.get("pronunciationUk", "").strip())
    if not needs_us and not needs_uk:
        continue
    row = related_raw[spelling]
    us = (row.get("us") or "").strip() if needs_us else ""
    uk = (row.get("uk") or "").strip() if needs_uk else ""
    if us or uk:
        expected_supp.append((spelling, us, uk))

supp_count = integer()
assert supp_count == len(expected_supp)
for exp in expected_supp:
    assert (reference(), reference(), reference()) == exp

assert stream.read() == b""
print(f"Independent V06 decoder verified {count:,} complete records, {supp_count:,} supplemental readings, and {len(strings):,} unique strings.")
