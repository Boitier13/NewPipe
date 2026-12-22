#!/usr/bin/env python3
import hashlib
import importlib.util
from pathlib import Path
import tempfile
import unittest
import zipfile

spec = importlib.util.spec_from_file_location('manifest', Path(__file__).with_name('prepare-update-manifest.py'))
manifest = importlib.util.module_from_spec(spec)
spec.loader.exec_module(manifest)


class UpdateManifestTests(unittest.TestCase):
    def archive(self, root, extra=None):
        archive = Path(root) / 'BoitierTube-windows-x64.zip'
        with zipfile.ZipFile(archive, 'w') as package:
            package.writestr('BoitierTube/BoitierTube.exe', b'fixture')
            package.writestr('BoitierTube/VERSION-PORTABLE.txt', 'fixture provenance')
            if extra:
                package.writestr(extra, b'private fixture')
        return archive

    def test_exact_digest_and_client_contract(self):
        with tempfile.TemporaryDirectory() as root:
            archive = self.archive(root)
            result = manifest.create('0.29.4', archive)
            self.assertEqual(hashlib.sha256(archive.read_bytes()).hexdigest(), result['sha256'])
            self.assertEqual(archive.stat().st_size, result['size'])
            self.assertEqual(1, result['schema'])
            self.assertEqual(1, result['profileSchema'])
            self.assertEqual('BoitierTube-windows-x64.zip', result['asset'])

    def test_version_is_not_an_arbitrary_tag_or_prerelease(self):
        with tempfile.TemporaryDirectory() as root:
            archive = self.archive(root)
            for version in ['v0.29.4', '0.29', '0.29.4-beta', '00.29.4']:
                with self.assertRaises(ValueError):
                    manifest.create(version, archive)

    def test_profile_and_wrong_asset_are_rejected(self):
        with tempfile.TemporaryDirectory() as root:
            archive = self.archive(root, 'BoitierTube/data/private.db')
            with self.assertRaises(ValueError):
                manifest.create('0.29.4', archive)
            with self.assertRaises(ValueError):
                manifest.create('0.29.4', Path(root) / 'unknown.zip')

    def test_incomplete_archive_is_rejected(self):
        with tempfile.TemporaryDirectory() as root:
            archive = Path(root) / 'BoitierTube-windows-x64.zip'
            with zipfile.ZipFile(archive, 'w') as package:
                package.writestr('BoitierTube/readme.txt', 'not an app')
            with self.assertRaises(ValueError):
                manifest.create('0.29.4', archive)


if __name__ == '__main__':
    unittest.main(verbosity=2)
