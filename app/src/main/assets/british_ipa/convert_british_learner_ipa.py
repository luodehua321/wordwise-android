#!/usr/bin/env python3
"""Convert UK source phonemes to a learner-friendly British IPA transcription.

ipacards/en_UK was generated with eSpeak RP and puts stress immediately before
vowels. Its unstressed ɐ is a reduced vowel; this rule is never applied to other
sources. Stress is moved to an estimated syllable onset without dropping phones.
Other sources get only narrowly defined symbol/format normalization. Original
pronunciations remain in a separate, reproducible archive.
"""
import gzip
import hashlib
import json
import re
from pathlib import Path
from convert_american_learner_ipa import CONSONANTS, ONSETS

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
ORIGINAL = ROOT / 'tools/data/original-uk-pronunciation-v25.json.gz'
UK_SOURCE = ASSETS / 'british_ipa/en_UK.txt'
OVERRIDES = ROOT / 'tools/british_ipa_learner_overrides.json'
EXTRA_ALIASES = ROOT / 'tools/british_spelling_aliases_v27.json'
EXTRA_REVIEW = ROOT / 'tools/british_pronunciation_review_v27.json'
SOURCE_VOWELS = ('iː','uː','ɑː','ɔː','ɜː','eɪ','əʊ','aɪ','aʊ','ɔɪ','ɪə','eə','ʊə', 'ɪ','ə','ɐ','æ','a','ʌ','ɛ','e','ɒ','ɔ','ɑ','ɜ','ʊ','i','u')
SOURCE_CONSONANTS = ('tʃ','dʒ','p','b','t','d','k','ɡ','f','v','θ','ð','s','z','ʃ','ʒ','h','m','n','ŋ','l','ɹ','r','j','w')
PHONES = sorted(SOURCE_VOWELS + SOURCE_CONSONANTS, key=len, reverse=True)
ONSET_IPA = {tuple(CONSONANTS[x] for x in group) for group in ONSETS}

def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()
def save(path, data): path.write_text(json.dumps(data, ensure_ascii=False, indent=2)+'\n')

def load_source():
    result = {}
    for line in UK_SOURCE.read_text().splitlines():
        if '\t' in line:
            word, ipa = line.split('\t',1)
            result[word] = ipa.strip()
    return result

def espeak_variant(text):
    tokens = []
    pending_stress = ''
    pos = 0
    while pos < len(text):
        character = text[pos]
        if character in 'ˈˌ':
            if pending_stress: raise ValueError('Repeated stress')
            pending_stress = character; pos += 1; continue
        token = next((x for x in PHONES if text.startswith(x, pos)), None)
        if token is None: raise ValueError('Unsupported eSpeak token '+repr(text[pos:]))
        if pending_stress and token not in SOURCE_VOWELS:
            raise ValueError('eSpeak stress was not before a vowel')
        tokens.append((token, pending_stress))
        pending_stress = ''
        pos += len(token)
    if pending_stress: raise ValueError('Dangling stress')
    nuclei = [i for i,(token,_) in enumerate(tokens) if token in SOURCE_VOWELS]
    if not nuclei: raise ValueError('No vowel')
    starts=[0]
    for left,right in zip(nuclei,nuclei[1:]):
        cluster = [t[0].replace('ɹ','r') for t in tokens[left+1:right]]
        length = max((n for n in range(1,len(cluster)+1) if tuple(cluster[-n:]) in ONSET_IPA), default=0)
        starts.append(right-length)
    marks = {}
    if len(nuclei)>1:
        for start,nucleus in zip(starts,nuclei):
            if tokens[nucleus][1]: marks[start] = tokens[nucleus][1]
    parts=[]
    for i,(token,stress) in enumerate(tokens):
        if token == 'ɐ':
            if stress: raise ValueError('Stressed ɐ is ambiguous')
            token = 'ə'
        elif token == 'ɛ': token = 'e'
        elif token == 'ɹ': token = 'r'
        parts.append(marks.get(i,'')+token)
    return ''.join(parts)

def espeak_reading(text):
    matches = re.findall(r'/([^/]+)/', text)
    if not matches: raise ValueError('No delimited IPA')
    values=[]
    for match in matches:
        for variant in re.split(r'[,;，]',match):
            variant=variant.strip()
            if variant: values.append('/'+espeak_variant(variant)+'/')
    if not values: raise ValueError('No variants')
    return ', '.join(dict.fromkeys(values))

