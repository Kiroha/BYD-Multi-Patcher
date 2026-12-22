"""Exact standalone-manifest diagnostic additions; preserves existing XML nodes."""
import hashlib
import struct
ANDROID = 'http://schemas.android.com/apk/res/android'
NONE = 0xffffffff
def require(ok, message):
    if not ok: raise ValueError(message)

def u32(data, at):
    return struct.unpack_from('<I', data, at)[0]


def chunks(data):
    require(len(data) >= 8 and struct.unpack_from('<HHI', data) == (3, 8, len(data)),
            'Invalid AXML header')
    at = 8
    while at < len(data):
        require(at + 8 <= len(data), 'Truncated chunk')
        kind, header, size = struct.unpack_from('<HHI', data, at)
        require(8 <= header <= size and at + size <= len(data), 'Invalid chunk')
        yield kind, header, data[at:at + size]
        at += size


def pool_strings(pool):
    kind, header, size = struct.unpack_from('<HHI', pool)
    count, styles, flags, start, style_start = struct.unpack_from('<5I', pool, 8)
    require(kind == 1 and header == 28 and styles == 0 and flags == 0 and style_start == 0,
            'Expected unstyled UTF16 string pool')
    require(start == header + 4 * count and start <= size, 'Invalid string pool offsets')
    values = []
    for i in range(count):
        at = start + u32(pool, header + 4 * i)
        length = struct.unpack_from('<H', pool, at)[0]
        require(length < 0x8000, 'Unexpected long string')
        require(at + 2 + length * 2 + 2 <= size, 'Truncated string')
        require(pool[at + 2 + length * 2:at + 4 + length * 2] == b'\0\0', 'Missing terminator')
        values.append(pool[at + 2:at + 2 + length * 2].decode('utf-16-le'))
    return values


