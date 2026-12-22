#!/usr/bin/env python3
"""Independent real-DEX contracts for Waze's four optional Google entry-point edits.

Run after WazeValidation creates masks 0..7. Masks 0..3 retain the pre-existing
frozen byte checks; masks 4..7 add this policy. No navigation/runtime claim.
"""
import hashlib
import json
import pathlib
import struct
import sys
import tempfile
import zipfile

from check_5255 import Dex, branch_targets, verify_header

COMPONENTS = {
    'com.google.firebase.iid.FirebaseInstanceIdReceiver',
    'com.google.firebase.messaging.FirebaseMessagingService',
    'com.waze.push.WazeFirebaseMessagingService',
    'com.google.android.gms.auth.api.signin.internal.SignInHubActivity',
    'com.google.android.gms.auth.api.signin.RevocationBoundService',
}
REGISTRARS = {
    'com.google.firebase.components:com.google.firebase.messaging.FirebaseMessagingRegistrar',
    'com.google.firebase.components:com.google.firebase.iid.Registrar',
}


def axml(data):
    """Decode real binary XML independently of the production Java parser."""
    assert struct.unpack_from('<HHI', data) == (3, 8, len(data))
    kind, header, size, count, styles, flags, start, _ = struct.unpack_from('<HH6I', data, 8)
    assert kind == 1 and header == 28 and styles == 0
    strings = []
    def length(p, wide):
        if wide:
            n = struct.unpack_from('<H', data, p)[0]; p += 2
            if n & 0x8000:
                n = ((n & 0x7fff) << 16) | struct.unpack_from('<H', data, p)[0]; p += 2
        else:
            n = data[p]; p += 1
            if n & 0x80: n = ((n & 0x7f) << 8) | data[p]; p += 1
        return n, p
    for i in range(count):
        p = 8 + start + struct.unpack_from('<I', data, 8 + header + i * 4)[0]
        n, p = length(p, not flags & 256)
        if flags & 256:
            n, p = length(p, False); strings.append(data[p:p + n].decode('utf-8'))
        else: strings.append(data[p:p + n * 2].decode('utf-16le'))
    p = 8 + size
    assert struct.unpack_from('<H', data, p)[0] == 0x180
    p += struct.unpack_from('<I', data, p + 4)[0]
    prefix = data[8:p]
    nodes = []
    while p < len(data):
        t, h, n = struct.unpack_from('<HHI', data, p)
        assert n >= 8 and n % 4 == 0 and p + n <= len(data)
        tag = strings[struct.unpack_from('<I', data, p + 20)[0]] if t in (0x102, 0x103) else None
        attrs = {}
        if t == 0x102:
            a, width, count = struct.unpack_from('<HHH', data, p + 24)
            assert width == 20
            for i in range(count):
                off = p + 16 + a + i * 20
                ns, key, raw, typed, value = struct.unpack_from('<5I', data, off)
                if ns != 0xffffffff:
                    assert strings[ns] == 'http://schemas.android.com/apk/res/android'
                typ = typed >> 24
                attrs[strings[key]] = strings[raw] if raw != 0xffffffff else strings[value] if typ == 3 else value
        nodes.append((t, tag, attrs, data[p:p + n])); p += n
    assert p == len(data)
    return prefix, nodes


def verify_manifest(before, after):
    prefix, nodes = axml(before)
    actual_prefix, actual = axml(after)
    assert actual_prefix == prefix, 'Manifest string pool/resource identities changed'
    expected = []
    parents = []
    removed = []
    skip = 0
    for kind, tag, attrs, raw in nodes:
        if kind == 0x102:
            name = attrs.get('name')
            remove = (parents and parents[-1][0] == 'application' and name in COMPONENTS) or (
                parents and parents[-1][1].get('name') == 'com.google.firebase.components.ComponentDiscoveryService'
                and tag == 'meta-data' and name in REGISTRARS)
            if remove:
                assert not skip; skip = len(parents) + 1; removed.append(name)
            parents.append((tag, attrs))
            if not skip: expected.append(raw)
        elif kind == 0x103:
            assert parents[-1][0] == tag
            if not skip: expected.append(raw)
            if skip == len(parents): skip = 0
            parents.pop()
        elif not skip: expected.append(raw)
    assert sorted(removed) == sorted(COMPONENTS | REGISTRARS), 'Policy target coverage'
    assert [x[3] for x in actual] == expected, 'Unrelated manifest nodes/attributes changed'
    names = {a.get('name') for t, tag, a, raw in actual if t == 0x102}
    assert not names & (COMPONENTS | REGISTRARS)
    for name in ['com.google.firebase.provider.FirebaseInitProvider',
            'com.google.firebase.components:com.google.firebase.remoteconfig.RemoteConfigRegistrar',
            'com.google.firebase.components:com.google.firebase.appcheck.playintegrity.FirebaseAppCheckPlayIntegrityRegistrar']:
        assert name in names, ('Shared Firebase/server contract was removed', name)