def other_source_reading(text):
    # Broad-IPA equivalents only; preserve stress, vowels, variants, optional
    # sounds and potentially rhotic pronunciations. This is NOT an eSpeak parse.
    # Unsupported source-specific symbols remain visible and are flagged.
    result=''
    for char in text:
        result += {'ɹ':'r','ɫ':'l','ɛ':'e','͡':''}.get(char,char)
    return result

def transform(spelling, ipa, source, overrides):
    if not ipa:
        extra = json.loads(EXTRA_REVIEW.read_text()) if EXTRA_REVIEW.exists() else {}
        if spelling in extra: return 'reviewedSupplement', extra[spelling]['ipa'], None
        aliases = json.loads(EXTRA_ALIASES.read_text()) if EXTRA_ALIASES.exists() else {}
        if spelling in aliases:
            try: return 'spellingSupplement', espeak_reading(source[aliases[spelling]]), None
            except (KeyError, ValueError): pass
        return 'noUk', '', None
    if spelling in overrides: return 'overrides', overrides[spelling], None
    if ipa in (source.get(spelling), source.get(spelling.lower())):
        try: return 'matchedSource', espeak_reading(ipa), None
        except ValueError as error: return 'unsupportedSource', ipa, str(error)
    result=other_source_reading(ipa)
    reason = 'requires source-specific phonetic review' if re.search(r'[ɐɚɝɾɵʉɨʍ̩̯̃]', result) else None
    return 'otherSource', result, reason

def main():
    original=json.loads(gzip.decompress(ORIGINAL.read_bytes()))
    source=load_source(); overrides=json.loads(OVERRIDES.read_text())
    words=json.loads((ASSETS/'vocabulary.json').read_text())
    related_path=ASSETS/'related_pronunciations.json'
    related=json.loads(related_path.read_text())
    stats={'matchedSource':0,'otherSource':0,'noUk':0,'overrides':0,'unsupportedSource':0,'spellingSupplement':0,'reviewedSupplement':0}
    flagged=[]
    def convert(spelling, ipa, count=True):
        category, result, reason = transform(spelling, ipa, source, overrides)
        if count: stats[category] += 1
        if reason:
            flagged.append({'word':spelling,'source':category,'ipa':ipa,'reason':reason,'mainVocabulary':count})
        return result
    for word in words:
        word['pronunciationUk'] = convert(word['id'],original['vocabulary'][word['id']])
    by_id={w['id']:w for w in words}
    for spelling, readings in related.items():
        if spelling in by_id: readings['uk'] = by_id[spelling]['pronunciationUk']
        else: readings['uk'] = convert(spelling, original['related'].get(spelling,''),count=False)
    save(ASSETS/'vocabulary.json',words)
    save(related_path,related)
    save(ROOT/'tools/related_pronunciations_v17.json',related)
    manifest_path=ASSETS/'dictionary_sources.json';manifest=json.loads(manifest_path.read_text())
    manifest['contentVersion']=max(27, manifest.get('contentVersion',0))
    manifest['vocabularySha256']=sha(ASSETS/'vocabulary.json')
    manifest['britishPronunciationWordCount']=sum(bool(w['pronunciationUk']) for w in words)
    manifest['missingBritishPronunciationWordCount']=sum(not w['pronunciationUk'] for w in words)
    manifest['britishPronunciationDescriptionZh'] = ('UK readings come from separate en_UK / ipacards and reviewed supplements; source-specific learner-IPA normalization estimates stress placement and preserves missing values. Original source and GPL-3.0 license are retained; automatic conversion requires review.')
    manifest['relatedPronunciations']['sha256']=sha(related_path)
    manifest['relatedPronunciations']['source']='美音按 CMUdict 原始音素及项目复核表转换；英音按独立来源分类转换；不推测缺失口音。'
    manifest['britishLearnerIpaV27']={'source':'ipa-dict en_UK / ipacards eSpeak RP and independently sourced UK supplements', 'reference':'Oxford Advanced Learner’s Dictionary English/Academic phonemic conventions', 'method':'source-specific eSpeak stress placement and broad phonemic transcription; separate source normalization', 'sourceSha256':sha(UK_SOURCE),'originalArchiveSha256':sha(ORIGINAL),'counts':stats,'flaggedCount':len(flagged),'note':'Automated stress placement is approximate; unsupported source-specific phonemes are retained for later review.'}
    save(manifest_path,manifest)
    save(ROOT/'docs/validation/british-ipa-v27.json',{'counts':stats,'flagged':flagged})
    print('British main vocabulary:',stats,'flagged source items:',len(flagged))

if __name__=='__main__':main()
