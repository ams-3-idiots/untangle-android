#!/usr/bin/env python3
"""Asset regressions independent of the app toolchains; paths supplied by the caller."""
import argparse
import json
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET
import tempfile
import zipfile

import generate as g

parser = argparse.ArgumentParser()
parser.add_argument('--ios-root', type=Path, required=True)
parser.add_argument('--android-root', type=Path, required=True)
args, remaining = parser.parse_known_args()


class AnimationAssets(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.mapping = json.loads((g.HERE/'translations.json').read_text())
        cls.originals = {page: g.load_original(args.ios_root, 'ios', page, cls.mapping)[0] for page in range(1, 4)}

    def rows(self, page):
        return [r for r in self.mapping['layers'] if r['page'] == page]

    def localized(self, page, locale='en'):
        return json.loads((args.ios_root/f'feature/Login/Resources/login_intro_{page}_{locale}.json').read_text())

    def test_korean_bytes_and_platform_equivalence(self):
        for page in range(1, 4):
            android, _ = g.load_original(args.android_root, 'android', page, self.mapping)
            self.assertEqual(android, self.originals[page])
            for locale in g.LOCALES:
                path = args.android_root/f'feature/login/impl/src/main/res/raw/login_intro_{page}_{locale}.lottie'
                with zipfile.ZipFile(path) as z:
                    self.assertEqual(z.namelist(), ['manifest.json', 'a/Stage.json'])
                    self.assertEqual(json.loads(z.read('a/Stage.json')), self.localized(page, locale))

    def test_every_visible_text_layer_is_accounted_for(self):
        self.assertEqual(len(self.mapping['layers']), 50)
        self.assertEqual(len(self.mapping['unchanged_text']), 30)
        for page, original in self.originals.items():
            g.check_coverage(original, self.rows(page), self.mapping['unchanged_text'], page)
            with self.assertRaises(AssertionError):
                g.check_coverage(original, self.rows(page)[1:], self.mapping['unchanged_text'], page)

    def test_android_resource_lists_bind_each_locale_to_all_three_pages(self):
        root = args.android_root/'feature/login/impl/src/main/res'
        for locale in ('en', 'ko', 'ja', 'de', 'es'):
            folder = 'values' if locale == 'en' else f'values-{locale}'
            arrays = ET.parse(root/folder/'animations.xml').getroot().findall('array')
            self.assertEqual(len(arrays), 1)
            self.assertEqual(arrays[0].get('name'), 'login_intro_animations')
            expected = [f'@raw/login_intro_{page}'+('' if locale == 'ko' else f'_{locale}')
                        for page in range(1, 4)]
            self.assertEqual([item.text for item in arrays[0]], expected)
            for ref in expected:
                self.assertTrue((root/'raw'/f'{ref.removeprefix("@raw/")}.lottie').is_file())

    def test_artwork_motion_style_bounds_and_numeric_text_are_preserved(self):
        for page, original in self.originals.items():
            for locale in g.LOCALES:
                g.check_contract(original, self.localized(page, locale), self.rows(page))

    def test_motion_and_artwork_corruption_are_rejected(self):
        localized = self.localized(1)
        localized['op'] += 1
        with self.assertRaises(AssertionError):
            g.check_contract(self.originals[1], localized, self.rows(1))
        localized = self.localized(1)
        localized['assets'][0]['layers'][4]['shapes'] = []
        with self.assertRaises(AssertionError):
            g.check_contract(self.originals[1], localized, self.rows(1))
        localized = self.localized(1)
        localized['assets'][0]['layers'][10]['ks']['p']['k'][0] += 1
        with self.assertRaises(AssertionError):
            g.check_contract(self.originals[1], localized, self.rows(1))

    def test_overflow_and_color_corruption_are_rejected(self):
        localized = self.localized(1)
        layer = localized['assets'][0]['layers'][10]
        layer['shapes'][0]['ks']['k']['v'][0][0] += 400
        with self.assertRaises(AssertionError):
            g.check_contract(self.originals[1], localized, self.rows(1))
        localized = self.localized(1)
        localized['assets'][0]['layers'][10]['shapes'][-1]['c']['k'] = [1, 0, 0]
        with self.assertRaises(AssertionError):
            g.check_contract(self.originals[1], localized, self.rows(1))

    def test_korean_hash_guard_rejects_modified_bytes(self):
        original = (args.ios_root/'feature/Login/Resources/login_intro_1.json').read_bytes()
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            path = root/'feature/Login/Resources/login_intro_1.json'
            path.parent.mkdir(parents=True)
            path.write_bytes(original+b' ')
            with self.assertRaisesRegex(AssertionError, 'Korean baseline changed'):
                g.load_original(root, 'ios', 1, self.mapping)


if __name__ == '__main__':
    unittest.main(argv=['test_assets.py', *remaining])
