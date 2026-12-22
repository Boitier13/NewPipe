#!/usr/bin/env python3
"""Generate the update client contract from a built ZIP; no network or publication."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import zipfile


def create(version, archive):
    if not re.fullmatch(r'(?:0|[1-9][0-9]{0,5})\.(?:0|[1-9][0-9]{0,5})\.(?:0|[1-9][0-9]{0,5})', version):
        raise ValueError('Invalid version')
    if archive.name != 'BoitierTube-windows-x64.zip':
        raise ValueError('Unexpected package filename')
    with zipfile.ZipFile(archive) as package:
        names = package.namelist()
        for name in ('BoitierTube/BoitierTube.exe', 'BoitierTube/VERSION-PORTABLE.txt'):
            if name not in names:
                raise ValueError('Missing package component')
        if any('/data/' in name.lower() for name in names):
            raise ValueError('User profile in package')
    digest = hashlib.sha256()
    with archive.open('rb') as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(chunk)
    return dict(schema=1, version=version, asset=archive.name, size=archive.stat().st_size,
                sha256=digest.hexdigest(), profileSchema=1)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--version', required=True)
    parser.add_argument('--archive', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    args.output.write_text(json.dumps(create(args.version, args.archive), indent=2) + '\n', encoding='utf-8')