def verify_alignment(archive):
    with open(archive.filename, 'rb') as raw:
        for entry in archive.infolist():
            if entry.compress_type != zipfile.ZIP_STORED:
                continue
            raw.seek(entry.header_offset)
            header = raw.read(30)
            assert header[:4] == b'PK\x03\x04'
            names, extras = struct.unpack_from('<HH', header, 26)
            offset = entry.header_offset + 30 + names + extras
            alignment = 4096 if entry.filename.startswith('lib/') and entry.filename.endswith('.so') else 4
            assert offset % alignment == 0, ('APK alignment lost', entry.filename, offset, alignment)


def run_ads(dex, case):
    regs = {2: {'case': case}, 3: object()}
    pc = 0x35e0a8
    calls = []
    for _ in range(25):
        op, high = dex.b[pc:pc + 2]
        if op == 0x1a: regs[high] = dex.strings[dex.u16(pc + 2)]; pc += 4
        elif op == 0x52:
            assert dex.fields[dex.u16(pc + 2)][:2] == ('Lcom/waze/lu;', 'a')
            regs[high & 15] = regs[high >> 4]['case']; pc += 4
        elif op == 0x38:
            pc += struct.unpack_from('<h', dex.b, pc + 2)[0] * 2 if not regs[high] else 4
        elif op == 0x62:
            field = dex.fields[dex.u16(pc + 2)]
            assert field[0] in ('Lh/c/a/a;', 'Lh/ab;'), ('Ads path unexpectedly accesses a service', field)
            regs[high] = field; pc += 4
        elif op == 0x71:
            method = dex.methods[dex.u16(pc + 2)]
            assert method[:2] in [('Le/a/h/ad;', 'd'), ('Lcom/waze/resources/h;', 'a')], ('Ads SDK is still reachable', method)
            calls.append(method[:2]); pc += 6
        elif op == 0x12:
            assert high >> 4 == 0
            regs[high & 15] = None; pc += 2
        elif op == 0x11:
            return regs[high], calls
        else: raise AssertionError(('Unrecognised reachable Ads instruction', hex(pc), hex(op)))
    raise AssertionError('Ads coroutine did not finish')


def verify_semantics(d5, d7):
    value, calls = run_ads(d5, 0)
    assert value[:2] == ('Lh/ab;', 'a') and ('Lcom/waze/resources/h;', 'a') in calls
    for case in (1, 2):
        value, calls = run_ads(d5, case)
        assert value is None and calls == [('Le/a/h/ad;', 'd')], 'AdsID must use its nullable fallback'
    # Existing getters accept null: no id, and tracking limited=true (not a fake id).
    assert d5.b[0x339450:0x339454] == bytes.fromhex('38040700')
    assert d5.b[0x33945e:0x339462] == bytes.fromhex('12041104')
    assert d5.b[0x3393a6:0x3393ac] == bytes.fromhex('390003000f02')
    assert d5.b[0x3b1834:0x3b1838] == bytes.fromhex('12001100'), 'BlockStore provider must return unavailable'
    # FCM skips all DI/token/listener work and lands on existing non-FCM startup code.
    site = 0x35e7a6
    assert d5.b[site:site + 2] == b'\x29\x00'
    target = site + struct.unpack_from('<h', d5.b, site + 2)[0] * 2
    assert target == 0x35e814
    assert d5.b[target:target + 4] == bytes.fromhex('38061100')
    # Real UID entry must call its superclass before exactly the normal cancellation continuation.
    site = 0x50a12c
    assert d7.b[site] == 0x6f and d7.b[site + 1] == 0x20 and d7.u16(site + 4) == 0x00dc
    method = d7.methods[d7.u16(site + 2)]
    assert (method[0], method[1], d7.protos[method[2]]) == ('Lcom/waze/uid/e/f;', 'f', '(Lcom/waze/uid/e/e;)V')
    site += 6
    assert d7.b[site:site + 2] == bytes.fromhex('6e10') and d7.u16(site + 4) == 12
    method = d7.methods[d7.u16(site + 2)]
    assert (method[0], method[1], d7.protos[method[2]]) == ('Lcom/waze/uid/e/f;', 'j', '()Z')
    assert d7.b[site + 6:site + 8] == bytes.fromhex('0e00'), 'Google entry must terminate without success/credential requests'


