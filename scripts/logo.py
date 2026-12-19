#!/usr/bin/env python3
"""Uygulama logosunu tek komutla değiştirir.

Kullanım:  python3 scripts/logo.py <logo.icns | logo.png>
Gereken:   Pillow  (python3 -m pip install --user pillow)

Saydam zeminli kaynak logodan (.icns'in en büyük boyutu ya da PNG) şunları üretir:
  - mipmap-*/ic_launcher_foreground.webp  : uyarlanabilir simge ön katmanı; logo görünen 72dp
                                            kareye oranı korunarak en büyük haliyle sığar
  - mipmap-*/ic_launcher_monochrome.webp  : Android 13+ temalı simge (koyu ayrıntılar oyuk)
  - drawable-xhdpi/banner.webp            : 640x360 TV bannerı, yazısız, logo ortada
Kalan boşluklar siyahtır (ic_launcher_background.xml de siyah).
"""
import os
import subprocess
import sys
import tempfile

from PIL import Image, ImageOps

BG = (0, 0, 0, 255)  # boşluk kalan yerler siyah
DENSITIES = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}
RES = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'res')


def load(path):
    """PNG'yi doğrudan, .icns'i macOS iconutil ile açıp en büyük boyutunu okur."""
    if not path.lower().endswith('.icns'):
        return Image.open(path).convert('RGBA')
    with tempfile.TemporaryDirectory() as tmp:
        out = os.path.join(tmp, 'logo.iconset')
        subprocess.run(['iconutil', '-c', 'iconset', path, '-o', out], check=True)
        pngs = [os.path.join(out, f) for f in os.listdir(out) if f.endswith('.png')]
        best = max(pngs, key=lambda f: Image.open(f).size[0])
        return Image.open(best).convert('RGBA')


def square(im):
    """Saydam kenarları atar ve logonun tamamını kendi karesine ortalar."""
    box = im.getchannel('A').getbbox()
    if not box:
        sys.exit('Logo tamamen saydam görünüyor.')
    logo = im.crop(box)
    side = max(logo.size)
    sq = Image.new('RGBA', (side, side), (0, 0, 0, 0))
    sq.alpha_composite(logo, ((side - logo.width) // 2, (side - logo.height) // 2))
    return sq


def mono_of(img):
    """Temalı simge: logo silueti beyaz, koyu ayrıntılar oyuk."""
    lum = ImageOps.grayscale(img.convert('RGB'))
    keep = lum.point(lambda v: 0 if v < 90 else (255 if v > 150 else int((v - 90) * 255 / 60)))
    a = Image.composite(img.getchannel('A'), Image.new('L', img.size, 0), keep)
    out = Image.new('RGBA', img.size, (255, 255, 255, 0))
    out.putalpha(a)
    return out


def main():
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sq = square(load(sys.argv[1]))

    for d, m in DENSITIES.items():
        out = os.path.join(RES, f'mipmap-{d}')
        os.makedirs(out, exist_ok=True)
        px = round(108 * m)                    # 108dp tuval
        s = round(px * 72 / 108)               # görünen 72dp alan
        logo = sq.resize((s, s), Image.LANCZOS)
        off = ((px - s) // 2,) * 2
        fg = Image.new('RGBA', (px, px), (0, 0, 0, 0))
        fg.alpha_composite(logo, off)
        fg.save(os.path.join(out, 'ic_launcher_foreground.webp'), lossless=True)
        mo = Image.new('RGBA', (px, px), (0, 0, 0, 0))
        mo.alpha_composite(mono_of(logo), off)
        mo.save(os.path.join(out, 'ic_launcher_monochrome.webp'), lossless=True)

    w, h = 640, 360                            # 320x180dp TV bannerı, xhdpi
    banner = Image.new('RGBA', (w, h), BG)
    banner.alpha_composite(sq.resize((h, h), Image.LANCZOS), ((w - h) // 2, 0))
    out = os.path.join(RES, 'drawable-xhdpi')
    os.makedirs(out, exist_ok=True)
    banner.convert('RGB').save(os.path.join(out, 'banner.webp'), lossless=True)
    print('Simge, temalı simge ve TV bannerı güncellendi:', os.path.normpath(RES))


if __name__ == '__main__':
    main()
