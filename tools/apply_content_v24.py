#!/usr/bin/env python3
"""Apply individually authored, bilingual examples; preserve source texts and credits."""
import copy
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
DATA = ROOT / 'tools/authored_examples_v24.tsv'
TRANSLATIONS = ROOT / 'tools/authored_translations_v24.json'
REPLACEMENTS = ROOT / 'tools/replacement_examples_v24.json'
MEANINGS = ROOT / 'tools/meaning_fixes_v24.json'
ARCHIVE = ROOT / 'tools/replaced_content_v24.json'
REPORT = ROOT / 'docs/validation/content-v24.json'


def save(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + '\n')


def authored(en, zh):
    return {'en': en, 'zh': zh, 'source': 'AI辅助原创例句 v24 · CC0',
            'attribution': '项目原创（AI辅助，CC0）',
            'licenseUrl': 'https://creativecommons.org/publicdomain/zero/1.0/',
            'generationDisclosure': 'AI-assisted original example and translation; not independently expert reviewed.'}


def main():
    source = ASSETS / 'vocabulary.json'
    words = json.loads(source.read_text())
    before = {w['id']: copy.deepcopy(w) for w in words}
    index = {w['word']: w for w in words}
    assert len(index) == len(words) == 28167
    replacements = json.loads(REPLACEMENTS.read_text())
    translations = json.loads(TRANSLATIONS.read_text())
    archived = []
    for word, items in replacements.items():
        for item in items:
            examples = index[word]['examples']
            for n, e in enumerate(examples):
                if e['en'] == item['oldEn']:
                    archived.append({'wordId': word, 'original': copy.deepcopy(e), 'reason': item['reason']})
                    examples[n] = authored(item['en'], item['zh'])
                    break
            else:
                assert any(e['en'] == item['en'] for e in examples), word
    for word in words:
        for e in word['examples']:
            if not e['zh'] and e['en'] in translations:
                e.update(zh=translations[e['en']], translationCredit='项目原创翻译（AI辅助，CC0）',
                         translationLicense='CC0 1.0',
                         translationGenerationDisclosure='AI-assisted translation; not independently expert reviewed.')
    # Add omitted senses needed to interpret preserved examples, including cross-links.
    meaning_fixes = json.loads(MEANINGS.read_text())
    for spelling, fix in meaning_fixes.items():
        index[spelling]['meaningZh'] = fix['meaningZh']
    for word in words:
        for field in ('derivatives', 'confusables', 'synonyms'):
            for relation in word[field]:
                if relation['word'] in meaning_fixes:
                    relation['meaningZh'] = meaning_fixes[relation['word']]['meaningZh']
    for line in DATA.read_text().splitlines():
        word, en, zh = line.split('\t')
        assert word in index and en.strip() and zh.strip()
        tokens = set(re.findall(r"[a-z]+(?:['’][a-z]+)?", en.lower()))
        assert word.lower() in tokens, (word, en)
        examples = index[word]['examples']
        if not any(e['en'].casefold() == en.casefold() for e in examples):
            assert len(examples) < 2, (word, en)
            examples.append(authored(en, zh))
    # Apply the existing safe exact-sentence reuse policy when a single translation
    # is shared unambiguously by multiple entries, without changing English credits.
    donors = {}
    for w in words:
        for e in w['examples']:
            if e['zh']:
                donors.setdefault(e['en'], []).append((w['id'], e))
    for w in words:
        for e in w['examples']:
            same = donors.get(e['en'], [])
            if e['zh'] or not same or len({item['zh'] for _, item in same}) != 1:
                continue
            donor_id, donor = min(same, key=lambda pair: pair[0])
            e.update(zh=donor['zh'], translationReuseWordId=donor_id,
                     translationCredit=donor.get('translationCredit', donor.get('attribution', '')),
                     translationLicense=donor.get('translationLicense', donor.get('licenseUrl', '')))
            if donor.get('translationSourceUrl'):
                e['translationSourceUrl'] = donor['translationSourceUrl']
    changed = [w['id'] for w in words if w != before[w['id']]]
    if changed:
        previous = json.loads(ARCHIVE.read_text()) if ARCHIVE.exists() else []
        previous.extend(archived)
        save(ARCHIVE, previous)
    source.write_text(json.dumps(words, ensure_ascii=False, separators=(',', ':')) + '\n')
    manifest_path = ASSETS / 'dictionary_sources.json'
    manifest = json.loads(manifest_path.read_text())
    manifest['contentVersion'] = 24
    manifest['vocabularySha256'] = hashlib.sha256(source.read_bytes()).hexdigest()
    manifest['enhancedCountsByDifficulty'] = {str(d): sum(bool(w['examples']) for w in words if w['difficulty'] == d) for d in range(1, 11)}
    manifest['enhancedCounts'] = {f: sum(bool(w[f]) for w in words) for f in ['examples', 'collocations', 'derivatives', 'confusables', 'wordForms']}
    for field, key in [('examples', 'exampleItemCount'), ('collocations', 'collocationItemCount'), ('derivatives', 'derivativeItemCount'), ('wordForms', 'wordFormItemCount')]:
        manifest[key] = sum(len(w[field]) for w in words)
    manifest['bilingualExampleWordCount'] = sum(any(e['zh'] for e in w['examples']) for w in words)
    manifest['englishOnlyExampleWordCount'] = sum(bool(w['examples']) and not any(e['zh'] for e in w['examples']) for w in words)
    manifest['completeCoreWordCount'] = sum(all(w[f] for f in ['examples', 'collocations', 'derivatives', 'confusables']) for w in words)
    inputs = [DATA, TRANSLATIONS, REPLACEMENTS, MEANINGS, Path(__file__)]
    for p in inputs:
        manifest['originalInputSha256'][p.name] = hashlib.sha256(p.read_bytes()).hexdigest()
    manifest['contentReviewV24'] = {'inputs': [str(p.relative_to(ROOT)) for p in inputs],
        'note': 'AI辅助原创，未经过专业人工逐句复核；保留原英文出处及替换前归档。'}
    save(manifest_path, manifest)
    if changed or not REPORT.exists():
        previous_report = json.loads(REPORT.read_text()) if REPORT.exists() else {}
        all_changed = set(previous_report.get('changedWordIds', [])) | set(changed)
        report = {'changedWordIds': [w['id'] for w in words if w['id'] in all_changed], 'wordCount': len(words),
            'newAuthoredExamples': len(DATA.read_text().splitlines()),
            'authoredTranslations': len(translations),
            'replacedExamples': sum(map(len, replacements.values())),
            'remainingNoExamples': sum(not w['examples'] for w in words),
            'remainingUntranslatedExamples': sum(not e['zh'] for w in words for e in w['examples']),
            'remainingBelowTwoBilingual': sum(sum(bool(e['zh']) for e in w['examples']) < 2 for w in words),
            'remainingBelowTwoBilingualByLevel': {str(d): sum(w['difficulty'] == d and sum(bool(e['zh']) for e in w['examples']) < 2 for w in words) for d in range(1, 11)},
            'sourceHash': manifest['vocabularySha256']}
        save(REPORT, report)
    print(json.dumps(json.loads(REPORT.read_text()), ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
