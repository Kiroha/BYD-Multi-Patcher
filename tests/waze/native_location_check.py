"""Independent contracts for the supplied Waze's Android-only GPS settings path.

Called by check_5255.py for all four EV/mic combinations. Executes the real
patched instruction prefix and unchanged z.d/z.e bodies; only platform calls
are stubbed. It does not simulate satellite acquisition or application startup.
"""
import struct


class Android:
    def __init__(self, fine, gps, service=True):
        self.fine, self.gps, self.service = fine, gps, service
        self.context = object()
        self.manager = object()
        self.gps_queries = 0


def execute(dex, start, end, registers, android):
    """The small opcode subset actually present in these three DEX bodies."""
    pending = None
    pc = start
    for _ in range(100):
        assert start <= pc < end, ('execution left method', hex(pc))
        op, high = dex.b[pc:pc + 2]
        if op == 0:
            pc += 2
        elif op in (0x0a, 0x0c):
            registers[high] = pending
            pc += 2
        elif op in (0x0f, 0x11):
            return registers[high]
        elif op == 0x12:
            literal = high >> 4
            registers[high & 15] = literal if literal < 8 else literal - 16
            pc += 2
        elif op == 0x1a:
            registers[high] = dex.strings[dex.u16(pc + 2)]
            pc += 4
        elif op == 0x1c:
            registers[high] = ('class', dex.types[dex.u16(pc + 2)])
            pc += 4
        elif op == 0x1f:
            pc += 4
        elif op == 0x22:
            registers[high] = {'class': dex.types[dex.u16(pc + 2)]}
            pc += 4
        elif op in (0x33, 0x38, 0x39):
            if op == 0x33:
                take = registers[high & 15] != registers[high >> 4]
            else:
                take = not registers[high] if op == 0x38 else bool(registers[high])
            pc += struct.unpack_from('<h', dex.b, pc + 2)[0] * 2 if take else 4
        elif op in (0x6e, 0x70, 0x71):
            method = dex.methods[dex.u16(pc + 2)]
            owner, name, prototype = method
            signature = dex.protos[prototype]
            packed = dex.u16(pc + 4)
            indexes = [(packed >> (n * 4)) & 15 for n in range(4)] + [high & 15]
            args = [registers[n] for n in indexes[:high >> 4]]
            assert not owner.startswith('Lcom/google/'), ('Google service path is reachable', method)
            if owner == 'Lh/g/b/x;':
                assert name == 'f' and args[0] is android.context
                pending = None
            elif owner == 'Landroidx/core/content/ContextCompat;':
                assert args[0] is android.context, 'a real Context must reach the Android API'
                if name == 'checkSelfPermission':
                    assert args[1] == 'android.permission.ACCESS_FINE_LOCATION'
                    pending = 0 if android.fine else -1
                else:
                    assert name == 'getSystemService'
                    assert args[1] == ('class', 'Landroid/location/LocationManager;')
                    pending = android.manager if android.service else None
            elif owner == 'Landroid/location/LocationManager;':
                assert name == 'isProviderEnabled' and args == [android.manager, 'gps']
                android.gps_queries += 1
                pending = int(android.gps)
            elif owner == 'Lcom/waze/location/z;':
                assert name in ('d', 'e') and signature == '(Landroid/content/Context;)Z'
                assert op == 0x71 and args == [android.context]
                body = next(x for x in dex.codes if dex.methods[x[2]] == method)
                count = dex.u16(body[0] - 16)
                pending = execute(dex, body[0], body[1], {count - 1: args[0]}, android)
            else:
                assert (owner, name, signature) == ('Lcom/waze/location/m;', '<init>',
                    '(ZLcom/google/android/gms/common/api/z;)V')
                assert op == 0x70 and args[0]['class'] == 'Lcom/waze/location/m;'
                assert args[1] in (0, 1) and args[2] == 0
                args[0].update(gps_ready=bool(args[1]), resolution=None)
                pending = None
            pc += 6
        else:
            raise AssertionError(('unhandled actual DEX instruction', hex(pc), hex(op)))
    raise AssertionError('location check did not return')


