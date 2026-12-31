#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p reports
(
 classes=$(mktemp -d)
 trap 'rm -rf -- "$classes"' EXIT
 javac -encoding UTF-8 -d "$classes" \
  src/Common/java/org/vos/glass/{Looks,ClockDesign,ClockTransform}.java \
  src/Studio/java/org/vos/studio/ClockHandles.java \
  src/Studio/tests/{ClockHandlesTest,ClockTransformTest}.java
 java -cp "$classes" org.vos.studio.ClockHandlesTest
 java -cp "$classes" org.vos.studio.ClockTransformTest
) | tee reports/clock-gestures.txt
(
 classes=$(mktemp -d)
 trap 'rm -rf -- "$classes"' EXIT
 javac -encoding UTF-8 -d "$classes" src/Studio/java/org/vos/studio/DsuImage.java src/Studio/tests/DsuImageTest.java
 java -Xmx64m -cp "$classes" org.vos.studio.DsuImageTest
) | tee reports/dsu-tests.txt
for d in gsi maltose begonia; do
 cp "work/$d/pack.log" "reports/$d.log"
 cp "work/$d/components.json" "reports/$d.json"
done
cp .keys/{avb.pub,ota.x509.pem,apps.x509.pem} reports/
cp .keys/vos/platform.x509.pem reports/
openssl x509 -in .keys/ota.x509.pem -noout -pubkey > reports/ota.pub
for app in Studio Home Shell Framework; do
 .build/android-15/apksigner verify --verbose --print-certs "work/vOS$app.apk" > "reports/$app.txt" 2>>work/sign-check.log
done
python themes/validate.py --self-test > reports/themes.txt
python tools/check_ui.py | tee reports/ui-assets.txt
python tools/audit.py | tee reports/checks.txt
(cd out && sha256sum vOS-*.zip vOS-*.img > SHA256SUMS && sha256sum --check SHA256SUMS)
