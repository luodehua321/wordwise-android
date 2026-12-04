"""Regression checks for attested inflections and shipped pronunciation data."""
import json
import unittest
from pathlib import Path
from build_vocabulary import parse_word_forms, validate
from british_pronunciations import load_source, supplement, completed_british


class VocabularyTests(unittest.TestCase):
    def test_v21_content_has_unique_examples_and_no_position_markers(self):
        import re
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        for word in words:
            self.assertLessEqual(len(word['examples']), 2, word['word'])
            self.assertEqual(len(word['examples']), len({e['en'] for e in word['examples']}), word['word'])
            for relation in word['confusables']:
                self.assertFalse(re.search(r'位置\d+', relation.get('note', '')), word['word'])
        self.assertGreaterEqual(sum(sum(bool(e['zh']) for e in w['examples']) == 2 for w in words), 17000)

    def test_v24_original_examples_complete_levels_one_to_four_and_preserve_attribution(self):
        from pathlib import Path
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        indexed = {w['word']: w for w in words}
        for word in words:
            if word['difficulty'] <= 4:
                self.assertEqual(2, sum(bool(e['zh']) for e in word['examples']), word['word'])
        for line in (root / 'tools/authored_examples_v24.tsv').read_text().splitlines():
            word, en, zh = line.split('\t')
            example = next(e for e in indexed[word]['examples'] if e['en'] == en)
            self.assertEqual(zh, example['zh'], word)
            self.assertIn('AI辅助', example['source'])
            self.assertTrue(example['generationDisclosure'])
        for en, zh in json.loads((root / 'tools/authored_translations_v24.json').read_text()).items():
            matches = [e for w in words for e in w['examples'] if e['en'] == en]
            self.assertTrue(matches, en)
            self.assertTrue(any(e['zh'] == zh and e.get('translationCredit') for e in matches), en)
        self.assertIn('书脊', indexed['headband']['meaningZh'])
        self.assertIn('疲软', indexed['softness']['meaningZh'])
        archive = json.loads((root / 'tools/replaced_content_v24.json').read_text())
        self.assertEqual(7, len(archive))
        self.assertTrue(all(item['original'].get('source') for item in archive))

    def test_v23_review_preserves_distinct_words_and_corrects_confirmed_content(self):
        import re
        import unicodedata
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        indexed = {w['word']: w for w in words}
        self.assertEqual(len(words), len(indexed))
        for pair in [('May', 'may'), ('March', 'march'), ('August', 'august')]:
            self.assertTrue(all(word in indexed for word in pair))
            self.assertNotEqual(indexed[pair[0]]['id'], indexed[pair[1]]['id'])
        self.assertIn('考拉', indexed['koala']['meaningZh'])
        self.assertNotIn('n. 袋熊', indexed['koala']['meaningZh'])
        self.assertIn('vi.', indexed['sunbathe']['partOfSpeech'])
        self.assertIn('固定电话', indexed['landline']['meaningZh'])
        self.assertTrue(all(e['zh'] for e in indexed['landline']['examples']))
        self.assertFalse(any(x['word'] == 'porcupine' for x in indexed['hedgehog']['synonyms']))
        for name in ['neatness', 'likeable', 'luckless', 'paperboy', 'babyhood', 'ladybird', 'I', 'grandad']:
            self.assertEqual(2, sum(bool(e['zh']) for e in indexed[name]['examples']), name)
        examples = indexed['joking']['examples']
        canonical = [re.sub(r'[^\w]', '', unicodedata.normalize('NFKC', e['en']).casefold()) for e in examples]
        self.assertEqual(len(canonical), len(set(canonical)))

    def test_possessives_count_as_the_noun_without_matching_substrings(self):
        from apply_internal_review import tokens
        self.assertIn('heckler', tokens("The heckler's question was brief."))
        self.assertIn('sender', tokens('The sender’s address is missing.'))
        self.assertNotIn('he', tokens("The heckler's question was brief."))

    def test_v14_legacy_replay_preserves_credits_and_exposes_newer_re_override(self):
        import copy
        from complete_learning_content import apply_review
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        # Reconstruct the pre-v27 sentences before exercising the historical v14
        # replay: later reviewed replacements intentionally remove old sentences.
        indexed = {w['id']: w for w in words}
        for entry in reversed(json.loads((root / 'tools/replaced_content_v27.json').read_text())):
            word = indexed[entry['wordId']]
            if entry.get('reason', '').startswith('两条例句'):
                word['examples'][1] = entry['original']
            elif entry.get('reason') == '纠正中文译文':
                for i, example in enumerate(word['examples']):
                    if example['en'] == entry['original']['en']:
                        word['examples'][i] = entry['original']
                        break
            elif 'originalMeaningZh' in entry:
                word['meaningZh'] = entry['originalMeaningZh']
            elif 'field' in entry:
                for i, relation in enumerate(word[entry['field']]):
                    if relation.get('word') == entry['original'].get('word'):
                        word[entry['field']][i] = entry['original']
                        break
        replay = apply_review(copy.deepcopy(words))
        # v14 replaces re examples wholesale; v24 intentionally adds a second sense.
        self.assertEqual(['re'], [a['word'] for a,b in zip(words, replay) if a != b])
        index = {w['word']: w for w in replay}
        item = next(e for e in index['national']['examples'] if e['en'] == 'We camped for two weeks in the national park.')
        self.assertTrue(item['zh'])
        self.assertTrue(item['sourceUrl'])
        self.assertIn('Tatoeba', item['attribution'])
        self.assertEqual('CC0 1.0', item['translationLicense'])
        for word in ['traveller', 'cheque', 'workbook', 'genetics', 'analytical']:
            self.assertTrue(any(e['zh'] for e in index[word]['examples']), word)

    def test_related_pronunciation_table_keeps_accents_separate_and_formats_valid(self):
        import re
        root = Path(__file__).resolve().parents[1]
        source = root / 'tools/related_pronunciations_v17.json'
        self.assertEqual(source.read_bytes(), (root / 'app/src/main/assets/related_pronunciations.json').read_bytes())
        readings = json.loads(source.read_text())
        for spelling, row in readings.items():
            for value in row.values():
                self.assertTrue(not value or re.fullmatch(r'/[^/]+/(?:, /[^/]+/)*', value), spelling)
        self.assertTrue(readings['reader']['us'])
        self.assertTrue(readings['reader']['uk'])
        self.assertNotEqual(readings['car']['us'], readings['car']['uk'])

    def test_v4_reclassifies_unranked_words_and_preserves_homographs(self):
        from vocabulary_levels import assign_levels, classify
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        original = {w['word']: w['difficulty'] for w in words}
        assign_levels(words)
        self.assertEqual(original, {w['word']: w['difficulty'] for w in words})
        for word, expected in [('does', 1), ('smartphone', 2), ('liked', 2),
                               ('centre', 1), ('grandparents', 2), ('grandparent', 2),
                               ('rape', 6), ('federal', 4), ('pants', 1), ('laptop', 2)]:
            self.assertEqual(expected, original[word], word)
        self.assertEqual(2, classify({'word': 'smartphone', 'frq': '1000000'})[0])
        self.assertEqual(8, original['august'])
        self.assertEqual(1, original['August'])
        self.assertGreater(original['dogged'], original['dog'])
        for british, american in [('centre', 'center'), ('neighbour', 'neighbor'),
                                  ('favourite', 'favorite'), ('yoghurt', 'yogurt'),
                                  ('pyjamas', 'pajamas'), ('apologise', 'apologize'),
                                  ('colourless', 'colorless'), ('moisturiser', 'moisturizer')]:
            self.assertEqual(original[american], original[british], british)

    def test_new_headwords_keep_content_and_legacy_replay_exposes_pant_override(self):
        import copy
        from apply_complete_review import apply_review
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        additions = json.loads((root / 'tools/missing_words_v13.json').read_text())['words']
        indexed = {w['word']: w for w in words}
        for candidate in additions:
            word = indexed[candidate['word']]
            self.assertTrue(any(e['zh'] for e in word['examples']), word['word'])
            self.assertTrue(word['collocations'], word['word'])
            self.assertEqual(1000000, word['rank'])
        self.assertIn('眼镜', indexed['glasses']['meaningZh'])
        self.assertIn('裤', indexed['pants']['meaningZh'])
        self.assertIn('剪刀', indexed['scissors']['meaningZh'])
        self.assertTrue(all('pants' not in e['en'] for e in indexed['pant']['examples']))
        replay = copy.deepcopy(words)
        apply_review(replay)
        # v13 replaces pant examples wholesale; v24 intentionally adds another sentence.
        self.assertEqual(['pant'], [a['word'] for a,b in zip(words, replay) if a != b])

    def test_reviewed_meanings_and_relationships_do_not_keep_confirmed_errors(self):
        root = Path(__file__).resolve().parents[1]
        indexed = {w['word']: w for w in json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())}
        self.assertNotIn('逐渐', indexed['generally']['meaningZh'])
        self.assertNotIn('基频', indexed['fundamentally']['meaningZh'])
        self.assertIn('n.', indexed['sales']['partOfSpeech'])
        self.assertNotIn('失职', indexed['jobless']['meaningZh'])
        for word in ['car', 'motor']:
            self.assertEqual('汽车', next(x['zh'] for x in indexed[word]['collocations'] if x['en'] == 'motor car'))
        self.assertNotIn('tow', [x['word'] for x in indexed['tower']['derivatives']])
        self.assertNotIn('tug', [x['word'] for x in indexed['tower']['synonyms']])
        self.assertEqual({'enrolling', 'enrolled', 'enrolls', 'enrols'},
                         {x['word'] for x in indexed['enroll']['wordForms']})
        self.assertEqual([{'word': 'earphones', 'meaningZh': '复数'}], indexed['earphone']['wordForms'])

    def test_internal_review_corrects_senses_without_importing_new_words(self):
        root = Path(__file__).resolve().parents[1]
        indexed = {w['word']: w for w in json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())}
        self.assertIn('牙菌斑', indexed['plaque']['meaningZh'])
        self.assertNotIn('血小板', indexed['plaque']['meaningZh'])
        self.assertIn('孜然', indexed['cumin']['meaningZh'])
        self.assertNotIn('莳萝', indexed['cumin']['meaningZh'])
        self.assertIn('胜任力', indexed['competency']['meaningZh'])
        self.assertIn('预计的', indexed['projected']['meaningZh'])
        self.assertIn('冠层', indexed['canopy']['meaningZh'])
        self.assertTrue(any('大部分时间' in e['zh'] for e in indexed['best']['examples']))
        self.assertTrue(any('部队' in e['zh'] for e in indexed['commander']['examples']))

    def test_homographs_do_not_inherit_wrong_examples_or_pronunciations(self):
        root = Path(__file__).resolve().parents[1]
        indexed = {w['word']: w for w in json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())}
        for word, rejected in [('mope', 'moped'), ('snoopy', 'Snoopy'), ('august', 'August'), ('march', 'March')]:
            self.assertTrue(indexed[word]['examples'], word)
            self.assertFalse(any(rejected in e['en'] for e in indexed[word]['examples']), word)
        self.assertEqual('/ˈmoʊped/', indexed['moped']['pronunciationUs'])
        self.assertEqual([], indexed['known']['wordForms'])
        self.assertEqual([], indexed['grown']['wordForms'])
        self.assertFalse(any(f['word'] == 'best' for f in indexed['best']['wordForms']))
        self.assertTrue(any(f['word'] == 'read' and '过去式' in f['meaningZh'] for f in indexed['read']['wordForms']))
        self.assertEqual('复数（单复数同形）', indexed['sheep']['wordForms'][0]['meaningZh'])

    def test_synonym_chinese_gloss_matches_the_selected_sense(self):
        root = Path(__file__).resolve().parents[1]
        indexed = {w['word']: w for w in json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())}
        behind = next(s for s in indexed['can']['synonyms'] if s['word'] == 'behind')
        self.assertIn('臀部', behind['meaningZh'])
        self.assertIn('sit on', behind['senseEn'])
        improving = next(s for s in indexed['up']['synonyms'] if s['word'] == 'improving')
        self.assertIn('好转', improving['meaningZh'])
        self.assertNotIn('教育', improving['meaningZh'])

    def test_internal_review_is_idempotent_and_preserves_original_english_credits(self):
        import copy
        from apply_internal_review import apply_review
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        staged = copy.deepcopy(words)
        apply_review(staged)
        # This historical review predates the learner-IPA pipeline and rewrites
        # moped's pronunciation in the old source notation. Check all other fields.
        for original, replayed in zip(words, staged):
            if original['word'] == 'moped':
                replayed['pronunciationUs'] = original['pronunciationUs']
        self.assertEqual([], [a['word'] for a,b in zip(words, staged) if a != b])
        indexed = {w['word']: w for w in staged}
        sentence = next(e for e in indexed['wisdom']['examples'] if e['en'] == 'Tom had two of his wisdom teeth pulled.')
        self.assertTrue(sentence['zh'])
        self.assertIn('Tatoeba', sentence['attribution'])
        self.assertIn('项目原创', sentence['translationCredit'])
        self.assertEqual('CC0 1.0', sentence['translationLicense'])

    def test_same_spelling_can_have_multiple_inflection_roles(self):
        self.assertEqual([{'word': 'read', 'meaningZh': '过去式 / 过去分词'},
                          {'word': 'reading', 'meaningZh': '现在分词'}],
                         parse_word_forms('p:read/d:read/i:reading', 'read'))

    def test_shared_forms_keep_all_labels_and_reject_metadata(self):
        self.assertEqual([{'word': 'walked', 'meaningZh': '过去式 / 过去分词'}],
                         parse_word_forms('p:walked/d:walked/0:walk/x:invalid/i:bad form', 'walk'))

    def test_learning_order_common_senses_and_homographs(self):
        from vocabulary_levels import classify
        for word, expected in [('hello',1),('cat',1),('dog',1),('mum',1),('agency',2),
                               ('international',3),('radium',7),('dogged',7),('august',7),('August',1)]:
            grade, _ = classify({'word':word,'frq':'18000','tag':'zk'})
            self.assertEqual(expected,grade,word)
        self.assertNotEqual(classify({'word':'unknownword','frq':'13000','tag':''})[0],
                            classify({'word':'unknownword','frq':'30000','tag':''})[0])

    def test_v3_uses_learner_signals_not_just_raw_frequency(self):
        from vocabulary_levels import assign_levels
        words = [
            {'word': 'dog', 'rank': 753, 'meaningZh': '狗', 'wordForms': []},
            {'word': 'dogged', 'rank': 19046, 'meaningZh': '顽强的', 'wordForms': []},
            {'word': 'corporation', 'rank': 2602, 'meaningZh': '公司', 'wordForms': []},
            {'word': 'apple', 'rank': 2695, 'meaningZh': '苹果', 'wordForms': []},
            {'word': 'august', 'rank': 22206, 'meaningZh': '威严的', 'wordForms': []},
            {'word': 'August', 'rank': 1000000, 'meaningZh': '八月', 'wordForms': []},
        ]
        report = assign_levels(words)
        self.assertEqual([1, 8, 4, 1, 8, 1], [w['difficulty'] for w in words])
        self.assertIn('curated-beginner-core', report['apple']['flags'])
        self.assertIn('reviewed-floor', report['corporation']['flags'])

    def test_complete_assets_match_ipa_sources(self):
        root = Path(__file__).resolve().parents[1]
        words = json.loads((root / 'app/src/main/assets/vocabulary.json').read_text())
        validate(words)
        import gzip
        from convert_british_learner_ipa import transform, load_source as load_conversion_source
        british = {**completed_british(), **supplement(), **load_source()}
        original = json.loads(gzip.decompress((root / 'tools/data/original-uk-pronunciation-v25.json.gz').read_bytes()))['vocabulary']
        overrides = json.loads((root / 'tools/british_ipa_learner_overrides.json').read_text())
        conversion_source = load_conversion_source()
        for word in words:
            old = original[word['id']]
            self.assertEqual(british.get(word['word'], british.get(word['word'].lower(), '')), old, word['word'])
            self.assertEqual(transform(word['id'], old, conversion_source, overrides)[1], word['pronunciationUk'], word['word'])
        self.assertGreaterEqual(len(words), 25000)
        indexed = {w['word']: w for w in words}
        self.assertEqual(1, indexed['mum']['difficulty'])
        self.assertIn('妈妈', indexed['mum']['meaningZh'])
        for spelling in ['I','English','January','March','May','August','Monday','email','internet','smartphone','app']:
            self.assertIn(spelling,indexed)
            self.assertTrue(indexed[spelling]['examples'])
        from vocabulary_levels import NGSL
        self.assertTrue(set(NGSL) <= {w.lower() for w in indexed})
        self.assertNotIn('五月',indexed['may']['meaningZh'].split('（')[0])
        self.assertEqual([],indexed['March']['wordForms'])
        self.assertIn('ɡʌst', indexed['august']['pronunciationUs'])
        self.assertIn('ɡɪd', indexed['dogged']['pronunciationUs'])
        self.assertTrue(indexed['mum']['examples'][0]['zh'])
        self.assertEqual('/wɪnd/, /waɪnd/', indexed['wind']['pronunciationUk'])
        self.assertTrue(any(x['zh'] for x in indexed['allocation']['examples']))
        for spelling in ['sheep', 'deer', 'moose']:
            self.assertEqual([{'word': spelling, 'meaningZh': '复数（单复数同形）'}], indexed[spelling]['wordForms'])


if __name__ == '__main__':
    unittest.main()
