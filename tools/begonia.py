#!/usr/bin/env python3
"""Unpack and reassemble the full, non-A/B vOS OTA for Redmi Note 8 Pro.

Base: https://squadri.me/devices/begonia-lineageos/ (Global and EU only)
Usage: python tools/begonia.py unpack
       [modify system.img, regenerate the AVB footer and create vos-vbmeta.img]
       python tools/begonia.py pack
The unpacked vendor.img is provided for inspection only. When packaging, the
vendor transfer is copied verbatim from the original hardware archive.
The output is unsigned. This tool performs no device operations.
"""
import argparse
import binascii
import hashlib
import re
import shutil
import subprocess
import tempfile
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / "base/begonia/lineage-23.2-20260328-UNOFFICIAL-begonia.zip"
WORK = ROOT / "work/begonia"
IMAGE = WORK / "system.img"
VBMETA = WORK / "vos-vbmeta.img"
OUTPUT = WORK / "unsigned.zip"
# Pinned locally after verifying SourceForge's published SHA-1 and MD5.
SHA256 = "15c33abc317f543391469d636feb42ed6539761a1b651e6a4390fd784e7193ca"
BLOCK = 4096
COUNT = 917504
VENDOR_COUNT = 393216
CHUNK = 1024
ANDROID = "META-INF/com/google/android/"
SCRIPT = ANDROID + "updater-script"
META = "META-INF/com/android/metadata"
KEEP = (
    ANDROID + "update-binary", "boot.img", "dtbo.img",
    "vendor.transfer.list", "vendor.new.dat.br", "vendor.patch.dat",
)


def check(condition, message):
    if not condition:
        raise ValueError(message)


def parse_plan(data, count):
    """Accept only full v4 block transfers covering the partition exactly once."""
    lines = data.decode("ascii").strip().splitlines()
    check(lines[0] == "4" and lines[2:4] == ["0", "0"], "Expected v4 without stash")
    operations = []
    written = 0
    for line in lines[4:]:
        cmd, ranges = line.split()
        check(cmd in {"new", "zero", "erase"}, "Incremental operation unsupported")
        n, *ends = map(int, ranges.split(","))
        check(n == len(ends) and n > 0 and n % 2 == 0, "Invalid range list")
        for start, end in zip(ends[::2], ends[1::2]):
            check(0 <= start < end <= count, "Out-of-bounds transfer")
            operations.append((start, end, cmd))
            if cmd != "erase":
                written += end - start
    check(written == int(lines[1]), "Invalid transfer count")
    position = 0
    for start, end, _ in sorted(operations):
        check(start == position, "Gap or overlap in full image")
        position = end
    check(position == count, "Unexpected partition length")
    return operations


def replay(archive, tmp, target, verify=False, partition="system"):
    """Decode the actual ZIP data, either creating or comparing the raw image."""
    count = {"system": COUNT, "vendor": VENDOR_COUNT}[partition]
    ops = parse_plan(archive.read(f"{partition}.transfer.list"), count)
    check(archive.getinfo(f"{partition}.patch.dat").file_size == 0, "Unexpected patches")
    packed = tmp / "readback.br"
    with archive.open(f"{partition}.new.dat.br") as src, packed.open("wb") as dst:
        shutil.copyfileobj(src, dst, BLOCK * CHUNK)
    with target.open("rb" if verify else "wb") as img, subprocess.Popen(
            ["brotli", "-dc", str(packed)], stdout=subprocess.PIPE) as br:
        if not verify:
            img.truncate(count * BLOCK)
        for start, end, cmd in ops:
            if not verify and cmd != "new":
                continue  # Fresh sparse file reads as zeros, including erased areas.
            img.seek(start * BLOCK)
            for block in range(start, end, CHUNK):
                length = min(CHUNK, end - block) * BLOCK
                chunk = br.stdout.read(length) if cmd == "new" else bytes(length)
                check(len(chunk) == length, f"Truncated {partition} payload")
                if verify:
                    check(img.read(length) == chunk, f"{partition} mismatch at block {block}")
                else:
                    img.write(chunk)
        check(not br.stdout.read(1) and br.wait() == 0, "Invalid Brotli stream")
    packed.unlink()


def make_plan(image, packed):
    """Write all system blocks, including explicit zeros for previously used space."""
    check(image.stat().st_size == COUNT * BLOCK, "Incorrect begonia system size")
    lines = ["4", str(COUNT), "0", "0"]
    zeros = []
    empty = bytes(BLOCK)
    with image.open("rb") as img, packed.open("wb") as dst, subprocess.Popen(
            ["brotli", "-4c"], stdin=subprocess.PIPE, stdout=dst) as br:
        for start in range(0, COUNT, CHUNK):
            end = min(start + CHUNK, COUNT)
            data = img.read((end - start) * BLOCK)
            check(len(data) == (end - start) * BLOCK, "Truncated system image")
            # Keep each write within the standard 1024-block OTA transfer limit.
            first = start
            zero = data[:BLOCK] == empty
            for index in range(start + 1, end + 1):
                offset = (index - start) * BLOCK
                if index == end or (data[offset:offset + BLOCK] == empty) != zero:
                    if zero:
                        zeros.append(f"zero 2,{first},{index}")
                    else:
                        lines.append(f"new 2,{first},{index}")
                        br.stdin.write(data[(first - start) * BLOCK:offset])
                    first, zero = index, not zero
        br.stdin.close()
        check(br.wait() == 0, "Brotli compression failed")
    return ("\n".join(lines + zeros) + "\n").encode("ascii")


