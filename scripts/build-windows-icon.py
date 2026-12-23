#!/usr/bin/env python3
"""Rebuild Windows/UI icons from the user-supplied RGBA original; requires Pillow."""
import hashlib
import json
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
source = ROOT / 'assets/boitiertube/boitier-youtube-media-source.png'
with Image.open(source) as image:
    image = image.convert('RGBA')
    assert image.width == image.height
    icon = image.resize((512, 512), Image.Resampling.LANCZOS)
    native = ROOT / 'desktopApp/src/main/resources'
    icon.save(native / 'boitiertube.png')
    icon.save(ROOT / 'shared/src/commonMain/composeResources/drawable/ic_newpipe_logo.png')
    icon.save(native / 'boitiertube.ico', sizes=[(n, n) for n in (16, 20, 24, 32, 40, 48, 64, 128, 256)])
    for size in (16, 24, 32, 48):
        image.resize((size, size), Image.Resampling.LANCZOS).save(ROOT / f'assets/boitiertube/icon-{size}.png')
paths = [source, native / 'boitiertube.png', native / 'boitiertube.ico',
         ROOT / 'shared/src/commonMain/composeResources/drawable/ic_newpipe_logo.png']
provenance = {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in paths}
(ROOT / 'assets/boitiertube/windows-icon-provenance.json').write_text(json.dumps(provenance, indent=2) + '\n')
print('Windows ICO and matching UI PNGs generated from the supplied source.')
