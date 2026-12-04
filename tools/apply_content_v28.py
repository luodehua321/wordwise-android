#!/usr/bin/env python3
"""Apply reviewed AI-assisted bilingual examples and translations, preserving originals."""
import copy
import difflib
import hashlib
import json
import re
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'app/src/main/assets'
DATA=ROOT/'tools/authored_examples_v28.tsv'
REPLACEMENTS=ROOT/'tools/reviewed_replacements_v28.tsv'
TRANSLATIONS=[ROOT/'tools/translations_v28.json',ROOT/'tools/translations_extra_v28.json',ROOT/'tools/translations_level6_v28.json']
MEANINGS=ROOT/'tools/meaning_fixes_v28.json'
ARCHIVE=ROOT/'tools/replaced_content_v28.json'
REPORT=ROOT/'docs/validation/content-v28.json'

def read(path):return json.loads(path.read_text())
def save(path,obj):path.write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n')
def canonical(text):return re.sub(r'[^a-z0-9 ]','',text.lower())
def original(en,zh):return {'en':en,'zh':zh,'source':'AI辅助原创例句 v28 · CC0','attribution':'项目原创（AI辅助，CC0）','licenseUrl':'https://creativecommons.org/publicdomain/zero/1.0/','generationDisclosure':'AI-assisted original example and translation; not independently expert reviewed.'}
def coverage(words):return {'words':len(words),'twoBilingual':sum(sum(bool(e.get('zh')) for e in w['examples'])>=2 for w in words),'noExamples':sum(not w['examples'] for w in words),'untranslated':sum(bool(e.get('en')) and not e.get('zh') for w in words for e in w['examples'])}

def main():
    path=ASSETS/'vocabulary.json';words=read(path);index={w['word']:w for w in words}
    assert len(index)==len(words)==28167
    before=read(REPORT)['before'] if REPORT.exists() else coverage(words);archived=[];added=replaced=translated=meaning_count=0
    for line in DATA.read_text().splitlines():
        word,en,zh=line.split('\t');w=index[word]
        assert re.search(r'\b'+re.escape(word.lower())+r'(?:s|es)?\b',en.lower()),(word,en)
        if any(e['en']==en for e in w['examples']):continue
        assert len(w['examples'])<2,(word,'example limit')
        assert all(difflib.SequenceMatcher(None,canonical(e['en']),canonical(en)).ratio()<.83 for e in w['examples']),(word,'too similar')
        w['examples'].append(original(en,zh));added+=1
    for line in REPLACEMENTS.read_text().splitlines():
        word,old,en,zh=line.split('\t');w=index[word]
        assert re.search(r'\b'+re.escape(word.lower())+r'(?:s|es|ed)?\b',en.lower()),(word,en)
        if any(e['en']==en for e in w['examples']):continue
        matches=[i for i,e in enumerate(w['examples']) if e['en']==old];assert len(matches)==1,(word,old)
        i=matches[0]; assert all(j==i or difflib.SequenceMatcher(None,canonical(e['en']),canonical(en)).ratio()<.83 for j,e in enumerate(w['examples'])),word
        archived.append({'wordId':w['id'],'original':copy.deepcopy(w['examples'][i]),'replacementEn':en,'reason':'重复例句，改为不同语境'})
        w['examples'][i]=original(en,zh);replaced+=1
    translations={}
    for p in TRANSLATIONS:translations.update(read(p))
    for word in words:
        for e in word['examples']:
            if e['en'] not in translations:continue
            zh=translations[e['en']]
            if e.get('zh')==zh:continue
            if e.get('zh'):archived.append({'wordId':word['id'],'original':copy.deepcopy(e),'reason':'修正中文译文'})
            e.update(zh=zh,translationCredit='项目原创或修订译文（AI辅助，CC0）',translationLicense='CC0 1.0',translationGenerationDisclosure='AI-assisted translation; not independently expert reviewed.')
            translated+=1
    fixes=read(MEANINGS)
    for spelling,meaning in fixes.items():
        word=index[spelling]
        if word['meaningZh']==meaning:continue
        archived.append({'wordId':word['id'],'originalMeaningZh':word['meaningZh'],'reason':'补充例句使用的常见义项'})
        word['meaningZh']=meaning;meaning_count+=1
    if archived:
        existing=read(ARCHIVE) if ARCHIVE.exists() else []
        save(ARCHIVE,existing+archived)
    save(path,words)
    manifest_path=ASSETS/'dictionary_sources.json';manifest=read(manifest_path)
    manifest['contentVersion']=max(28,manifest.get('contentVersion',0));manifest['vocabularySha256']=hashlib.sha256(path.read_bytes()).hexdigest()
    manifest['enhancedCountsByDifficulty']={str(d):sum(bool(w['examples']) for w in words if w['difficulty']==d) for d in range(1,11)}
    manifest['enhancedCounts']={f:sum(bool(w[f]) for w in words) for f in ['examples','collocations','derivatives','confusables','wordForms']}
    manifest['exampleItemCount']=sum(len(w['examples']) for w in words)
    manifest['bilingualExampleWordCount']=sum(any(e.get('zh') for e in w['examples']) for w in words)
    manifest['englishOnlyExampleWordCount']=sum(bool(w['examples']) and not any(e.get('zh') for e in w['examples']) for w in words)
    manifest['completeCoreWordCount']=sum(all(w[f] for f in ['examples','collocations','derivatives','confusables']) for w in words)
    manifest['contentReviewV28']={'note':'AI-assisted examples and translations, not independently expert reviewed; replaced source material is archived.','inputs':[str(p.relative_to(ROOT)) for p in [DATA,REPLACEMENTS,*TRANSLATIONS,MEANINGS]]}
    save(manifest_path,manifest)
    remaining=[{'word':w['word'],'difficulty':w['difficulty'],'bilingual':sum(bool(e.get('zh')) for e in w['examples'])} for w in words if sum(bool(e.get('zh')) for e in w['examples'])<2]
    previous=read(REPORT) if REPORT.exists() else {}
    report={'before':before,'after':coverage(words),'newExamplesApplied':previous.get('newExamplesApplied',0)+added,'replacedExamplesApplied':previous.get('replacedExamplesApplied',0)+replaced,'translationsApplied':previous.get('translationsApplied',0)+translated,'meaningsCorrected':previous.get('meaningsCorrected',0)+meaning_count,'belowTwoBilingualByLevel':{str(d):sum(w['difficulty']==d for w in words if sum(bool(e.get('zh')) for e in w['examples'])<2) for d in range(1,11)},'remainingGaps':remaining}
    save(REPORT,report);print(json.dumps({k:v for k,v in report.items() if k!='remainingGaps'},ensure_ascii=False,indent=2))

if __name__=='__main__':main()
