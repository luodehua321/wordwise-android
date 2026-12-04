#!/usr/bin/env python3
"""Audit every vocabulary row and apply only individually reviewable corrections."""
import copy
import difflib
import hashlib
import json
import re
from collections import Counter
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'app/src/main/assets'
REVIEW=ROOT/'tools/content_review_v29.json'
ARCHIVE=ROOT/'tools/replaced_content_v29.json'
REPORT=ROOT/'docs/validation/vocabulary-audit-v29.json'
SELF_LABELS={'现在分词','比较级','最高级','名词词形（OEWN 明示）'}

def read(p): return json.loads(p.read_text())
def save(p,x): p.write_text(json.dumps(x,ensure_ascii=False,indent=2)+'\n')
def digest(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def normalized(s): return re.sub(r'[^a-z0-9 ]','',s.lower())

def main():
    words=read(ASSETS/'vocabulary.json'); idx={w['id']:w for w in words}; review=read(REVIEW)
    assert len(idx)==len(words)==28167
    archive=[];counts=Counter()
    for word in words:
        remove=set(review['removeForms'].get(word['id'],[]))
        remaining=[]
        for form in word['wordForms']:
            redundant=form.get('word')==word['word'] and form.get('meaningZh') in SELF_LABELS
            if form.get('word') in remove or redundant:
                archive.append({'wordId':word['id'],'field':'wordForms','original':copy.deepcopy(form),'reason':'代词错误变形或无原形说明的重复自指词形'})
                counts['removedWordForms']+=1
            else:remaining.append(form)
        word['wordForms']=remaining
        for form in review.get('addForms',{}).get(word['id'],[]):
            if not any(f['word']==form['word'] for f in word['wordForms']):
                word['wordForms'].append(copy.deepcopy(form));counts['addedWordForms']+=1
        for form in word['wordForms']:
            revised=review.get('formLabelCorrections',{}).get(word['id'],{}).get(form['word'])
            if revised and form['meaningZh']!=revised:
                archive.append({'wordId':word['id'],'field':'wordForms','original':copy.deepcopy(form),'reason':'明确同形异义词对应的变形'})
                form['meaningZh']=revised;counts['formLabelFixes']+=1
        for example in word['examples']:
            correction=review['translations'].get(example['en'])
            if correction and example.get('zh')!=correction:
                archive.append({'wordId':word['id'],'field':'examples','original':copy.deepcopy(example),'reason':'修正中文翻译'})
                example['zh']=correction
                example['translationCredit']='项目修订译文（AI辅助，CC0）'
                example['translationLicense']='CC0 1.0'
                example['translationGenerationDisclosure']='AI-assisted corrected translation; not independently expert reviewed.'
                counts['translationFixes']+=1
    for item in review['homophoneCorrections']:
        a,b=item['words']
        for origin,target in ((a,b),(b,a)):
            found=[r for r in idx[origin]['confusables'] if r['word']==target]
            assert len(found)==1,(origin,target)
            relation=found[0]
            if relation['note']!=item['note']:
                assert relation['note'].startswith('同音对照'),(origin,target)
                archive.append({'wordId':origin,'field':'confusables','original':copy.deepcopy(relation),'reason':'发音不同，不应标为同音'})
                relation['note']=item['note'];counts['confusableFixes']+=1
    overrides_path=ROOT/'tools/american_ipa_learner_overrides.json'; overrides=read(overrides_path)
    related_path=ASSETS/'related_pronunciations.json';related=read(related_path)
    for spelling,fix in review['americanIpa'].items():
        word=idx[spelling];new=fix['ipa'];overrides[spelling]=new
        if word['pronunciationUs']!=new:
            archive.append({'wordId':spelling,'field':'pronunciationUs','original':word['pronunciationUs'],'reason':'常用美式读音排序及补充'})
            word['pronunciationUs']=new;counts['pronunciationFixes']+=1
        if spelling in related:related[spelling]['us']=new
    if archive:save(ARCHIVE,(read(ARCHIVE) if ARCHIVE.exists() else [])+archive)
    save(overrides_path,overrides);save(related_path,related);save(ROOT/'tools/related_pronunciations_v17.json',related)
    save(ASSETS/'vocabulary.json',words)
    manifest_path=ASSETS/'dictionary_sources.json';manifest=read(manifest_path)
    manifest['contentVersion']=max(29,manifest.get('contentVersion',0));manifest['vocabularySha256']=digest(ASSETS/'vocabulary.json')
    manifest['relatedPronunciations']['sha256']=digest(related_path)
    manifest['wordFormItemCount']=sum(len(w['wordForms']) for w in words)
    manifest['enhancedCounts']['wordForms']=sum(bool(w['wordForms']) for w in words)
    manifest['contentReviewV29']={'reviewFile':'tools/content_review_v29.json','note':'Explicit lexical, inflection and pronunciation corrections; the complete automated audit is a candidate list, not a claim of exhaustive semantic verification.'}
    save(manifest_path,manifest)
    stats=Counter();samples={'similarExamples':[],'negationCandidates':[],'homophoneCandidates':[],'unusualSelfForms':[],'invalidFields':[]}
    for word in words:
        stats['words']+=1;stats['missingBritishIpa']+=not bool(word['pronunciationUk'])
        for field in ('pronunciationUs','pronunciationUk'):
            s=word.get(field,'')
            if s and not re.fullmatch(r'/[^/]+/(?:, /[^/]+/)*',s):samples['invalidFields'].append({'word':word['id'],'field':field,'value':s})
        if not word['meaningZh'].strip():samples['invalidFields'].append({'word':word['id'],'field':'meaningZh'})
        stats['wordsWithoutExamples']+=not bool(word['examples'])
        for e in word['examples']:
            stats['examples']+=1;stats['untranslatedExamples']+=bool(e.get('en')) and not bool(e.get('zh'))
            en=e.get('en','');zh=e.get('zh','')
            if not en.strip() or (zh and not re.search('[\u3400-\u9fff]',zh)):
                samples['invalidFields'].append({'word':word['id'],'field':'examples','en':en,'zh':zh})
            if zh and re.search(r"\b(?:not|never|no|cannot|can't|won't|didn't|isn't|doesn't|don't)\b",en,re.I) and not re.search('[不没沒無无别別毋莫未勿非免]',zh):
                samples['negationCandidates'].append({'word':word['id'],'en':en,'zh':zh})
        examples=word['examples']
        if len(examples)==2:
            ratio=difflib.SequenceMatcher(None,normalized(examples[0]['en']),normalized(examples[1]['en'])).ratio()
            if ratio>=.78:samples['similarExamples'].append({'word':word['id'],'score':round(ratio,3),'examples':[e['en'] for e in examples]})
        for field in ('derivatives','confusables','wordForms','synonyms'):
            seen=set()
            for row in word.get(field,[]):
                value=row.get('word','').strip();key=(value,row.get('meaningZh',''))
                if not value or key in seen or re.search(r'位置\s*\d+|\ufffd', ' '.join(str(v) for v in row.values())):
                    samples['invalidFields'].append({'word':word['id'],'field':field,'value':row})
                seen.add(key)
                if field=='wordForms' and value==word['word'] and row.get('meaningZh') in SELF_LABELS:
                    samples['unusualSelfForms'].append({'word':word['id'],'value':row})
                if field=='confusables' and row.get('note','').startswith('同音对照') and value in idx:
                    a=set(re.findall(r'/([^/]+)/',word['pronunciationUs']));b=set(re.findall(r'/([^/]+)/',idx[value]['pronunciationUs']))
                    if a and b and not a&b:samples['homophoneCandidates'].append({'word':word['id'],'other':value,'pronunciations':[word['pronunciationUs'],idx[value]['pronunciationUs']]})
    previous=read(REPORT) if REPORT.exists() else {};total=Counter(previous.get('applied',{}));total.update(counts)
    result={'statistics':dict(stats),'applied':dict(total),'candidateCounts':{k:len(v) for k,v in samples.items()},'candidates':samples,'disclaimer':'规则匹配仅提供候选；未进行逐词专业人工校验。'}
    save(REPORT,result);print(json.dumps({k:v for k,v in result.items() if k!='candidates'},ensure_ascii=False,indent=2))

if __name__=='__main__':main()
