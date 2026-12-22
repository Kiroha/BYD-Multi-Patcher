#!/usr/bin/env python3
"""Execute the original HBC style constructors and compare the complete resulting styles.

Uses the locally available hermes-dec decoder, independently of the Java overlay.
This verifies rendering configuration, not frame timing or successful rendering on BYD.
"""
import argparse
import ast
import copy
import hashlib
import io
import sys
import zipfile
from pathlib import Path


def contents(path):
    if path.suffix == ".apk":
        with zipfile.ZipFile(path) as archive:
            return archive.read("assets/index.android.bundle")
    return path.read_bytes()


def load(data):
    reader = HBCReader()
    reader.read_whole_file(io.BytesIO(data))
    assert reader.header.version == 98
    assert data[-20:] == hashlib.sha1(data[:-20]).digest(), "HBC footer"
    return reader


def literals(reader, offset, length):
    values = unpack_slp_array(reader.literal_values[offset:], length, 98).items
    assert len(values) == length
    return [reader.strings[item.value] if item.tag_type in (
        TagType.LongStringTag, TagType.ShortStringTag, TagType.ByteStringTag)
        else item.value for item in values]


def construct_style(reader, function_id):
    """All instructions of these modules are data construction and a final module export."""
    registers, module = {}, {}
    header = reader.function_headers[function_id]
    instructions = list(parse_hbc_bytecode(header, reader))
    assert instructions[-1].next_pos == header.bytecodeSizeInBytes
    for instruction in instructions:
        name = instruction.inst.name
        args = [getattr(instruction, "arg" + str(i + 1))
                for i in range(len(instruction.inst.operands))]
        target = args[0]
        if name in ("NewObjectWithBuffer", "NewObjectWithBufferLong"):
            keys = [ast.literal_eval(key) for key in reader.object_shape_keys[args[1]]]
            registers[target] = dict(zip(keys, literals(reader, args[2], len(keys))))
        elif name == "NewObject":
            registers[target] = {}
        elif name in ("NewArrayWithBuffer", "NewArrayWithBufferLong"):
            registers[target] = literals(reader, args[3], args[2])
            registers[target].extend([None] * (args[1] - len(registers[target])))
        elif name == "NewArray":
            registers[target] = [None] * args[1]
        elif name == "DefineOwnInDenseArray":
            registers[target][args[2]] = registers[args[1]]
        elif name == "PutOwnBySlotIdx":
            keys = list(registers[target])
            registers[target][keys[args[2]]] = registers[args[1]]
        elif name == "LoadParam":
            assert args[1] == 5, "only module param is needed"
            registers[target] = module
        elif name == "PutByIdLoose":
            registers[target][reader.strings[args[3]]] = registers[args[1]]
        elif name == "LoadConstZero":
            registers[target] = 0
        elif name == "LoadConstUndefined":
            registers[target] = None
        elif name in ("LoadConstDouble", "LoadConstUInt8"):
            registers[target] = args[1]
        elif name in ("LoadConstString", "LoadConstStringLongIndex"):
            registers[target] = reader.strings[args[1]]
        elif name == "Ret":
            assert registers[target] is None
        else:
            raise AssertionError(f"unhandled constructor instruction: {name}")
    assert set(module) == {"exports"}
    return module["exports"]


def check_styles(original_reader, patched_reader):
    results = []
    for function_id, expected_count in ((2624, 157), (2625, 156)):
        old_header = original_reader.function_headers[function_id]
        new_header = patched_reader.function_headers[function_id]
        assert bytes(old_header) == bytes(new_header), "unchanged function metadata"
        original = construct_style(original_reader, function_id)
        patched = construct_style(patched_reader, function_id)
        assert len(original["layers"]) == len(patched["layers"]) == expected_count
        assert len({layer["id"] for layer in original["layers"]}) == expected_count
        building = [layer for layer in patched["layers"] if layer["id"] == "building-3d"]
        assert len(building) == 1
        assert building[0]["type"] == "fill-extrusion"
        assert building[0]["layout"] == {"visibility": "none"}
        restored = copy.deepcopy(patched)
        next(layer for layer in restored["layers"]
             if layer["id"] == "building-3d")["layout"]["visibility"] = "visible"
        assert restored == original, "only building-3d visibility may change in the complete style"
        assert patched["sources"] == original["sources"]
        assert patched["bearing"] == original["bearing"]
        assert patched["pitch"] == original["pitch"]
        results.append((patched["name"], expected_count))
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path)
    parser.add_argument("patched", type=Path)
    parser.add_argument("--before-light", type=Path,
                        help="matching legacy/Google bundle before the light overlay (defaults to original)")
    parser.add_argument("--decoder-dir", type=Path,
                        default=Path(__file__).resolve().parents[2] / "app/build/hermes-dec/src")
    args = parser.parse_args()
    sys.path.insert(0, str(args.decoder_dir))
    global HBCReader, parse_hbc_bytecode, unpack_slp_array, TagType
    from hermes_dec.parsers.hbc_file_parser import HBCReader
    from hermes_dec.parsers.hbc_bytecode_parser import parse_hbc_bytecode
    from hermes_dec.parsers.serialized_literal_parser import unpack_slp_array, TagType
    original, patched = contents(args.original), contents(args.patched)
    assert hashlib.sha256(original).hexdigest() == (
        "7d28fb8c382d7fe1805ecc2557e310be851ab0bdd128769e29379e62f8e309c8")
    old_reader, new_reader = load(original), load(patched)
    # TTS/automatic-day options legitimately edit settings in the literal pool.
    # Compare pools to the matching pre-overlay bundle, while styles compare to the original.
    before_reader = load(contents(args.before_light)) if args.before_light else old_reader
    assert before_reader.literal_values == new_reader.literal_values, "shared literal pool untouched by light overlay"
    assert before_reader.strings == new_reader.strings, "shared strings untouched by light overlay"
    assert before_reader.object_shape_keys == new_reader.object_shape_keys, "shared shapes untouched by light overlay"
    results = check_styles(old_reader, new_reader)
    # Prove the semantic check catches the realistic shared-literal/neighbor-layer error.
    wrong = bytearray(patched)
    # The first day background layout uses the same 'visible' literal as the buildings did.
    neighbor = old_reader.function_headers[2624].offset + 0x14 + 6
    wrong[neighbor:neighbor + 4] = (355412).to_bytes(4, "little")
    wrong[-20:] = hashlib.sha1(wrong[:-20]).digest()
    try:
        check_styles(old_reader, load(wrong))
    except AssertionError:
        pass
    else:
        raise AssertionError("semantic checker accepted an unrelated layer change")
    print("PASS complete HBC style execution:", results,
          "; only the two building-3d visibility fields change; shared literals, sources,"
          " camera and every other layer preserved; unrelated-layer negative rejected")


if __name__ == "__main__":
    main()
