#!/usr/bin/env python3
"""Compile the validated source vocabulary, inflection headword flags, and
supplemental pronunciations into one unified offline runtime package (LINGOV06).

Run after vocabulary updates and after a Room schema change. No network or third-
party packages are used. --check verifies source, schema, hashes and every decoded
binary & SQLite record without rewriting assets.
"""
import argparse
import gzip
import hashlib
import io
import json
from pathlib import Path
import sqlite3
import struct
import tempfile

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
MANIFEST = ASSETS / "prepared_vocabulary.json"
DATABASE = ASSETS / "prepared_vocabulary.db"
BINARY = ASSETS / "prepared_vocabulary.bin"
MAGIC = b"LINGOV06"
FORMAT_VERSION = 6
RUNTIME_VOCAB_VERSION = "6"
LIST_FIELDS = {
    "examples": ("en", "zh"),
    "collocations": ("en", "zh"),
    "derivatives": ("word", "meaningZh"),
    "confusables": ("word", "meaningZh", "note"),
    "wordForms": ("word", "meaningZh"),
    "synonyms": ("word", "meaningZh", "senseEn"),
}


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def source():
    manifest = json.loads((ASSETS / "dictionary_sources.json").read_text(encoding="utf-8"))
    source_hash = sha256(ASSETS / "vocabulary.json")
    assert source_hash == manifest["vocabularySha256"], "source vocabulary hash mismatch"
    words = json.loads((ASSETS / "vocabulary.json").read_text(encoding="utf-8"))
    assert len(words) == manifest["wordCount"] > 0
    assert len({word["id"] for word in words}) == len(words)
    for word in words:
        assert word["id"] == word["word"].strip() and 1 <= word["difficulty"] <= 10
        assert word["meaningZh"].strip()
    inflections = set(json.loads((ASSETS / "inflection_headwords.json").read_text(encoding="utf-8")).keys())
    related_raw = json.loads((ASSETS / "related_pronunciations.json").read_text(encoding="utf-8"))
    # Matches Room's clustered ordering (difficulty band -> frequency -> id) for page locality.
    words.sort(key=lambda word: (word["difficulty"], word["rank"], word["id"]))
    by_id = {word["id"]: word for word in words}
    # Pre-filter supplemental pronunciations identically to RelatedPronunciationCodec.read:
    # retain only accents absent from the main vocabulary index.
    supplemental = []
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
            supplemental.append((spelling, us, uk))
    schemas = ROOT / "app/schemas/com.yuxuan.lingo.data.LearningDatabase"
    schema_path = max(schemas.glob("*.json"), key=lambda path: int(path.stem))
    schema = json.loads(schema_path.read_text(encoding="utf-8"))["database"]
    return manifest, source_hash, words, inflections, supplemental, schema


def runtime_word(word, inflections=None):
    """Explicit allowlist of runtime learning fields, including studyHeadword flag."""
    result = {
        key: word.get(key, "")
        for key in ("id", "word", "pronunciationUs", "pronunciationUk", "partOfSpeech", "meaningZh", "difficulty", "rank")
    }
    for name, fields in LIST_FIELDS.items():
        result[name] = [{key: item.get(key, "") for key in fields} for item in word.get(name, [])]
    if inflections is not None:
        result["studyHeadword"] = word["id"] not in inflections
    else:
        result["studyHeadword"] = bool(word.get("studyHeadword", True))
    return result


def compact_payload(word):
    """Omit empty optional lists/strings and default studyHeadword=True in SQLite JSON."""
    result = {
        key: word[key]
        for key in ("id", "word", "pronunciationUs", "partOfSpeech", "meaningZh", "difficulty", "rank")
    }
    if word.get("pronunciationUk"):
        result["pronunciationUk"] = word["pronunciationUk"]
    if not word.get("studyHeadword", True):
        result["studyHeadword"] = False
    for name in LIST_FIELDS:
        items = word.get(name, [])
        if items:
            if name == "synonyms":
                result[name] = [
                    {k: v for k, v in item.items() if k != "senseEn" or v}
                    for item in items
                ]
            else:
                result[name] = items
    return result


def credits_bytes(words):
    # Attribution stays available offline, but is never read into learning models.
    rows = []
    for word in words:
        runtime = runtime_word(word)
        extra = {k: v for k, v in word.items() if k not in runtime}
        for name, fields in LIST_FIELDS.items():
            items = [{k: v for k, v in item.items() if k not in fields}
                     for item in word.get(name, [])]
            if any(items):
                extra[name] = items
        if extra:
            rows.append(json.dumps({"id": word["id"], "credits": extra}, ensure_ascii=False, separators=(",", ":")))
    content = ("\n".join(rows) + "\n").encode("utf-8")
    return gzip.compress(content, mtime=0)


def write_int(stream, value):
    stream.write(struct.pack(">i", value))


def write_string(stream, value):
    encoded = value.encode("utf-8")
    write_int(stream, len(encoded))
    stream.write(encoded)


