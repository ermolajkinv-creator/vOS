#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
export TMPDIR="$PWD/work/maltose"
export RAYON_NUM_THREADS=5
archive="out/vOS-1.0-Lineage24-maltose-TEST.zip"
.build/avbroot ota patch -i base/maltose/lineage-24.0-20261230-nightly-rosemary-signed.zip -o "$archive.tmp" \
  --key-avb .keys/avb.pem --key-ota .keys/ota.pem --cert-ota .keys/ota.x509.pem \
  --rootless --clear-vbmeta-flags --re-sign vbmeta_vendor --replace vendor work/maltose/vendor.vos.img --replace product work/maltose/product.vos.img \
  --replace system_ext work/maltose/system_ext.vos.img --replace system work/maltose/system.vos.img
.build/avbroot ota verify -i "$archive.tmp" --cert-ota .keys/ota.x509.pem --public-key-avb .keys/avb.pub
mv "$archive.tmp" "$archive"
