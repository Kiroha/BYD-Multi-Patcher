#!/usr/bin/env python3
"""Build a separate unsigned instrumentation APK; never install or sign."""
from pathlib import Path
import subprocess
import zipfile

root = Path(__file__).resolve().parent
jdk = Path('/home/ccarre/.local/share/rea/native/jdk-21.0.12.1+1/bin')
sdk = Path('/home/ccarre/android-sdk')
bt = sdk / 'build-tools/36.0.0'
for name in ('classes', 'dex'):
    (root / name).mkdir(exist_ok=True)


def run(*args):
    subprocess.run([str(arg) for arg in args], check=True, cwd=root)


run(jdk / 'javac', '--release', '8', '-cp', sdk / 'platforms/android-35/android.jar', '-d', root / 'classes', root / 'RetainedPauseProbe.java')
run(jdk / 'jar', 'cf', root / 'classes.jar', '-C', root / 'classes', '.')
run(bt / 'd8', '--release', '--min-api', '29', '--lib', sdk / 'platforms/android-35/android.jar', '--output', root / 'dex', root / 'classes.jar')
run(bt / 'aapt2', 'link', '--manifest', root / 'AndroidManifest.xml', '-I', sdk / 'platforms/android-35/android.jar', '-o', root / 'probe-unsigned.apk')
with zipfile.ZipFile(root / 'probe-unsigned.apk', 'a') as apk:
    apk.write(root / 'dex/classes.dex', 'classes.dex')
run(bt / 'zipalign', '-f', '4', root / 'probe-unsigned.apk', root / 'probe-aligned.apk')
run(bt / 'zipalign', '-c', '4', root / 'probe-aligned.apk')
print(root / 'probe-aligned.apk')