def verify_native_location(stock, dex):
    # Permission/GPS helpers and the location listener must remain byte-identical.
    for owner, name in [('Lcom/waze/location/z;', 'd'), ('Lcom/waze/location/z;', 'e'),
                        ('Lcom/waze/ch/a/a;', 'start'), ('Lcom/waze/ch/a/a;', 'stop'),
                        ('Lcom/waze/location/LocationPermissionActivity;', 'onStart'),
                        ('Lcom/waze/location/LocationPermissionActivity;', 'onRequestPermissionsResult')]:
        matches = [body for body in stock.codes if stock.methods[body[2]][:2] == (owner, name)]
        assert len(matches) == 1
        start, end, _ = matches[0]
        assert dex.b[start - 16:end] == stock.b[start - 16:end], (owner, name, 'changed')
    for fine in (False, True):
        for gps in (False, True):
            for service in (False, True):
                android = Android(fine, gps, service)
                result = execute(dex, 0x3514ec, 0x351510, {7: android.context}, android)
                assert result == {'class': 'Lcom/waze/location/m;',
                    'gps_ready': fine and gps and service, 'resolution': None}
                assert android.gps_queries == int(fine and service)

    # Only the Google-resolution action is redirected. The original Android action
    # block reloads the Activity and Intent, starts LOCATION_SOURCE_SETTINGS, then
    # joins the existing return; the permission request and onStart refresh survive.
    assert dex.b[0x353a4c:0x353a4e] == bytes.fromhex('2900')
    target = 0x353a4c + struct.unpack_from('<h', dex.b, 0x353a4e)[0] * 2
    assert target == 0x353a22
    assert dex.b[target:0x353a3c] == stock.b[target:0x353a3c]
    refs = list(dex.refs(target, 0x353a3c))
    assert any(kind == 'string' and value == 'android.settings.LOCATION_SOURCE_SETTINGS'
               for _, kind, _, value in refs)
    assert any(kind == 'method' and value[:2] == ('Lcom/waze/location/LocationPermissionActivity;', 'startActivity')
               for _, kind, _, value in refs)
    assert dex.b[0x353a3a] == 0x28
    assert 0x353a3a + struct.unpack_from('<b', dex.b, 0x353a3b)[0] * 2 == 0x353b1a

    # Expand only the second try range; the original catch-all and false/null
    # fallback survive. JADX's source-level try does not expose this split table.
    code = 0x35144c
    instruction_end = code + 16 + dex.u32(code + 12) * 2
    count = dex.u16(code + 6)
    table = instruction_end + (2 if dex.u32(code + 12) & 1 else 0)
    assert count == stock.u16(code + 6) and count > 0
    assert table == 0x351598 and count == 2
    assert dex.b[table:table + 8] == stock.b[table:table + 8]
    assert dex.b[table + 14:table + 19] == stock.b[table + 14:table + 19]
    # encoded_catch_handler_list: one handler, zero typed catches, catch-all at word40.
    assert dex.b[table + 16:table + 19] == bytes([1, 0, 40])
    assert code + 16 + 40 * 2 == 0x3514ac
    assert dex.b[0x3514ac:0x3514d6] == stock.b[0x3514ac:0x3514d6]
    covered = []
    for n in range(count):
        offset, size = struct.unpack_from('<IH', dex.b, table + n * 8)
        covered.append((code + 16 + offset * 2, code + 16 + (offset + size) * 2))
    assert any(a <= 0x3514ec and 0x35150e <= b for a, b in covered), 'Android check lost exception fallback'


def reject_native_location_regressions(stock, dex):
    before = dex.b
    # Each change is independently wrong despite otherwise valid DEX references.
    variants = [
        (0x3514f4, bytes(4)),                              # Ignore denied fine permission.
        (0x3514fa, struct.pack('<H', 50827)),               # Recheck permission instead of GPS enabled.
        (0x3515a0, stock.b[0x3515a0:0x3515a6]),            # Lose the platform-exception fallback.
        (0x353a4c, stock.b[0x353a4c:0x353a50]),            # Restore the Google settings request.
    ]
    try:
        for at, replacement in variants:
            changed = bytearray(before)
            changed[at:at + len(replacement)] = replacement
            dex.b = bytes(changed)
            try:
                verify_native_location(stock, dex)
            except AssertionError:
                pass
            else:
                raise AssertionError(('native GPS regression accepted', hex(at)))
    finally:
        dex.b = before