def installer(base):
    """Limit writes to OS partitions. Do not copy previous addon.d software."""
    script = base.read(SCRIPT).decode("ascii")
    device = script.splitlines()[0]
    check(device.startswith('assert(getprop("ro.product.device") == "begonia"'),
          "Unexpected target device")
    start = script.index('ui_print("Patching system image')
    stop = script.index('ifelse(getprop("ro.boot.hwc")')
    body = [line for line in script[start:stop].splitlines()
            if not line.startswith('run_program("/tmp/install/bin/backuptool.sh"')]
    # Upstream ignores the result of these three writes. Stop on any failure.
    for i, line in enumerate(body):
        if line.startswith("package_extract_file("):
            name = line.split('"')[1]
            body[i] = line.removesuffix(";") + f' || abort("Failed to write {name}");'
    result = "\n".join([
        device,
        'assert((getprop("ro.boot.hwc") != "India" && getprop("ro.boot.hwc") != "IN" &&',
        '  getprop("ro.product.device") != "begoniain" && getprop("ro.build.product") != "begoniain") ||',
        '  abort("vOS requires Redmi Note 8 Pro begonia Global or EU."));',
        'ui_print("vOS / begonia / Global and EU only");',
        'ui_print("Firmware and recovery will not be replaced.");',
        *body, "set_progress(1.000000);", "",
    ])
    for forbidden in ("preloader", "/dev/block/sd", "lk.img", "recovery.img", "twrp.img",
                      "run_program(", "backuptool", "package_extract_dir("):
        check(forbidden not in result, "Unexpected firmware or backup operation")
    check(result.count("block_image_update(") == 2, "Unexpected partition operations")
    check(result.count("package_extract_file(") == 5, "Unexpected extraction operations")
    base_path = "/dev/block/platform/bootdevice/by-name/"
    check(re.findall(r'"(/dev/[^"]+)"', result) == [
        base_path + "system", base_path + "vendor", base_path + "boot",
        "/dev/block/by-name/vbmeta", "/dev/block/by-name/dtbo",
    ], "Unexpected block device path")
    return result.encode("ascii")


def check_image(target, count):
    check(target.stat().st_size == count * BLOCK, "Partition size mismatch")
    with target.open("rb") as img:
        img.seek(1024 + 56)
        check(img.read(2) == b"\x53\xef", f"Expected ext4 image {target}")
        img.seek(-64, 2)
        check(img.read(4) == b"AVBf", f"Expected AVB footer on {target}")


def pack(base, tmp):
    check_image(IMAGE, COUNT)
    vbmeta = VBMETA.read_bytes()
    check(len(vbmeta) == 4096 and vbmeta.startswith(b"AVB0"), "Invalid vOS vbmeta")
    script = installer(base)
    data = tmp / "system.new.dat.br"
    transfers = make_plan(IMAGE, data)
    parsed = parse_plan(transfers, COUNT)
    check(any(cmd == "zero" for _, _, cmd in parsed), "Missing zero writes")
    unsigned = tmp / OUTPUT.name
    with zipfile.ZipFile(unsigned, "w") as out:
        # Source byte offsets, protobuf and certificates no longer describe this ZIP.
        out.writestr(META, b"ota-required-cache=0\nota-type=BLOCK\npre-device=begonia\n")
        out.writestr(SCRIPT, script)
        out.writestr("vbmeta.img", vbmeta)
        out.writestr("system.transfer.list", transfers)
        out.writestr("system.patch.dat", b"")
        out.write(data, "system.new.dat.br", compress_type=zipfile.ZIP_STORED)
        for name in KEEP:
            info = zipfile.ZipInfo(name)
            info.compress_type = base.getinfo(name).compress_type
            info.external_attr = base.getinfo(name).external_attr
            with base.open(name) as src, out.open(info, "w") as dst:
                shutil.copyfileobj(src, dst, BLOCK * CHUNK)
    data.unlink()
    with zipfile.ZipFile(unsigned) as ota:
        check(ota.getinfo("vbmeta.img").CRC == binascii.crc32(vbmeta)
              and ota.read("vbmeta.img") == vbmeta, "Incorrect vbmeta.img in archive")
        for name in KEEP:
            check(ota.getinfo(name).CRC == base.getinfo(name).CRC, f"{name} changed")
        check(ota.testzip() is None, "ZIP CRC check failed")
        replay(ota, tmp, IMAGE, verify=True)
    unsigned.replace(OUTPUT)
    print(f"Verified full system transfer and ZIP CRCs: {OUTPUT}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("unpack", "pack"))
    args = parser.parse_args()
    WORK.mkdir(exist_ok=True, parents=True)
    with BASE.open("rb") as src:
        check(hashlib.file_digest(src, "sha256").hexdigest() == SHA256, "Wrong LineageOS archive")
    with zipfile.ZipFile(BASE) as base, tempfile.TemporaryDirectory(dir=WORK) as tmpdir:
        tmp = Path(tmpdir)
        if args.action == "unpack":
            for name, count in (("system", COUNT), ("vendor", VENDOR_COUNT)):
                target = tmp / f"{name}.img"
                replay(base, tmp, target, partition=name)
                check_image(target, count)
            for name in ("system", "vendor"):
                image = WORK / f"{name}.img"
                (tmp / image.name).replace(image)
                print(f"Unpacked {image}")
        else:
            pack(base, tmp)


if __name__ == "__main__":
    main()
