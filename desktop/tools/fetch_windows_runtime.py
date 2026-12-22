#!/usr/bin/env python3
"""Fetch a checksum-verified Windows x64 Temurin runtime for desktop packaging."""
import hashlib
import json
from pathlib import Path, PurePosixPath
import shutil
import tempfile
import urllib.request
import zipfile


API = (
    "https://api.adoptium.net/v3/assets/latest/17/hotspot"
    "?architecture=x64&heap_size=normal&image_type=jre&os=windows&vendor=eclipse"
)
DEST = Path(__file__).resolve().parents[1] / "build" / "windows-runtime"


def digest(path):
    result = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            result.update(chunk)
    return result.hexdigest()


def main():
    DEST.mkdir(parents=True, exist_ok=True)
    metadata_path = DEST / "runtime-source.json"
    runtime = DEST / "runtime"
    if metadata_path.exists() and (runtime / "bin" / "javaw.exe").is_file():
        metadata = json.loads(metadata_path.read_text(encoding="utf-8"))
        archive = DEST / metadata["archive"]
        if archive.is_file() and digest(archive) == metadata["sha256"]:
            print("Using verified cached Windows runtime: " + metadata["release"])
            return
        raise RuntimeError("Cached runtime archive is missing or differs from its checksum")

    request = urllib.request.Request(API, headers={"User-Agent": "BYD-Multi-Patcher-build"})
    with urllib.request.urlopen(request, timeout=60) as response:
        assets = json.load(response)
    if len(assets) != 1:
        raise RuntimeError("Expected exactly one Windows x64 JRE from the official API")
    asset = assets[0]
    package = asset["binary"]["package"]
    filename = package["name"]
    if Path(filename).name != filename or not filename.endswith(".zip"):
        raise RuntimeError("Unexpected runtime archive name")
    archive = DEST / filename
    if not archive.exists() or digest(archive) != package["checksum"]:
        partial = archive.with_suffix(".download")
        try:
            with urllib.request.urlopen(package["link"], timeout=60) as response, partial.open("wb") as output:
                shutil.copyfileobj(response, output)
            if digest(partial) != package["checksum"]:
                raise RuntimeError("Runtime archive SHA-256 does not match the official checksum")
            partial.replace(archive)
        finally:
            partial.unlink(missing_ok=True)

    with tempfile.TemporaryDirectory(dir=DEST, prefix="extract-") as temporary:
        extracted = Path(temporary)
        with zipfile.ZipFile(archive) as source:
            roots = {PurePosixPath(entry.filename).parts[0] for entry in source.infolist()}
            if len(roots) != 1:
                raise RuntimeError("Unexpected runtime archive layout")
            for entry in source.infolist():
                name = PurePosixPath(entry.filename)
                if name.is_absolute() or ".." in name.parts or "\\" in entry.filename:
                    raise RuntimeError("Unsafe runtime archive member")
            source.extractall(extracted)
        root = extracted / next(iter(roots))
        for required in ["bin/javaw.exe", "bin/java.exe", "bin/keytool.exe"]:
            if not (root / required).is_file():
                raise RuntimeError("Runtime is missing " + required)
        if runtime.exists():
            raise RuntimeError("Refusing to overwrite an existing incomplete runtime directory")
        shutil.move(str(root), str(runtime))

    metadata = {
        "release": asset["release_name"],
        "archive": filename,
        "sha256": package["checksum"],
        "source": package["link"],
        "api": API,
        "vendor": "Eclipse Adoptium / Eclipse Temurin",
        "architecture": "windows-x64",
    }
    metadata_path.write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
    print("Verified Windows runtime: " + metadata["release"])


if __name__ == "__main__":
    main()
