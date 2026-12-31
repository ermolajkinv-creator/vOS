#!/usr/bin/env bash
# Build the vOS clock components inside an existing LineageOS 24.0 checkout.
set -euo pipefail

usage() {
    cat <<'HELP'
Сборка SystemUI с часами vOS и vOSStudio для LineageOS 24.0 (Android 17).

Из корня подготовленного дерева Android выполните одну из команд
  bash vendor/vos/tools/build-systemui.sh rosemary
  bash vendor/vos/tools/build-systemui.sh gsi

  rosemary, maltose, lineage_rosemary     → lineage_rosemary-cp2a-userdebug
  gsi, begonia, lineage_arm64_bvN4        → lineage_arm64_bvN4-cp2a-userdebug

Нужны исходники выбранного продукта, vendor/vos, подключённый lineage/vos.mk
и уже применённый lineage/systemui-clock.patch. Скрипт не применяет патч.
Число параллельных задач можно задать переменной VOS_JOBS, например VOS_JOBS=4.

Результаты в $ANDROID_PRODUCT_OUT/vos-clock/ включают SystemUI.apk,
vOSStudio.apk, framework-res.apk для проверки сертификата, build.txt и SHA256SUMS.
Для проверки существующих APK в дереве PRODUCT_OUT без сборки и записи файлов
  bash vendor/vos/tools/build-systemui.sh --verify-only gsi out/target/product/generic_arm64
Укажите VOS_BUILD_TOOLS с каталогом aapt2 и apksigner, если их нет в PATH.
--verify-only проверяет APK. Архитектуру и продукт проверяет только сборка.

Скрипт не создаёт образы и не устанавливает APK. Совпадение подписей внутри
своей сборки не подтверждает совместимость с отдельно выпущенной прошивкой.
HELP
}

die() { printf 'Ошибка: %s\n' "$*" >&2; exit 1; }

case ${1:-} in
    --help|-h) usage; exit 0 ;;
    --verify-only) verify_only=1; shift ;;
    *) verify_only=0 ;;
esac
[[ $# == $((1 + verify_only)) ]] || { usage >&2; exit 2; }
case $1 in
    rosemary|maltose|lineage_rosemary) vos_product=lineage_rosemary ;;
    gsi|begonia|lineage_arm64_bvN4) vos_product=lineage_arm64_bvN4 ;;
    *) die "Неизвестная цель $1. Допустимы rosemary и gsi, подробности в --help." ;;
esac
vos_combo=$vos_product-cp2a-userdebug

if ((verify_only)); then
    vos_out=$2
else
    [[ -f build/envsetup.sh && -s vendor/vos/Android.bp && -s vendor/vos/lineage/vos.mk ]] ||
        die 'Запустите из корня LineageOS с vOS в vendor/vos.'
    git -C frameworks/base apply --reverse --check "$PWD/vendor/vos/lineage/systemui-clock.patch" ||
        die 'Не удалось подтвердить применённый патч SystemUI. См. vendor/vos/BUILD.md.'
    vos_jobs=()
    if [[ -n ${VOS_JOBS:-} ]]; then
        [[ $VOS_JOBS =~ ^[1-9][0-9]*$ ]] || die 'VOS_JOBS должно быть положительным целым числом.'
        vos_jobs=("-j$VOS_JOBS")
    fi

    # envsetup reads unset variables and checks nonzero exit codes explicitly.
    set +eu
    set +o pipefail
    unset USE_LEFTOVERS
    source build/envsetup.sh || die 'Не удалось загрузить build/envsetup.sh.'
    unset TARGET_PRODUCT TARGET_RELEASE TARGET_BUILD_VARIANT ANDROID_PRODUCT_OUT
    ROOMSERVICE_DRYRUN=true lunch "$vos_combo" || die "Ошибка lunch для $vos_combo."
    set -euo pipefail
    [[ ${TARGET_PRODUCT:-}-${TARGET_RELEASE:-}-${TARGET_BUILD_VARIANT:-} == "$vos_combo" ]] ||
        die "lunch не выбрал $vos_combo."
    [[ $(get_build_var TARGET_ARCH) == arm64 ]] || die 'Целевая архитектура должна быть arm64.'
    [[ $(get_build_var PLATFORM_SDK_VERSION) == 37 && $(get_build_var LINEAGE_VERSION) == 24.0-* ]] ||
        die 'Ожидается LineageOS 24.0 на базе Android 17 (SDK 37).'
    vos_out=${ANDROID_PRODUCT_OUT:?lunch не определил ANDROID_PRODUCT_OUT}
    m "${vos_jobs[@]}" SystemUI vOSStudio framework-res aapt2 apksigner
fi

