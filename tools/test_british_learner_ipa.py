"""British learner IPA, source separation and accent regression checks."""
import json
import unittest
from pathlib import Path
from convert_british_learner_ipa import espeak_reading, transform, load_source

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
# Oxford English/Academic guide and Cambridge entries; project uses an explicit
# schwa for syllabic l/n, and drops Oxford's optional linking (r) in isolation.
REFERENCE = {
    'miracle':'/ˈmɪrəkəl/', 'apple':'/ˈæpəl/', 'car':'/kɑː/', 'bird':'/bɜːd/',
    'teacher':'/ˈtiːtʃə/', 'cat':'/kæt/', 'dog':'/dɒɡ/', 'book':'/bʊk/',
    'see':'/siː/', 'sheep':'/ʃiːp/', 'sit':'/sɪt/', 'cup':'/kʌp/',
    'about':'/əˈbaʊt/', 'say':'/seɪ/', 'five':'/faɪv/', 'now':'/naʊ/',
    'happy':'/ˈhæpi/', 'student':'/ˈstjuːdənt/', 'computer':'/kəmˈpjuːtə/',
    'love':'/lʌv/', 'but':'/bʌt/', 'good':'/ɡʊd/', 'water':'/ˈwɔːtə/',
    'food':'/fuːd/', 'pen':'/pen/', 'red':'/red/', 'sun':'/sʌn/',
    'mother':'/ˈmʌðə/', 'man':'/mæn/', 'name':'/neɪm/', 'go':'/ɡəʊ/',
    'one':'/wʌn/', 'once':'/wʌns/', 'plant':'/plɑːnt/', 'near':'/nɪə/',
    'year':'/jɪə/', 'also':'/ˈɔːlsəʊ/', 'here':'/hɪə/',
}

class BritishLearnerIpaTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.words={w['id']:w for w in json.loads((ASSETS/'vocabulary.json').read_text())}
        cls.related=json.loads((ASSETS/'related_pronunciations.json').read_text())

    def test_common_reference_words(self):
        self.assertGreaterEqual(len(REFERENCE),20)
        for word, expected in REFERENCE.items():
            self.assertEqual(expected, self.words[word]['pronunciationUk'].split(', ')[0], word)

    def test_espeak_stress_is_moved_without_us_rhoticity_or_vowel_guessing(self):
        self.assertEqual('/ˈmɪrəkəl/', espeak_reading('/mˈɪɹəkəl/'))
        self.assertEqual('/kɑː/', espeak_reading('/kˈɑː/'))
        self.assertEqual('/ˈtiːtʃə/', espeak_reading('/tˈiːtʃɐ/'))
        self.assertEqual('/əˈbaʊt/', espeak_reading('/ɐbˈaʊt/'))
        with self.assertRaises(ValueError): espeak_reading('/ðˈɐn/')
        # Non-eSpeak source is not interpreted under the eSpeak reduction rule.
        category, result, warning = transform('custom', '/ˈɐn/', {}, {})
        self.assertEqual(('otherSource','/ˈɐn/'), (category,result))
        self.assertTrue(warning)

    def test_distributed_source_matches_conversion_inputs(self):
        packaged = ASSETS / 'british_ipa'
        for name in ('convert_british_learner_ipa.py', 'convert_american_learner_ipa.py',
                     'british_ipa_learner_overrides.json'):
            self.assertEqual((ROOT/'tools'/name).read_bytes(), (packaged/name).read_bytes(), name)
        self.assertEqual((ROOT/'tools/data/original-uk-pronunciation-v25.json.gz').read_bytes(),
                         (packaged/'original-uk-pronunciation-v25.json.gz').read_bytes())

    def test_uk_is_independent_from_us_and_relationship_lookups_match(self):
        self.assertEqual('/kɑː/',self.words['car']['pronunciationUk'].split(', ')[0])
        self.assertNotEqual(self.words['car']['pronunciationUk'],self.words['car']['pronunciationUs'])
        self.assertNotEqual(self.words['go']['pronunciationUk'],self.words['go']['pronunciationUs'])
        for word, row in self.related.items():
            if word in self.words:
                self.assertEqual(self.words[word]['pronunciationUk'],row['uk'],word)
        self.assertFalse(self.words['smartwatch']['pronunciationUk'])

if __name__=='__main__': unittest.main()
