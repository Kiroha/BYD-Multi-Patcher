#!/usr/bin/env python3
"""Build the small ARM64 JNI adapter; does not package, sign, install or run Waze."""
from pathlib import Path
import hashlib
import json
import subprocess

ROOT = Path(__file__).resolve().parent
NDK = Path('/home/ccarre/android-sdk/ndk/26.1.10909125/toolchains/llvm/prebuilt/linux-x86_64/bin')
OUTPUT = ROOT/'out-v4/arm64-v8a/libbydwazepause.so'
OUTPUT.parent.mkdir(parents=True, exist_ok=True)
command = [str(NDK/'aarch64-linux-android24-clang++'), '-std=c++17', '-O2', '-fPIC',
           '-fvisibility=hidden', '-fno-exceptions', '-fno-rtti', '-Wall', '-Wextra', '-Werror',
           '-shared', '-static-libstdc++', '-Wl,--no-undefined,-z,relro,-z,now,--build-id=sha1',
           '-Wl,-soname,libbydwazepause.so', '-Wl,-z,max-page-size=16384',
           str(ROOT/'native_power.cpp'), '-ldl', '-o', str(OUTPUT)]
subprocess.run(command, check=True)
metadata = subprocess.check_output([str(NDK/'llvm-readelf'), '-h', '-l', '-d', '-n', str(OUTPUT)], text=True)
(ROOT/'out-v4/arm64-readelf.txt').write_text(metadata)
report = {'sha256':hashlib.sha256(OUTPUT.read_bytes()).hexdigest(),
          'abi':'arm64-v8a', 'min_api':24, 'file':str(OUTPUT.relative_to(ROOT)),
          'source_sha256':hashlib.sha256((ROOT/'native_power.cpp').read_bytes()).hexdigest(),
          'guards_sha256':hashlib.sha256((ROOT/'waze_guards.h').read_bytes()).hexdigest(),
          'flags':command[1:command.index(str(ROOT/'native_power.cpp'))], 'runtime_tested':False}
(ROOT/'out-v4/build.json').write_text(json.dumps(report, indent=2)+'\n')
print(json.dumps(report, indent=2))
