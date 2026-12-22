#!/usr/bin/env python3
"""Derive immutable runtime guards from the exact audited artifact; never modify it."""
import hashlib
import json
from pathlib import Path
import struct

ROOT = Path(__file__).resolve().parents[5]
SOURCE = ROOT / 'app/build/waze-camera-points/libwaze.so'
DEST = Path(__file__).resolve().parent
EXPECTED_SHA = 'f8aaf31e583712658d65ca70b7c03d01225bc03008a0c1de4cc87405f12c4696'
RANGES = {
    'power_foreground': (0x2E73DE4, 0x70),
    'power_background': (0x2E73F00, 0xF0),
    'power_callback_args': (0x2E742F4, 0x38),
    'subscription_cleanup': (0x3DA9B38, 0x6C),
    'timer_remove': (0x2C81C34, 0x30),
    'exit_guard': (0x2C81CCC, 0x54),
    'exit_setter_prefix': (0x2C81D94, 0x24),
    'jni_foreground_prefix': (0x2C2C898, 0x30),
    'jni_background_prefix': (0x2C2C984, 0x30),
    'timer_registry_find': (0x2C65A08, 0xD0),
    'timer_registry_hash_equal': (0x2C65AD8, 0x98),
    'timer_registry_trylock': (0x4248510, 0x24),
    'timer_registry_unlock': (0x4248534, 0x1C),
}


def main():
    blob = SOURCE.read_bytes()
    assert hashlib.sha256(blob).hexdigest() == EXPECTED_SHA, 'Wrong Waze artifact'
    header = struct.unpack_from('<16sHHIQQQIHHHHHH', blob)
    assert header[0][:7] == b'\x7fELF\x02\x01\x01' and header[1:4] == (3, 183, 1)
    phoff, phentsize, phnum = header[5], header[9], header[10]
    assert phentsize == 56 and phnum == 9
    phdrs = [struct.unpack_from('<IIQQQQQQ', blob, phoff+i*phentsize) for i in range(phnum)]
    build_id = None
    for p in phdrs:
        if p[0] != 4:
            continue
        pos, end = p[2], p[2] + p[5]
        while pos < end:
            namesz, descsz, typ = struct.unpack_from('<III', blob, pos)
            pos += 12
            name = blob[pos:pos+namesz]
            pos += (namesz+3) & ~3
            desc = blob[pos:pos+descsz]
            pos += (descsz+3) & ~3
            if name == b'GNU\0' and typ == 3:
                assert build_id is None
                build_id = desc
    assert build_id == bytes.fromhex('15e0bd1361e7a60d71635e1312035936')

    def source_bytes(addr, size):
        found = [p for p in phdrs if p[0] == 1 and p[3] <= addr and addr+size <= p[3]+p[5]]
        assert len(found) == 1
        p = found[0]
        offset = p[2]+addr-p[3]
        return blob[offset:offset+size]

    def cbytes(blob):
        return ', '.join(f'0x{b:02x}' for b in blob)

    lines = ['// Generated from the audited artifact by generate_guards.py.', '#pragma once',
             'namespace retained {',
             f'inline constexpr unsigned char kBuildId[] = {{{cbytes(build_id)}}};',
             'inline constexpr Elf64_Phdr kExpectedHeaders[] = {']
    for p in phdrs:
        lines.append('    {'+', '.join(hex(v) for v in p)+'},')
    lines.extend(['};', 'struct CodeGuard { uintptr_t offset; const unsigned char* bytes; size_t size; };'])
    for name, (offset, size) in RANGES.items():
        lines.append(f'inline constexpr unsigned char kBytes_{name}[] = {{{cbytes(source_bytes(offset, size))}}};')
    lines.append('inline constexpr CodeGuard kCodeGuards[] = {')
    for name, (offset, _) in RANGES.items():
        lines.append(f'    {{{hex(offset)}, kBytes_{name}, sizeof(kBytes_{name})}},')
    lines.extend(['};', '}'])
    (DEST/'waze_guards.h').write_text('\n'.join(lines)+'\n')
    report = {'artifact':str(SOURCE.relative_to(ROOT)), 'sha256':EXPECTED_SHA,
              'build_id':build_id.hex(), 'ranges':{n:{'address':hex(a),'size':s,'sha256':hashlib.sha256(source_bytes(a,s)).hexdigest()} for n,(a,s) in RANGES.items()},
              'limits':['Pinned code and ELF identity, not runtime execution evidence.',
                        'All source ranges originate in the exact immutable ARM64 artifact.']}
    (DEST/'guard-manifest.json').write_text(json.dumps(report, indent=2)+'\n')
    print('Pinned Waze guard header generated')


if __name__ == '__main__':
    main()
