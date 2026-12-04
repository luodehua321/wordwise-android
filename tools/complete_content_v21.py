#!/usr/bin/env python3
"""Fill up to two bilingual contexts from local licensed, sense-matched sources.

Never invent translations or remove untranslated originals without an archive.
The gap report is explicit: two examples per word remains a quality target.
"""
import copy
import hashlib
import json
import re
import shutil
from collections import Counter
from pathlib import Path
from apply_open_dictionary_v17 import candidates
from apply_public_content_v17 import bilingual_candidates
from vocabulary_levels import assign_levels

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
TOOLS = ROOT / 'tools'

def read(path):
    return json.loads(path.read_text())

def save(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def coverage(words):
    return dict(words=len(words), twoBilingual=sum(sum(bool(e['zh']) for e in w['examples']) >= 2 for w in words),
                noExamples=sum(not w['examples'] for w in words), untranslated=sum(not e['zh'] for w in words for e in w['examples']))

def main():
    words = read(ASSETS / 'vocabulary.json')
    before = coverage(words)
    old_levels = {w['id']: w['difficulty'] for w in words}
    public = {r['headword']: r for r in read(TOOLS / 'data/open-dictionary-v2.0-matched.json')}
    incidental = read(TOOLS / 'public_bilingual_corpus_v21.json')['words']
    wiki = bilingual_candidates(words, read(TOOLS / 'public_content_v17.json'))
    counts = Counter()
    archive_path = TOOLS / 'replaced_examples_v21.json'
    archive = read(archive_path) if archive_path.exists() else []
    rejected = {'She is an enthusiastic gymnastic enthusiast.'}
    locked_examples = {w for w, fix in read(TOOLS / 'internal_content_v13.json').get('fieldFixes', {}).items() if 'examples' in fix}
    locked_examples.update(read(TOOLS / 'learning_content_v14.json').get('replaceExamples', {}))
    for w in words:
        pairs = wiki.get(w['word'], []) + (candidates(w, public[w['word']]) if w['word'] in public else []) + incidental.get(w['word'], [])
        pairs = [e for e in pairs if e['en'] not in rejected and e['zh'].strip()]
        if w['word'] in locked_examples:
            pairs = []
        # Preserve existing English credits when an exact translation is available.
        for e in w['examples']:
            exact = next((p for p in pairs if p['en'] == e['en']), None)
            if not e['zh'] and exact:
                e.update(zh=exact['zh'], translationCredit=exact['attribution'], translationSourceUrl=exact['translationSourceUrl'], translationLicense='CC BY-SA 4.0')
                counts['translated'] += 1
        used = {e['en'] for e in w['examples']}
        for pair in pairs:
            if sum(bool(e['zh']) for e in w['examples']) >= 2:
                break
            if pair['en'] in used:
                continue
            replacement = next((i for i,e in enumerate(w['examples']) if not e['zh']), None)
            if replacement is not None:
                archive.append({'wordId': w['id'], 'original': w['examples'][replacement], 'replacement': pair})
                w['examples'][replacement] = copy.deepcopy(pair)
                counts['replacedUntranslated'] += 1
            elif len(w['examples']) < 2:
                w['examples'].append(copy.deepcopy(pair))
                counts['addedExamples'] += 1
            used.add(pair['en'])
        for relation in w['confusables']:
            if relation.get('note', '').startswith('形近对照') and re.search(r'位置\d+', relation['note']):
                relation['note'] = '形近对照：拼写相近，请注意区分词义。'
                counts['cleanedSpellingNotes'] += 1
    assign_levels(words)
    changes = [{'word':w['word'],'before':old_levels[w['id']],'after':w['difficulty']} for w in words if old_levels[w['id']] != w['difficulty']]
    (ASSETS / 'vocabulary.json').write_text(json.dumps(words, ensure_ascii=False, separators=(',', ':')) + '\n')
    save(archive_path, archive)
    for name in ['vocabulary_levels.py', 'level_review_v21.json']:
        shutil.copyfile(TOOLS / name, ASSETS / 'level_sources' / name)
    meta = read(ASSETS / 'dictionary_sources.json')
    meta.update(contentVersion=21, vocabularySha256=digest(ASSETS / 'vocabulary.json'), difficultyCounts=dict(sorted(Counter(str(w['difficulty']) for w in words).items())))
    meta['enhancedCountsByDifficulty'] = {str(d):sum(bool(w['examples']) for w in words if w['difficulty']==d) for d in range(1,11)}
    meta['enhancedCounts'] = {f:sum(bool(w[f]) for w in words) for f in ['examples','collocations','derivatives','confusables','wordForms']}
    for field,key in [('examples','exampleItemCount'),('collocations','collocationItemCount'),('derivatives','derivativeItemCount'),('wordForms','wordFormItemCount')]:
        meta[key] = sum(len(w[field]) for w in words)
    meta['bilingualExampleWordCount'] = sum(any(e['zh'] for e in w['examples']) for w in words)
    meta['englishOnlyExampleWordCount'] = sum(bool(w['examples']) and not any(e['zh'] for e in w['examples']) for w in words)
    meta['completeCoreWordCount'] = sum(all(w[f] for f in ['examples','collocations','derivatives','confusables']) for w in words)
    meta['levelMethod']['reviewInputV21'] = 'tools/level_review_v21.json'
    meta['levelMethod']['reviewV21Count'] = len(read(TOOLS / 'level_review_v21.json')['corrections'])
    meta['relationMethodSha256'] = digest(TOOLS / 'enrich_relations.py')
    report = {'before':before, 'after':coverage(words), 'changes':dict(counts), 'levelChanges':changes,
              'inputs': {name:digest(TOOLS/name) for name in ['public_bilingual_corpus_v21.json','level_review_v21.json']},
              'note':'自动筛选双语语料，保留机器扩写来源标识；缺项未用模板填充。'}
    meta['contentReviewV21'] = report
    save(ASSETS / 'dictionary_sources.json', meta)
    save(ROOT / 'docs/validation/content-v21.json', report)
    save(ROOT / 'docs/validation/content-gaps-v21.json', [dict(word=w['word'], difficulty=w['difficulty'], bilingualExamples=sum(bool(e['zh']) for e in w['examples']), missingFields=[f for f in ['pronunciationUs','pronunciationUk','examples','collocations','wordForms','derivatives','synonyms'] if not w[f]]) for w in words if sum(bool(e['zh']) for e in w['examples']) < 2])
    print(json.dumps(report, ensure_ascii=False, indent=2))

if __name__ == '__main__':
    main()
