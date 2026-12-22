#!/usr/bin/env python3
"""Package the pinned quiet-render experiment, without signing or installing it."""
import argparse
import copy
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import zipfile
import zlib

SOURCE_SHA = "9e4bb1798d64e17abbd7fde2d6eea73ca34104b1f0bf1714c1adee6cc0fe89bb"
SOURCE_DEX_SHA = "3ba41caf6fa5be36948a130403136a414227d6351eb7ed1bbf4fdc35e11857c1"
DEX_NAMES = {"classes.dex"} | {f"classes{i}.dex" for i in range(2, 12)}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def check_dex(data):
    require(len(data) >= 112, "Truncated DEX")
    require(data[:8] in (b"dex\n035\0", b"dex\n037\0", b"dex\n038\0", b"dex\n039\0"), "Unsupported DEX")
    require(struct.unpack_from("<I", data, 32)[0] == len(data), "DEX length mismatch")
    require(hashlib.sha1(data[32:]).digest() == data[12:32], "DEX SHA1 mismatch")
    require(zlib.adler32(data[12:]) & 0xffffffff == struct.unpack_from("<I", data, 8)[0], "DEX checksum mismatch")


def signature(name):
    upper = name.upper()
    return upper.startswith("META-INF/") and (
        upper == "META-INF/MANIFEST.MF" or upper.endswith((".SF", ".RSA", ".EC", ".DSA")))


def prepare(source, dex_path, output, zipalign):
    source, dex_path, output, zipalign = map(Path, (source, dex_path, output, zipalign))
    report_path = output.with_suffix(".report.json")
    raw = output.with_suffix(".unaligned.apk")
    require(not output.exists() and not raw.exists() and not report_path.exists(), "Refusing output overwrite")
    require(sha(source.read_bytes()) == SOURCE_SHA, "Pinned source APK mismatch")
    replacement = dex_path.read_bytes()
    check_dex(replacement)
    require(sha(replacement) != SOURCE_DEX_SHA, "Replacement DEX is unchanged")
    with zipfile.ZipFile(source) as original:
        names = original.namelist()
        require(len(names) == len(set(names)), "Duplicate input ZIP entries")
        require({n for n in names if n.startswith("classes") and n.endswith(".dex")} == DEX_NAMES,
                "Unexpected source DEX layout")
        require(sha(original.read("classes7.dex")) == SOURCE_DEX_SHA, "Pinned source classes7 mismatch")
        for name in sorted(DEX_NAMES):
            check_dex(original.read(name))
        kept = [n for n in names if not signature(n)]
        output.parent.mkdir(parents=True, exist_ok=True)
        try:
            with zipfile.ZipFile(raw, "x") as target:
                target.comment = original.comment
                for info in original.infolist():
                    if not signature(info.filename):
                        # ZipFile mutates ZipInfo offsets/CRC; preserve the input objects.
                        target.writestr(copy.copy(info), replacement if info.filename == "classes7.dex"
                                        else original.read(info.filename))
            subprocess.run([str(zipalign), "-P", "16", "4", str(raw), str(output)], check=True)
            changed = []
            with zipfile.ZipFile(output) as target:
                require(target.namelist() == kept, "Output ZIP inventory mismatch")
                require(target.comment == original.comment, "Output ZIP comment changed")
                for name in kept:
                    data = target.read(name)
                    before = original.read(name)
                    if data != before:
                        changed.append(name)
                    require(data == (replacement if name == "classes7.dex" else before), "Unexpected payload change: " + name)
                    require(target.getinfo(name).compress_type == original.getinfo(name).compress_type,
                            "ZIP compression changed: " + name)
                    if name in DEX_NAMES:
                        check_dex(data)
                require(changed == ["classes7.dex"], "Expected only classes7 payload to change")
            subprocess.run([str(zipalign), "-c", "-P", "16", "4", str(output)], check=True)
            report = {
                "source_sha256": SOURCE_SHA,
                "source_classes7_sha256": SOURCE_DEX_SHA,
                "output_sha256": sha(output.read_bytes()),
                "output_classes7_sha256": sha(replacement),
                "changed_payload_entries": changed,
                "all_other_payloads_identical": True,
                "manifest_and_warmup_helpers_identical": True,
                "dex_checksums_verified": len(DEX_NAMES),
                "zip_alignment": {"ordinary_bytes": 4, "native_page_kib": 16, "verified": True},
                "removed_jar_signature_entries": [n for n in names if signature(n)],
                "signed": False, "installed": False, "production_integrated": False,
            }
            with report_path.open("x") as handle:
                handle.write(json.dumps(report, indent=2) + "\n")
            return report
        except BaseException:
            output.unlink(missing_ok=True)
            report_path.unlink(missing_ok=True)
            raise
        finally:
            raw.unlink(missing_ok=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("dex", type=Path, help="Rewritten classes7.dex")
    parser.add_argument("output", type=Path)
    parser.add_argument("--zipalign", type=Path, default=Path("/home/ccarre/android-sdk/build-tools/36.0.0/zipalign"))
    args = parser.parse_args()
    print(json.dumps(prepare(args.source, args.dex, args.output, args.zipalign), indent=2))
