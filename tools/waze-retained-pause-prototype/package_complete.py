#!/usr/bin/env python3
"""Export the pinned Waze prototype as a complete split APK installation set.

Uses the same split-set format as DesktopPatchService: a flat .apks ZIP and
an apks/ folder installed in one install-multiple transaction. Never uses ADB.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import zipfile

PROJECT = Path(__file__).resolve().parents[2]
SOURCE_SHA = 'f20d97950ce3907656f292e836be539fedc24e89f733a43b1c47126f7884c0db'
BASE_SHA = '660fa1b149102cd7e51a871319faac8e48f23c435fd4f94a2923869f7b23aab0'
CERT_SHA = 'f89da77153d77ad520d3be6110ab28f857d25d0c3d41dfaabbb3f6a58e5365ab'
WAZE_LIB_SHA = 'f8aaf31e583712658d65ca70b7c03d01225bc03008a0c1de4cc87405f12c4696'
PAUSE_LIB_SHA = '99e682fc640c3a222d77f1bee09e2afddeb00697ff0dd1c927eb998ca821017d'
LANGUAGES = 'ar de en es et fi fr hi hu in it ja ko ms nl pl pt ru sv th tr uk vi zh'.split()
SPLITS = {f'split_config.{x}.apk' for x in LANGUAGES + ['arm64_v8a', 'xxhdpi', 'xxxhdpi']}
APK_NAMES = {'base.apk'} | SPLITS
JDK = Path('/home/ccarre/.local/share/rea/native/jdk-21.0.12.1+1/bin')
BT = Path('/home/ccarre/android-sdk/build-tools/36.0.0')
SIGNER = PROJECT / 'app/build/waze-idle/signing'
SIGNING_DIR = Path('/mnt/c/Users/carre/AppData/Local/BYD Multi Patcher')
CLASSPATH = str(SIGNER) + ':' + str(PROJECT / 'desktop/build/install/byd-multi-patcher/lib/*')
STEM = 'Waze-5.25.5.0-BYD-retained-pause-v4-complete'
SOURCE_NAME = 'com.waze_5.25.5.0-1030738_1arch_2dpi_24lang_cc5a9accf3e3d71a051e009ea8919402_apkmirror.com.apkm'


def archive_path(directory, suffix):
    directory = Path(directory)
    return directory.parent / (directory.name + suffix)


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def sha(path):
    digest = hashlib.sha256()
    with Path(path).open('rb') as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b''):
            digest.update(chunk)
    return digest.hexdigest()


def run(*args):
    result = subprocess.run([str(a) for a in args], capture_output=True, text=True, timeout=120)
    require(result.returncode == 0, f'Tool failed: {Path(str(args[0])).name}: {result.stderr[-1500:]}')
    return result.stdout


def signature_entry(name):
    upper = name.upper()
    return name == 'stamp-cert-sha256' or upper.startswith('META-INF/') and (
        upper == 'META-INF/MANIFEST.MF' or upper.endswith(('.RSA', '.SF', '.EC', '.DSA')))


def compare_payloads(before, after):
    with zipfile.ZipFile(before) as old, zipfile.ZipFile(after) as new:
        old_names = {n for n in old.namelist() if not signature_entry(n)}
        new_names = {n for n in new.namelist() if not signature_entry(n)}
        require(old_names == new_names, 'Split payload inventory changed')
        for name in old_names:
            require(old.read(name) == new.read(name), 'Split payload changed: ' + name)


def validate_names(names):
    require(len(names) == len(set(names)), 'Duplicate APK filenames')
    require(set(names) == APK_NAMES, 'Incomplete or unexpected APK set')


def check_native(path, member, digest):
    with zipfile.ZipFile(path) as apk:
        require(member in apk.namelist(), 'Required native library missing: ' + member)
        require(hashlib.sha256(apk.read(member)).hexdigest() == digest, 'Native library identity mismatch: ' + member)


def parse_certificate(output):
    fingerprints = re.findall(r'^Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]{64})\s*$', output, re.M)
    require(len(fingerprints) == 1 and fingerprints[0].lower() == CERT_SHA, 'Mixed or unexpected signing certificate')
    require(re.search(r'^Verified using v2 scheme.*: true\s*$', output, re.M), 'APK lacks verified v2 signature')
    require(re.search(r'^Verified using v3 scheme.*: true\s*$', output, re.M), 'APK lacks verified v3 signature')
    return fingerprints[0].lower()


def verify_signature(path):
    return parse_certificate(run(BT / 'apksigner', 'verify', '--verbose', '--print-certs', '--min-sdk-version', '24', path))


def verify_set(folder):
    files = sorted((Path(folder) / 'apks').glob('*.apk'))
    validate_names([p.name for p in files])
    require(sha(Path(folder) / 'apks/base.apk') == BASE_SHA, 'Patched base identity mismatch')
    check_native(Path(folder) / 'apks/base.apk', 'lib/arm64-v8a/libbydwazepause.so', PAUSE_LIB_SHA)
    check_native(Path(folder) / 'apks/split_config.arm64_v8a.apk', 'lib/arm64-v8a/libwaze.so', WAZE_LIB_SHA)
    rows = []
    for path in files:
        with zipfile.ZipFile(path) as apk:
            names = apk.namelist()
            require(len(names) == len(set(names)) and apk.testzip() is None, 'Invalid APK ZIP: ' + path.name)
        badging = run(BT / 'aapt2', 'dump', 'badging', path)
        package = next((line for line in badging.splitlines() if line.startswith('package:')), '')
        require("name='com.waze'" in package and "versionCode='1030738'" in package, 'Wrong APK identity: ' + path.name)
        if path.name == 'base.apk':
            require("versionName='5.25.5.0'" in package and " split='" not in package, 'Wrong base manifest')
            require('application-debuggable' not in badging, 'Debug base rejected')
            # This upstream Waze manifest is not fully summarized by aapt2 badging.
            tree = run(BT / 'aapt2', 'dump', 'xmltree', path, '--file', 'AndroidManifest.xml')
            require(re.search(r'android:minSdkVersion\([^)]*\)=29\b', tree), 'Unexpected minimum Android version')
        else:
            split = path.stem.removeprefix('split_')
            require(f"split='{split}'" in package, 'Wrong split manifest: ' + path.name)
        certificate = verify_signature(path)
        run(BT / 'zipalign', '-c', '-P', '16', '4', path)
        rows.append({'name': path.name, 'sha256': sha(path), 'certificate_sha256': certificate, 'manifest': package})
    return rows


def installer_text():
    # Keep the production DesktopPatchService PowerShell argument-array approach:
    # cmd.exe does not expand *.apk for external programs.
    command = (
        "$ErrorActionPreference='Stop'; "
        "$dir=Join-Path (Get-Location) 'apks'; "
        "$expected=Get-Content -LiteralPath './checksums.json' -Raw | ConvertFrom-Json; "
        "$files=@(Get-ChildItem -LiteralPath $dir -Filter '*.apk' -File | Sort-Object Name); "
        "$names=@($expected.PSObject.Properties.Name | Sort-Object); "
        "if($files.Count -ne 28 -or (Compare-Object @($files.Name) $names)){throw 'Paquet incomplet ou APK inattendu'}; "
        "foreach($file in $files){if((Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash -ne $expected.($file.Name)){throw ('APK modifie: '+$file.Name)}}; "
        "$argv=@(); $serial=$env:BYD_WAZE_ADB_SERIAL; "
        "if($serial){if($serial -notmatch '^[A-Za-z0-9._:-]+$'){throw 'Numero ADB invalide'}; $argv+=@('-s',$serial)}; "
        "$argv+=@('install-multiple','-r'); $argv+=@($files | ForEach-Object {$_.FullName}); "
        "& adb @argv; exit $LASTEXITCODE"
    )
    return ('@echo off\r\nsetlocal DisableDelayedExpansion\r\ncd /d "%~dp0"\r\n'
            'set "BYD_WAZE_ADB_SERIAL=%~1"\r\n'
            'where adb >nul 2>nul\r\n'
            'if errorlevel 1 (echo ADB introuvable. Ajoutez Android Platform Tools au PATH. & pause & exit /b 1)\r\n'
            f'powershell -NoProfile -Command "{command}"\r\n'
            'set "INSTALL_EXIT=%ERRORLEVEL%"\r\n'
            'if not "%INSTALL_EXIT%"=="0" (echo Installation en echec. Gardez le message ADB, sans desinstaller Waze.) else (echo Installation terminee.)\r\n'
            'pause\r\nexit /b %INSTALL_EXIT%\r\n')


def readme():
    return f'''Waze BYD 5.25.5.0 — prototype retained-pause v4 — PAQUET COMPLET

Cible : Android 10 minimum (API 29), processeur arm64-v8a.
Ce paquet contient base.apk ET les 27 modules de l'APKM original :
bibliotheques natives, 24 langues et deux densites d'ecran.

N'INSTALLEZ PAS base.apk SEUL : il est incomplet pour une nouvelle voiture.
Le fichier Waze-5.25.5.0-BYD-retained-pause-v4.apk fourni auparavant etait
egalement une base seule. Une mise a jour sur la voiture de test conservait
ses modules deja installes ; une nouvelle installation en a aussi besoin.

Depuis Windows avec Android Platform Tools dans PATH :
1. Connectez et autorisez la voiture en ADB, a l'arret.
2. Executez install.cmd. S'il y a plusieurs appareils, passez le numero :
   install.cmd NUMERO_ADB
   Exemple de numero reseau : adresse_IP:5555

install.cmd verifie l'inventaire et les SHA-256 avant une seule transaction
adb install-multiple -r comprenant TOUS les APK du dossier apks.
Il ne desinstalle pas Waze et n'efface pas ses donnees.

L'archive {STEM}.apks contient ces memes 28 APK signes a sa racine.
C'est le format ZIP de splits exporte par BYD Multi Patcher, pas un APK unique.
Elle s'ouvre avec un installateur de splits compatible .apks.

Une installation existante de notre base v4 peut etre completee par ce paquet
sans desinstallation : le certificat et le code de version sont identiques.
Si Android signale une signature incompatible, arretez-vous et conservez le
message. Ne desinstallez pas Waze ni ses donnees pour contourner cet echec.

Certificat SHA-256 : {CERT_SHA}
Base SHA-256 : {BASE_SHA}

La retention et la pause GPS sont un prototype teste sur la voiture d'origine.
L'installation complete et le premier demarrage sur une voiture neuve doivent
encore etre valides ; fournir tous les modules corrige l'omission de distribution,
sans garantir a lui seul la compatibilite de tous les modeles/firmwares BYD.
'''.replace('\n', '\r\n')


def prepare(source, base, destination, signing_dir):
    source, base, destination, signing_dir = map(Path, (source, base, destination, signing_dir))
    require(sha(source) == SOURCE_SHA, 'Original APKM identity mismatch')
    require(sha(base) == BASE_SHA, 'Patched base identity mismatch')
    require((signing_dir / 'signing.p12').is_file() and (signing_dir / 'signing.properties').is_file(), 'Existing signing key required')
    require((SIGNER / 'SignPrototype.class').is_file(), 'Pinned read-existing-key signer must be compiled first')
    outputs = [destination, archive_path(destination, '.apks'), archive_path(destination, '.zip')]
    require(not any(p.exists() for p in outputs), 'Refusing existing output')
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='.waze-complete-', dir=destination.parent) as tmp:
        pending = Path(tmp)
        bundle_dir = pending / destination.name
        apks = bundle_dir / 'apks'
        apks.mkdir(parents=True)
        originals = pending / 'original-splits'
        originals.mkdir()
        shutil.copyfile(base, apks / 'base.apk')
        with zipfile.ZipFile(source) as bundle:
            require(bundle.testzip() is None, 'Source APKM CRC mismatch')
            names = bundle.namelist()
            require(len(names) == len(set(names)), 'Duplicate source APKM entries')
            validate_names([n for n in names if n.endswith('.apk')])
            for name in sorted(SPLITS):
                before = originals / name
                before.write_bytes(bundle.read(name))
                # SigningKeyStore.getOrCreate is deliberately not used: wrong keys fail.
                run(JDK / 'java', '-cp', CLASSPATH, 'SignPrototype', signing_dir, before, apks / name)
                compare_payloads(before, apks / name)
        rows = verify_set(bundle_dir)
        checksums = {row['name']: row['sha256'] for row in rows}
        (bundle_dir / 'checksums.json').write_text(json.dumps(checksums, indent=2) + '\n')
        (bundle_dir / 'install.cmd').write_bytes(installer_text().encode('utf-8'))
        (bundle_dir / 'README.txt').write_bytes(readme().encode('utf-8'))
        verification = {'base_sha256': BASE_SHA, 'source_apkm_sha256': SOURCE_SHA,
                        'certificate_sha256': CERT_SHA, 'apk_count': len(rows),
                        'min_android_api': 29, 'target_abi': 'arm64-v8a',
                        'native_waze_sha256': WAZE_LIB_SHA, 'native_pause_sha256': PAUSE_LIB_SHA,
                        'original_split_payloads_unchanged': True, 'zip_alignment_kib': 16,
                        'source_stamp_removed_by_signer': True,
                        'installed_by_this_script': False, 'apks': rows}
        (bundle_dir / 'verification.json').write_text(json.dumps(verification, indent=2) + '\n')
        apks_archive = pending / (destination.name + '.apks')
        with zipfile.ZipFile(apks_archive, 'x', compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
            for path in sorted(apks.glob('*.apk')):
                archive.write(path, path.name)
        with zipfile.ZipFile(apks_archive) as archive:
            validate_names(archive.namelist())
            require(archive.testzip() is None, 'Complete APKS CRC mismatch')
            for name in archive.namelist():
                require(hashlib.sha256(archive.read(name)).hexdigest() == checksums[name], 'Archive APK mismatch')
        windows_archive = pending / (destination.name + '.zip')
        with zipfile.ZipFile(windows_archive, 'x', compression=zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
            for path in sorted(bundle_dir.rglob('*')):
                if path.is_file(): archive.write(path, str(path.relative_to(pending)))
        with zipfile.ZipFile(windows_archive) as archive:
            require(archive.testzip() is None, 'Windows package CRC mismatch')
        # Publish only verified outputs; no secret or unsigned intermediate is copied.
        bundle_dir.rename(destination)
        apks_archive.rename(archive_path(destination, '.apks'))
        windows_archive.rename(archive_path(destination, '.zip'))
    return {'directory': str(destination), 'apks_archive': str(archive_path(destination, '.apks')),
            'windows_zip': str(archive_path(destination, '.zip')), 'apk_count': len(rows),
            'apks_sha256': sha(archive_path(destination, '.apks')), 'zip_sha256': sha(archive_path(destination, '.zip'))}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, default=PROJECT / 'Waze' / SOURCE_NAME)
    complete_base = PROJECT / 'Waze/output' / STEM / 'apks/base.apk'
    legacy_base = PROJECT / 'Waze/output/Waze-5.25.5.0-BYD-retained-pause-v4.apk'
    parser.add_argument('--base', type=Path, default=complete_base if complete_base.is_file() else legacy_base)
    parser.add_argument('--output', type=Path, default=PROJECT / 'Waze/output' / STEM)
    parser.add_argument('--signing-dir', type=Path, default=SIGNING_DIR)
    parser.add_argument('--verify-only', type=Path)
    args = parser.parse_args()
    if args.verify_only:
        rows = verify_set(args.verify_only)
        print(json.dumps({'verified_apks': len(rows), 'certificate_sha256': CERT_SHA}, indent=2))
    else:
        print(json.dumps(prepare(args.source, args.base, args.output, args.signing_dir), indent=2))
