#!/usr/bin/env python3
"""Merge the pinned complete v4 split set into a signed standalone; never installs."""
import argparse
import copy
import hashlib
import json
from pathlib import Path
import re
import tempfile
import zipfile

import package_complete as package

APKEDITOR_SHA = 'a9cd40df818845456be6d696de6110c89edf4b0a0580cb83438ed6b25a366e67'
APKEDITOR = Path.home() / '.cache/byd-waze-build/APKEditor-1.4.9.jar'
COMPLETE = package.PROJECT / 'Waze/output' / package.STEM
LIBS = str(package.PROJECT / 'desktop/build/install/byd-multi-patcher/lib/*')


def normalize(source, destination):
    # APKEditor ZIP extra fields can invalidate the padding zipalign calculates.
    with zipfile.ZipFile(source) as old, zipfile.ZipFile(destination, 'x') as new:
        package.require(len(old.namelist()) == len(set(old.namelist())), 'Duplicate merged ZIP entries')
        package.require(old.testzip() is None, 'Merged ZIP CRC mismatch')
        for original in old.infolist():
            if package.signature_entry(original.filename):
                continue
            info = copy.copy(original)
            info.extra = b''
            new.writestr(info, old.read(original))


def protected(name):
    return bool(re.fullmatch(r'classes\d*\.dex', name)) or name.startswith(('assets/', 'lib/', 'META-INF/services/'))


def payloads(path):
    with zipfile.ZipFile(path) as apk:
        return {n: hashlib.sha256(apk.read(n)).hexdigest() for n in apk.namelist() if protected(n)}


def verify_payloads(apks, standalone):
    expected = {}
    for path in sorted(apks.glob('*.apk')):
        for name, digest in payloads(path).items():
            package.require(name not in expected or expected[name] == digest, 'Conflicting split payload: ' + name)
            expected[name] = digest
    package.require(payloads(standalone) == expected, 'DEX, assets, services or native payload changed')
    return len(expected)


def verify_standalone(apks, standalone):
    count = verify_payloads(apks, standalone)
    with zipfile.ZipFile(standalone) as apk:
        package.require(len(apk.namelist()) == len(set(apk.namelist())) and apk.testzip() is None, 'Invalid standalone ZIP')
        native = sorted(n for n in apk.namelist() if n.startswith('lib/') and n.endswith('.so'))
        package.require(len(native) == 10 and all(n.startswith('lib/arm64-v8a/') for n in native), 'Unexpected native inventory')
        package.require(all(apk.getinfo(n).compress_type == zipfile.ZIP_STORED for n in native), 'Compressed native library rejected')
    badging = package.run(package.BT / 'aapt2', 'dump', 'badging', standalone)
    identity = next((n for n in badging.splitlines() if n.startswith('package:')), '')
    package.require(all(n in identity for n in ["name='com.waze'", "versionCode='1030738'", "versionName='5.25.5.0'"]), 'Wrong standalone identity')
    package.require(" split='" not in identity and 'application-debuggable' not in badging, 'Split or debug standalone rejected')
    tree = package.run(package.BT / 'aapt2', 'dump', 'xmltree', standalone, '--file', 'AndroidManifest.xml')
    package.require(re.search(r'android:minSdkVersion\([^)]*\)=29\b', tree), 'Wrong Android minimum')
    package.require(re.search(r'android:extractNativeLibs\([^)]*\)=false\b', tree), 'Native extraction mode changed')
    package.require(not any(n in tree for n in ['isSplitRequired', 'requiredSplitTypes', 'E: uses-split', 'com.android.vending.splits']), 'Standalone still requires splits')
    package.require(all(n in tree for n in ['com.byd.waze.warmup.BootReceiver', 'com.byd.waze.warmup.BootstrapService']), 'Warmup manifest component missing')
    configurations = set(package.run(package.BT / 'aapt2', 'dump', 'configurations', standalone).splitlines())
    for path in sorted(apks.glob('*.apk')):
        with zipfile.ZipFile(path) as module:
            if 'resources.arsc' not in module.namelist():
                continue
        expected = set(package.run(package.BT / 'aapt2', 'dump', 'configurations', path).splitlines())
        package.require(expected <= configurations, 'Resource configuration omitted: ' + path.name)
    package.verify_signature(standalone)
    package.run(package.BT / 'zipalign', '-c', '-P', '16', '4', standalone)
    return {'sha256': package.sha(standalone), 'certificate_sha256': package.CERT_SHA,
            'unchanged_protected_payloads': count, 'native_library_count': len(native),
            'source_apk_count': 28, 'min_android_api': 29, 'abi': 'arm64-v8a',
            'resource_configurations_preserved': True, 'zip_alignment_kib': 16,
            'installed_by_this_script': False}


def prepare(complete, editor, output, signing_dir):
    complete, editor, output, signing_dir = map(Path, (complete, editor, output, signing_dir))
    report = output.with_suffix('.verification.json')
    package.require(package.sha(editor) == APKEDITOR_SHA, 'APKEditor 1.4.9 identity mismatch')
    package.require(not output.exists() and not report.exists(), 'Refusing existing output')
    package.require(all((signing_dir / n).is_file() for n in ['signing.p12', 'signing.properties']), 'Existing signing key required')
    package.verify_set(complete)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='.waze-standalone-', dir=output.parent) as tmp:
        work = Path(tmp)
        merged, normalized, aligned, signed = [work / n for n in ['merged.apk', 'normalized.apk', 'aligned.apk', 'signed.apk']]
        package.run(package.JDK / 'java', '-jar', editor, 'm', '-i', complete / 'apks', '-o', merged,
                    '-validate-modules', '-extractNativeLibs', 'false')
        verify_payloads(complete / 'apks', merged)
        normalize(merged, normalized)
        package.run(package.BT / 'zipalign', '-P', '16', '4', normalized, aligned)
        classes = work / 'classes'; classes.mkdir()
        package.run(package.JDK / 'javac', '-cp', LIBS, '-d', classes, Path(__file__).parent / 'support/SignPrototype.java')
        package.run(package.JDK / 'java', '-cp', str(classes) + ':' + LIBS, 'SignPrototype', signing_dir, aligned, signed)
        result = verify_standalone(complete / 'apks', signed)
        result.update({'apkeditor_sha256': APKEDITOR_SHA, 'patched_base_sha256': package.BASE_SHA})
        signed.rename(output)
        report.write_text(json.dumps(result, indent=2) + '\n')
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--complete', type=Path, default=COMPLETE)
    parser.add_argument('--apkeditor', type=Path, default=APKEDITOR)
    parser.add_argument('--output', type=Path, default=package.PROJECT / 'app/build/waze-idle/standalone-rebuilt/standalone-car.apk')
    parser.add_argument('--signing-dir', type=Path, default=package.SIGNING_DIR)
    args = parser.parse_args()
    print(json.dumps(prepare(args.complete, args.apkeditor, args.output, args.signing_dir), indent=2))