[[ -d $vos_out ]] || die "Нет каталога PRODUCT_OUT $vos_out."
if [[ -n ${VOS_BUILD_TOOLS:-} ]]; then
    PATH=$VOS_BUILD_TOOLS:$PATH
elif [[ -d .build/android-15 && $verify_only == 1 ]]; then
    PATH=$PWD/.build/android-15:$PATH
fi
for tool in python3 aapt2 apksigner; do
    command -v "$tool" >/dev/null || die "Не найдена команда $tool."
done

python3 - "$vos_out" "$vos_combo" "$verify_only" <<'PY'
import hashlib
from pathlib import Path
import re
import shutil
import subprocess
import sys

out = Path(sys.argv[1]).resolve()
combo, verify_only = sys.argv[2], int(sys.argv[3])


def fail(message):
    sys.exit(f"Ошибка: {message}")


def installed(partition, module):
    suffix = Path(partition, "priv-app", module, module + ".apk")
    paths = {p.resolve() for p in (out / suffix, out / "system" / suffix) if p.is_file()}
    if len(paths) != 1:
        fail(f"ожидался один установленный {suffix} в {out} или {out}/system")
    return paths.pop()


def output(*args):
    try:
        return subprocess.check_output(args, text=True)
    except subprocess.CalledProcessError:
        fail(f"{args[0]} не смог проверить {args[-1]}")


def manifest(apk, package):
    # Read aapt2's element nesting. Metadata on a service/activity is not app metadata.
    dump = output("aapt2", "dump", "xmltree", "--file", "AndroidManifest.xml", apk)
    stack, nodes = [], []
    for line in dump.splitlines():
        element = re.match(r"^( *)E: (\S+)", line)
        if element:
            depth = len(element[1])
            while stack and stack[-1][0] >= depth:
                stack.pop()
            stack.append((depth, element[2]))
            attrs = {}
            nodes.append((tuple(tag for _, tag in stack), attrs))
        else:
            attr = re.match(r'^\s*A: (?:http://schemas.android.com/apk/res/android:|android:)?'
                            r'(\w+)(?:\(0x[0-9a-fA-F]+\))?=("[^"]*"|\S+)', line)
            if attr and stack:
                attrs[attr[1]] = attr[2]
    if not nodes or nodes[0][0] != ("manifest",) or nodes[0][1].get("package") != f'"{package}"':
        fail(f"неверное имя пакета в {apk}, ожидается {package}")
    if package == "com.android.systemui":
        if nodes[0][1].get("sharedUserId") != '"android.uid.systemui"':
            fail("неверный sharedUserId в SystemUI")
        values = [attr.get("value") for path, attr in nodes
                  if path == ("manifest", "application", "meta-data")
                  and attr.get("name") == '"org.vos.systemui.CLOCK_API"']
        if len(values) != 1 or not re.fullmatch(r"1|0x0*1", values[0] or ""):
            fail("в application SystemUI требуется единственная метка org.vos.systemui.CLOCK_API=1")


def certificate(apk):
    text = output("apksigner", "verify", "--print-certs", apk)
    digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})$", text, re.M)
    if len(digests) != 1:
        fail(f"не удалось выделить единственный сертификат подписи {apk}")
    return digests[0].lower()


ui = installed("system_ext", "SystemUI")
studio = installed("product", "vOSStudio")
framework = out / "system/framework/framework-res.apk"
apks = {ui: "com.android.systemui", studio: "org.vos.studio", framework: "android"}
for apk, package in apks.items():
    if not apk.is_file() or not apk.stat().st_size:
        fail(f"нет файла {apk} или он пуст")
    manifest(apk, package)
platform = certificate(framework)
if certificate(ui) != platform:
    fail("сертификаты SystemUI и framework-res этой сборки различаются")
certificate(studio)  # Studio has its own app identity.
print(f"Подписи APK, пакеты и CLOCK_API=1 проверены. SHA-256 платформы {platform}")
if verify_only:
    sys.exit(0)

dest = out / "vos-clock"
dest.mkdir(exist_ok=True)
report = dest / "build.txt"
report.write_text(f"TARGET={combo}\nTARGET_ARCH=arm64\nCLOCK_API=1\nPLATFORM_SHA256={platform}\n")
checksums = []
for path in [*apks, report]:
    copy = dest / path.name
    if path != copy:
        shutil.copyfile(path, copy)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if hashlib.sha256(copy.read_bytes()).hexdigest() != digest:
        fail(f"ошибка копирования {path}")
    checksums.append(f"{digest}  {copy.name}\n")
(dest / "SHA256SUMS").write_text("".join(checksums))
print(f"Готово. Проверенные файлы для {combo} сохранены в {dest}")
PY
