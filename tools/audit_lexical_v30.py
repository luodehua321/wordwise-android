#!/usr/bin/env python3
"""Audit lexical/POS consistency and apply separately reviewed corrections."""
import copy
import hashlib
import json
import re
from collections import Counter
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/'app/src/main/assets'
DATA=ROOT/'tools/lexical_review_v30.json'
ARCHIVE=ROOT/'tools/replaced_lexical_v30.json'
REPORT=ROOT/'docs/validation/lexical-audit-v30.json'
IPA='/əˈproʊpriət/, /əˈproʊpriˌeɪt/'

def read(p):return json.loads(p.read_text())
def save(p,obj):p.write_text(json.dumps(obj,ensure_ascii=False,indent=2)+'\n')
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def pos_categories(text):
    parts=set(re.findall(r'(?<![a-z])(?:n|v|vt|vi|a|adj|adv|pron|prep|conj|interj|num)(?=\.)',text))
    return { {'a':'adj','vt':'v','vi':'v'}.get(p,p) for p in parts }

def main():
    words=read(ASSETS/'vocabulary.json'); idx={w['id']:w for w in words}; reviews=read(DATA)
    assert len(words)==len(idx)==28167
    changes=[];originals=[];lookup={}
    for word,fix in reviews.items():
        entry=idx[word];old=copy.deepcopy(entry);pos=fix['partOfSpeech']
        meaning=fix.get('meaningZh',entry['meaningZh'])
        addition=fix.get('appendMeaning')
        if addition and addition not in meaning:meaning+='\n'+addition
        entry['partOfSpeech']=pos;entry['meaningZh']=meaning
        if entry['meaningZh']!=old['meaningZh']:lookup[word]=(old['meaningZh'],entry['meaningZh'])
        if entry['partOfSpeech']!=old['partOfSpeech'] or entry['meaningZh']!=old['meaningZh']:
            originals.append({'wordId':word,'fields':{'partOfSpeech':old['partOfSpeech'],'meaningZh':old['meaningZh']},'reference':fix.get('reference',''),'reason':'修正或补充词性及其对应释义'})
            changes.append(word)
    for word,fix in reviews.items():
        replacement=fix.get('replaceExample')
        if not replacement:continue
        entry=idx[word]
        if any(e['en']==replacement['en'] for e in entry['examples']):continue
        matches=[i for i,e in enumerate(entry['examples']) if e['en']==replacement['oldEn']]
        assert len(matches)==1,(word,replacement['oldEn'])
        i=matches[0]
        originals.append({'wordId':word,'field':'examples','original':copy.deepcopy(entry['examples'][i]),'reason':'原句和中文把 suss 混同为 suspend，替换为准确用例'})
        entry['examples'][i]={'en':replacement['en'],'zh':replacement['zh'],'source':'AI辅助原创例句 v30 · CC0','attribution':'项目原创（AI辅助，CC0）','licenseUrl':'https://creativecommons.org/publicdomain/zero/1.0/','generationDisclosure':'AI-assisted original example and translation; not independently expert reviewed.'}
        if word not in changes:changes.append(word)
    references_updated=0
    for entry in words:
        for field in ('derivatives','confusables','synonyms'):
            for relation in entry.get(field,[]):
                pair=lookup.get(relation.get('word'))
                # Sense-specific relation descriptions must not be overwritten.
                if pair and relation.get('meaningZh')==pair[0]:
                    originals.append({'wordId':entry['id'],'field':field,'original':copy.deepcopy(relation),'reason':'同步与旧完整词义完全相同的引用'})
                    relation['meaningZh']=pair[1];references_updated+=1
    us_override=ROOT/'tools/american_ipa_learner_overrides.json';overrides=read(us_override)
    related_path=ASSETS/'related_pronunciations.json';related=read(related_path)
    current=idx['appropriate']['pronunciationUs']
    if current!=IPA:
        # Adjective and verb are pronounced differently; the adjective examples
        # and first displayed sense should use the adjective reading.
        originals.append({'wordId':'appropriate','field':'pronunciationUs','original':current,'reason':'形容词首选音标与首列词义和例句对应'})
        idx['appropriate']['pronunciationUs']=IPA
    overrides['appropriate']=IPA
    if 'appropriate' in related:related['appropriate']['us']=IPA
    if originals:save(ARCHIVE,(read(ARCHIVE) if ARCHIVE.exists() else [])+originals)
    save(us_override,overrides);save(related_path,related);save(ROOT/'tools/related_pronunciations_v17.json',related)
    path=ASSETS/'vocabulary.json';save(path,words)
    mp=ASSETS/'dictionary_sources.json';manifest=read(mp)
    manifest['contentVersion']=max(30,manifest.get('contentVersion',0));manifest['vocabularySha256']=sha(path)
    manifest['relatedPronunciations']['sha256']=sha(related_path)
    manifest['contentReviewV30']={'reviewFile':'tools/lexical_review_v30.json','note':'Reviewed lexical/POS changes; unchanged senses and sense-specific relation descriptions are preserved.'}
    save(mp,manifest)
    counts=Counter();mismatches=[];possible_verbs=[];bad=[]
    for entry in words:
        counts['words']+=1;word=entry['word'];pos=entry.get('partOfSpeech','');meaning=entry.get('meaningZh','')
        if not pos.strip() or not meaning.strip() or not re.search('[\u3400-\u9fff]',meaning) or re.search(r'\ufffd|位置\s*\d+|\?{3,}',meaning):bad.append({'word':word,'partOfSpeech':pos,'meaningZh':meaning})
        missing=pos_categories(meaning)-pos_categories(pos)
        if missing:mismatches.append({'word':word,'difficulty':entry['difficulty'],'partOfSpeech':pos,'meaningZh':meaning,'missingTags':sorted(missing)})
        verbs=[f for f in entry.get('wordForms',[]) if re.search('过去式|过去分词|现在分词|第三人称',f.get('meaningZh',''))]
        if entry['difficulty']<=4 and 'v' not in pos_categories(pos) and len(verbs)>=2:
            possible_verbs.append({'word':word,'difficulty':entry['difficulty'],'partOfSpeech':pos,'meaningZh':meaning,'forms':verbs})
    previous=read(REPORT) if REPORT.exists() else {};applied=set(previous.get('changedWordIds',[]))|set(changes)
    report={'wordCount':len(words),'changedWordIds':sorted(applied),'synchronizedReferences':previous.get('synchronizedReferences',0)+references_updated,'candidateCounts':{'missingOrCorrupt':len(bad),'meaningPosMismatch':len(mismatches),'possibleUnlistedVerbLevel1to4':len(possible_verbs)},'missingOrCorrupt':bad,'meaningPosMismatch':mismatches,'possibleUnlistedVerbLevel1to4':possible_verbs,'disclaimer':'自动候选含罕见义项、词形同形异义和标注差异，不能直接判为错误。'}
    save(REPORT,report);print(json.dumps({k:v for k,v in report.items() if k not in ('missingOrCorrupt','meaningPosMismatch','possibleUnlistedVerbLevel1to4','changedWordIds')},ensure_ascii=False,indent=2));print('changed entries',len(applied))

if __name__=='__main__':main()
