"""Regression checks for reviewed cross-field vocabulary problems."""
import json
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class VocabularyAuditV29Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.words={w['id']:w for w in json.loads((ROOT/'app/src/main/assets/vocabulary.json').read_text())}
        cls.review=json.loads((ROOT/'tools/content_review_v29.json').read_text())
    def test_pronoun_forms_removed_but_irregular_invariant_forms_survive(self):
        for word,forms in self.review['removeForms'].items():
            existing={f['word'] for f in self.words[word]['wordForms']}
            for form in forms:self.assertNotIn(form,existing,(word,form))
        self.assertTrue(any(f['word']=='read' and '过去式' in f['meaningZh'] for f in self.words['read']['wordForms']))
        self.assertTrue(any(f['word']=='sheep' and '复数' in f['meaningZh'] for f in self.words['sheep']['wordForms']))
    def test_irregular_forms_and_lie_senses_are_distinct(self):
        for word,forms in self.review['addForms'].items():
            for row in forms:self.assertIn(row,self.words[word]['wordForms'],word)
        for spelling,expected in self.review['formLabelCorrections']['lie'].items():
            self.assertTrue(any(f['word']==spelling and f['meaningZh']==expected for f in self.words['lie']['wordForms']))
    def test_corrected_relations_and_pronunciations_are_consistent(self):
        related=json.loads((ROOT/'app/src/main/assets/related_pronunciations.json').read_text())
        for row in self.review['homophoneCorrections']:
            a,b=row['words']
            for origin,target in ((a,b),(b,a)):
                match=[r for r in self.words[origin]['confusables'] if r['word']==target]
                self.assertEqual(1,len(match));self.assertEqual(row['note'],match[0]['note'])
        for word,row in self.review['americanIpa'].items():
            self.assertEqual(row['ipa'],self.words[word]['pronunciationUs']);self.assertEqual(row['ipa'],related[word]['us'])
    def test_translation_correction_keeps_source_credit(self):
        for en,zh in self.review['translations'].items():
            found=[e for w in self.words.values() for e in w['examples'] if e['en']==en]
            self.assertGreaterEqual(len(found),1)
            for e in found:
                self.assertEqual(zh,e['zh']);self.assertTrue(e.get('sourceUrl'));self.assertTrue(e.get('attribution'))
