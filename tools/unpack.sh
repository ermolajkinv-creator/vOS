#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
for asset in gsi/system maltose/product maltose/vendor maltose/system_ext maltose/system; do
 path="work/$asset"
 .build/avbroot avb unpack -q -i "$path.img" --output-info "$path.toml" --output-raw "$path.orig.img"
done
