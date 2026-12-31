#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
mkdir -p .keys
cd .keys
for purpose in avb ota apps; do
  if ! test -s "$purpose.pem"; then
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:$([ "$purpose" = avb ] && echo 4096 || echo 2048) -out "$purpose.pem" 2>/dev/null
  fi
  if [ "$purpose" != avb ] && ! test -s "$purpose.x509.pem"; then
    openssl req -new -x509 -sha256 -days 7300 -key "$purpose.pem" -subj "/CN=vOS $purpose/O=vOS development/" -out "$purpose.x509.pem"
    openssl pkcs8 -topk8 -nocrypt -in "$purpose.pem" -outform DER -out "$purpose.pk8"
  fi
done
avbtool extract_public_key --key avb.pem --output avb.pub
