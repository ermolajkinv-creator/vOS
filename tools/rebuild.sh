#!/bin/bash
# Build the three local artifacts without running any adb or fastboot commands.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p work/{maltose,gsi,begonia} out
maltose=base/maltose/lineage-24.0-20261230-nightly-rosemary-signed.zip
begonia=base/begonia/lineage-23.2-20260328-UNOFFICIAL-begonia.zip
gsi=base/gsi24/system-bvN4-2026.12.15.7z
sha256sum --check <<CHECK
52107a531445ebd06045eab4e10e4edb04b1b79bffc1506e7f484ba42e796040  $maltose
15c33abc317f543391469d636feb42ed6539761a1b651e6a4390fd784e7193ca  $begonia
ed2175f19f8168bc78a0e3887b66c8f5a419e2abca35f6fbca546b684417877a  $gsi
CHECK
bash tools/keys.sh
bash tools/clock/keys.sh
bash tools/clock/compile.sh
for app in Studio Home Framework Shell; do bash tools/apk.sh "$app"; done
cp art/bootanimation.zip work/
.build/avbroot ota extract -i "$maltose" -d work/maltose -p product -p vendor -p system -p system_ext -p vbmeta -p vbmeta_system
bsdtar -xf "$gsi" -C work/gsi
python tools/begonia.py unpack
cp --reflink=auto work/begonia/system.img work/begonia/device.img
unzip -o "$begonia" boot.img dtbo.img vbmeta.img -d work/begonia
bash tools/unpack.sh
for target in maltose gsi begonia; do
  bash tools/pack.sh "$target" 2>&1 | tee "work/$target/pack.log"
done
bash tools/check.sh
