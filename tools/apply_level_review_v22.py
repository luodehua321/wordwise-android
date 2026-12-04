#!/usr/bin/env python3
"""Apply explicit high-level reviews without changing learner IDs or word content."""
import hashlib
import json
import shutil
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
TOOLS = ROOT / 'tools'

def save(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

def main():
    from vocabulary_levels import assign_levels
    path = ASSETS / 'vocabulary.json'
    words = json.loads(path.read_text())
    reviews = json.loads((TOOLS / 'level_review_v22.json').read_text())['corrections']
    before = {w['id']: w['difficulty'] for w in words}
    assign_levels(words)
    for w in words:
        if w['word'] in reviews:
            assert w['difficulty'] == reviews[w['word']]['difficulty'], w['word']
        else:
            assert w['difficulty'] == before[w['id']], w['word']
    path.write_text(json.dumps(words, ensure_ascii=False, separators=(',', ':')) + '\n')
    for name in ['vocabulary_levels.py', 'level_review_v22.json']:
        shutil.copyfile(TOOLS / name, ASSETS / 'level_sources' / name)
    meta_path = ASSETS / 'dictionary_sources.json'
    meta = json.loads(meta_path.read_text())
    meta.update(contentVersion=22, vocabularySha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                difficultyCounts=dict(sorted(Counter(str(w['difficulty']) for w in words).items())))
    meta['enhancedCountsByDifficulty'] = {str(d):sum(bool(w['examples']) for w in words if w['difficulty']==d) for d in range(1,11)}
    meta['levelMethod'].update(reviewInputV22='tools/level_review_v22.json', reviewV22Count=len(reviews))
    for name in ['vocabulary_levels.py', 'level_review_v21.json', 'level_review_v22.json', 'apply_level_review_v22.py']:
        meta['originalInputSha256'][name] = hashlib.sha256((TOOLS / name).read_bytes()).hexdigest()
    meta['contentReviewV22'] = {'scope':'原8—10级15002词；显式复核232词。其余词保留原级，并非逐词人工认证。',
        'reviewSha256':hashlib.sha256((TOOLS/'level_review_v22.json').read_bytes()).hexdigest()}
    save(meta_path, meta)
    audit = [dict(word=w['word'], meaningZh=w['meaningZh'], before=reviews[w['word']]['previousDifficulty'] if w['word'] in reviews else before[w['id']],
                  after=w['difficulty'], status='已复核下调' if w['word'] in reviews else '筛查保留，未逐词认证')
             for w in words if w['word'] in reviews or before[w['id']] >= 8]
    save(ROOT/'docs/validation/levels-v22.json', {'reviewedCount':len(reviews), 'entries':audit})
    print(f'{len(words)} words; {len(reviews)} explicit corrections; {len(audit)} high-level audit rows')

if __name__ == '__main__':
    main()
