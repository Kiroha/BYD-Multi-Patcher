#!/usr/bin/env python3
"""Build an unsigned aligned USB diagnostic variant; never signs or installs."""
import argparse
import copy
import hashlib
import json
from pathlib import Path
import subprocess
import zipfile
import manifest

ROOT = Path(__file__).resolve().parent
PROJECT = ROOT.parent.parent
JDK = Path('/home/ccarre/.local/share/rea/native/jdk-21.0.12.1+1/bin')
SDK = Path('/home/ccarre/android-sdk')
LIBS = '/home/ccarre/.local/share/rea/native/ghidra_12.1.4_PUBLIC/Ghidra/Features/FileFormats/lib/*:/home/ccarre/.local/share/rea/native/ghidra_12.1.4_PUBLIC/Ghidra/Framework/Generic/lib/*'
SOURCE_SHA = 'ee7ebc80c402542d372be43ac7c78ffcd5b8485d20e26e5b44c7f698ddab0ffe'


def run(*args):
    subprocess.run([str(a) for a in args], check=True)


def signature(name):
    value = name.upper()
    return value == 'STAMP-CERT-SHA256' or value == 'META-INF/MANIFEST.MF' or value.startswith('META-INF/') and value.endswith(('.SF', '.RSA', '.EC', '.DSA'))


def build(source, output):
    manifest.require(hashlib.sha256(source.read_bytes()).hexdigest() == SOURCE_SHA, 'Source APK pin mismatch')
    manifest.require(not output.exists(), 'Refuse existing output')
    output.mkdir(parents=True)
    stubs, classes, writer, dex = [output / p for p in ['stubs', 'classes', 'rewriter', 'helper-dex']]
    for directory in [stubs, classes, writer, dex]: directory.mkdir()
    android = SDK / 'platforms/android-35/android.jar'
    run(JDK / 'javac', '--release', '8', '-cp', android, '-d', stubs, *sorted((ROOT/'stubs').rglob('*.java')))
    run(JDK / 'javac', '--release', '8', '-cp', str(android)+':'+str(stubs), '-d', classes, *sorted((ROOT/'src').rglob('*.java')))
    run(SDK / 'build-tools/36.0.0/d8', '--release', '--min-api', '29', '--lib', android, '--classpath', stubs, '--output', dex, *sorted(classes.rglob('*.class')))
    run(JDK / 'javac', '-cp', LIBS, '-d', writer, ROOT / 'RewriteDiagnostic.java')
    run(JDK / 'java', '-Xmx2g', '-cp', str(writer)+':'+LIBS, 'RewriteDiagnostic', source, output/'rewritten')
    replacements = {'classes11.dex': (output/'rewritten/classes11.dex').read_bytes(), 'classes13.dex': (dex/'classes.dex').read_bytes()}
    raw, aligned = output/'diagnostic-unaligned.apk', output/'diagnostic-unsigned-aligned.apk'
    with zipfile.ZipFile(source) as old:
        replacements['AndroidManifest.xml'] = manifest.patch(old.read('AndroidManifest.xml'))
        manifest.require('classes13.dex' not in old.namelist() and len(old.namelist()) == len(set(old.namelist())), 'Unexpected source ZIP')
        with zipfile.ZipFile(raw, 'x') as new:
            for entry in old.infolist():
                if signature(entry.filename): continue
                info = copy.copy(entry); info.extra = b''
                new.writestr(info, replacements.get(entry.filename, old.read(entry)))
            new.writestr('classes13.dex', replacements['classes13.dex'], compress_type=zipfile.ZIP_STORED)
    run(SDK/'build-tools/36.0.0/zipalign', '-P', '16', '4', raw, aligned)
    run(SDK/'build-tools/36.0.0/zipalign', '-c', '-P', '16', '4', aligned)
    with zipfile.ZipFile(source) as old, zipfile.ZipFile(aligned) as new:
        manifest.require(new.testzip() is None, 'Invalid ZIP')
        expected = {n for n in old.namelist() if not signature(n)} | {'classes13.dex'}
        manifest.require(set(new.namelist()) == expected, 'Unexpected output inventory')
        for name in expected:
            manifest.require(new.read(name) == replacements.get(name, old.read(name) if name in old.namelist() else b''), 'Unexpected payload: '+name)
    result = {'source_sha256': SOURCE_SHA, 'unsigned_apk_sha256': hashlib.sha256(aligned.read_bytes()).hexdigest(),
              'changed': sorted(replacements), 'signed': False, 'installed': False,
              'activity': manifest.ACTIVITY, 'diagnostic_process': manifest.PROCESS}
    (output/'verification.json').write_text(json.dumps(result, indent=2)+'\n')
    print(json.dumps(result, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=PROJECT/'Waze/output/Waze-5.25.5.0-BYD-retained-pause-v4-complet.apk')
    parser.add_argument('--output', type=Path, default=PROJECT/'app/build/waze-idle/usb-diagnostic')
    args = parser.parse_args()
    build(args.source, args.output)
