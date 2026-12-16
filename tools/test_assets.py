"""Checks for catalog and bundled phrases. No network or Android SDK required."""

import json
import re
import unicodedata
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
LANGUAGES = json.loads((ASSETS / "languages.json").read_text(encoding="utf-8"))
PHRASES = json.loads((ASSETS / "phrases.json").read_text(encoding="utf-8"))
SAMPLE = json.loads((ASSETS / "demo.json").read_text(encoding="utf-8"))
PRIORITIES = ["zh-CN", "en", "yue", "ms"]
TAG = r"^[a-z]{2,3}(?:-[A-Z][a-z]{3})?(?:-[A-Z]{2})?$"


class CatalogTests(unittest.TestCase):
    def test_android_and_server_agree(self):
        self.assertEqual(
            (ASSETS / "languages.json").read_bytes(),
            (ROOT / "backend/languages.json").read_bytes(),
        )

    def test_catalog_shape_and_identifiers(self):
        for row in LANGUAGES:
            with self.subTest(label=row.get("label")):
                self.assertEqual(set(row), {"label", "code", "locale", "cloudVoice"})
                self.assertTrue(row["label"].strip())
                for key in ("code", "locale", "cloudVoice"):
                    if key == "cloudVoice" and row[key] == "":
                        continue
                    self.assertRegex(row[key], TAG)
        for field in ("label", "locale"):
            self.assertEqual(len(LANGUAGES), len({row[field] for row in LANGUAGES}), field)

    def test_malaysian_defaults(self):
        self.assertEqual([row["code"] for row in LANGUAGES[:4]], PRIORITIES)
        self.assertEqual(
            [row["locale"] for row in LANGUAGES[:4]],
            ["zh-MY", "en-MY", "yue-MY", "ms-MY"],
        )
        self.assertEqual(
            [row["cloudVoice"] for row in LANGUAGES[:4]],
            ["cmn-CN", "en-US", "yue-HK", "ms-MY"],
        )
        self.assertIn(("yue", "yue-HK"), {(r["code"], r["locale"]) for r in LANGUAGES})

    def test_catalog_coverage(self):
        codes = {row["code"] for row in LANGUAGES}
        self.assertGreaterEqual(len(codes), 190)
        self.assertTrue(set(SAMPLE).issubset(codes))
        self.assertTrue({"ta", "id", "th", "zh-TW", "ms-Arab", "ar", "ja", "de", "sw"} <= codes)


class PhraseTests(unittest.TestCase):
    def test_four_way_coverage(self):
        self.assertGreaterEqual(len(PHRASES), 45)
        for row in PHRASES:
            self.assertEqual(set(row), set(PRIORITIES))
        for row in PHRASES + [SAMPLE]:
            for text in row.values():
                self.assertIsInstance(text, str)
                self.assertTrue(text.strip())
                self.assertEqual(text.strip(), text)
                self.assertNotIn("\ufffd", text)

    def test_each_spoken_form_has_a_single_translation(self):
        # Detect potential ambiguity even when ASR strips spacing and punctuation.
        for code in PRIORITIES:
            seen = set()
            for row in PHRASES + [SAMPLE]:
                value = unicodedata.normalize("NFKC", row[code]).casefold()
                key = re.sub(r"[\W_]", "", value)
                self.assertTrue(key, row)
                self.assertNotIn(key, seen, row)
                seen.add(key)

    def test_local_turns_and_currency(self):
        by_en = {row["en"]: row for row in PHRASES}
        self.assertEqual(by_en["Hello, how much is this?"]["zh-CN"], "你好，请问这个多少钱？")
        self.assertIn("二十令吉", by_en["It costs twenty ringgit."]["zh-CN"])
        self.assertEqual(by_en["Twenty ringgit."]["ms"], "Dua puluh ringgit.")
        self.assertEqual(by_en["Where is the restroom, please?"]["yue"], "請問洗手間喺邊度？")


if __name__ == "__main__":
    unittest.main()