def verify_code(dex, edit):
    owner = dex.owner(edit['offset'])
    assert owner and owner[0] - 16 == edit['code'] and owner[2] == edit['method']
    cls, name, proto = dex.methods[owner[2]]
    assert [cls, name, dex.protos[proto]] == edit['owner']
    instructions = list(dex.insns(owner[0], owner[1]))
    starts = {p for p, size in instructions}
    previous = None
    for p, size in instructions:
        if dex.b[p] in (0x0a, 0x0b, 0x0c):
            assert previous is not None and (0x6e <= dex.b[previous] <= 0x78 or dex.b[previous] in (0x24, 0x25, 0xfa, 0xfb, 0xfc, 0xfd)), ('Orphan move-result', hex(p))
        previous = p
    for source, target in branch_targets(dex, *owner[:2]):
        assert target in starts, ('Invalid branch target', hex(source), hex(target))


def main():
    directory = pathlib.Path(sys.argv[1])
    spec = json.loads(pathlib.Path(__file__).with_name('google-policy-patchmap.json').read_text())
    stock_path = directory / 'base.stock.apk'
    assert hashlib.sha256(stock_path.read_bytes()).hexdigest() == spec['base_sha256']
    with tempfile.TemporaryDirectory() as temporary, zipfile.ZipFile(stock_path) as stock:
        for mask in range(4):
            with zipfile.ZipFile(directory / f'base.patched.{mask}.apk') as normal, zipfile.ZipFile(directory / f'base.patched.{mask + 4}.apk') as policy:
                assert normal.namelist() == policy.namelist() == stock.namelist()
                assert policy.testzip() is None
                verify_alignment(policy)
                dexes = {}
                for entry in policy.infolist():
                    before = normal.read(entry.filename); after = policy.read(entry)
                    assert normal.getinfo(entry.filename).compress_type == entry.compress_type
                    if entry.filename == 'AndroidManifest.xml':
                        verify_manifest(before, after); continue
                    edits = [r for r in spec['edits'] if r['dex'] == entry.filename]
                    if not edits:
                        assert before == after, ('Unrelated APK entry changed', entry.filename); continue
                    verify_header(after)
                    expected = bytearray(before)
                    for edit in edits:
                        p = edit['offset']; a = bytes.fromhex(edit['after']); b = bytes.fromhex(edit['before'])
                        assert before[p:p + len(b)] == b
                        assert after[p:p + len(a)] == a
                        expected[p:p + len(a)] = a
                        code = edit['code']; end = code + 16 + edit['words'] * 2
                        assert hashlib.sha256(stock.read(entry.filename)[code:end]).hexdigest() == edit['body_sha256']
                    expected[8:32] = after[8:32]
                    assert after == expected, 'Bytes outside scoped Google edits changed'
                    path = pathlib.Path(temporary) / entry.filename; path.write_bytes(after); dex = Dex(path)
                    for edit in edits: verify_code(dex, edit)
                    dexes[entry.filename] = dex
                verify_semantics(dexes['classes5.dex'], dexes['classes7.dex'])
                # Mutating each new entry-point edit must fail the independent contract.
                for entry, offset, original in [('classes5.dex', 0x35e0be, '62022a99'),
                        ('classes5.dex', 0x35e7a6, '38061100'), ('classes5.dex', 0x3b1834, '54301b81'),
                        ('classes7.dex', 0x50a132, '6200d77a330d3600')]:
                    dex = dexes[entry]; saved = dex.b
                    changed = bytearray(saved); changed[offset:offset + len(bytes.fromhex(original))] = bytes.fromhex(original); dex.b = bytes(changed)
                    try:
                        verify_semantics(dexes['classes5.dex'], dexes['classes7.dex'])
                    except AssertionError: pass
                    else: raise AssertionError(('Historical GMS entry-point accepted', entry, hex(offset)))
                    finally: dex.b = saved
            print(f'Google compatibility mask={mask + 4}: exact scope, return/cancel contracts, manifest preservation and 4 negative mutations PASS')


if __name__ == '__main__': main()
