#!/usr/bin/env python3
"""Rebuild US learner-IPA from pinned CMU ARPABET; never infer AH from IPA text.

Stress comes from CMU's vowel tokens. Maximal-onset syllabification estimates the
position of stress marks; ambiguous splits and dictionary homographs require review.
The input archive preserves the previous source for comparison and reproducibility.
"""
import gzip
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
CMU = ROOT / 'tools/data/cmudict-74790861.dict'
ORIGINAL = ROOT / 'tools/data/original-us-pronunciation-v24.json.gz'
OVERRIDES = ROOT / 'tools/american_ipa_learner_overrides.json'
CONSONANTS = {'B':'b','CH':'tʃ','D':'d','DH':'ð','F':'f','G':'ɡ','HH':'h','JH':'dʒ','K':'k','L':'l','M':'m','N':'n','NG':'ŋ','P':'p','R':'r','S':'s','SH':'ʃ','T':'t','TH':'θ','V':'v','W':'w','Y':'j','Z':'z','ZH':'ʒ'}
VOWELS = {'AA':'ɑː','AE':'æ','AH':'ʌ','AO':'ɔː','AW':'aʊ','AY':'aɪ','EH':'e','ER':'ɜːr','EY':'eɪ','IH':'ɪ','IY':'iː','OW':'oʊ','OY':'ɔɪ','UH':'ʊ','UW':'uː'}
# Possible English syllable onsets, in ARPABET. Never transfer a coda blindly.
ONSETS = set('P B T D K G F V TH DH S Z SH ZH HH M N L R W Y CH JH'.split())
ONSETS = {tuple([x]) for x in ONSETS} | {tuple(x.split()) for x in '''P R; P L; P Y; B R; B L; B Y; T R; T W; T Y; D R; D W; D Y; K R; K L; K W; K Y; G R; G L; G W; G Y; F R; F L; F Y; TH R; TH W; SH R; S P; S T; S K; S F; S M; S N; S L; S W; S Y; S P R; S P L; S T R; S K R; S K L; S K W; S P Y; S T Y; S K Y; M Y; N Y; L Y; V Y; HH Y'''.split('; ')}

def load_cmu():
    out = {}
    for line in CMU.read_text().splitlines():
        if not line or line.startswith(';;;'): continue
        word, *phones = line.split('#', 1)[0].split()
        out.setdefault(re.sub(r'\(\d+\)$', '', word), []).append(phones)
    return out

def phone_parts(phone):
    m = re.fullmatch(r'([A-Z]+)([012]?)', phone)
    if not m: raise ValueError(f'Unexpected CMU phone: {phone}')
    base, stress = m.groups()
    if base in VOWELS and stress: return base, int(stress)
    if base in CONSONANTS and not stress: return base, None
    raise ValueError(f'Unexpected CMU phone or stress: {phone}')

def learner_ipa(phones):
    tokens = [phone_parts(p) for p in phones]
    nuclei = [i for i, (_, stress) in enumerate(tokens) if stress is not None]
    if not nuclei: return '/' + ''.join(CONSONANTS[base] for base, _ in tokens) + '/'
    starts = [0]
    for previous, current in zip(nuclei, nuclei[1:]):
        cluster = [tokens[i][0] for i in range(previous + 1, current)]
        length = max((n for n in range(1, len(cluster) + 1) if tuple(cluster[-n:]) in ONSETS), default=0)
        starts.append(current - length)
    marks = {}
    if len(nuclei) > 1:
        for start, nucleus in zip(starts, nuclei):
            stress = tokens[nucleus][1]
            if stress: marks[start] = 'ˈ' if stress == 1 else 'ˌ'
    result = ''
    for index, (base, stress) in enumerate(tokens):
        result += marks.get(index, '')
        if stress is None: result += CONSONANTS[base]
        elif base == 'AH': result += 'ə' if stress == 0 else 'ʌ'
        elif base == 'ER': result += 'ər' if stress == 0 else 'ɜːr'
        elif base == 'IY' and stress == 0: result += 'i'
        elif base == 'UW' and stress == 0: result += 'u'
        else: result += VOWELS[base]
    return '/' + result + '/'

def canonical_source_ipa(text):
    # Used only to match a source's first variant against CMU phone sequences.
    # It does not produce the displayed transcription or infer stress.
    text = re.sub(r"[ˈˌː.͡\s/()]", "", text)
    return text.translate(str.maketrans({'ɹ':'r', 'ɫ':'l', 'ɚ':'ɝ', 'ʌ':'ə'}))

