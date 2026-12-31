"""Reissue the three APK-bearing platform modules in the pinned Android 17 bases.

Input bytes are read-only. Work on disposable files and return a normal, uncompressed
APEX only after checking its container, AVB hashtree and embedded APKs. This is for
a coherent new system build, not an update to an already installed APEX.
"""
from pathlib import Path
import hashlib
import os
import re
import struct
import subprocess
import tempfile
import zipfile

TOOLS = Path(os.environ.get("VOS_BUILD_TOOLS", Path(__file__).resolve().parents[1] / ".build/android-15")).resolve()

# Bind each original (C)APEX to the platform signer in its known base. An embedded
# key alone proves internal consistency, not the identity of the input release.
INPUTS = {
    "94a91c56a9741f705904855f4421298da9bee902c23d08f46fea3a668bfc7733": {
        "com.android.devicelock": "617a4a68679a7c42c2b518daef03cd5fb023638a50f10090c0de7262a66da908",
        "com.android.ondevicepersonalization": "b2ce564a4591583512db1bf2b7be94a3596c002aa6e78ad27c964c42014d09b7",
        "com.android.permission": "5a8802492ef15e8842d838a3ac272d02ba4b3e23b928db813b9344813c20ce44",
    },
    "59988fff31e2f85fbaddc5b37704be97d1c5b7db72a4fb2ed5f07b58ccf20ccf": {
        "com.android.devicelock": "9056f19016369a26bd2cdc0cd28d2203a7fd92bfe6cbd97656abaa6d51e1833f",
        "com.android.ondevicepersonalization": "30eea53baa6b567257f411b383f24225e6d15dd0f98960dd580bc3370509cfb1",
        "com.android.permission": "24ff1503ed5b928e98ef9bcd0123469a47903a90e0b490e0fd24933bc1485da1",
    },
}
TARGETS = {
    "com.android.devicelock": "DeviceLockController",
    "com.android.ondevicepersonalization": "OnDevicePersonalization",
    "com.android.permission": "PermissionController",
}
JAR_SIGNATURE = re.compile(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC))", re.I)


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def run(*args, cwd=None, stdin=None, codes=(0,)):
    result = subprocess.run(list(map(str, args)), cwd=cwd, input=stdin, capture_output=True,
                            env={**os.environ, "LC_ALL": "C"})
    error = result.stderr.decode(errors="replace")
    if result.returncode not in codes:
        raise RuntimeError(f"{args[0]} failed ({result.returncode}): {error}\n"
                           + result.stdout[-1200:].decode(errors="replace"))
    # debugfs also returns zero for many I/O and parser failures.
    if args[0] == "debugfs" and error.splitlines()[1:]:
        raise RuntimeError(error)
    return result.stdout


def verify_apk(path):
    report = run(TOOLS / "apksigner", "verify", "--verbose", "--print-certs", path).decode()
    names = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", report, re.M)
    require(len(names) == 1, f"Unexpected signer count for {path.name}")
    return names[0]


def entries(path):
    """Match uncompressed contents, not ZIP metadata or the old JAR signature."""
    with zipfile.ZipFile(path) as z:
        require(len(set(z.namelist())) == len(z.namelist()), "Duplicate ZIP entries")
        return {name: digest(z.read(name)) for name in z.namelist()
                if not JAR_SIGNATURE.fullmatch(name)}


def sign(source, result, stem, keys, alignment):
    cert = keys / (stem + ".x509.pem")
    fingerprint = digest(run("openssl", "x509", "-in", cert, "-outform", "DER"))
    aligned = result.with_suffix(".aligned")
    run(TOOLS / "zipalign", "-P", 16, alignment, source, aligned)
    run(TOOLS / "apksigner", "sign", "--key", keys / (stem + ".pk8"), "--cert", cert,
        "--v3-signing-enabled", "true", "--verity-enabled", "true",
        "--alignment-preserved", "true", "--align-file-size",
        "--out", result, aligned)
    aligned.unlink()
    run(TOOLS / "zipalign", "-c", "-P", 16, alignment, result)
    require(verify_apk(result) == fingerprint, f"Wrong new signer for {stem}")
    require(entries(result) == entries(source), f"Unsigned contents changed in {stem}")
    return fingerprint


