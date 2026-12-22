#!/usr/bin/env python3
from pathlib import Path
import subprocess
import json
import hashlib

ROOT = Path(__file__).resolve().parent
REPO = ROOT.parents[4]
JDK = Path('/home/ccarre/.local/share/rea/native/jdk-21.0.12.1+1')
TEST = ROOT/'out-v4/native_power_test'
TEST.parent.mkdir(parents=True, exist_ok=True)
command = ['g++', '-std=c++17', '-O2', '-Wall', '-Wextra', '-Werror',
           '-fsanitize=undefined', '-fno-sanitize-recover=all',
           '-I'+str(JDK/'include'), '-I'+str(JDK/'include/linux'),
           str(ROOT/'native_power_test.cpp'), '-pthread', '-ldl', '-o', str(TEST)]
subprocess.run(command, check=True)
result = subprocess.run([str(TEST), str(REPO/'app/build/waze-camera-points/libwaze.so')],
                        check=True, capture_output=True, text=True)
report = {'result':'PASS', 'stdout':result.stdout.strip(), 'host':'Linux x86_64',
          'scope':['PauseController mocked native lifecycle operations',
                   'Exact inactive/analytics callback queries under nonblocking registry mutex',
                   'Delayed analytics shared flag is not treated as inactivity registration',
                   'Busy registry does not consume a pending background-rearm ownership token',
                   'Exact guard identity on a synthetic mapped ARM64 image',
                   'Single-byte mutation for each guarded code range',
                   'Build-ID, ELF class, architecture and program-header mutations',
                   'Actual RX/RW permissions, missing mappings and duplicate loader candidates',
                   'Native dispatcher binding and wrong-thread rejection'],
          'limits':['Host tests never execute ARM64 Waze code.', 'No VM, car, GPS or CPU measurements.'],
          'source_sha256':hashlib.sha256((ROOT/'native_power.cpp').read_bytes()).hexdigest()}
(ROOT/'out-v4/host-tests.json').write_text(json.dumps(report, indent=2)+'\n')
print(result.stdout.strip())
