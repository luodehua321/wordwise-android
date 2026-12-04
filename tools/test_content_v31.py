"""Regressions for authored examples, corrected meanings and bilingual credits."""
import json
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class ContentV31Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.words={w['id']:w for w in json.loads((ROOT/'app/src/main/assets/vocabulary.json').read_text())}
    def test_authored_examples_are_bilingual_and_attributed(self):
        for line in (ROOT/'tools/authored_examples_v31.tsv').read_text().splitlines():
            word,en,zh=line.split('\t');examples=self.words[word]['examples'];match=[x for x in examples if x['en']==en]
            self.assertEqual(1,len(match),word);self.assertEqual(zh,match[0]['zh']);self.assertIn('AI辅助',match[0]['attribution']);self.assertLessEqual(len(examples),2)
    def test_existing_english_is_preserved_when_translation_is_added(self):
        pairs=json.loads((ROOT/'tools/translations_v31.json').read_text())
        for en,zh in pairs.items():
            matches=[e for w in self.words.values() for e in w['examples'] if e['en']==en]
            self.assertTrue(matches,en)
            for match in matches:self.assertEqual(zh,match['zh'],en)
    def test_word_meaning_and_replaced_english_are_traceable(self):
        fixes=json.loads((ROOT/'tools/meaning_fixes_v31.json').read_text());replacements=json.loads((ROOT/'tools/replacements_v31.json').read_text());archive=json.loads((ROOT/'tools/replaced_content_v31.json').read_text())
        for word,fix in fixes.items():
            self.assertEqual(fix['partOfSpeech'],self.words[word]['partOfSpeech']);self.assertEqual(fix['meaningZh'],self.words[word]['meaningZh'])
        for word,fix in replacements.items():
            self.assertTrue(any(e['en']==fix['en'] and e['zh']==fix['zh'] for e in self.words[word]['examples']))
            self.assertTrue(any(e.get('wordId')==word and e.get('original',{}).get('en')==fix['oldEn'] for e in archive))
