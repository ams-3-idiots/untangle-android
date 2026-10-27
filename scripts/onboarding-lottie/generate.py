#!/usr/bin/env python3
"""Generate outlined onboarding copy. Requires fonttools==4.51.0; no app build tools."""
import argparse
import copy
import hashlib
import io
import json
from pathlib import Path
import zipfile

from fontTools.pens.basePen import BasePen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.ttLib import TTFont

HERE = Path(__file__).resolve().parent
LOCALES = ('en', 'ja', 'de', 'es')


def encoded(value):
    return json.dumps(value, ensure_ascii=False, separators=(',', ':')).encode()


def digest(data):
    return hashlib.sha256(data).hexdigest()


def layer_digest(layer):
    return digest(json.dumps(layer, sort_keys=True, ensure_ascii=False, separators=(',', ':')).encode())


class OutlinePen(BasePen):
    def __init__(self, glyphs):
        super().__init__(glyphs)
        self.contours = []

    def _moveTo(self, p):
        self.current = {'v': [list(p)], 'i': [[0, 0]], 'o': [[0, 0]], 'c': True}

    def _lineTo(self, p):
        self.current['v'].append(list(p))
        self.current['i'].append([0, 0])
        self.current['o'].append([0, 0])

    def _curveToOne(self, a, b, p):
        prev = self.current['v'][-1]
        self.current['o'][-1] = [a[0]-prev[0], a[1]-prev[1]]
        self._lineTo(p)
        self.current['i'][-1] = [b[0]-p[0], b[1]-p[1]]

    def _closePath(self):
        c = self.current
        if len(c['v']) > 1 and c['v'][-1] == c['v'][0]:
            c['i'][0] = c['i'][-1]
            for key in ('v', 'i', 'o'):
                c[key].pop()
        self.contours.append(c)

    def _endPath(self):
        raise ValueError('Font contour must be closed')


def bounds(contours):
    pen = BoundsPen(None)
    for c in contours:
        v, ins, outs = c['v'], c['i'], c['o']
        pen.moveTo(v[0])
        for j in range(1, len(v)+1):
            p, q = (j-1) % len(v), j % len(v)
            pen.curveTo((v[p][0]+outs[p][0], v[p][1]+outs[p][1]),
                        (v[q][0]+ins[q][0], v[q][1]+ins[q][1]), v[q])
        pen.closePath()
    if pen.bounds is None:
        raise ValueError('Empty outline')
    return pen.bounds


def transform(contour, sx, sy, tx=0, ty=0):
    c = copy.deepcopy(contour)
    for key in ('v', 'i', 'o'):
        c[key] = [[round(p[0]*sx+(tx if key == 'v' else 0), 3),
                   round(p[1]*sy+(ty if key == 'v' else 0), 3)] for p in c[key]]
    return c


def source_paths(layer, strike=0):
    shapes = layer['shapes']
    assert all(s['ty'] in ('sh', 'fl') for s in shapes)
    assert len([s for s in shapes if s['ty'] == 'fl']) == 1
    assert all(s['ks']['a'] == 0 for s in shapes if s['ty'] == 'sh')
    paths = [s['ks']['k'] for s in shapes if s['ty'] == 'sh']
    return (paths[:-strike], paths[-strike:]) if strike else (paths, [])


class Fonts:
    def __init__(self, ios):
        self.root = ios / 'core/DesignSystem/Resources/Fonts'
        self.cache = {}

    def get(self, locale, weight):
        name = f'Pretendard{"JP" if locale == "ja" else ""}-{weight}.otf'
        if name not in self.cache:
            self.cache[name] = TTFont(self.root / name)
        return self.cache[name]

    def outlines(self, text, locale, weight):
        font = self.get(locale, weight)
        glyphs, cmap = font.getGlyphSet(), font.getBestCmap()
        contours, x = [], 0
        for ch in text:
            if ord(ch) not in cmap:
                raise ValueError(f'Missing glyph {ch!r} in {locale}/{weight}')
            name = cmap[ord(ch)]
            pen = OutlinePen(glyphs)
            glyphs[name].draw(pen)
            contours += [transform(c, 1, -1, x) for c in pen.contours]
            x += glyphs[name].width
        return contours, font['head'].unitsPerEm


