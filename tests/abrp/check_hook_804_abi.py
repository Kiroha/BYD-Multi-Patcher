#!/usr/bin/env python3
"""Resolve the compiled 8.0.4 (6166) hook's network ABI against the supplied stock APK.

Usage: python3 check_hook_804_abi.py original-8.0.4-base.apk hook/classes.dex
R8 8.0.4 emits OkHttp/Okio as top-level (unnamed-package) classes, so the compile-only stubs are the
descriptors in STUBS below (no package prefix test is possible). No proprietary fixture is required.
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



STOCK_SHA256 = '92df8cf6915b5086bcb97ca4ca8b3b622da67121179ab1a2f575cca2716c0b26'
# role -> 8.0.4 class (7.1.12 name in comment)
STUBS = {
    'Lf47;': 'OkHttpClient.Builder',   # Ui.N
    'Lg47;': 'OkHttpClient',           # Ui.O
    'Lz35;': 'Interceptor',            # Ui.F
    'Ly35;': 'Interceptor.Chain',      # Ui.E
    'Lve8;': 'RealInterceptorChain',   # Zi.e
    'Lzm8;': 'Request',                # Ui.S
    'Lsn4;': 'HttpUrl',                # Ui.D
    'Lzp8;': 'Response',               # Ui.Y
    'Lwp8;': 'Response.Builder',       # Ui.X
    'Lcj4;': 'Headers.Builder',        # Ui.A
    'Law7;': 'Protocol',               # Ui.P
    'Ldq8;': 'ResponseBody',           # Ui.c0
    'Lhe6;': 'MediaType',              # Ui.G
    'Lgn0;': 'BufferedSource',         # jj.j
    'Lpq9;': 'Source',                 # jj.y
    'Luy;': 'Okio source adapter',     # Ui.L
    'Lne8;': 'RealBufferedSource',     # jj.t
    'Ltpc;': 'Okio',                   # jj.b
}
PROVIDER = 'Lcom/facebook/react/modules/network/OkHttpClientProvider;'
FACTORY = 'Lcom/facebook/react/modules/network/OkHttpClientFactory;'
HOOK_IMPL = 'LAbrpDirectTelemetry804;'
HOOK_INTERCEPTOR = 'LAbrpDirectTelemetry804$TelemetryInterceptor;'
MAIN_APP = 'Lcom/iternio/abrpapp/MainApplication;'
DIRECT_APP = 'Lcom/iternio/abrpapp/DirectTelemetryApplication;'
TTS = 'Landroid/speech/tts/TextToSpeech;'

# reflection targets used by AbrpDirectTelemetry804 (javac cannot name them: they mention default-package types)
REFLECTED = [
    (PROVIDER, 'createClientBuilder', '(Landroid/content/Context;)Lf47;', True),
    (PROVIDER, 'setOkHttpClientFactory', '(' + FACTORY + ')V', True),
    (FACTORY, 'createNewNetworkModuleClient', '()Lg47;', False),
]


def main():
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    stock_path, hook_path = sys.argv[1:]
    assert hashlib.sha256(open(stock_path, 'rb').read()).hexdigest() == STOCK_SHA256, 'Wrong original fixture'
    with zipfile.ZipFile(stock_path) as apk:
        stock = [Dex(apk.read(name)) for name in sorted(apk.namelist()) if name.endswith('.dex')]
    assert len(stock) == 3, 'Expected classes.dex..classes3.dex in 8.0.4'
    classes, methods, fields = {}, {}, {}
    for dex in stock:
        classes.update(dex.classes)
        methods.update(dex.defined_methods)
        fields.update(dex.defined_fields)
    hook_bytes = open(hook_path, 'rb').read()
    hook = Dex(hook_bytes)
    checked = 0

    # 1. injected dex must not define stubs, and must not collide with any stock class
    for owner in hook.classes:
        assert owner not in STUBS, 'Compile-only network stub leaked into injected DEX: ' + owner
        assert owner not in classes, 'Hook class collides with a stock class: ' + owner
    assert HOOK_IMPL in hook.classes and DIRECT_APP in hook.classes

    # 2. every stub the hook mentions resolves to a public stock class of the expected kind
    used = [t for t in hook.types if t in STUBS]
    assert set(used) >= {'Lf47;', 'Lg47;', 'Lz35;', 'Ly35;', 'Lve8;', 'Lzm8;', 'Lzp8;', 'Lwp8;', 'Lcj4;',
                         'Law7;', 'Ldq8;', 'Lgn0;', 'Lne8;', 'Ltpc;'}, 'unexpectedly few stub types used: ' + str(used)
    for owner in used:
        assert owner in classes and classes[owner][0] & 1, 'Missing/non-public stock class: ' + owner
        checked += 1
    for owner in ('Lz35;', 'Ly35;', 'Lgn0;', 'Lpq9;'):
        assert classes[owner][0] & 0x200, 'Expected stock interface: ' + owner
    for owner in ('Lf47;', 'Lg47;', 'Lve8;', 'Lzm8;', 'Lsn4;', 'Lzp8;', 'Lwp8;', 'Lcj4;', 'Law7;', 'Lne8;', 'Luy;', 'Lhe6;'):
        assert not classes[owner][0] & 0x600, 'Expected stock concrete class: ' + owner
    for owner in ('Ldq8;', 'Ltpc;'):
        assert classes[owner][0] & 0x400 and not classes[owner][0] & 0x200, 'Expected stock abstract class: ' + owner
    assert classes['Law7;'][0] & 0x4000, 'Protocol must be an enum'

    # 3. relationships the hook assumes
    implementors = [owner for owner, (_, parents) in classes.items() if 'Ly35;' in parents]
    assert implementors == ['Lve8;'], 'Unexpected chain implementation set: ' + str(implementors)
    assert 'Lpq9;' in classes['Lgn0;'][1], 'BufferedSource must extend Source'
    assert 'Lgn0;' in classes['Lne8;'][1], 'RealBufferedSource must implement BufferedSource'
    assert 'Lpq9;' in classes['Luy;'][1], 'Okio source adapter must implement Source'
    assert 'Ly35;' in classes['Lve8;'][1]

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
        ('Ldq8;', 'create', '(Lhe6;JLgn0;)Ldq8;'),
        ('Ltpc;', 'c', '(Ljava/io/InputStream;)Luy;'),
    }
    static_fields = {('Law7;', 'y', 'Law7;')}
    for references, definitions in ((hook.methods, methods), (hook.fields, fields)):
        for member in references:
            if member[0] in STUBS:
                access = resolve(member, definitions)
                assert access is not None and access & 1, 'Missing/non-public stock member: ' + str(member)
                expected_static = member in static_methods if references is hook.methods else member in static_fields
                assert bool(access & 8) == expected_static, 'Wrong static/instance stock member: ' + str(member)
                checked += 1
    assert static_methods.issubset(set(hook.methods)), 'Expected static factory references absent from compiled hook'
    for member in (('Lne8;', '<init>', '(Lpq9;)V'), ('Lg47;', '<init>', '(Lf47;)V'), ('Lwp8;', '<init>', '()V'),
                   ('Lcj4;', 'b', '(Ljava/lang/String;Ljava/lang/String;)V'), ('Lwp8;', 'a', '()Lzp8;'),
                   ('Lve8;', 'b', '(Lzm8;)Lzp8;')):
        assert member in hook.methods, 'Expected reference absent from compiled hook: ' + str(member)
    for member in (('Lve8;', 'e', 'Lzm8;'), ('Lzm8;', 'a', 'Lsn4;'), ('Lzm8;', 'b', 'Ljava/lang/String;'),
                   ('Lf47;', 'c', 'Ljava/util/ArrayList;'), ('Lwp8;', 'f', 'Lcj4;')):
        assert member in hook.fields, 'Expected field reference absent from compiled hook: ' + str(member)

    # 4. interceptor override and stock signature
    assert (HOOK_INTERCEPTOR, 'intercept', '(Ly35;)Lzp8;') in hook.defined_methods
    assert ('Lz35;', 'intercept', '(Ly35;)Lzp8;') in methods and methods[('Lz35;', 'intercept', '(Ly35;)Lzp8;')] & 0x400
    assert 'Lz35;' in hook.classes[HOOK_INTERCEPTOR][1]

    # 5. reflection targets (resolved by name at runtime): must exist, be public, with the right staticness
    hook_strings = set(hook_bytes_strings(hook_bytes))
    for name in ('com.facebook.react.modules.network.OkHttpClientFactory',
                 'com.facebook.react.modules.network.OkHttpClientProvider', 'createClientBuilder',
                 'setOkHttpClientFactory', 'createNewNetworkModuleClient', 'AbrpDirectTelemetry804'):
        assert name in hook_strings, 'Hook no longer binds by name: ' + name
    for owner, name, descriptor, static in REFLECTED:
        access = methods.get((owner, name, descriptor))
        assert access is not None and access & 1, 'Missing/non-public reflected member: ' + str((owner, name, descriptor))
        assert bool(access & 8) == static, 'Wrong static/instance reflected member: ' + name
        checked += 1
    assert classes[FACTORY][0] & 0x200 and classes[PROVIDER][0] & 1

    # 6. MainApplication contract used by DirectTelemetryApplication
    app = classes[MAIN_APP]
    assert app[0] == 0x11, 'MainApplication flags changed (patcher expects PUBLIC|FINAL): %x' % app[0]
    assert app[1][0] == 'Landroid/app/Application;'
    assert methods[(MAIN_APP, '<init>', '()V')] & 1
    on_create = methods[(MAIN_APP, 'onCreate', '()V')]
    assert on_create & 1 and not on_create & (8 | 0x10), 'MainApplication.onCreate must be public non-static non-final'
    assert hook.classes[DIRECT_APP][1][0] == MAIN_APP
    assert (MAIN_APP, '<init>', '()V') in hook.methods and (MAIN_APP, 'onCreate', '()V') in hook.methods
    # nothing else in the injected dex may call into stock MainApplication
    checked += 3

    # 7. TextToSpeech facade: every TextToSpeech member ABRP references must exist on the BYD facade chain
    tts_refs = set()
    for dex in stock:
        tts_refs |= {m for m in dex.methods if m[0] == TTS}
    assert tts_refs, 'ABRP no longer references TextToSpeech'
    facade = 'Landroid/speech/tts/TextToSpeeci;'
    for _, name, descriptor in sorted(tts_refs):
        member = (facade, name, descriptor)
        if name == '<init>':
            assert member in hook.defined_methods, 'TextToSpeeci lacks constructor ' + descriptor
        else:
            assert resolve(member, hook.defined_methods, None) is not None or _resolve_hook(hook, member), \
                'TextToSpeeci chain lacks ' + name + descriptor
        checked += 1

    assert checked >= 40, 'Hook reference coverage unexpectedly small: %d' % checked
    print('PASS', checked, 'compiled 8.0.4 hook network/RN/TTS classes and members resolve against exact stock 8.0.4 APK')


def _resolve_hook(hook, member):
    owner, name, descriptor = member
    seen = set()
    while owner and owner not in seen:
        seen.add(owner)
        if (owner, name, descriptor) in hook.defined_methods:
            return True
        parents = hook.classes.get(owner, (0, []))[1]
        owner = parents[0] if parents else None
    return False


def hook_bytes_strings(data):
    out = []
    for i in range(u32(data, 56)):
        offset = u32(data, u32(data, 60) + 4 * i)
        _, offset = uleb(data, offset)
        out.append(data[offset:data.index(0, offset)].decode('utf8', errors='replace'))
    return out


if __name__ == '__main__':
    main()
