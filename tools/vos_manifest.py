#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Rebuild or verify the Android 17 system fs-verity manifest of an owned ROM.

Usage: vos_manifest.py stock/BuildManifest.apk stock/framework-res.apk
    new/framework-res.apk new/BuildManifest.apk --cert own.x509.pem --key own.pk8
    [--old-root stock/tree --new-root new/tree]

Both trees are rooted above system/. New files are a sparse set of replacements
for entries in the authenticated source. Generate each changed .fsv_meta with
vos_fsverity.py. The source APK needs its matching .idsig alongside it.
"""
import argparse
import hashlib
import os
from pathlib import Path
import re
import ssl
import subprocess
import tempfile
import zipfile

if __package__:
    from .vos_fsverity import digest
else:
    from vos_fsverity import digest


GSI_SIGNER = "8fef19862f8792bd9030f166ea0d15851907c5b66f345e44121a9f023b3edcef"
PACKAGE = "com.android.security.fsverity_metadata.system"
FRAMEWORK = "system/framework/framework-res.apk"
ASSET = "assets/build_manifest.pb"
DEFAULT_TOOLS = Path(__file__).resolve().parents[1] / ".build/android-15"


def _field(buf, offset, end, tag):
    """Bounds of one length-delimited protobuf field in a bounded message."""
    if offset >= end or buf[offset] != tag:
        raise ValueError(f"Unexpected protobuf field at byte {offset}")
    offset += 1
    size = 0
    for shift in range(0, 35, 7):
        if offset == end:
            break
        value = buf[offset]
        offset += 1
        size |= (value & 127) << shift
        if value < 128:
            if offset + size <= end:
                return offset, offset + size
            break
    raise ValueError("Invalid protobuf field length")


def entries(buf):
    """Map filenames to digest offsets in the canonical LineageOS 24 wire format.

    system/security/fsverity/fsverity_digests.proto encodes a map from paths
    to Digest { bytes digest = 1; string hash_alg = 2; }. Fail on new formats
    rather than silently dropping fields or changing any unrelated records.
    """
    result = {}
    offset = 0
    while offset < len(buf):
        start, offset = _field(buf, offset, len(buf), 10)
        path_start, path_end = _field(buf, start, offset, 10)
        name = bytes(buf[path_start:path_end]).decode("utf-8")
        if (not name.startswith("system/") or "\0" in name or name in result
                or any(part in ("", ".", "..") for part in name.split("/"))):
            raise ValueError(f"Unexpected or duplicate entry: {name!r}")
        value, end = _field(buf, path_end, offset, 18)
        pos, stop = _field(buf, value, end, 10)
        alg, limit = _field(buf, stop, end, 18)
        if end != offset or stop - pos != 32 or limit != end or buf[alg:limit] != b"sha256":
            raise ValueError(f"Unsupported Digest for {name}")
        result[name] = pos
    if FRAMEWORK not in result:
        raise ValueError(f"No {FRAMEWORK} entry")
    return result


def _staged(root, name):
    # A full GSI tree also contains relative symlinks to shared .vdex files.
    path = (root / name).resolve(strict=True)
    if not path.is_relative_to(root.resolve()):
        raise ValueError(f"Entry outside staging directory: {name}")
    return path


def update(buf, old_framework, new_framework, old_root=None, new_root=None):
    table = entries(buf)
    result = bytearray(buf)
    if (old_root is None) != (new_root is None):
        raise ValueError("Specify --old-root and --new-root together")
    if new_root is not None and not (old_root.is_dir() and new_root.is_dir()):
        raise ValueError("Missing staging directory")
    for name, pos in table.items():
        staged = new_root is not None and os.path.lexists(new_root / name)
        if name == FRAMEWORK:
            old, new = old_framework, new_framework
            if staged and digest(_staged(new_root, name)) != digest(new):
                raise ValueError(f"Conflicting staged {name}")
        elif staged:
            old, new = _staged(old_root, name), _staged(new_root, name)
        else:
            continue
        if digest(old) != buf[pos:pos + 32]:
            raise ValueError(f"Source digest mismatch: {name}")
        result[pos:pos + 32] = digest(new)
        if result[pos:pos + 32] != buf[pos:pos + 32]:
            print(f"Updated digest: {name}")
    return bytes(result)


def _run(*cmd):
    proc = subprocess.run(cmd, text=True, capture_output=True)
    if proc.returncode:
        raise ValueError(f"{Path(cmd[0]).name} failed: {proc.stderr.strip() or proc.stdout.strip()}")
    return proc.stdout


def _idsig(apk):
    return apk.with_name(apk.name + ".idsig")


def verified_asset(apk, signer, tools):
    """Verify APK, external v4 signature, pinned identity and package metadata."""
    if not _idsig(apk).is_file():
        raise ValueError(f"Missing {_idsig(apk)}")
    output = _run(tools / "apksigner", "verify", "--verbose", "--print-certs",
                  "--v4-signature-file", _idsig(apk), apk)
    certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)$", output, re.M)
    if [s.lower() for s in certs] != [signer.lower().replace(":", "")]:
        raise ValueError(f"Unexpected signing certificate: {apk}")
    for scheme in ("v3", "v4"):
        if not re.search(rf"^Verified using {scheme} scheme .*: true$", output, re.M):
            raise ValueError(f"Missing or invalid {scheme} signature: {apk}")
    badging = _run(tools / "aapt2", "dump", "badging", apk)
    if (f"name='{PACKAGE}' versionCode='37' versionName='17'" not in badging
            or "minSdkVersion:'37'" not in badging):
        raise ValueError(f"Expected Android 17 system BuildManifest: {apk}")
    with zipfile.ZipFile(apk) as archive:
        if archive.namelist().count(ASSET) != 1 or archive.getinfo(ASSET).file_size > 16 << 20:
            raise ValueError(f"Invalid {ASSET}: {apk}")
        return archive.read(ASSET)


def build(args, data, signer):
    # Match android_build_soong/filesystem/fsverity_metadata.go. Use an empty
    # manifest with a single asset, so no old APK code or signatures are reused.
    output = args.output
    if output.suffix != ".apk":
        raise ValueError("Expected output file ending in .apk")
    for path in (output, _idsig(output)):
        if path.exists() or path.is_symlink():
            raise ValueError(f"Use a fresh output path: {path}")
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent, prefix=".manifest-") as tmp:
        tmp = Path(tmp)
        (tmp / "assets").mkdir()
        (tmp / ASSET).write_bytes(data)
        manifest = tmp / "AndroidManifest.xml"
        manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
                            'package="com.android.security.fsverity_metadata" />\n', encoding="utf-8")
        apk = tmp / "BuildManifest.apk"
        _run(args.build_tools / "aapt2", "link", "-o", apk, "-A", tmp / "assets",
             "-I", args.new_framework, "--min-sdk-version", "37", "--version-code", "37",
             "--version-name", "17", "--manifest", manifest, "--rename-manifest-package", PACKAGE)
        _run(args.build_tools / "apksigner", "sign", "--in", apk, "--cert", args.cert,
             "--key", args.key, "--v4-signing-enabled", "true")
        if verified_asset(apk, signer, args.build_tools) != data:
            raise ValueError("Signed manifest failed content verification")
        # Publish only verified files, leaving the source pair untouched.
        os.link(_idsig(apk), _idsig(output))
        try:
            os.link(apk, output)
        except OSError:
            _idsig(output).unlink()
            raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("source", "old_framework", "new_framework", "output"):
        parser.add_argument(name, type=Path)
    parser.add_argument("--old-root", type=Path)
    parser.add_argument("--new-root", type=Path)
    parser.add_argument("--source-cert-sha256", default=GSI_SIGNER)
    parser.add_argument("--build-tools", type=Path, default=DEFAULT_TOOLS)
    parser.add_argument("--cert", type=Path, required=True, help="Build's default app X.509 PEM")
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument("--key", type=Path, help="Build's default app PKCS#8 key")
    action.add_argument("--verify", action="store_true", help="Check output and .idsig only")
    args = parser.parse_args()
    try:
        source = verified_asset(args.source, args.source_cert_sha256, args.build_tools)
        data = update(source, args.old_framework, args.new_framework, args.old_root, args.new_root)
        signer = hashlib.sha256(ssl.PEM_cert_to_DER_cert(args.cert.read_text("ascii"))).hexdigest()
        if args.verify:
            if verified_asset(args.output, signer, args.build_tools) != data:
                raise ValueError("Output manifest differs from expected contents")
        else:
            build(args, data, signer)
        print(f"Verified manifest ({len(entries(data))} entries), APK v3 and v4 signatures: {args.output}")
    except (ValueError, OSError, zipfile.BadZipFile) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