def replace(layer, row, text, locale, fonts):
    original, strike = source_paths(layer, row['strike'])
    ox0, oy0, ox1, oy1 = bounds(original)
    contours, upem = fonts.outlines(text, locale, row['weight'])
    x0, y0, x1, y1 = bounds(contours)
    scale = min(row['size']/upem, row['width']/(x1-x0), (oy1-oy0)/(y1-y0))
    assert scale*upem >= 8.9 and scale*upem/row["size"] >= .75, f"Copy needs shortening: {locale}/{row['key']}"
    width = (x1-x0)*scale
    left = (layer['ks']['a']['k'][0]-width/2) if row['align'] == 'center' else ox0
    top = (oy0+oy1-(y1-y0)*scale)/2
    fitted = [transform(c, scale, scale, left-x0*scale, top-y0*scale) for c in contours]
    if strike:
        sx0, _, sx1, _ = bounds(strike)
        fitted += [transform(c, width/(sx1-sx0), 1, left-sx0*width/(sx1-sx0)) for c in strike]
    layer['shapes'] = [{'ty': 'sh', 'ks': {'a': 0, 'k': c}} for c in fitted] + [copy.deepcopy(s) for s in layer['shapes'] if s['ty'] != 'sh']
    return {'page': row['page'], 'asset': row['asset'], 'layer': row['layer'], 'locale': locale,
            'key': row['key'], 'text': text, 'font_size': round(scale*upem, 2),
            'width': round(width, 2), 'limit': row['width'],
            'nominal_size': row['size'], 'scale_ratio': round(scale*upem/row['size'], 3)}


def load_original(root, platform, page, mapping):
    if platform == 'ios':
        path = root / f'feature/Login/Resources/login_intro_{page}.json'
        raw = path.read_bytes()
        data = json.loads(raw)
    else:
        path = root / f'feature/login/impl/src/main/res/raw/login_intro_{page}.lottie'
        raw = path.read_bytes()
        with zipfile.ZipFile(io.BytesIO(raw)) as z:
            assert z.namelist() == ['manifest.json', 'a/Stage.json']
            data = json.loads(z.read('a/Stage.json'))
    assert digest(raw) == mapping['originals'][str(page)][platform], f'Korean baseline changed: {path}'
    return data, raw


def pack(data, original):
    out = io.BytesIO()
    with zipfile.ZipFile(io.BytesIO(original)) as source, zipfile.ZipFile(out, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=9) as target:
        for name in source.namelist():
            info = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            target.writestr(info, encoded(data) if name == 'a/Stage.json' else source.read(name), compresslevel=9)
    return out.getvalue()


def check_coverage(original, rows, unchanged, page):
    # The audited Figma exports use flat contour lists for text. Every layer with
    # >=5 shapes is text; the three one-digit widget counters are the exceptions.
    candidates = {(a, l) for a, asset in enumerate(original['assets'])
                  for l, layer in enumerate(asset.get('layers', []))
                  if len(layer.get('shapes', [])) >= 5 or layer.get('nm') in ('Count 2', 'Count 3', 'Count 4')}
    translated = {(r['asset'], r['layer']) for r in rows}
    preserved = {(r['asset'], r['layer']) for r in unchanged if r['page'] == page}
    assert not translated & preserved
    assert translated | preserved == candidates, 'Text-layer coverage changed'


