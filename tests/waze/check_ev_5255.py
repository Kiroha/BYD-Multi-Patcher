#!/usr/bin/env python3
"""Check real Waze 5.25.5.0 EV bytecode without running Android.

Usage: python3 tests/waze/check_ev_5255.py ORIGINAL_BASE.apk EV_PATCHED_BASE.apk
The second APK may include the independent layout and microphone patches.
No private signing key, Android runtime, external package or saved fixture is used.
"""
import hashlib
import pathlib
import struct
import sys
import zipfile
import zlib

BASE_SHA256 = 'c06f037edcd02dea627270109d1a1bfebc702acb11879afd5cb6deb0a4a77f98'
START, TAIL = 0x1d96c8, 0x1d9770


def require(condition, message):
    if not condition:
        raise AssertionError(message)


class Dex:
    def __init__(self, data):
        self.data = data
        self.raw_strings = []
        self.strings = []
        for i in range(self.u32(0x38)):
            p = self.u32(self.u32(0x3c) + 4 * i)
            _, q = self.uleb(p)
            end = data.index(0, q)
            self.raw_strings.append(data[p:end + 1])
            self.strings.append(data[q:end].decode('utf-8', errors='replace'))
        self.types = [self.strings[self.u32(self.u32(0x44) + 4 * i)]
                      for i in range(self.u32(0x40))]
        self.protos = []
        for i in range(self.u32(0x48)):
            p = self.u32(0x4c) + 12 * i
            params = self.u32(p + 8)
            args = [self.types[self.u16(params + 4 + 2 * j)]
                    for j in range(self.u32(params))] if params else []
            self.protos.append('(' + ''.join(args) + ')' + self.types[self.u32(p + 4)])
        self.fields = []
        for i in range(self.u32(0x50)):
            p = self.u32(0x54) + 8 * i
            self.fields.append((self.types[self.u16(p)], self.strings[self.u32(p + 4)],
                                self.types[self.u16(p + 2)]))
        self.methods = []
        for i in range(self.u32(0x58)):
            p = self.u32(0x5c) + 8 * i
            self.methods.append((self.types[self.u16(p)], self.strings[self.u32(p + 4)],
                                 self.protos[self.u16(p + 2)]))
        self.code = {}
        for i in range(self.u32(0x60)):
            p = self.u32(self.u32(0x64) + 32 * i + 24)
            if not p:
                continue
            counts = []
            for _ in range(4):
                count, p = self.uleb(p)
                counts.append(count)
            for _ in range(counts[0] + counts[1]):
                _, p = self.uleb(p)
                _, p = self.uleb(p)
            for count in counts[2:]:
                index = 0
                for _ in range(count):
                    delta, p = self.uleb(p)
                    index += delta
                    _, p = self.uleb(p)
                    code, p = self.uleb(p)
                    if code:
                        self.code[index] = code

    def u16(self, p):
        return struct.unpack_from('<H', self.data, p)[0]

    def u32(self, p):
        return struct.unpack_from('<I', self.data, p)[0]

    def i16(self, p):
        return struct.unpack_from('<h', self.data, p)[0]

    def i32(self, p):
        return struct.unpack_from('<i', self.data, p)[0]

    def uleb(self, p):
        value, shift = 0, 0
        while True:
            x = self.data[p]
            p += 1
            value |= (x & 127) << shift
            if x < 128:
                return value, p
            shift += 7
            require(shift < 35, 'invalid ULEB128')

    def header(self):
        require(self.data[:8] == b'dex\n035\x00', 'unexpected DEX magic')
        require(self.u32(0x20) == len(self.data), 'DEX length changed or invalid')
        require(self.data[12:32] == hashlib.sha1(self.data[32:]).digest(), 'DEX SHA1 mismatch')
        require(self.u32(8) == (zlib.adler32(self.data[12:]) & 0xffffffff), 'DEX Adler32 mismatch')


def read_dex(apk):
    with zipfile.ZipFile(apk) as archive:
        return Dex(archive.read('classes6.dex'))


