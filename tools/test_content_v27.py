"""Tests for reviewed example changes and traceable British pronunciation additions."""
import json
import unittest
from pathlib import Path
from convert_british_learner_ipa import espeak_reading, load_source

ROOT=Path(__file__).resolve().parents[1]
class ContentReviewTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.words={w['id']:w for w in json.loads((ROOT/'app/src/main/assets/vocabulary.json').read_text())}

    def test_reviewed_sentences_are_distinct_bilingual_and_originals_are_archived(self):
        rows=[line.split('\t') for line in (ROOT/'tools/example_quality_v27.tsv').read_text().splitlines()]
        archived=json.loads((ROOT/'tools/replaced_content_v27.json').read_text())
        self.assertEqual(len(rows),len([x for x in archived if x.get('reason','').startswith('两条例句')]))
        for word,en,zh in rows:
            examples=self.words[word]['examples']
            self.assertEqual(2,len(examples),word)
            entry=next(e for e in examples if e['en']==en)
            self.assertEqual(zh,entry['zh'],word)
            self.assertIn('AI辅助',entry['generationDisclosure'] if 'AI辅助' in entry['generationDisclosure'] else entry['attribution'])
            self.assertNotEqual(examples[0]['en'].lower(),examples[1]['en'].lower())

    def test_corrected_translations_and_word_meaning(self):
        fixes=json.loads((ROOT/'tools/translation_fixes_v27.json').read_text())
        for en,zh in fixes.items():
            found=[e for w in self.words.values() for e in w['examples'] if e['en']==en]
            self.assertTrue(found,en)
            self.assertTrue(all(e['zh']==zh for e in found),en)
        self.assertEqual('a. 最快的；fast 的最高级', self.words['fastest']['meaningZh'])

    def test_pronunciation_supplements_have_traceable_source(self):
        aliases=json.loads((ROOT/'tools/british_spelling_aliases_v27.json').read_text())
        reviewed=json.loads((ROOT/'tools/british_pronunciation_review_v27.json').read_text())
        source=load_source()
        self.assertGreater(len(aliases),200)
        for word, spelling in aliases.items():
            self.assertEqual(espeak_reading(source[spelling]),self.words[word]['pronunciationUk'],word)
        for word,row in reviewed.items():
            self.assertEqual(row['ipa'],self.words[word]['pronunciationUk'],word)
            self.assertTrue(row['reference'].startswith('https://'),word)
