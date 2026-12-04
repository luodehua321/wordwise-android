#!/usr/bin/env python3
"""v32: Re-level vocabulary (learning-order-v6), repair errors, fill verified gaps, and trim unused related IPAs."""
import copy
import gzip
import hashlib
import json
import re
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
sys.path.insert(0, str(ROOT / "tools"))

import vocabulary_levels as vl
from convert_british_learner_ipa import load_source as load_uk_source, transform as uk_transform


def read(path):
    return json.loads(path.read_text(encoding="utf-8"))


def save(path, data, compact=False):
    if compact:
        path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    else:
        path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def clean_uk_ipa(val):
    """Normalize rare Wiktionary/dialectal IPA symbols into clean learner British IPA."""
    variants = []
    for raw in re.findall(r"/([^/]+)/", val):
        s = raw.replace(".", "").replace("\u032f", "")
        s = s.replace("n\u0329", "ən").replace("l\u0329", "əl").replace("m\u0329", "əm")
        s = s.replace("ʉw", "uː").replace("ɵ", "ʊ").replace("ɨ", "ɪ")
        s = s.replace("ɹ", "r").replace("ʍ", "w").replace("æ̞", "æ").replace("ɝ", "ɜː")
        s = s.replace("ej", "eɪ").replace("tʃ", "tʃ")
        if s and s not in variants:
            variants.append(s)
    return ", ".join(f"/{v}/" for v in variants)


def grams(s):
    s = re.sub(r"[^\u3400-\u9fff]", "", s or "")
    return {s[i:i + 2] for i in range(len(s) - 1)}


def pos_set(word):
    mapping = {
        "n": "noun", "v": "verb", "vt": "verb", "vi": "verb",
        "a": "adj", "adj": "adj", "adv": "adv", "pron": "pron",
        "prep": "prep", "conj": "conj", "int": "intj", "num": "num", "aux": "verb",
    }
    return {mapping[x] for x in re.findall(r"\b(n|v|vi|vt|a|adj|adv|pron|prep|conj|int|num|aux)\.", word["partOfSpeech"])}


FORM_LABELS = {
    ("plural",): "复数",
    ("past",): "过去式",
    ("participle", "past"): "过去分词",
    ("past", "participle"): "过去分词",
    ("participle", "present"): "现在分词",
    ("present", "participle"): "现在分词",
    ("singular", "third-person"): "第三人称单数",
    ("comparative",): "比较级",
    ("superlative",): "最高级",
}


def map_od_form_label(tags):
    t = set(tags)
    if t & {"obsolete", "archaic", "rare", "nonstandard", "dialectal"}:
        return None
    if "plural" in t and not (t & {"past", "participle", "present", "comparative", "superlative"}):
        return "复数"
    if {"past", "participle"} <= t:
        return "过去式 / 过去分词"
    if "past" in t:
        return "过去式"
    if "participle" in t and "present" in t:
        return "现在分词"
    if "third-person" in t and "singular" in t:
        return "第三人称单数"
    if "comparative" in t:
        return "比较级"
    if "superlative" in t:
        return "最高级"
    return None