def verify_payload(image, public_key, module):
    exported = image.parent / "embedded.avbpubkey"
    info = run("avbtool", "info_image", "--image", image, "--output_pubkey", exported).decode()
    require(exported.read_bytes() == public_key, "apex_pubkey differs from vbmeta")
    require(re.search(r"^Algorithm:\s+SHA256_RSA4096$", info, re.M)
            and re.findall(r"^ *Flags:\s+(\d+)$", info, re.M) == ["0", "0"]
            and f"Prop: apex.key -> '{module}'" in info, "Unexpected APEX AVB policy")
    run("avbtool", "verify_image", "--image", image)
    root = re.search(r"Root Digest:\s*([0-9a-f]{64})\b", info)
    require(root is not None, "Missing AVB hashtree")
    return root[1].encode()


def unpack(data, module, directory):
    outer = directory / "input.zip"
    outer.write_bytes(data)
    original = directory / "original.apex"
    container_cert = verify_apk(outer)
    compressed_manifest = None
    with zipfile.ZipFile(outer) as z:
        pub = z.read("apex_pubkey")
        if "original_apex" in z.namelist():
            compressed_manifest = z.read("apex_manifest.pb")
            original.write_bytes(z.read("original_apex"))
            require(verify_apk(original) == container_cert, "CAPEX/APEX signer mismatch")
        else:
            original = outer
    image = directory / "payload.img"
    with zipfile.ZipFile(original) as z:
        require(pub == z.read("apex_pubkey"), "CAPEX/APEX key mismatch")
        image.write_bytes(z.read("apex_payload.img"))
        root = verify_payload(image, pub, module)
        manifest = z.read("apex_manifest.pb")
        if compressed_manifest is not None:
            # CompressedApexMetadata.originalApexDigest in these two pinned CAPEX builds.
            require(compressed_manifest == manifest + b"\x62\x42\x0a\x40" + root,
                    "CAPEX manifest or original digest mismatch")
        run("e2fsck", "-fn", image)
        require(run("debugfs", "-R", "cat /apex_manifest.pb", image) == manifest,
                "Internal manifest mismatch")
    return original, image, pub, container_cert


def inventory(image):
    """Record ownership, mode, xattrs and file hashes for the complete ext4 tree."""
    state = {}

    def visit(path):
        for row in run("debugfs", "-R", "ls -p " + path, image).decode().splitlines():
            if not row:
                continue
            _, inode, mode, uid, gid, name, size, _ = row.split("/")
            if inode == "0" or name in (".", ".."):
                continue
            require(re.fullmatch(r"[a-zA-Z0-9@.+_=-]+", name), "Unexpected payload name")
            child = path.rstrip("/") + "/" + name
            attrs = run("debugfs", "-R", "ea_list " + child, image)
            if mode.startswith("040"):
                visit(child)
                content = None
            else:
                require(mode.startswith("100"), f"Unexpected inode type for {child}")
                blob = run("debugfs", "-R", "cat " + child, image)
                require(len(blob) == int(size), f"Short read of {child}")
                content = digest(blob)
            state[child] = (mode, uid, gid, attrs, content)

    visit("/")
    state["/"] = (run("debugfs", "-R", "ls -p /", image).splitlines()[0],
                  run("debugfs", "-R", "ea_list /", image))
    return state


