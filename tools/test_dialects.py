"""Verify phrase provenance, local-only routing identifiers and packaged audio."""
import hashlib
import json
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'app/src/main/assets'
DIALECTS = json.loads((ASSETS / 'dialects.json').read_text(encoding='utf-8'))


class DialectTests(unittest.TestCase):
    def test_dialect_options_are_distinct_and_device_only(self):
        server = json.loads((ROOT / 'backend/languages.json').read_text(encoding='utf-8'))
        codes = [d['code'] for d in DIALECTS]
        self.assertEqual(codes, ['nan-x-hokkien', 'nan-x-teochew', 'hak', 'hnm'])
        self.assertFalse(set(codes).intersection(d['code'] for d in server))
        self.assertEqual(len({d['locale'] for d in DIALECTS}), 4)
        for d in DIALECTS:
            self.assertFalse(d['cloudVoice'])
            self.assertIn('Hello!', d['phrases'])
            self.assertIn('Thank you.', d['phrases'])
            self.assertIn('Have you eaten?', d['phrases'])

    def test_audio_matches_licensed_hakka_source(self):
        audio = ASSETS / 'dialect_audio'
        source = json.loads((audio / 'sources.json').read_text(encoding='utf-8'))
        self.assertIn('MIT License', (audio / 'LICENSE.txt').read_text(encoding='utf-8'))
        linked = set()
        for dialect in DIALECTS:
            for english, row in dialect['phrases'].items():
                if 'audio' not in row:
                    continue
                self.assertEqual('hak', dialect['code'])
                name = row['audio']
                self.assertEqual(Path(name).name, name)
                origin = source['files'][name]
                self.assertEqual(origin['english'], english)
                self.assertEqual(hashlib.sha256((audio / name).read_bytes()).hexdigest(), origin['sha256'])
                linked.add(name)
        self.assertEqual(set(source['files']), linked)
        self.assertEqual({p.name for p in audio.glob('*.mp3')}, linked)
        self.assertEqual(25, len(linked))
