#!/usr/bin/env python3
"""Package only the pinned retained-pause experiment; never sign or install."""
import argparse
import copy
import json
from pathlib import Path
import struct
import subprocess
import sys
import zipfile

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / 'quiet-background/prototype'))
from pack_quiet import check_dex, require, sha, signature

SOURCE_SHA = 'ea298138180cff30f8c50f9fb031c66b6ce44f7ee9a46d5b98f2cfaa160ffadf'
HELPER = 'classes12.dex'
LIBRARY = 'lib/arm64-v8a/libbydwazepause.so'
SOURCE_DEX = {'classes.dex'} | {f'classes{i}.dex' for i in range(2, 12)}


def check_library(data):
    require(len(data) >= 64 and data[:7] == b'\x7fELF\x02\x01\x01', 'Expected ELF64 little-endian library')
    require(struct.unpack_from('<H', data, 16)[0] == 3, 'Expected shared library')
    require(struct.unpack_from('<H', data, 18)[0] == 183, 'Expected ARM64 library')


def prepare(source, dex_arguments, helper, library, output, zipalign):
    source, helper, library, output, zipalign = map(Path, (source, helper, library, output, zipalign))
    report_path, raw = output.with_suffix('.report.json'), output.with_suffix('.unaligned.apk')
    require(not any(p.exists() for p in (output, report_path, raw)), 'Refusing output overwrite')
    require(sha(source.read_bytes()) == SOURCE_SHA, 'Pinned source APK mismatch')
    replacements = {}
    for entry in dex_arguments:
        name, separator, file = entry.partition('=')
        require(separator and name in SOURCE_DEX and name not in replacements, 'Invalid or duplicate DEX entry')
        replacements[name] = Path(file).read_bytes()
    require(bool(replacements), 'No rewritten DEX supplied')
    replacements[HELPER] = helper.read_bytes()
    for data in replacements.values():
        check_dex(data)
    native = library.read_bytes()
    check_library(native)
    with zipfile.ZipFile(source) as original:
        names = original.namelist()
        require(len(names) == len(set(names)), 'Duplicate source ZIP entries')
        require({n for n in names if n.startswith('classes') and n.endswith('.dex')} == SOURCE_DEX,
                'Unexpected source DEX layout')
        require(not any(n.startswith('lib/') for n in names), 'Unexpected native library in source base')
        for name in SOURCE_DEX:
            check_dex(original.read(name))
        for name in replacements.keys() - {HELPER}:
            require(replacements[name] != original.read(name), 'Unchanged replacement DEX: ' + name)
        kept = [name for name in names if not signature(name)]
        output.parent.mkdir(parents=True, exist_ok=True)
        try:
            with zipfile.ZipFile(raw, 'x') as target:
                target.comment = original.comment
                for info in original.infolist():
                    if not signature(info.filename):
                        target.writestr(copy.copy(info), replacements.get(info.filename, original.read(info.filename)))
                target.writestr(HELPER, replacements[HELPER], compress_type=zipfile.ZIP_STORED)
                target.writestr(LIBRARY, native, compress_type=zipfile.ZIP_STORED)
            subprocess.run([str(zipalign), '-P', '16', '4', str(raw), str(output)], check=True)
            with zipfile.ZipFile(output) as target:
                require(target.namelist() == kept + [HELPER, LIBRARY], 'Unexpected output ZIP inventory')
                require(target.comment == original.comment, 'ZIP comment changed')
                require(target.testzip() is None, 'Output ZIP CRC mismatch')
                for name in kept:
                    require(target.read(name) == replacements.get(name, original.read(name)), 'Payload changed: ' + name)
                    require(target.getinfo(name).compress_type == original.getinfo(name).compress_type,
                            'Compression changed: ' + name)
                require(target.read(HELPER) == replacements[HELPER], 'Helper DEX mismatch')
                require(target.read(LIBRARY) == native, 'Native helper mismatch')
                require(target.getinfo(LIBRARY).compress_type == zipfile.ZIP_STORED, 'Native library must be stored')
                for name in SOURCE_DEX | {HELPER}:
                    check_dex(target.read(name))
            subprocess.run([str(zipalign), '-c', '-P', '16', '4', str(output)], check=True)
            report = {
                'source_sha256': SOURCE_SHA, 'output_sha256': sha(output.read_bytes()),
                'replaced_dex': {n: sha(d) for n, d in replacements.items() if n != HELPER},
                'added_entries': {HELPER: sha(replacements[HELPER]), LIBRARY: sha(native)},
                'manifest_and_other_payloads_unchanged': True, 'dex_checksums_verified': 12,
                'native_alignment_kib': 16, 'signed': False, 'installed': False,
                'production_integrated': False,
            }
            with report_path.open('x') as handle:
                handle.write(json.dumps(report, indent=2) + '\n')
            return report
        except BaseException:
            output.unlink(missing_ok=True)
            report_path.unlink(missing_ok=True)
            raise
        finally:
            raw.unlink(missing_ok=True)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    parser.add_argument('helper', type=Path)
    parser.add_argument('library', type=Path)
    parser.add_argument('output', type=Path)
    parser.add_argument('--dex', action='append', default=[], help='Original DEX entry name=rewritten file')
    parser.add_argument('--zipalign', type=Path, default=Path('/home/ccarre/android-sdk/build-tools/36.0.0/zipalign'))
    args = parser.parse_args()
    print(json.dumps(prepare(args.source, args.dex, args.helper, args.library, args.output, args.zipalign), indent=2))
