#!/usr/bin/env python3
"""Add individually authored bilingual examples; preserve earlier content and credits."""
import copy
import difflib
import hashlib
import json
import re
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1];ASSETS=ROOT/'app/src/main/assets'
DATA=ROOT/'tools/authored_examples_v31.tsv'; FIXES=ROOT/'tools/meaning_fixes_v31.json'
REPL=ROOT/'tools/replacements_v31.json';TRANSLATIONS=ROOT/'tools/translations_v31.json';ARCHIVE=ROOT/'tools/replaced_content_v31.json'
REPORT=ROOT/'docs/validation/content-v31.json'

def read(p):return json.loads(p.read_text())
def save(p,x):p.write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
def normalized(s):return re.sub(r'[^a-z0-9 ]','',s.lower())
def authored(en,zh):return {'en':en,'zh':zh,'source':'AI辅助原创例句 v31 · CC0','attribution':'项目原创（AI辅助，CC0）','licenseUrl':'https://creativecommons.org/publicdomain/zero/1.0/','generationDisclosure':'AI-assisted original example and translation; not independently expert reviewed.'}
def coverage(words):return {'words':len(words),'twoBilingual':sum(sum(bool(e.get('zh')) for e in w['examples'])>=2 for w in words),'noExamples':sum(not w['examples'] for w in words),'untranslated':sum(bool(e.get('en')) and not e.get('zh') for w in words for e in w['examples'])}

def main():
    path=ASSETS/'vocabulary.json';words=read(path);idx={w['id']:w for w in words}
    assert len(words)==len(idx)==28167
    oldreport=read(REPORT) if REPORT.exists() else {};before=oldreport.get('before',coverage(words)); archive=[];added=0;replaced=0;meanings=0;sync=0;translated=0
    for word,fix in read(REPL).items():
        entry=idx[word]; matches=[i for i,e in enumerate(entry['examples']) if e['en']==fix['oldEn']]
        if not matches:
            assert any(e['en']==fix['en'] for e in entry['examples']),word
            continue
        assert len(matches)==1; i=matches[0]
        archive.append({'wordId':word,'field':'examples','original':copy.deepcopy(entry['examples'][i]),'reason':fix['reason']})
        entry['examples'][i]=authored(fix['en'],fix['zh']);replaced+=1
    for line in DATA.read_text().splitlines():
        word,en,zh=line.split('\t');entry=idx[word]
        assert re.search(r'\b'+re.escape(word.lower())+r'(?:s|es|ed)?\b',en.lower()),(word,en)
        if any(e['en']==en for e in entry['examples']):continue
        assert en and zh and len(entry['examples'])<2,(word,len(entry['examples']))
        assert all(difflib.SequenceMatcher(None,normalized(e['en']),normalized(en)).ratio()<.84 for e in entry['examples']),(word,en)
        entry['examples'].append(authored(en,zh));added+=1
    translations=read(TRANSLATIONS)
    for entry in words:
        for example in entry['examples']:
            zh=translations.get(example.get('en',''))
            if not zh or example.get('zh'):continue
            example.update(zh=zh,translationCredit='项目原创译文（AI辅助，CC0）',translationLicense='CC0 1.0',translationGenerationDisclosure='AI-assisted translation; not independently expert reviewed.')
            translated+=1
    fixes=read(FIXES);lookup={}
    for word,fix in fixes.items():
        entry=idx[word];old=entry['meaningZh'];oldpos=entry['partOfSpeech']
        if old==fix['meaningZh'] and oldpos==fix['partOfSpeech']:continue
        archive.append({'wordId':word,'fields':{'meaningZh':old,'partOfSpeech':oldpos},'reason':'补充例句所使用的词义或纠正词性'})
        entry['meaningZh']=fix['meaningZh'];entry['partOfSpeech']=fix['partOfSpeech'];lookup[word]=(old,fix['meaningZh']);meanings+=1
    for entry in words:
        for field in ('derivatives','confusables','synonyms'):
            for relation in entry.get(field,[]):
                pair=lookup.get(relation.get('word'))
                if pair and relation.get('meaningZh')==pair[0]:
                    archive.append({'wordId':entry['id'],'field':field,'original':copy.deepcopy(relation),'reason':'同步旧完整释义'})
                    relation['meaningZh']=pair[1];sync+=1
    if archive:save(ARCHIVE,(read(ARCHIVE) if ARCHIVE.exists() else [])+archive)
    save(path,words);manifest_path=ASSETS/'dictionary_sources.json';manifest=read(manifest_path)
    manifest['contentVersion']=max(31,manifest.get('contentVersion',0));manifest['vocabularySha256']=hashlib.sha256(path.read_bytes()).hexdigest()
    manifest['enhancedCountsByDifficulty']={str(d):sum(bool(w['examples']) for w in words if w['difficulty']==d) for d in range(1,11)}
    manifest['enhancedCounts']['examples']=sum(bool(w['examples']) for w in words)
    manifest['exampleItemCount']=sum(len(w['examples']) for w in words)
    manifest['bilingualExampleWordCount']=sum(any(e.get('zh') for e in w['examples']) for w in words)
    manifest['englishOnlyExampleWordCount']=sum(bool(w['examples']) and not any(e.get('zh') for e in w['examples']) for w in words)
    manifest['completeCoreWordCount']=sum(all(w[f] for f in ['examples','collocations','derivatives','confusables']) for w in words)
    manifest['contentReviewV31']={'note':'AI-assisted examples/translations; not independently expert reviewed; changes and prior sources archived.','inputs':[str(p.relative_to(ROOT)) for p in (DATA,FIXES,REPL,TRANSLATIONS)]}
    save(manifest_path,manifest)
    report={'before':before,'after':coverage(words),'newExamplesApplied':oldreport.get('newExamplesApplied',0)+added,'replacedExamplesApplied':oldreport.get('replacedExamplesApplied',0)+replaced,'meaningsCorrected':oldreport.get('meaningsCorrected',0)+meanings,'translationsApplied':oldreport.get('translationsApplied',0)+translated,'referencesUpdated':oldreport.get('referencesUpdated',0)+sync,'belowTwoBilingualByLevel':{str(d):sum(w['difficulty']==d and sum(bool(e.get('zh')) for e in w['examples'])<2 for w in words) for d in range(1,11)}}
    save(REPORT,report);print(json.dumps(report,ensure_ascii=False,indent=2))
if __name__=='__main__':main()
