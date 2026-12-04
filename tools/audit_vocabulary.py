#!/usr/bin/env python3
"""Audit complete source records and report real coverage gaps, without guessing data."""
import argparse
import hashlib
import gzip
import json
from pathlib import Path
from build_vocabulary import validate, SOURCES
from convert_american_learner_ipa import load_cmu, variants
from convert_british_learner_ipa import load_source, transform


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ipa', type=Path, required=True, help='Pinned en_US.txt')
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    assets = root / 'app/src/main/assets'
    raw = args.ipa.read_bytes()
    assert hashlib.sha256(raw).hexdigest() == SOURCES['ipa']['sha256']
    us_review = json.loads((root / 'tools/american_ipa_learner_overrides.json').read_text())
    uk_review = json.loads((root / 'tools/british_ipa_learner_overrides.json').read_text())
    original_us = json.loads(gzip.decompress((root / 'tools/data/original-us-pronunciation-v24.json.gz').read_bytes()))['vocabulary']
    original_uk = json.loads(gzip.decompress((root / 'tools/data/original-uk-pronunciation-v25.json.gz').read_bytes()))['vocabulary']
    cmu = load_cmu()
    british = load_source()
    payload = (assets / 'vocabulary.json').read_bytes()
    words = json.loads(payload)
    metadata = json.loads((assets / 'dictionary_sources.json').read_text())
    validate(words)
    assert len(words) == metadata['wordCount']
    assert hashlib.sha256(payload).hexdigest() == metadata['vocabularySha256']
    for word in words:
        spelling = word['word']
        expected_us = us_review.get(spelling)
        if not expected_us and spelling.lower() in cmu:
            expected_us = variants(cmu[spelling.lower()], original_us.get(spelling, ''))
        assert expected_us and word['pronunciationUs'] == expected_us, spelling
        assert word['pronunciationUk'] == transform(spelling, original_uk[word['id']], british, uk_review)[1], spelling
    fields = ['examples', 'collocations', 'derivatives', 'confusables', 'wordForms', 'pronunciationUk']
    report = {'wordCount': len(words), 'sourceHash': metadata['vocabularySha256'],
              'allAmericanReadingsMatchPinnedSourceOrExplicitReview': True,
              'reviewedAmericanCorrections': sorted(us_review),
              'americanOriginalSourceArchive': 'tools/data/original-us-pronunciation-v24.json.gz',
              'allBritishReadingsMatchSourceOrReviewedSupplement': True,
              'covered': {field: sum(bool(w[field]) for w in words) for field in fields},
              'missing': {field: [w['word'] for w in words if not w[field]] for field in fields}}
    report['covered']['bilingualExamples'] = sum(any(item['zh'] for item in w['examples']) for w in words)
    report['missing']['bilingualExamples'] = [w['word'] for w in words if not any(item['zh'] for item in w['examples'])]
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print(json.dumps({key: value for key, value in report.items() if key != 'missing'}, ensure_ascii=False))


if __name__ == '__main__':
    main()
