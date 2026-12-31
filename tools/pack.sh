#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
export RAYON_NUM_THREADS=5
export PYTHONUNBUFFERED=1
case "$1" in
 maltose)
   python tools/integrate.py maltose
   bash tools/maltose.sh
   ;;
 gsi)
   python tools/integrate.py gsi
   target=out/vOS-1.0-Lineage24-GSI-arm64-bvN-ext4-TEST.img
   cp --reflink=auto work/gsi/system.vos.img "$target"
   cmp work/gsi/system.vos.img "$target"
   ;;
 begonia)
   python tools/integrate.py begonia
   python tools/begonia.py pack
   python tools/ota_sign.py work/begonia/unsigned.zip out/vOS-1.0-Lineage24-begonia-Global-EU-PORT-TEST.zip
   ;;
 *) exit 2;;
esac
