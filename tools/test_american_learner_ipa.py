"""Regression checks for the project learner transcription and shipped data."""
import json
import unittest
from pathlib import Path
from convert_american_learner_ipa import learner_ipa, load_cmu, variants

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
# Oxford English/Academic guide + learner entries; miracle's explicit schwa
# follows Cambridge. Student retains the source's optional weak vowel.
REFERENCE = {
    'miracle':'/ˈmɪrəkəl/', 'bird':'/bɜːrd/', 'teacher':'/ˈtiːtʃər/',
    'cat':'/kæt/', 'dog':'/dɔːɡ/', 'book':'/bʊk/', 'see':'/siː/',
    'sheep':'/ʃiːp/', 'sit':'/sɪt/', 'cup':'/kʌp/', 'about':'/əˈbaʊt/',
    'say':'/seɪ/', 'five':'/faɪv/', 'now':'/naʊ/', 'happy':'/ˈhæpi/',
    'student':'/ˈstuːdənt/', 'computer':'/kəmˈpjuːtər/', 'love':'/lʌv/',
    'but':'/bʌt/', 'good':'/ɡʊd/', 'water':'/ˈwɔːtər/', 'food':'/fuːd/',
    'pen':'/pen/', 'red':'/red/', 'sun':'/sʌn/', 'house':'/haʊs/',
    'mother':'/ˈmʌðər/', 'man':'/mæn/', 'name':'/neɪm/',
}

class AmericanLearnerIpaTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.words = {w['id']: w for w in json.loads((ASSETS/'vocabulary.json').read_text())}
        cls.related = json.loads((ASSETS/'related_pronunciations.json').read_text())

    def test_29_common_reference_words(self):
        self.assertGreaterEqual(len(REFERENCE), 20)
        for word, expected in REFERENCE.items():
            self.assertEqual(expected, self.words[word]['pronunciationUs'].split(', ')[0], word)

    def test_stressed_and_unstressed_vowels_are_not_a_string_replacement(self):
        self.assertEqual('/bʌt/', learner_ipa(['B','AH1','T']))
        self.assertEqual('/əˈbaʊt/', learner_ipa(['AH0','B','AW1','T']))
        self.assertEqual('/bɜːrd/', learner_ipa(['B','ER1','D']))
        self.assertEqual('/ˈtiːtʃər/', learner_ipa(['T','IY1','CH','ER0']))
        self.assertEqual('/ˈmɪrəkəl/', learner_ipa(['M','IH1','R','AH0','K','AH0','L']))
        self.assertEqual('/ˈhæpi/', learner_ipa(['HH','AE1','P','IY0']))

    def test_variant_order_preserves_source_and_unverified_supplement_is_not_mislabeled(self):
        cmu = load_cmu()
        self.assertEqual('/ˈriːli/', variants(cmu['really'], '/ˈɹiɫi/, /ˈɹɪɫi/').split(', ')[0])
        self.assertEqual('/riːd/', self.words['read']['pronunciationUs'].split(', ')[0])
        self.assertEqual('/wɪnd/', self.words['wind']['pronunciationUs'].split(', ')[0])
        self.assertEqual('/ðə/', self.words['the']['pronunciationUs'].split(', ')[0])
        self.assertFalse(self.related['abominate']['us'])
        self.assertTrue(self.related['abominate']['uk'])
        for spelling, word in self.words.items():
            if spelling in self.related:
                self.assertEqual(word['pronunciationUs'], self.related[spelling]['us'], spelling)

if __name__ == '__main__': unittest.main()
