#!/usr/bin/env python3
"""Packaging regression checks. No signing-key writes, ADB or installation."""
from pathlib import Path
import tempfile
import unittest
import zipfile

import package_complete as package


class CompletePackageTests(unittest.TestCase):
    def test_required_native_split_cannot_be_omitted(self):
        incomplete = package.APK_NAMES - {'split_config.arm64_v8a.apk'}
        with self.assertRaisesRegex(ValueError, 'Incomplete'):
            package.validate_names(sorted(incomplete))

    def test_native_split_must_contain_actual_waze_library(self):
        with tempfile.TemporaryDirectory() as tmp:
            apk = Path(tmp) / 'native.apk'
            with zipfile.ZipFile(apk, 'w') as output:
                output.writestr('AndroidManifest.xml', b'fixture')
                output.writestr('lib/arm64-v8a/libbydwazepause.so', b'helper is insufficient')
            with self.assertRaisesRegex(ValueError, 'Required native library missing'):
                package.check_native(apk, 'lib/arm64-v8a/libwaze.so', package.WAZE_LIB_SHA)

    def test_bad_base_rejected_without_output_or_key_access(self):
        with tempfile.TemporaryDirectory() as tmp:
            bad = Path(tmp) / 'bad.apk'; bad.write_bytes(b'wrong base')
            out = Path(tmp) / 'not-created'
            with self.assertRaisesRegex(ValueError, 'Patched base identity mismatch'):
                package.prepare(package.PROJECT / 'Waze' / package.SOURCE_NAME, bad, out, Path(tmp) / 'no-key')
            self.assertFalse(out.exists())
            self.assertFalse(package.archive_path(out, '.apks').exists())

    def test_dotted_version_is_not_truncated_in_archive_name(self):
        directory = Path('/tmp') / package.STEM
        self.assertEqual(package.archive_path(directory, '.apks').name, package.STEM + '.apks')

    def test_signatures_must_be_single_and_match_existing_base(self):
        valid = (f'Signer #1 certificate SHA-256 digest: {package.CERT_SHA}\n'
                 'Verified using v2 scheme (APK Signature Scheme v2): true\n'
                 'Verified using v3 scheme (APK Signature Scheme v3): true\n')
        self.assertEqual(package.parse_certificate(valid), package.CERT_SHA)
        for changed in [valid.replace(package.CERT_SHA, '0' * 64),
                        valid + f'Signer #2 certificate SHA-256 digest: {package.CERT_SHA}\n',
                        valid.replace('v3): true', 'v3): false')]:
            with self.assertRaises(ValueError): package.parse_certificate(changed)

    def test_original_google_split_cannot_be_mixed_with_local_base(self):
        # A real upstream APK with a valid foreign signature must be rejected.
        with tempfile.TemporaryDirectory() as tmp:
            original = Path(tmp) / 'split_config.fr.apk'
            with zipfile.ZipFile(package.PROJECT / 'Waze' / package.SOURCE_NAME) as source:
                original.write_bytes(source.read(original.name))
            with self.assertRaisesRegex(ValueError, 'Mixed or unexpected signing certificate'):
                package.verify_signature(original)

    def test_resigning_metadata_is_not_treated_as_app_payload(self):
        with tempfile.TemporaryDirectory() as tmp:
            old, new = Path(tmp) / 'old.apk', Path(tmp) / 'new.apk'
            with zipfile.ZipFile(old, 'w') as apk:
                apk.writestr('AndroidManifest.xml', b'identical')
                apk.writestr('resources.arsc', b'identical resources')
                apk.writestr('stamp-cert-sha256', b'old source-stamp')
                apk.writestr('META-INF/ORIGINAL.RSA', b'old signature')
            with zipfile.ZipFile(new, 'w') as apk:
                apk.writestr('AndroidManifest.xml', b'identical')
                apk.writestr('resources.arsc', b'identical resources')
                apk.writestr('META-INF/NEW.RSA', b'new signature')
            package.compare_payloads(old, new)
            with zipfile.ZipFile(new, 'a') as apk: apk.writestr('unexpected.file', b'not signature metadata')
            with self.assertRaisesRegex(ValueError, 'Split payload inventory changed'):
                package.compare_payloads(old, new)


if __name__ == '__main__':
    unittest.main()
