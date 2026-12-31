"""Read-only inventory of APK signing certificates in an Android ext4 image."""
import argparse
import json
import os
from pathlib import Path
import re
import stat
import subprocess
import tempfile

TOOLS = Path(__file__).resolve().parent


def _debugfs(image, *args, **kwargs):
    # debugfs may return success on a failed command. Check diagnostics as well.
    result = subprocess.run(["debugfs", *args, image], stderr=subprocess.PIPE,
                            check=True, env={**os.environ, "LC_ALL": "C"}, **kwargs)
    errors = result.stderr.decode(errors="replace").splitlines()
    if errors and errors[0].startswith("debugfs "):
        errors.pop(0)
    if errors:
        raise ValueError(f"{image}: {' '.join(errors)}")
    return result.stdout


def _apks(image):
    # Use inode numbers in every command. Don't follow symlinks or open archives.
    pending, visited = {2: ""}, set()
    while pending:
        directories, pending = pending, {}
        commands = "".join(f"ls -p <{ino}>\n" for ino in directories)
        data = _debugfs(image, "-f", "-", input=commands.encode(), stdout=subprocess.PIPE)
        current = None
        for line in data.decode().splitlines():
            if not line:
                continue
            command = re.fullmatch(r"debugfs: ls -p <([0-9]+)>", line)
            if command:
                ino = int(command[1])
                current = directories.pop(ino)
                visited.add(ino)
                continue
            fields = line.split("/")
            if current is None or len(fields) != 8 or fields[0] or fields[-1]:
                raise ValueError(f"{image}: unexpected debugfs output {line!r}")
            ino, name = int(fields[1]), fields[5]
            if not ino or name in ("", ".", ".."):
                continue
            path = f"{current}/{name}"
            mode = int(fields[2], 8)
            if stat.S_ISDIR(mode):
                if ino in pending or ino in visited or ino in directories:
                    raise ValueError(f"{image}: repeated directory inode {ino} at {path}")
                pending[ino] = path
            elif stat.S_ISREG(mode) and name.lower().endswith(".apk"):
                yield path, ino, int(fields[6])
        if directories:
            raise ValueError(f"{image}: missing directory listings {directories}")


def inventory(image: Path) -> dict[str, str]:
    """Return absolute paths to SHA-256 signer digests, failing on invalid APKs."""
    image = Path(image).resolve(strict=True)
    if not image.is_file():
        raise ValueError(f"Expected a regular ext4 file: {image}")
    files = sorted(_apks(image))
    result = {}
    if not files:
        return result
    build_tools = Path(os.environ.get("VOS_BUILD_TOOLS", TOOLS.parent / ".build/android-15"))
    jar = (build_tools / "lib/apksigner.jar").resolve(strict=True)
    # One JVM, one scratch APK. Wait for verification before reusing that file.
    with tempfile.TemporaryDirectory(prefix="vos-inventory-") as directory:
        apk = Path(directory) / "current.apk"
        cmd = ["java", "-cp", jar, TOOLS / "VosInventory.java", apk]
        with subprocess.Popen(cmd, stdin=subprocess.PIPE, stdout=subprocess.PIPE, text=True) as proc:
            for path, ino, size in files:
                with apk.open("wb") as stream:
                    _debugfs(image, "-R", f"cat <{ino}>", stdout=stream)
                if apk.stat().st_size != size or path in result:
                    raise ValueError(f"{image}: truncated or duplicate APK {path}")
                proc.stdin.write("verify\n")
                proc.stdin.flush()
                digest = proc.stdout.readline().strip()
                if not re.fullmatch("[a-f0-9]{64}", digest):
                    raise ValueError(f"{image}: APK verification failed for {path}: {digest}")
                result[path] = digest
            proc.stdin.close()
            if proc.wait():
                raise RuntimeError(f"ApkVerifier failed for {image}")
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Сертификаты проверенных APK в образе ext4.")
    parser.add_argument("image", type=Path)
    parser.add_argument("--platform", nargs="?", const="auto", metavar="SHA256",
                        help="Отобрать APK с сертификатом framework-res.apk. Для раздела "
                             "без framework-res.apk укажите SHA-256 сертификата основной системы.")
    args = parser.parse_args()
    entries = inventory(args.image)
    if args.platform:
        digest = args.platform.lower()
        if digest == "auto":
            digest = entries.get("/system/framework/framework-res.apk")
            if not digest:
                parser.error("В разделе нет framework-res.apk. Укажите --platform SHA256.")
        if not re.fullmatch("[a-f0-9]{64}", digest):
            parser.error("Ожидается SHA-256 сертификата в виде 64 шестнадцатеричных цифр.")
        entries = {path: signer for path, signer in entries.items() if signer == digest}
    print(json.dumps(entries, indent=2, ensure_ascii=False))