def main():
    # Keep level_sources copy in sync with tools/vocabulary_levels.py
    (ASSETS / "level_sources/vocabulary_levels.py").write_text(
        (ROOT / "tools/vocabulary_levels.py").read_text(encoding="utf-8"), encoding="utf-8"
    )

    vocab_path = ASSETS / "vocabulary.json"
    words = read(vocab_path)
    by_id = {w["id"]: w for w in words}
    assert len(words) == len(by_id) == 28167

    counts = Counter()

    # 1. Re-level all words with learning-order-v6
    old_levels = {w["id"]: w["difficulty"] for w in words}
    vl.assign_levels(words)
    counts["relevelChanged"] = sum(1 for w in words if w["difficulty"] != old_levels[w["id"]])

    # 2. Repair US IPA doubled-rr typos & sync american_ipa_learner_overrides.json
    us_fixes = {
        "elementary": "/ˌeləˈmentəri/, /ˌeləˈmentri/, /ˌeləˈmentʃri/",
        "inquiry": "/ˌɪnˈkwaɪˌriː/, /ˈɪnkwəri/",
        "firing": "/ˈfaɪərɪŋ/, /ˈfaɪrɪŋ/",
        "deterrent": "/dɪˈtɜːrənt/",
        "forbidden": "/ˈfɔːrbɪdən/, /fərˈbɪdən/",
        "emerald": "/ˈemərəld/, /ˈemrəld/",
    }
    us_overrides_path = ROOT / "tools/american_ipa_learner_overrides.json"
    us_overrides = read(us_overrides_path)
    for wid, fixed in us_fixes.items():
        if by_id[wid]["pronunciationUs"] != fixed:
            by_id[wid]["pronunciationUs"] = fixed
            counts["usIpaFixed"] += 1
        us_overrides[wid] = fixed
    save(us_overrides_path, us_overrides)

    # 3. Fill 72 UK spelling aliases & clean 46 odd-symbol UK IPAs
    uk_source = load_uk_source()
    uk_lower = {k.lower(): k for k in uk_source}
    aliases_path = ROOT / "tools/british_spelling_aliases_v27.json"
    aliases = read(aliases_path)
    for w in words:
        if not w["pronunciationUk"]:
            lw = w["id"].lower()
            cands = []
            for a, b in [("ize", "ise"), ("yze", "yse"), ("our", "or"), ("or", "our"), ("re", "er"), ("er", "re"), ("ogue", "og"), ("ll", "l"), ("l", "ll")]:
                if a in lw:
                    cands.append(lw.replace(a, b))
            if lw.startswith("center"):
                cands.append("centre" + lw[6:])
            for cand in cands:
                if cand in uk_lower and w["id"] not in aliases:
                    aliases[w["id"]] = uk_lower[cand]
                    counts["ukAliasesAdded"] += 1
                    break
    save(aliases_path, dict(sorted(aliases.items())))
    save(ASSETS / "british_ipa/british_spelling_aliases_v27.json", dict(sorted(aliases.items())))

    uk_overrides_path = ROOT / "tools/british_ipa_learner_overrides.json"
    uk_overrides = read(uk_overrides_path)
    original_uk = json.loads(gzip.decompress((ROOT / "tools/data/original-uk-pronunciation-v25.json.gz").read_bytes()))["vocabulary"]
    for w in words:
        val = w.get("pronunciationUk", "")
        if any(re.search(r"[^a-zA-Zæɑɒɔəɚɜɛɪʊʌθðŋʃʒɡɹɾˈˌː()., \-]", p) for p in re.findall(r"/([^/]+)/", val)):
            cleaned = clean_uk_ipa(val)
            if cleaned and cleaned != val:
                uk_overrides[w["id"]] = cleaned
                counts["ukOddSymbolsCleaned"] += 1
    save(uk_overrides_path, uk_overrides)
    save(ASSETS / "british_ipa/british_ipa_learner_overrides.json", uk_overrides)

    # Re-apply British transform consistently across all 28,167 words
    for w in words:
        _, new_uk, _ = uk_transform(w["id"], original_uk[w["id"]], uk_source, uk_overrides)
        if new_uk and new_uk != w["pronunciationUk"]:
            w["pronunciationUk"] = new_uk
            counts["ukIpaUpdated"] += 1

    # 4. Fix false "同音对照" in confusables (non-homophone or spelling variants)
    spelling_variant_pairs = {
        ("dialogue", "dialog"), ("catalog", "catalogue"), ("goodbye", "goodby"),
        ("cocoa", "coco"), ("pizzazz", "pizazz"), ("inquiry", "enquiry"), ("inquirer", "enquirer"),
    }
    for w in words:
        pron_a = set(re.findall(r"/([^/]+)/", w["pronunciationUs"]))
        for rel in w.get("confusables", []):
            note = rel.get("note", "")
            other = rel.get("word", "")
            if not note.startswith("同音对照") or other not in by_id:
                continue
            pron_b = set(re.findall(r"/([^/]+)/", by_id[other]["pronunciationUs"]))
            if pron_a and pron_b and not (pron_a & pron_b):
                pair = (w["id"], other)
                rev = (other, w["id"])
                if pair in spelling_variant_pairs or rev in spelling_variant_pairs:
                    rel["note"] = "拼写对照：常见异体或美英拼写变体，注意拼写及用法差异。"
                else:
                    rel["note"] = "近音/形近对照：读音或拼写相近，注意区分词义与发音。"
                counts["falseHomophonesFixed"] += 1

    # 5. Complete dumpling (now Band 4) with accurate meaning + 2 bilingual examples
    dumpling = by_id["dumpling"]
    dumpling["meaningZh"] = "n. 饺子；汤团；面团布丁"
    for ex in dumpling["examples"]:
        if ex["en"] == "Do you like dumplings?" and not ex["zh"]:
            ex["zh"] = "你喜欢吃饺子吗？"
            ex["translationCredit"] = "项目原创译文（AI辅助，CC0）"
            ex["translationLicense"] = "CC0 1.0"
            ex["translationGenerationDisclosure"] = "AI-assisted translation; not independently expert reviewed."
            counts["translationsFilled"] += 1
    if len(dumpling["examples"]) < 2:
        dumpling["examples"].append({
            "en": "We made pork dumplings together for dinner.",
            "zh": "我们一起包了猪肉饺子当晚餐。",
            "source": "AI辅助原创例句 v32 · CC0",
            "attribution": "项目原创（AI辅助，CC0）",
            "licenseUrl": "https://creativecommons.org/publicdomain/zero/1.0/",
            "generationDisclosure": "AI-assisted original example and translation; not independently expert reviewed.",
        })
        counts["examplesAdded"] += 1

    # 6. Fill untranslated existing examples from public_bilingual_corpus_v21.json
    pbc21 = read(ROOT / "tools/public_bilingual_corpus_v21.json")["words"]
    for w in words:
        pairs = pbc21.get(w["id"], [])
        if not pairs:
            continue
        by_en = {p["en"]: p for p in pairs if p.get("zh")}
        for ex in w["examples"]:
            if not ex.get("zh") and ex["en"] in by_en:
                match = by_en[ex["en"]]
                ex["zh"] = match["zh"]
                if match.get("attribution"):
                    ex["translationCredit"] = match["attribution"]
                if match.get("translationSourceUrl"):
                    ex["translationSourceUrl"] = match["translationSourceUrl"]
                ex["translationLicense"] = "CC BY-SA 4.0"
                counts["translationsFilled"] += 1

    # 7. Fill remaining missing examples, wordForms, derivatives, synonyms from open-dictionary-v2.0-matched.json
    od_rows = read(ROOT / "tools/data/open-dictionary-v2.0-matched.json")
    od_by_hw = {r["headword"]: r for r in od_rows}
    confirmed_fixes = read(ROOT / "tools/confirmed_content_fixes_v12.json")
    confirmed_form_fixes = confirmed_fixes.get("formFixes", {})
    # Restore any reviewed formFixes that should stay untouched (e.g. best/known/grown/training/learning).
    for fw, fixed_forms in confirmed_form_fixes.items():
        if fw in by_id:
            by_id[fw]["wordForms"] = copy.deepcopy(fixed_forms)
    od_source = "https://github.com/ahpxex/open-dictionary/releases/tag/v2.0"
    od_license = "https://creativecommons.org/licenses/by-sa/4.0/"
    od_sha = "95026a4b78aa83f1f32481e8ff30ea3f7d942b648b3d6e66ef64ca3a194cb66e"

    for w in words:
        wid = w["id"]
        row = od_by_hw.get(wid)
        if not row:
            continue
        w_pos = pos_set(w)
        # 7a. Missing examples
        if not w["examples"]:
            cands = []
            tokens = {wid.lower()} | {f["word"].lower() for f in w.get("wordForms", [])}
            for pg in row.get("pos_groups", []):
                if w_pos and pg.get("pos") not in w_pos:
                    continue
                if pg.get("proper_name") and not wid[:1].isupper():
                    continue
                for s in pg.get("meanings", []):
                    if set(s.get("labels", [])) & {"archaic", "obsolete", "nonstandard", "rare", "dialectal", "uncommon", "proscribed"}:
                        continue
                    for e in s.get("examples", []):
                        en = (e.get("text") or "").strip()
                        zh = (e.get("translation") or "").strip()
                        if not en or not zh or not re.search(r"[\u3400-\u9fff]", zh):
                            continue
                        # Reject translations that leaked untranslated English words
                        if re.search(r"[A-Za-z]{2,}", zh):
                            continue
                        if not (4 <= len(en.split()) <= 26):
                            continue
                        if not en[:1].isupper() or en[-1] not in ".!?" or any(c in en for c in ("\n", "[", "]", "…")):
                            continue
                        if not tokens.intersection(re.findall(r"[a-z]+(?:['’][a-z]+)?", en.lower())):
                            continue
                        overlap = len(grams((s.get("short_gloss") or "") + "；" + (s.get("learner_explanation") or "")) & grams(w["meaningZh"]))
                        cands.append((overlap, s.get("priority") == "core", -len(en), {
                            "en": en, "zh": zh,
                            "source": "Open Dictionary v2.0（基于维基词典的机器扩写）",
                            "attribution": "ahpxex/open-dictionary contributors and Wiktionary contributors · CC BY-SA 4.0",
                            "sourceUrl": od_source, "translationSourceUrl": od_source, "licenseUrl": od_license,
                            "sourceEntryId": row.get("entry_id", ""), "sourceSenseId": s.get("sense_id", ""),
                            "sourcePos": pg.get("pos", ""), "sourceSnapshotSHA256": od_sha,
                            "sourceHeadwordUrl": "https://en.wiktionary.org/wiki/" + wid,
                            "generationDisclosure": "Public dataset: Wiktionary-grounded model-generated learner content.",
                        }))
            cands.sort(key=lambda x: x[:3], reverse=True)
            if cands:
                w["examples"] = [cands[0][3]]
                counts["odExamplesAdded"] += 1

        # 7b. Missing wordForms (POS-matched, lowercase if headword is lowercase, respecting reviewed formFixes)
        if not w["wordForms"] and wid not in confirmed_form_fixes:
            seen_forms = {}
            for pg in row.get("pos_groups", []):
                if pg.get("pos") not in w_pos:
                    continue
                if pg.get("proper_name") and not wid[:1].isupper():
                    continue
                for f in pg.get("forms", []):
                    txt = (f.get("text") or "").strip()
                    if not txt or " " in txt or "-" in txt:
                        continue
                    if wid.islower() and not txt.islower():
                        continue
                    if txt == wid:
                        continue
                    label = map_od_form_label(f.get("tags", []))
                    if not label:
                        continue
                    if txt not in seen_forms:
                        seen_forms[txt] = label
            if seen_forms:
                w["wordForms"] = [{"word": k, "meaningZh": v} for k, v in list(seen_forms.items())[:6]]
                counts["odWordFormsAdded"] += 1

        # 7c. Missing derivatives / synonyms
        deriv_cands = []
        syn_cands = []
        form_words = {f["word"] for f in w.get("wordForms", [])}
        for pg in row.get("pos_groups", []):
            if pg.get("pos") not in w_pos:
                continue
            if not any(not (set(s.get("labels", [])) & {"archaic", "obsolete", "nonstandard", "rare", "dialectal"}) for s in pg.get("meanings", [])):
                continue
            for rel in pg.get("relations", []):
                name = (rel.get("word") or "").strip()
                target = by_id.get(name)
                if not target or name == wid or rel.get("lang_code") not in (None, "en") or " " in name:
                    continue
                if rel.get("type") == "derived_term" and name not in form_words:
                    stem = wid.lower().rstrip("e")
                    if len(stem) >= 4 and stem in name.lower():
                        deriv_cands.append({"word": name, "meaningZh": target["meaningZh"]})
                elif rel.get("type") == "synonym" and (pos_set(target) & {pg["pos"]}) and (grams(target["meaningZh"]) & grams(w["meaningZh"])):
                    syn_cands.append({
                        "word": name,
                        "meaningZh": target["meaningZh"],
                        "senseEn": "公开词典同义关联；具体使用须结合语境",
                    })
        if not w["derivatives"] and deriv_cands:
            seen_d = set()
            for item in deriv_cands:
                if item["word"] not in seen_d:
                    w["derivatives"].append(item)
                    seen_d.add(item["word"])
                if len(w["derivatives"]) >= 5:
                    break
            counts["odDerivativesAdded"] += 1
        if not w["synonyms"] and syn_cands:
            seen_s = set()
            for item in syn_cands:
                if item["word"] not in seen_s:
                    w["synonyms"].append(item)
                    seen_s.add(item["word"])
                if len(w["synonyms"]) >= 5:
                    break
            counts["odSynonymsAdded"] += 1

    # 8. Expand inflection_headwords.json with unambiguous pure inflectional entries
    infl_path = ASSETS / "inflection_headwords.json"
    inflections = read(infl_path)
    for w in words:
        wid = w["id"]
        if wid in inflections:
            continue
        lines = [ln.strip() for ln in w["meaningZh"].splitlines() if ln.strip()]
        if lines and all(
            re.search(r"[（(]\s*[A-Za-z]+\s*的(?:过去式|过去分词|现在分词|第三人称单数|比较级|最高级)|^[A-Za-z]+\s*的(?:过去式|过去分词|现在分词|第三人称单数|比较级|最高级)", ln)
            for ln in lines
        ):
            bases = {
                b for ln in lines
                for b in re.findall(r"([A-Za-z]+)\s*的(?:过去式|过去分词|现在分词|第三人称单数|比较级|最高级)", ln)
            }
            if len(bases) == 1:
                base = next(iter(bases))
                if base in by_id and base != wid:
                    inflections[wid] = base
                    counts["inflectionHeadwordsAdded"] += 1
    save(infl_path, dict(sorted(inflections.items())))

    # 9. Trim unused entries in related_pronunciations.json while updating fixed US/UK readings
    related_path = ASSETS / "related_pronunciations.json"
    related = read(related_path)
    referenced_non_vocab = set()
    for w in words:
        for field in ("derivatives", "synonyms", "confusables"):
            for item in w.get(field, []):
                t = (item.get("word") or "").strip()
                if t and t not in by_id:
                    referenced_non_vocab.add(t)
    keep_keys = referenced_non_vocab | {"what", "when", "which", "reader", "car", "abominate"}
    trimmed_related = {}
    for k in sorted(keep_keys):
        if k in by_id:
            trimmed_related[k] = {"us": by_id[k]["pronunciationUs"], "uk": by_id[k]["pronunciationUk"]}
        elif k in related:
            trimmed_related[k] = related[k]
    counts["relatedBefore"] = len(related)
    counts["relatedAfter"] = len(trimmed_related)
    save(related_path, trimmed_related)
    save(ROOT / "tools/related_pronunciations_v17.json", trimmed_related)

    # 10. Save vocabulary.json & update dictionary_sources.json
    save(vocab_path, words)
    manifest_path = ASSETS / "dictionary_sources.json"
    manifest = read(manifest_path)
    manifest["contentVersion"] = 32
    manifest["vocabularySha256"] = sha256(vocab_path)
    manifest["relatedPronunciations"]["sha256"] = sha256(related_path)
    manifest["britishPronunciationWordCount"] = sum(bool(w["pronunciationUk"]) for w in words)
    manifest["missingBritishPronunciationWordCount"] = sum(not w["pronunciationUk"] for w in words)
    manifest["wordFormItemCount"] = sum(len(w["wordForms"]) for w in words)
    manifest["enhancedCounts"] = {
        f: sum(bool(w[f]) for w in words)
        for f in ("examples", "collocations", "derivatives", "confusables", "wordForms", "synonyms")
    }
    manifest["enhancedCountsByDifficulty"] = {
        str(d): sum(bool(w["examples"]) for w in words if w["difficulty"] == d)
        for d in range(1, 11)
    }
    manifest["exampleItemCount"] = sum(len(w["examples"]) for w in words)
    manifest["bilingualExampleWordCount"] = sum(any(e.get("zh") for e in w["examples"]) for w in words)
    manifest["englishOnlyExampleWordCount"] = sum(bool(w["examples"]) and not any(e.get("zh") for e in w["examples"]) for w in words)
    manifest["completeCoreWordCount"] = sum(all(w[f] for f in ("examples", "collocations", "derivatives", "confusables")) for w in words)
    manifest["learningOrderVersion"] = vl.VERSION
    save(manifest_path, manifest)

    report = {
        "learningOrderVersion": vl.VERSION,
        "bandCounts": {str(d): sum(1 for w in words if w["difficulty"] == d) for d in range(1, 11)},
        "studyHeadwordCounts": {str(d): sum(1 for w in words if w["difficulty"] == d and w["id"] not in inflections) for d in range(1, 11)},
        "changes": dict(counts),
        "coverage": {
            "pronunciationUs": sum(bool(w["pronunciationUs"]) for w in words),
            "pronunciationUk": sum(bool(w["pronunciationUk"]) for w in words),
            "examples": sum(bool(w["examples"]) for w in words),
            "bilingualExamples": sum(any(e.get("zh") for e in w["examples"]) for w in words),
            "untranslatedExamples": sum(bool(e.get("en")) and not e.get("zh") for w in words for e in w["examples"]),
            "wordForms": sum(bool(w["wordForms"]) for w in words),
            "derivatives": sum(bool(w["derivatives"]) for w in words),
            "synonyms": sum(bool(w["synonyms"]) for w in words),
            "collocations": sum(bool(w["collocations"]) for w in words),
            "confusables": sum(bool(w["confusables"]) for w in words),
            "inflectionHeadwords": len(inflections),
            "relatedPronunciations": len(trimmed_related),
        },
    }
    save(ROOT / "docs/validation/vocabulary-v32.json", report)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
