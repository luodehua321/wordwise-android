"""Regression tests for authored examples, reviewed replacements and provenance."""
import json
import re
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class ContentV28Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.words={w['word']:w for w in json.loads((ROOT/'app/src/main/assets/vocabulary.json').read_text())}
    def test_authored_pairs_exist_and_preserve_disclosure(self):
        for line in (ROOT/'tools/authored_examples_v28.tsv').read_text().splitlines():
            word,en,zh=line.split('\t');examples=self.words[word]['examples']; match=[e for e in examples if e['en']==en]
            self.assertEqual(1,len(match),word);self.assertEqual(zh,match[0]['zh'],word)
            self.assertIn('AI辅助',match[0]['attribution']);self.assertLessEqual(len(examples),2)
    def test_replacements_are_present_and_original_is_archived(self):
        archive=json.loads((ROOT/'tools/replaced_content_v28.json').read_text())
        for line in (ROOT/'tools/reviewed_replacements_v28.tsv').read_text().splitlines():
            word,old,en,zh=line.split('\t');entry=next(e for e in self.words[word]['examples'] if e['en']==en)
            self.assertEqual(zh,entry['zh']);self.assertTrue(any(x.get('wordId')==word and x.get('original',{}).get('en')==old for x in archive),word)
    def test_covered_levels_and_translation_consistency(self):
        for word in self.words.values():
            if word['difficulty']<=5:self.assertEqual(2,sum(bool(e.get('en')) and bool(e.get('zh')) for e in word['examples']),word['word'])
        for filename in ('translations_v28.json','translations_extra_v28.json','translations_level6_v28.json'):
            for en,zh in json.loads((ROOT/'tools'/filename).read_text()).items():
                found=[e for w in self.words.values() for e in w['examples'] if e['en']==en]
                self.assertTrue(all(e['zh']==zh for e in found),en)
    def test_reviewed_glosses_match_new_usage(self):
        for word,meaning in json.loads((ROOT/'tools/meaning_fixes_v28.json').read_text()).items():self.assertEqual(meaning,self.words[word]['meaningZh'],word)
        self.assertIn('种族侮辱',self.words['nigger']['meaningZh'])