def cmu_source_key(phones):
    vowels = {'AA':'ɑ','AE':'æ','AH':'ə','AO':'ɔ','AW':'aʊ','AY':'aɪ','EH':'ɛ','ER':'ɝ','EY':'eɪ','IH':'ɪ','IY':'i','OW':'oʊ','OY':'ɔɪ','UH':'ʊ','UW':'u'}
    return ''.join(CONSONANTS[base] if stress is None else vowels[base] for base, stress in map(phone_parts, phones))

def variants(prons, original=''):
    first = re.search(r'/([^/]+)', original)
    preferred = canonical_source_ipa(first.group(1).split(',')[0]) if first else ''
    # The pre-existing ipa-dict order is meaningful for common meanings; match
    # by phones rather than silently changing a word's primary variant.
    ordered = sorted(prons, key=lambda phones: cmu_source_key(phones) != preferred)
    return ', '.join(dict.fromkeys(learner_ipa(p) for p in ordered))

def digest(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def save(path, data): path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n')

def main():
    words = json.loads((ASSETS / 'vocabulary.json').read_text())
    related_path = ASSETS / 'related_pronunciations.json'
    related = json.loads(related_path.read_text())
    original = json.loads(gzip.decompress(ORIGINAL.read_bytes()))
    overrides = json.loads(OVERRIDES.read_text())
    cmu = load_cmu()
    missing = []
    for word in words:
        spelling = word['word']
        if spelling in overrides: value = overrides[spelling]
        elif spelling.lower() in cmu: value = variants(cmu[spelling.lower()], original['vocabulary'].get(spelling, ''))
        else: missing.append(spelling); continue
        word['pronunciationUs'] = value
    if missing: raise ValueError('Words require reviewed overrides: ' + ', '.join(missing))
    # Supplemental words absent from the main vocabulary must use the same US pipeline.
    # Unattested cases are omitted rather than presenting an unverified hybrid notation.
    omitted = []
    by_id = {w['id']: w for w in words}
    ids = set(by_id)
    for spelling, readings in related.items():
        if spelling in by_id: readings['us'] = by_id[spelling]['pronunciationUs']
        elif spelling in overrides: readings['us'] = overrides[spelling]
        elif spelling.lower() in cmu: readings['us'] = variants(cmu[spelling.lower()], original['related'].get(spelling, ''))
        elif spelling not in ids and original['related'].get(spelling):
            omitted.append(spelling)
            readings['us'] = ''
    save(ASSETS / 'vocabulary.json', words)
    save(related_path, related)
    save(ROOT / 'tools/related_pronunciations_v17.json', related)
    manifest_path = ASSETS / 'dictionary_sources.json'
    manifest = json.loads(manifest_path.read_text())
    manifest['contentVersion'] = max(25, manifest.get('contentVersion', 0))
    manifest['vocabularySha256'] = digest(ASSETS / 'vocabulary.json')
    manifest['relatedPronunciations']['sha256'] = digest(related_path)
    manifest['relatedPronunciations']['source'] = '美音依 CMUdict 原始音素和项目复核表转换；无可靠对应的补充美音留空；英音保留原始独立来源。'
    manifest['sources']['ipa']['fields'] = ['originalPronunciationUs']
    manifest['sources']['cmudictLearnerIpa'] = {'project':'CMU Pronouncing Dictionary', 'repository':'https://github.com/cmusphinx/cmudict', 'commit':'74790861f652b15e4ac49015a90074ad62a27690', 'sha256':digest(CMU), 'license':'BSD-style; tools/licenses/CMUDICT-74790861.txt and packaged dictionary_licenses.txt', 'fields':['pronunciationUs']}
    manifest['americanLearnerIpaV25'] = {'reference':'Oxford Advanced Learner’s Dictionary, English/Academic phonemic conventions', 'source':'CMU ARPABET with stress-aware conversion and maximal-onset stress placement', 'overrides':len(overrides), 'omittedUnverifiedSupplementalUs':len(omitted), 'originalArchiveSha256':digest(ORIGINAL), 'note':'Automated pronunciation and syllabification can contain errors; non-CMU exceptions are project-reviewed, not Oxford entries.'}
    save(manifest_path, manifest)
    report = {'dictionaryWords':len(words), 'manualOverrides':len(overrides), 'relatedUsOmitted':omitted, 'cmuSha256':digest(CMU), 'originalVocabularyEntries':len(original['vocabulary']), 'originalRelatedEntries':len(original['related'])}
    save(ROOT / 'docs/validation/american-ipa-v25.json', report)
    print('Dictionary words:',len(words),'manual overrides:',len(overrides),'unverified supplemental US omitted:',len(omitted))

if __name__ == '__main__': main()
