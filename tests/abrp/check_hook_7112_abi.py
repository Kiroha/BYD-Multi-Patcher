#!/usr/bin/env python3
"""Resolve the actual compiled 7.1.12 hook's network ABI against the supplied stock APK.

Usage: python3 tests/abrp/check_hook_7112_abi.py original-7.1.12-base.apk hook/classes.dex
No proprietary fixture or decompiler dependency is required in the repository.
"""
import hashlib
import struct
import sys
import zipfile


def u32(data, offset):
    return struct.unpack_from('<I', data, offset)[0]


def u16(data, offset):
    return struct.unpack_from('<H', data, offset)[0]


def uleb(data, offset):
    value = shift = 0
    while True:
        byte = data[offset]
        offset += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, offset
        shift += 7


class Dex:
    def __init__(self, data):
        self.classes, self.methods, self.fields = {}, [], []
        strings = []
        for i in range(u32(data, 56)):
            offset = u32(data, u32(data, 60) + 4 * i)
            _, offset = uleb(data, offset)
            strings.append(data[offset:data.index(0, offset)].decode('utf8', errors='replace'))
        types = [strings[u32(data, u32(data, 68) + 4 * i)] for i in range(u32(data, 64))]
        self.types = types
        protos = []
        for i in range(u32(data, 72)):
            offset = u32(data, 76) + 12 * i
            params = u32(data, offset + 8)
            args = '' if not params else ''.join(types[u16(data, params + 4 + j * 2)]
                                                 for j in range(u32(data, params)))
            protos.append('(' + args + ')' + types[u32(data, offset + 4)])
        for i in range(u32(data, 88)):
            offset = u32(data, 92) + 8 * i
            self.methods.append((types[u16(data, offset)], strings[u32(data, offset + 4)],
                                 protos[u16(data, offset + 2)]))
        for i in range(u32(data, 80)):
            offset = u32(data, 84) + 8 * i
            self.fields.append((types[u16(data, offset)], strings[u32(data, offset + 4)], types[u16(data, offset + 2)]))
        self.defined_methods, self.defined_fields = {}, {}
        for i in range(u32(data, 96)):
            offset = u32(data, 100) + 32 * i
            owner, superclass, interfaces = types[u32(data, offset)], u32(data, offset + 8), u32(data, offset + 12)
            parents = [] if superclass == 0xffffffff else [types[superclass]]
            if interfaces:
                parents += [types[u16(data, interfaces + 4 + j * 2)] for j in range(u32(data, interfaces))]
            self.classes[owner] = (u32(data, offset + 4), parents)
            offset = u32(data, offset + 24)
            if not offset:
                continue
            sizes = []
            for _ in range(4):
                size, offset = uleb(data, offset)
                sizes.append(size)
            for size in sizes[:2]:
                index = 0
                for _ in range(size):
                    delta, offset = uleb(data, offset)
                    index += delta
                    access, offset = uleb(data, offset)
                    self.defined_fields[self.fields[index]] = access
            for size in sizes[2:]:
                index = 0
                for _ in range(size):
                    delta, offset = uleb(data, offset)
                    index += delta
                    access, offset = uleb(data, offset)
                    _, offset = uleb(data, offset)
                    self.defined_methods[self.methods[index]] = access


def network(owner):
    return owner.startswith(('LUi/', 'LZi/', 'Ljj/', 'Lcom/facebook/react/modules/network/'))


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    stock_path, hook_path = sys.argv[1:]
    assert hashlib.sha256(open(stock_path, 'rb').read()).hexdigest() == \
        'bfaf4841d859316e1063f4570902d119c2e63c4dda7fd9b7faa1cd818218e2bf', 'Wrong original fixture'
    with zipfile.ZipFile(stock_path) as apk:
        stock = [Dex(apk.read(name)) for name in apk.namelist() if name.endswith('.dex')]
    classes, methods, fields = {}, {}, {}
    for dex in stock:
        classes.update(dex.classes)
        methods.update(dex.defined_methods)
        fields.update(dex.defined_fields)
    hook = Dex(open(hook_path, 'rb').read())
    checked = 0
    for owner in hook.classes:
        assert not network(owner), 'Compile-only network stub leaked into injected DEX: ' + owner
    for owner in hook.types:
        if network(owner):
            assert owner in classes and classes[owner][0] & 1, 'Missing/non-public stock class: ' + owner
            checked += 1
    def resolve(member, definitions, seen=None):
        if member in definitions:
            return definitions[member]
        owner, name, descriptor = member
        seen = set() if seen is None else seen
        if owner in seen or name == '<init>':
            return None
        seen.add(owner)
        for parent in classes.get(owner, (0, []))[1]:
            access = resolve((parent, name, descriptor), definitions, seen)
            if access is not None:
                return access
        return None
    static_methods = {
        ('Lcom/facebook/react/modules/network/OkHttpClientProvider;', 'setOkHttpClientFactory',
         '(Lcom/facebook/react/modules/network/OkHttpClientFactory;)V'),
        ('Lcom/facebook/react/modules/network/OkHttpClientProvider;', 'createClientBuilder',
         '(Landroid/content/Context;)LUi/N;'),
        ('LUi/c0;', 'create', '(LUi/G;JLjj/j;)LUi/c0;'),
        ('Ljj/b;', 'j', '(Ljava/io/InputStream;)LUi/L;'),
        ('Ljj/b;', 'c', '(Ljj/y;)Ljj/t;'),
    }
    for owner in ('LUi/F;', 'LUi/E;', 'Ljj/j;', 'Ljj/y;'):
        assert classes[owner][0] & 0x200, 'Expected stock interface: ' + owner
    for owner in ('LUi/N;', 'LUi/O;', 'LUi/X;', 'LUi/S;', 'LZi/e;', 'Ljj/t;'):
        assert not classes[owner][0] & 0x200, 'Expected stock concrete class: ' + owner
    implementors = [owner for owner, (_, parents) in classes.items() if 'LUi/E;' in parents]
    assert implementors == ['LZi/e;'], 'Unexpected chain implementation set: ' + str(implementors)
    for references, definitions in ((hook.methods, methods), (hook.fields, fields)):
        for member in references:
            if network(member[0]):
                access = resolve(member, definitions)
                assert access is not None and access & 1, 'Missing/non-public stock member: ' + str(member)
                expected_static = member in static_methods if references is hook.methods else member == ('LUi/P;', 'y', 'LUi/P;')
                assert bool(access & 8) == expected_static, 'Wrong static/instance stock member: ' + str(member)
                checked += 1
    assert static_methods.issubset(set(hook.methods)), 'Expected factory references absent from compiled hook'
    assert checked >= 15, 'Hook network reference coverage unexpectedly empty'
    print('PASS', checked, 'compiled hook network classes/members resolve against exact stock 7.1.12 APK')


if __name__ == '__main__':
    main()
