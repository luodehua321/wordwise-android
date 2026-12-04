#!/usr/bin/env python3
"""Apply reviewed examples and translation corrections, preserving original credits."""
import copy
import difflib
import hashlib
import json
import re
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'app/src/main/assets'

def save(path, obj): path.write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n')
def canonical(en): return re.sub(r'[^a-z0-9 ]','',en.lower())

def main():
    source=ASSETS/'vocabulary.json'
    words=json.loads(source.read_text()); index={w['word']:w for w in words}
    lines=(ROOT/'tools/example_quality_v27.tsv').read_text().splitlines()
    archive=[]; changed=[]
    for line in lines:
        word,en,zh=line.split('\t')
        entry=index[word]; examples=entry['examples']
        assert len(examples)==2,(word,len(examples))
        if any(e['en']==en for e in examples): continue
        assert re.search(r'\b'+re.escape(word.lower())+r'(?:s|es)?\b',en.lower()),(word,en)
        assert zh and difflib.SequenceMatcher(None,canonical(examples[0]['en']),canonical(en)).ratio()<.80,word
        archive.append({'wordId':word,'original':copy.deepcopy(examples[1]),'reason':'两条例句语境重复；更换为不同语境的原创例句'})
        examples[1]={'en':en,'zh':zh,'source':'项目原创例句 v27 · CC0','attribution':'项目原创（AI辅助，CC0）', 'licenseUrl':'https://creativecommons.org/publicdomain/zero/1.0/','generationDisclosure':'AI-assisted original example and translation; not independently expert reviewed.'}
        changed.append(word)
    translation_fixes=json.loads((ROOT/'tools/translation_fixes_v27.json').read_text());count=0
    for word in words:
        for e in word['examples']:
            if e['en'] in translation_fixes and e.get('zh')!=translation_fixes[e['en']]:
                archive.append({'wordId':word['id'],'original':copy.deepcopy(e),'reason':'纠正中文译文'})
                e['zh']=translation_fixes[e['en']]
                e['translationCredit']='项目修订译文（AI辅助，CC0）'
                e['translationLicense']='CC0 1.0'
                e['translationGenerationDisclosure']='AI-assisted corrected translation; not independently expert reviewed.'
                count+=1
    fast=index['fastest'];old=fast['meaningZh']
    if old != 'a. 最快的；fast 的最高级':
        assert 'far' in old
        archive.append({'wordId':'fastest','originalMeaningZh':old,'reason':'fastest 是 fast 的最高级，不是 far 的最高级'})
        fast['meaningZh']='a. 最快的；fast 的最高级'
    # Keep cross-references consistent with the corrected headword.
    for word in words:
        for key in ('derivatives','confusables','synonyms'):
            for relation in word.get(key,[]):
                if relation.get('word')=='fastest' and 'far' in relation.get('meaningZh',''):
                    archive.append({'wordId':word['id'],'field':key,'original':copy.deepcopy(relation),'reason':'同步修正 fastest 来源词形'})
                    relation['meaningZh']=fast['meaningZh']
    if changed or archive:
        archive_path=ROOT/'tools/replaced_content_v27.json'
        if archive_path.exists():
            existing=json.loads(archive_path.read_text()); archive=existing+archive
        save(archive_path,archive)
    save(source,words)
    manifest_path=ASSETS/'dictionary_sources.json'; manifest=json.loads(manifest_path.read_text())
    manifest['contentVersion']=max(27,manifest.get('contentVersion',0));manifest['vocabularySha256']=hashlib.sha256(source.read_bytes()).hexdigest()
    manifest['contentReviewV27']={'exampleWords':len(lines),'translationFixSentences':len(translation_fixes),'note':'Project-authored examples and corrected translations are AI-assisted and not independently expert reviewed; prior examples and source credits are archived.'}
    save(manifest_path,manifest)
    similar=[]; negation=[]
    for word in words:
        es=word['examples']
        if len(es)==2:
            score=difflib.SequenceMatcher(None,canonical(es[0]['en']),canonical(es[1]['en'])).ratio()
            if score>=.78:similar.append({'word':word['word'],'similarity':round(score,3),'examples':[e['en'] for e in es]})
        for e in es:
            en=e.get('en','');zh=e.get('zh','')
            if zh and re.search(r"\b(?:not|never|no|cannot|can't|won't|didn't|isn't|doesn't|don't)\b",en,re.I) and not re.search('[不没沒無无别別毋莫未勿非免]',zh):
                negation.append({'word':word['word'],'en':en,'zh':zh})
    save(ROOT/'docs/validation/content-audit-v27.json',{'wordCount':len(words),'reviewedNewExamples':len(lines),'remainingSimilarCandidates':len(similar),'similarCandidates':similar,'negationCandidates':negation,'missingBritishIpa':sum(not w['pronunciationUk'] for w in words),'englishOnlyExamples':sum(bool(e.get('en')) and not e.get('zh') for w in words for e in w['examples']),'wordsWithoutExamples':sum(not w['examples'] for w in words)})
    print('authored examples applied',len(changed),'translations corrected',count,'similar candidates remaining',len(similar))

if __name__=='__main__': main()