def check(original_apk, patched_apk):
    require(hashlib.sha256(pathlib.Path(original_apk).read_bytes()).hexdigest() == BASE_SHA256,
            'original base APK is not the verified 5.25.5.0 input')
    original, patched = read_dex(original_apk), read_dex(patched_apk)
    original.header()
    patched.header()
    require(len(original.data) == len(patched.data), 'DEX size changed')
    require(original.raw_strings == patched.raw_strings, 'an unrelated DEX string changed')
    require(original.methods == patched.methods and original.fields == patched.fields,
            'method or field reference table changed')
    # Check actual string-id pointer bytes as well as their contents: no repurposed log/car slot.
    for d in (original, patched):
        require(d.strings[0x1206] == 'CC21', 'Citroen model CC21 was altered')
    sid = original.u32(0x3c)
    require(original.data[sid:sid + 4 * len(original.strings)] ==
            patched.data[sid:sid + 4 * len(patched.strings)], 'string-id table changed')
    require(original.data[0x35056e:0x350572] == patched.data[0x35056e:0x350572],
            'Citroen model reference changed')

    method = ('Lcom/waze/ev/r;', 'p', '(Lcom/waze/ev/r;)Lkotlinx/coroutines/b/cc;')
    require(patched.methods[13871] == method, 'EV startup method ownership changed')
    code = patched.code[13871]
    require(code + 16 == START, 'EV startup method moved')
    end = START + 2 * patched.u32(code + 12)
    require(patched.u16(code) == 8, 'unexpected EV startup register count')
    require(original.data[TAIL:end] == patched.data[TAIL:end], 'reactive EV tail changed')
    require(original.data[0x153e64:0x153e68].hex() == '62001a48' and
            patched.data[0x153e64:0x153e68].hex() == '62001b48', 'EV default flag not TRUE')
    require(patched.fields[0x481a] == ('Ljava/lang/Boolean;', 'FALSE', 'Ljava/lang/Boolean;') and
            patched.fields[0x481b] == ('Ljava/lang/Boolean;', 'TRUE', 'Ljava/lang/Boolean;'),
            'EV Boolean field identities changed')
    require(patched.methods[9985] == ('Lcom/waze/config/ConfigValues;', 'lambda$static$1457',
                                    '()Ljava/lang/Boolean;'), 'EV default supplier ownership changed')
    require(patched.code[9985] + 16 == 0x153e64, 'EV default supplier moved')

    expected = {
        0x35e6: ('Lcom/waze/ev/b;', 'g', '(Z)V'),
        0x35e7: ('Lcom/waze/ev/b;', 'h', '(Ljava/lang/String;)V'),
        0xf705: ('Ljava/lang/StringBuilder;', '<init>', '()V'),
        0xf707: ('Ljava/lang/StringBuilder;', 'append', '(C)Ljava/lang/StringBuilder;'),
        0xf70f: ('Ljava/lang/StringBuilder;', 'toString', '()Ljava/lang/String;'),
        0xf064: ('Le/c/a/d;', 'e', '(Ljava/lang/Object;)Ljava/util/Set;'),
        0xf091: ('Lh/a/i;', 'i', '()Ljava/util/List;'),
        0x3609: ('Lcom/waze/ev/l;', '<init>', '(ZLjava/util/Set;Ljava/util/List;)V'),
    }
    for index, identity in expected.items():
        require(patched.methods[index] == identity, 'EV call target identity changed')
    require(patched.fields[0x1754] == ('Lcom/waze/ev/r;', 'g', 'Lcom/waze/ev/b;'),
            'EV config field identity changed')

    config = {'enabled': None, 'connectors': None}
    regs = [None] * 8
    regs[7] = {'g': config}
    pending = None
    calls = []
    pc, steps = START, 0
    while pc != TAIL:
        require(START <= pc < TAIL, 'EV control flow escaped prefix')
        steps += 1
        require(steps < 200, 'EV string construction did not terminate')
        op, arg = patched.data[pc:pc + 2]
        if op == 0x54:  # iget-object
            require(patched.u16(pc + 2) == 0x1754, 'unexpected EV field read')
            regs[arg & 15] = regs[arg >> 4]['g']
            pc += 4
        elif op == 0x12:  # const/4
            value = arg >> 4
            regs[arg & 15] = value if value < 8 else value - 16
            pc += 2
        elif op == 0x13:  # const/16
            regs[arg] = patched.i16(pc + 2)
            pc += 4
        elif op == 0x23:  # new-array
            require(patched.types[patched.u16(pc + 2)] == '[C', 'expected char array')
            regs[arg & 15] = [0] * regs[arg >> 4]
            pc += 4
        elif op == 0x26:  # fill-array-data
            payload = pc + 2 * patched.i32(pc + 2)
            require(payload % 4 == 0 and START <= payload and payload + 26 <= TAIL,
                    'invalid or unaligned EV char payload')
            require(patched.u16(payload) == 0x300 and patched.u16(payload + 2) == 2,
                    'invalid EV char payload header')
            count = patched.u32(payload + 4)
            require(count == len(regs[arg]) == 9, 'unexpected EV connector length')
            regs[arg][:] = [patched.u16(payload + 8 + 2 * i) for i in range(count)]
            pc += 6
        elif op == 0x22:  # new-instance
            kind = patched.types[patched.u16(pc + 2)]
            require(kind in ('Ljava/lang/StringBuilder;', 'Lcom/waze/ev/l;'), 'unexpected allocation')
            regs[arg] = {'kind': kind}
            pc += 4
        elif op == 0x49:  # aget-char
            array, index = patched.data[pc + 2:pc + 4]
            regs[arg] = regs[array][regs[index]]
            pc += 4
        elif op == 0xd8:  # add-int/lit8
            source, literal = patched.data[pc + 2:pc + 4]
            regs[arg] = regs[source] + (literal if literal < 128 else literal - 256)
            pc += 4
        elif op == 0x34:  # if-lt
            pc += 2 * patched.i16(pc + 2) if regs[arg & 15] < regs[arg >> 4] else 4
        elif op == 0x0c:  # move-result-object
            regs[arg], pending = pending, None
            pc += 2
        elif op == 0x29:  # goto/16, skip the payload and resume stock tail
            target = pc + 2 * patched.i16(pc + 2)
            require(target == TAIL, 'EV prefix did not resume the stock reactive tail')
            pc = target
        elif op in (0x6e, 0x70, 0x71):  # invoke-virtual/direct/static 35c
            index = patched.u16(pc + 2)
            require(index in expected, 'unexpected EV invocation')
            word = patched.u16(pc + 4)
            numbers = [(word >> (4 * i)) & 15 for i in range(4)] + [arg & 15]
            args = [regs[i] for i in numbers[:arg >> 4]]
            calls.append(index)
            if index == 0x35e6:
                require(args[0] is config and args[1] == 1, 'EV enabled flag was not persisted as true')
                config['enabled'] = True
            elif index == 0xf705:
                args[0]['chars'] = []
            elif index == 0xf707:
                args[0]['chars'].append(chr(args[1]))
                pending = args[0]
            elif index == 0xf70f:
                pending = ''.join(args[0]['chars'])
            elif index == 0x35e7:
                require(args[0] is config and args[1] == 'CCS_TYPE2', 'wrong connector persisted')
                config['connectors'] = args[1]
            elif index == 0xf064:
                pending = frozenset(args)
            elif index == 0xf091:
                pending = ()
            elif index == 0x3609:
                require(args[1:] == [1, frozenset({'CCS_TYPE2'}), ()], 'wrong initial EV state')
                args[0].update(enabled=True, selected=args[2], networks=args[3])
            pc += 6
        else:
            raise AssertionError('unexpected EV opcode at 0x%x: 0x%x' % (pc, op))
    require(calls.count(0xf707) == 9, 'EV connector did not append exactly nine characters')
    require(config == {'enabled': True, 'connectors': 'CCS_TYPE2'}, 'EV persisted state mismatch')
    require(regs[0] is config and regs[1] == 1 and regs[4].get('enabled') is True and
            regs[4].get('selected') == frozenset({'CCS_TYPE2'}) and regs[4].get('networks') == (),
            'wrong registers at stock reactive tail entry')
    print('PASS: EV defaults, nine-character CCS_TYPE2 construction, persistence, initial state; '
          'stock reactive tail, string table and Citroen CC21 preserved')


if __name__ == '__main__':
    require(len(sys.argv) == 3, __doc__)
    check(sys.argv[1], sys.argv[2])
