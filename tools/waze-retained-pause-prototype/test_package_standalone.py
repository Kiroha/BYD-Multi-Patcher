#!/usr/bin/env python3
"""Small merge regressions; no signing key access or installation."""
from pathlib import Path
import tempfile
import unittest
import zipfile

import package_standalone as standalone


class StandaloneTests(unittest.TestCase):
    def test_normalization_preserves_payload_compression_and_timestamp(self):
        with tempfile.TemporaryDirectory() as tmp:
            source, output = Path(tmp) / 'source.apk', Path(tmp) / 'output.apk'
            entry = zipfile.ZipInfo('lib/arm64-v8a/example.so', (2025, 3, 4, 5, 6, 8))
            entry.extra = b'\xfe\xca\x04\x00test'
            with zipfile.ZipFile(source, 'w') as apk:
                apk.writestr(entry, b'native bytes')
                apk.writestr('classes.dex', b'dex bytes', compress_type=zipfile.ZIP_DEFLATED)
                apk.writestr('META-INF/OLD.RSA', b'old signature')
            standalone.normalize(source, output)
            with zipfile.ZipFile(source) as old, zipfile.ZipFile(output) as new:
                self.assertEqual(new.namelist(), ['lib/arm64-v8a/example.so', 'classes.dex'])
                for name in new.namelist():
                    self.assertEqual(new.read(name), old.read(name))
                    self.assertEqual(new.getinfo(name).extra, b'')
                    self.assertEqual(new.getinfo(name).date_time, old.getinfo(name).date_time)
                    self.assertEqual(new.getinfo(name).compress_type, old.getinfo(name).compress_type)

    def test_missing_native_payload_or_changed_dex_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder=Path(tmp) / 'apks'; folder.mkdir()
            with zipfile.ZipFile(folder / 'base.apk', 'w') as apk: apk.writestr('classes.dex', b'base')
            with zipfile.ZipFile(folder / 'native.apk', 'w') as apk: apk.writestr('lib/arm64-v8a/libwaze.so', b'native')
            output=Path(tmp) / 'merged.apk'
            for dex, include_native in [(b'base', False), (b'changed', True)]:
                with zipfile.ZipFile(output, 'w') as apk:
                    apk.writestr('classes.dex', dex)
                    if include_native: apk.writestr('lib/arm64-v8a/libwaze.so', b'native')
                with self.assertRaisesRegex(ValueError, 'native payload changed'):
                    standalone.verify_payloads(folder, output)
            with zipfile.ZipFile(output, 'w') as apk:
                apk.writestr('classes.dex', b'base')
                apk.writestr('lib/arm64-v8a/libwaze.so', b'native')
            self.assertEqual(standalone.verify_payloads(folder, output), 2)

    def test_wrong_merge_tool_is_rejected_before_keys_or_output(self):
        with tempfile.TemporaryDirectory() as tmp:
            editor=Path(tmp) / 'tool.jar'; editor.write_bytes(b'wrong tool')
            output=Path(tmp) / 'output.apk'
            with self.assertRaisesRegex(ValueError, 'APKEditor 1.4.9 identity mismatch'):
                standalone.prepare(Path(tmp), editor, output, Path(tmp) / 'missing-key')
            self.assertFalse(output.exists())


if __name__ == '__main__':
    unittest.main()
