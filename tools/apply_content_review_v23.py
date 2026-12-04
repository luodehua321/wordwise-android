#!/usr/bin/env python3
"""Apply small, explicitly reviewed source corrections and authored bilingual contexts."""
import copy
import hashlib
import json
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
INPUT = ROOT / 'tools/content_review_v23.json'
ARCHIVE = ROOT / 'tools/replaced_content_v23.json'
REPORT = ROOT / 'docs/validation/content-v23.json'


def save(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


def original_example(pair):
    return dict(pair, source='项目原创语境 v23 · CC0', attribution='项目原创（CC0）',
                licenseUrl='https://creativecommons.org/publicdomain/zero/1.0/')


def main():
    data_path = ASSETS / 'vocabulary.json'
    words = json.loads(data_path.read_text())
    review = json.loads(INPUT.read_text())
    index = {word['word']: word for word in words}
    assert len(index) == len(words) == 28167
    before = {word['id']: copy.deepcopy(word) for word in words}
    archived = []
    for spelling, fix in review['meaningFixes'].items():
        word = index[spelling]
        word['meaningZh'] = fix['meaningZh']
        if fix.get('partOfSpeech'):
            word['partOfSpeech'] = fix['partOfSpeech']
    for word in words:
        for example in word['examples']:
            if not example['zh'] and example['en'] in review['translations']:
                example.update(zh=review['translations'][example['en']],
                    translationCredit='项目原创翻译（CC0）', translationLicense='CC0 1.0')
        for field in ('derivatives', 'confusables', 'synonyms'):
            for item in word[field]:
                fix = review['meaningFixes'].get(item['word'])
                if fix:
                    item['meaningZh'] = fix['meaningZh']
    for spelling, pair in review['replaceExamples'].items():
        word = index[spelling]
        for i, example in enumerate(word['examples']):
            if example['en'] == pair['oldEn']:
                archived.append({'wordId': spelling, 'field': 'examples', 'original': copy.deepcopy(example), 'reason': pair['reason']})
                word['examples'][i] = original_example({'en': pair['en'], 'zh': pair['zh']})
                break
        else:
            assert any(e['en'] == pair['en'] for e in word['examples']), spelling
    for item in review['removeSynonyms']:
        word = index[item['word']]
        removed = [v for v in word['synonyms'] if v['word'] == item['target']]
        for value in removed:
            archived.append({'wordId': item['word'], 'field': 'synonyms', 'original': value,
                'reason': '常用义指不同动物，不作为普通同义词展示；保留原始来源及原记录。'})
        word['synonyms'] = [v for v in word['synonyms'] if v['word'] != item['target']]
    for spelling, pairs in review['addExamples'].items():
        word = index[spelling]
        for pair in pairs:
            if not any(e['en'].casefold() == pair['en'].casefold() for e in word['examples']):
                assert len(word['examples']) < 2, spelling
                word['examples'].append(original_example(pair))
    changes = [w['id'] for w in words if w != before[w['id']]]
    if changes:
        prior = json.loads(ARCHIVE.read_text()) if ARCHIVE.exists() else []
        prior.extend(archived)
        save(ARCHIVE, prior)
    data_path.write_text(json.dumps(words, ensure_ascii=False, separators=(',', ':')) + '\n')
    meta_path = ASSETS / 'dictionary_sources.json'
    meta = json.loads(meta_path.read_text())
    meta['contentVersion'] = 23
    meta['vocabularySha256'] = hashlib.sha256(data_path.read_bytes()).hexdigest()
    meta['enhancedCountsByDifficulty'] = {str(d): sum(bool(w['examples']) for w in words if w['difficulty'] == d) for d in range(1, 11)}
    meta['enhancedCounts'] = {f: sum(bool(w[f]) for w in words) for f in ['examples','collocations','derivatives','confusables','wordForms']}
    for field, key in [('examples','exampleItemCount'),('collocations','collocationItemCount'),('derivatives','derivativeItemCount'),('wordForms','wordFormItemCount')]:
        meta[key] = sum(len(w[field]) for w in words)
    meta['bilingualExampleWordCount'] = sum(any(e['zh'] for e in w['examples']) for w in words)
    meta['englishOnlyExampleWordCount'] = sum(bool(w['examples']) and not any(e['zh'] for e in w['examples']) for w in words)
    meta['completeCoreWordCount'] = sum(all(w[f] for f in ['examples','collocations','derivatives','confusables']) for w in words)
    meta['synonymWordCount'] = sum(bool(w['synonyms']) for w in words)
    for name in ['content_review_v23.json', 'apply_content_review_v23.py']:
        meta['originalInputSha256'][name] = hashlib.sha256((ROOT / 'tools' / name).read_bytes()).hexdigest()
    meta['contentReviewV23'] = {'reviewInput': 'tools/content_review_v23.json',
        'reviewSha256': hashlib.sha256(INPUT.read_bytes()).hexdigest(),
        'scope': '逐条结构扫描，修正明确错误和语义近重复；小范围项目原创双语补充，不代表全库已逐义项人工审定。'}
    save(meta_path, meta)
    if changes or not REPORT.exists():
        report = {'changedWordIds': changes, 'wordCount': len(words),
            'meaningFixes': list(review['meaningFixes']), 'translatedExamples': len(review['translations']),
            'newExamples': sum(len(v) for v in review['addExamples'].values()),
            'replacedExamples': len(review['replaceExamples']), 'removedMisleadingSynonyms': len(review['removeSynonyms']),
            'remainingNoExamples': sum(not w['examples'] for w in words),
            'remainingUntranslatedExamples': sum(not e['zh'] for w in words for e in w['examples']),
            'remainingBelowTwoBilingual': sum(sum(bool(e['zh']) for e in w['examples']) < 2 for w in words),
            'archive': str(ARCHIVE.relative_to(ROOT)), 'sourceHash': meta['vocabularySha256']}
        save(REPORT, report)
    print(json.dumps(json.loads(REPORT.read_text()), ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