def check_contract(original, localized, rows):
    restored = copy.deepcopy(localized)
    for row in rows:
        before = original['assets'][row['asset']]['layers'][row['layer']]
        after = restored['assets'][row['asset']]['layers'][row['layer']]
        original_paths, _ = source_paths(before, row['strike'])
        bx0, by0, bx1, by1 = bounds(original_paths)
        paths, _ = source_paths(after, row['strike'])
        x0, y0, x1, y1 = bounds(paths)
        assert x1-x0 <= row['width']+.01
        assert by0-.01 <= y0 and y1 <= by1+.01
        if row['align'] == 'left':
            assert abs(x0-bx0) < .01
        else:
            assert abs((x0+x1)/2-before['ks']['a']['k'][0]) < .01
        assert [s for s in before['shapes'] if s['ty'] != 'sh'] == [s for s in after['shapes'] if s['ty'] != 'sh']
        assert after['shapes'] != before['shapes']
        after['shapes'] = before['shapes']
    # Exact structural comparison covers every motion keyframe, mask, effect,
    # transform, opacity, timing, background and non-text path, including digits.
    assert restored == original, 'Non-text or motion contract changed'
    assert (localized['w'], localized['h'], localized['fr']) == (354, 460, 30)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ios-root', type=Path, required=True, help='iOS checkout also supplies the tracked OTF fonts')
    parser.add_argument('--android-root', type=Path)
    parser.add_argument('--check', action='store_true', help='Check generated bytes without writing')
    parser.add_argument('--metrics', type=Path, help='Optional fitted-copy report outside app resources')
    args = parser.parse_args()
    mapping = json.loads((HERE/'translations.json').read_text())
    assert tuple(mapping['locales']) == LOCALES
    fonts, metrics = Fonts(args.ios_root), []
    roots = [('ios', args.ios_root)] + ([('android', args.android_root)] if args.android_root else [])
    if args.android_root:
        peer = args.android_root/'scripts/onboarding-lottie'
        for filename in ('translations.json', 'generate.py'):
            assert (HERE/filename).read_bytes() == (peer/filename).read_bytes(), f'Maintenance source drift: {filename}'
    written = 0
    for page in range(1, 4):
        originals = {platform: load_original(root, platform, page, mapping) for platform, root in roots}
        original = originals['ios'][0]
        if args.android_root:
            assert original == originals['android'][0]
        rows = [r for r in mapping['layers'] if r['page'] == page]
        check_coverage(original, rows, mapping['unchanged_text'], page)
        addresses = [(r['asset'], r['layer']) for r in rows]
        assert len(addresses) == len(set(addresses))
        for row in rows:
            layer = original['assets'][row['asset']]['layers'][row['layer']]
            assert layer['nm'] == row['name'] and layer_digest(layer) == row['source_sha256']
            assert set(mapping['copy'][row['key']]) == {'ko', *LOCALES}
        for locale in LOCALES:
            localized = copy.deepcopy(original)
            for row in rows:
                layer = localized['assets'][row['asset']]['layers'][row['layer']]
                metrics.append(replace(layer, row, mapping['copy'][row['key']][locale], locale, fonts))
            check_contract(original, localized, rows)
            for platform, root in roots:
                if platform == 'ios':
                    path = root/f'feature/Login/Resources/login_intro_{page}_{locale}.json'
                    output = encoded(localized)+b'\n'
                else:
                    path = root/f'feature/login/impl/src/main/res/raw/login_intro_{page}_{locale}.lottie'
                    output = pack(localized, originals['android'][1])
                if args.check:
                    assert path.read_bytes() == output, f'Stale or altered generated asset: {path}'
                else:
                    path.write_bytes(output)
                written += 1
    if args.metrics:
        args.metrics.write_text(json.dumps(metrics, ensure_ascii=False, indent=2)+'\n')
    print(f'{"Verified" if args.check else "Generated"} {written} assets; {len(mapping["layers"])} text layers × 4 locales; Korean bytes and non-text/motion contracts intact.')


if __name__ == '__main__':
    main()