def update_apk(image, module, expected, keys):
    directory = image.parent
    before = inventory(image)
    target = TARGETS[module]
    path = f"/priv-app/{target}@CP2A.260605.016/{target}.apk"
    source, signed = directory / "original.apk", directory / "signed.apk"
    for entry in before:
        if entry.endswith(".apk"):
            check = source if entry == path else directory / "sibling.apk"
            check.write_bytes(run("debugfs", "-R", "cat " + entry, image))
            require((verify_apk(check) == expected) == (entry == path),
                    f"Unexpected platform signer mapping for {entry}")
    require(source.exists(), f"Missing {target}")
    new = sign(source, signed, "platform", keys, 4)
    require(new != expected, "Expected a new vOS platform certificate")
    mode, uid, gid, attrs, _ = before[path]
    run("debugfs", "-R", f"ea_get -f label {path} security.selinux", image, cwd=directory)
    require((directory / "label").stat().st_size > 0, "Missing SELinux label")
    # PermissionController uses deduplicated extents. Grow the scratch filesystem
    # before unsharing them, so removing one file never frees another file's data.
    run("avbtool", "erase_footer", "--image", image)
    blocks = image.stat().st_size // 4096
    run("resize2fs", "-f", image, blocks + 128)
    run("e2fsck", "-fy", "-E", "unshare_blocks", image, codes=(0, 1))
    commands = [
        f"rm {path}", f"write signed.apk {path}",
        f"set_inode_field {path} mode 0{mode}",
        f"set_inode_field {path} uid {uid}", f"set_inode_field {path} gid {gid}",
        f"ea_set -f label {path} security.selinux",
    ]
    run("debugfs", "-w", "-f", "-", image, cwd=directory,
        stdin=("\n".join(commands) + "\n").encode())
    run("e2fsck", "-fn", image)
    free = int(re.search(rb"Free blocks:\s+(\d+)", run("debugfs", "-R", "stats", image))[1])
    run("resize2fs", image, max(blocks, blocks + 128 - free + 8))
    run("e2fsck", "-fn", image)
    before[path] = (mode, uid, gid, attrs, digest(signed.read_bytes()))
    require(inventory(image) == before, "Payload content, mode, owner or xattr mismatch")
    return new


def pack(original, image, module, keys, old_pub, old_cert, platform):
    avb_key = keys / (module + ".avb.pem")
    avb_pub = image.parent / "new.avbpubkey"
    run("avbtool", "extract_public_key", "--key", avb_key, "--output", avb_pub)
    pub = avb_pub.read_bytes()
    require(pub != old_pub, "Expected a new APEX AVB key")
    # All six pinned originals use dm-verity SHA256, 4K blocks, no FEC,
    # rollback index 0 and apex.key as their sole AVB property.
    run("avbtool", "add_hashtree_footer", "--image", image, "--key", avb_key,
        "--algorithm", "SHA256_RSA4096", "--hash_algorithm", "sha256", "--block_size", 4096,
        "--do_not_generate_fec", "--prop", "apex.key:" + module)
    verify_payload(image, pub, module)
    unsigned, result = image.parent / "unsigned.apex", image.parent / "signed.apex"
    with zipfile.ZipFile(original) as src, zipfile.ZipFile(unsigned, "w") as out:
        for entry in src.infolist():
            name = entry.filename
            if JAR_SIGNATURE.fullmatch(name):
                continue
            if name == "apex_payload.img":
                out.write(image, name, compress_type=zipfile.ZIP_STORED)
            else:
                out.writestr(name, pub if name == "apex_pubkey" else src.read(entry),
                             compress_type=entry.compress_type)
    signer = sign(unsigned, result, module, keys, 4096)
    require(signer not in (platform, old_cert), "Expected a distinct new container certificate")
    # Verify the actual local ZIP data offset, not just the central directory.
    with zipfile.ZipFile(result) as z, result.open("rb") as f:
        entry = z.getinfo("apex_payload.img")
        f.seek(entry.header_offset + 26)
        offset = entry.header_offset + 30 + sum(struct.unpack("<HH", f.read(4)))
        require(entry.compress_type == zipfile.ZIP_STORED and offset % 4096 == 0,
                "Unaligned or compressed apex_payload.img")
        require(z.read("apex_pubkey") == pub and z.read(entry) == image.read_bytes(),
                "Signed APEX differs from validated payload")
    return result.read_bytes()


def build(data: bytes, module: str, expected: str, keys: Path, tmp: Path) -> bytes:
    """Issue a fresh module for the selected base, without changing input files."""
    require(digest(data) == INPUTS.get(expected, {}).get(module), "Unknown base or APEX digest")
    keys = keys.resolve(strict=True)
    with tempfile.TemporaryDirectory(prefix="vos-apex-", dir=tmp) as scratch:
        original, image, pub, cert = unpack(data, module, Path(scratch).resolve())
        platform = update_apk(image, module, expected, keys)
        return pack(original, image, module, keys, pub, cert, platform)