def binary_bytes(source_hash, words, supplemental):
    # Unified interned string table shared by main words AND supplemental pronunciations.
    strings = {"": 0}

    def reference(value):
        if value not in strings:
            strings[value] = len(strings)
        return strings[value]

    records = io.BytesIO()
    for word in words:
        for field in ("id", "word", "pronunciationUs", "partOfSpeech", "meaningZh"):
            value = word[field].strip() if field in ("id", "word", "meaningZh") else word[field]
            write_int(records, reference(value))
        write_int(records, word["difficulty"])
        write_int(records, word["rank"])
        for name, fields in LIST_FIELDS.items():
            items = word.get(name, [])
            write_int(records, len(items))
            for item in items:
                for field in fields:
                    write_int(records, reference(item.get(field, "")))
        write_int(records, reference(word.get("pronunciationUk", "")))
        records.write(b"\x01" if word.get("studyHeadword", True) else b"\x00")

    # Append unified supplemental pronunciations using the same string table
    write_int(records, len(supplemental))
    for spelling, us, uk in supplemental:
        write_int(records, reference(spelling))
        write_int(records, reference(us))
        write_int(records, reference(uk))

    output = io.BytesIO()
    output.write(MAGIC)
    write_string(output, source_hash)
    write_int(output, len(words))
    write_int(output, len(strings))
    for value in strings:
        write_string(output, value)
    output.write(records.getvalue())
    return output.getvalue()


def build_database(path, manifest, source_hash, words, schema):
    with sqlite3.connect(path) as database:
        database.execute("PRAGMA page_size = 4096")
        for entity in schema["entities"]:
            table = entity["tableName"]
            database.execute(entity["createSql"].replace("${TABLE_NAME}", table))
            for index in entity["indices"]:
                database.execute(index["createSql"].replace("${TABLE_NAME}", table))
        for query in schema["setupQueries"]:
            database.execute(query)
        database.execute(f'PRAGMA user_version = {schema["version"]}')
        database.executemany("INSERT INTO words VALUES (?, ?, ?, ?)", [
            (word["id"], word["difficulty"], word["rank"],
             json.dumps(compact_payload(word), ensure_ascii=False, separators=(",", ":"))) for word in words
        ])
        database.executemany("INSERT INTO app_metadata VALUES (?, ?)", [
            ("vocabularySha256", source_hash),
            ("vocabularySchemaVersion", str(manifest["schemaVersion"])),
            ("runtimeVocabularyVersion", RUNTIME_VOCAB_VERSION),
        ])
        assert database.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
        assert not database.execute("PRAGMA foreign_key_check").fetchall()
    # Ship a compact, deterministic, defragmented database, never a WAL or user profile.
    with sqlite3.connect(path) as database:
        database.execute("VACUUM")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    manifest, source_hash, words, inflections, supplemental, schema = source()
    original_words = words
    words = [runtime_word(word, inflections) for word in words]
    binary = binary_bytes(source_hash, words, supplemental)
    credits = credits_bytes(original_words)
    inflections_hash = sha256(ASSETS / "inflection_headwords.json")
    related_hash = sha256(ASSETS / "related_pronunciations.json")
    if args.check:
        prepared = json.loads(MANIFEST.read_text(encoding="utf-8"))
        assert prepared["formatVersion"] == FORMAT_VERSION
        assert prepared["sourceVocabularySha256"] == source_hash
        assert prepared["inflectionsSha256"] == inflections_hash
        assert prepared["relatedPronunciationsSha256"] == related_hash
        assert prepared["wordCount"] == len(words)
        assert prepared["supplementalPronunciationCount"] == len(supplemental)
        assert prepared["roomVersion"] == schema["version"]
        assert prepared["roomIdentityHash"] == schema["identityHash"]
        assert sha256(DATABASE) == prepared["databaseSha256"]
        assert sha256(BINARY) == prepared["binarySha256"]
        assert BINARY.read_bytes() == binary, "binary differs from source records"
        assert (ASSETS / "vocabulary_credits.dat").read_bytes() == credits, "credits differ from source"
        assert prepared["creditsSha256"] == hashlib.sha256(credits).hexdigest()
        with sqlite3.connect(f"file:{DATABASE}?mode=ro", uri=True) as database:
            assert database.execute("PRAGMA integrity_check").fetchone()[0] == "ok"
            rows = database.execute("SELECT payload FROM words ORDER BY difficulty, frequencyRank, id")
            assert [runtime_word(json.loads(row[0])) for row in rows] == words
            for table in ("user_profile", "answer_logs", "review_progress", "calibration_sessions", "calibration_answers"):
                assert database.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0] == 0
        print(f"Verified {len(words):,} complete source records, {len(supplemental):,} supplemental readings, SQLite schema, and SHA-256 hashes.")
        return
    with tempfile.TemporaryDirectory() as directory:
        database_path = Path(directory) / DATABASE.name
        build_database(database_path, manifest, source_hash, words, schema)
        DATABASE.write_bytes(database_path.read_bytes())
    BINARY.write_bytes(binary)
    (ASSETS / "vocabulary_credits.dat").write_bytes(credits)
    MANIFEST.write_text(json.dumps({
        "formatVersion": FORMAT_VERSION,
        "schemaVersion": str(manifest["schemaVersion"]),
        "sourceVocabularySha256": source_hash,
        "inflectionsSha256": inflections_hash,
        "relatedPronunciationsSha256": related_hash,
        "wordCount": len(words),
        "supplementalPronunciationCount": len(supplemental),
        "roomVersion": schema["version"],
        "roomIdentityHash": schema["identityHash"],
        "databaseSha256": sha256(DATABASE),
        "binarySha256": sha256(BINARY),
        "creditsSha256": hashlib.sha256(credits).hexdigest(),
    }, indent=2) + "\n", encoding="utf-8")
    print(f"Prepared {len(words):,} complete words + {len(supplemental):,} supplemental readings; SQLite {DATABASE.stat().st_size:,} B; binary {BINARY.stat().st_size:,} B.")


if __name__ == "__main__":
    main()