def append_pool(pool, additions):
    old = pool_strings(pool)
    require(all(value not in old for value in additions), 'Diagnostic strings already present')
    count = len(old)
    old_start = u32(pool, 20)
    # Preserve all existing encoded strings, their offsets, and original padding.
    body = bytearray(pool[old_start:])
    new_offsets = []
    for value in additions:
        encoded = value.encode('utf-16-le')
        require(len(encoded) // 2 < 0x8000, 'String too long')
        new_offsets.append(len(body))
        body += struct.pack('<H', len(encoded) // 2) + encoded + b'\0\0'
    body += b'\0' * (-len(body) % 4)
    new_count = count + len(additions)
    start = 28 + 4 * new_count
    result = struct.pack('<HHI5I', 1, 28, start + len(body), new_count, 0, 0, start, 0)
    result += pool[28:old_start] + b''.join(struct.pack('<I', x) for x in new_offsets) + body
    require(pool_strings(result) == old + additions, 'String append mismatch')
    return result


def elements(data):
    """Small structural reader for targeted assertions; attributes retain typed values."""
    values = resources = None
    stack = []
    result = []
    for kind, header, chunk in chunks(data):
        if kind == 1:
            require(values is None, 'Duplicate string pool')
            values = pool_strings(chunk)
        elif kind == 0x180:
            require(resources is None and header == 8 and len(chunk) % 4 == 0, 'Invalid resource map')
            resources = [u32(chunk, at) for at in range(8, len(chunk), 4)]
        elif kind == 0x102:
            require(values is not None and resources is not None and header == 16, 'Missing XML metadata')
            tag = values[u32(chunk, 20)]
            start, stride, count = struct.unpack_from('<HHH', chunk, 24)
            require(start == 20 and stride == 20 and len(chunk) == 36 + count * 20, 'Invalid attributes')
            attrs = []
            for at in range(36, len(chunk), 20):
                ns, name, raw, size, reserved, typ, value = struct.unpack_from('<IIIHBBI', chunk, at)
                require(size == 8 and reserved == 0, 'Invalid typed value')
                attrs.append({'namespace': None if ns == NONE else values[ns], 'name': values[name],
                              'resource': resources[name] if name < len(resources) else None,
                              'type': typ, 'value': values[value] if typ == 3 else value, 'raw': raw,
                              'raw_text': None if raw == NONE else values[raw]})
            result.append((tuple(stack), tag, attrs))
            stack.append(tag)
        elif kind == 0x103:
            require(stack and values[u32(chunk, 20)] == stack.pop(), 'Unbalanced XML')
    require(not stack, 'Unclosed XML')
    return result

INPUT_SHA = 'f2fd3298ccdd0897256ff3a037216a79e0e9f222843ed1e3959dd1f261be0283'
FACTORY = 'com.byd.waze.diagnostic.DiagnosticComponentFactory'
ACTIVITY = 'com.byd.waze.diagnostic.DiagnosticActivity'
PROCESS = ':byd_diagnostic'
ATTRS = {'name': 0x01010003, 'exported': 0x01010010, 'process': 0x01010011,
         'taskAffinity': 0x01010012, 'excludeFromRecents': 0x01010017,
         'label': 0x01010001, 'appComponentFactory': 0x0101057a}


def patch(data):
    require(hashlib.sha256(data).hexdigest() == INPUT_SHA, 'Unsupported manifest')
    original = list(chunks(data))
    pool = next(c for k, _, c in original if k == 1)
    resource_map = next(c for k, _, c in original if k == 0x180)
    strings = pool_strings(pool)
    additions = [s for s in [*ATTRS, FACTORY, ACTIVITY, PROCESS, 'com.waze.byd_diagnostic', 'Diagnostic Waze'] if s not in strings]
    values = strings + additions
    index = {s: i for i, s in enumerate(values)}
    ids = [u32(resource_map, i) for i in range(8, len(resource_map), 4)]
    attribute_indices = {}
    for name, value in ATTRS.items():
        # Duplicate text can represent an unnamespaced attribute with resource ID zero.
        existing = [i for i, s in enumerate(strings) if s == name and i < len(ids) and ids[i] == value]
        if existing:
            attribute_indices[name] = existing[0]
            continue
        at = index[name]
        require(at >= len(strings), 'Attribute has no correct existing resource mapping')
        if at >= len(ids): ids.extend([0] * (at + 1 - len(ids)))
        ids[at] = value
        attribute_indices[name] = at
    resource_map = struct.pack('<HHI', 0x180, 8, 8 + 4 * len(ids)) + struct.pack('<' + 'I' * len(ids), *ids)
    ns = index[ANDROID]
    def attr(name, typ, value):
        return struct.pack('<IIIHBBI', ns, attribute_indices[name], value if typ == 3 else NONE, 8, 0, typ, value)
    def start(tag, attrs=()):
        attrs = sorted(attrs, key=lambda a: ids[u32(a, 4)])
        return struct.pack('<HHIII', 0x102, 16, 36 + 20 * len(attrs), 0, NONE) + struct.pack('<II6H', NONE, index[tag], 20, 20, len(attrs), 0, 0, 0) + b''.join(attrs)
    def end(tag):
        return struct.pack('<HHIIIII', 0x103, 16, 24, 0, NONE, NONE, index[tag])
    component = start('activity', [attr('name', 3, index[ACTIVITY]), attr('label', 3, index['Diagnostic Waze']),
                                attr('process', 3, index[PROCESS]), attr('taskAffinity', 3, index['com.waze.byd_diagnostic']),
                                attr('exported', 0x12, 0xffffffff), attr('excludeFromRecents', 0x12, 0xffffffff)])
    component += start('intent-filter') + start('action', [attr('name', 3, index['android.intent.action.MAIN'])]) + end('action')
    component += start('category', [attr('name', 3, index['android.intent.category.LAUNCHER'])]) + end('category') + end('intent-filter') + end('activity')
    result = bytearray(); modified = added = 0
    for kind, _, chunk in original:
        if kind == 1: chunk = append_pool(chunk, additions)
        elif kind == 0x180: chunk = resource_map
        elif kind == 0x102 and strings[u32(chunk, 20)] == 'application':
            changed = bytearray(chunk)
            for at in range(36, len(chunk), 20):
                if strings[u32(chunk, at + 4)] == 'appComponentFactory':
                    require(strings[u32(chunk, at + 16)] == 'androidx.core.app.CoreComponentFactory', 'Unexpected original factory')
                    struct.pack_into('<I', changed, at + 8, index[FACTORY]); struct.pack_into('<I', changed, at + 16, index[FACTORY]); modified += 1
            chunk = bytes(changed)
        elif kind == 0x103 and strings[u32(chunk, 20)] == 'application': result += component; added += 1
        result += chunk
    require(modified == added == 1, 'Wrong factory/component count')
    output = struct.pack('<HHI', 3, 8, len(result) + 8) + result
    nodes = elements(output)
    require(sum(tag == 'activity' and any(a['value'] == ACTIVITY for a in attrs) for _, tag, attrs in nodes) == 1, 'Diagnostic activity missing')
    require(not any(a['name'] == 'multiprocess' and a['value'] for _, _, attrs in nodes for a in attrs), 'Multiprocess provider cannot be isolated')
    return output


