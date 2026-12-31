#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Generate or check a LineageOS 24 Soong .fsv_meta for a regular file.

The partition's separately signed BuildManifest.apk binds file paths to the
SHA-256 digests of these descriptors. This command only handles the sidecar.
See android_build/tools/releasetools/fsverity_metadata_generator.py and
android_build_soong/filesystem/fsverity_metadata.go on lineage-24.0.
"""
import argparse
import hashlib
import io
import os
from pathlib import Path
import struct
import tempfile


BLOCK = 4096
DIGEST = hashlib.sha256().digest_size
# struct fsverity_descriptor from linux/fsverity.h, unsigned, without salt.
DESCRIPTOR = struct.Struct("<BBBBIQ64s32x144x")
HEADER = struct.Struct("<I256sII")


def _hash_blocks(stream):
    hashes = bytearray()
    for block in iter(lambda: stream.read(BLOCK), b""):
        hashes.extend(hashlib.sha256(block.ljust(BLOCK, b"\0")).digest())
    return hashes


def metadata(source):
    """Return Android's v1 container, with the highest tree level first."""
    source = Path(source)
    if source.is_symlink() or not source.is_file():
        raise ValueError(f"Expected a regular file: {source}")
    with source.open("rb") as stream:
        before = os.fstat(stream.fileno())
        level = _hash_blocks(stream)
        after = os.fstat(stream.fileno())
        if (before.st_size != stream.tell() or before.st_size != after.st_size
                or before.st_mtime_ns != after.st_mtime_ns):
            raise ValueError(f"File changed while reading: {source}")
    tree = []
    while len(level) > DIGEST:
        level.extend(bytes(-len(level) % BLOCK))
        tree.append(level)
        level = _hash_blocks(io.BytesIO(level))
    # Empty files have an all-zero root. A single block is its own leaf.
    descriptor = DESCRIPTOR.pack(1, 1, 12, 0, 0, before.st_size, bytes(level))
    header = HEADER.pack(1, descriptor, 0, 0)
    # The AOSP generator seeks to 4096 before writing the tree. For a zero-
    # length tree this does not extend the output beyond the 268-byte header.
    if not tree:
        return header
    return header.ljust(BLOCK, b"\0") + b"".join(reversed(tree))


def digest(source):
    """File digest used by the FSVerityDigests protobuf in BuildManifest.apk."""
    return hashlib.sha256(metadata(source)[4:260]).digest()


def generate(source, output, *, verify=False):
    output = Path(output)
    data = metadata(source)
    if verify:
        with output.open("rb") as stream:
            if stream.read(len(data) + 1) != data:
                raise ValueError(f"Metadata mismatch: {output}")
    else:
        if output.is_symlink() or (output.exists() and output.samefile(source)):
            raise ValueError(f"Unsafe destination: {output}")
        if output.exists():
            with output.open("rb") as stream:
                previous = stream.read(HEADER.size)
            if previous:
                if len(previous) != HEADER.size:
                    raise ValueError(f"Truncated destination: {output}")
                version, desc, signature, length = HEADER.unpack(previous)
                if version != 1 or desc[:8] != data[4:12] or signature or length:
                    raise ValueError(f"Refusing to overwrite signed or unknown metadata: {output}")
        with tempfile.NamedTemporaryFile(dir=output.parent, delete=False) as temp:
            try:
                temp.write(data)
                temp.close()
                os.replace(temp.name, output)
            finally:
                Path(temp.name).unlink(missing_ok=True)
    return hashlib.sha256(data[4:260]).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--verify", action="store_true", help="compare only, without writing")
    args = parser.parse_args()
    try:
        result = generate(args.input, args.output, verify=args.verify)
    except (OSError, ValueError) as error:
        parser.exit(1, f"{error}\n")
    print(f"sha256:{result}  {args.input}")


if __name__ == "__main__":
    main()
