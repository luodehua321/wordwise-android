"""Tests for reviewed part-of-speech, gloss and sense-specific references."""
import json
import unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class LexicalReviewV30Test(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.words={w['id']:w for w in json.loads((ROOT/'app/src/main/assets/vocabulary.json').read_text())}
        cls.review=json.loads((ROOT/'tools/lexical_review_v30.json').read_text())
    def test_reviewed_pos_and_meanings(self):
        for word,fix in self.review.items():
            entry=self.words[word];self.assertEqual(fix['partOfSpeech'],entry['partOfSpeech'],word)
            if 'meaningZh' in fix:self.assertEqual(fix['meaningZh'],entry['meaningZh'],word)
            if 'appendMeaning' in fix:self.assertIn(fix['appendMeaning'],entry['meaningZh'],word)
    def test_corrections_for_forms_and_pos_homographs(self):
        self.assertIn('retrieve 的过去式',self.words['retrieved']['meaningZh'])
        self.assertNotIn('issuer 的现在分词',self.words['issuing']['meaningZh'])
        self.assertEqual('adv.',self.words['soonest']['partOfSpeech'])
        self.assertEqual('adv.',self.words['irregardless']['partOfSpeech'])
        entry=self.words['appropriate'];self.assertEqual('/əˈproʊpriət/',entry['pronunciationUs'].split(', ')[0])
        self.assertIn('/əˈproʊpriˌeɪt/',entry['pronunciationUs'])
    def test_suss_example_uses_correct_verb_meaning_and_archives_old(self):
        fix=self.review['suss']['replaceExample'];examples=self.words['suss']['examples']
        self.assertTrue(any(e['en']==fix['en'] and e['zh']==fix['zh'] for e in examples))
        archive=json.loads((ROOT/'tools/replaced_lexical_v30.json').read_text())
        self.assertTrue(any(x.get('wordId')=='suss' and x.get('original',{}).get('en')==fix['oldEn'] for x in archive))
    def test_exact_references_are_synced_without_overwriting_sense_specific_notes(self):
        archive=json.loads((ROOT/'tools/replaced_lexical_v30.json').read_text())
        for row in archive:
            if row.get('reason')!='同步与旧完整词义完全相同的引用':continue
            old=row['original'];entry=self.words[row['wordId']]
            actual=next(r for r in entry[row['field']] if all(r.get(k)==v for k,v in old.items() if k!='meaningZh'))
            self.assertEqual(self.words[old['word']]['meaningZh'],actual['meaningZh'])
