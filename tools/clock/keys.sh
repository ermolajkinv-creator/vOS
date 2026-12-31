#!/bin/bash
# New, private platform + build manifest + independent container and AVB keys.
set -euo pipefail
cd "$(dirname "$0")/../.."
umask 077
mkdir -p .keys/vos
cd .keys/vos
for name in platform build-manifest com.android.{permission,devicelock,ondevicepersonalization}; do
  bits=4096
  if [[ "$name" = platform || "$name" = build-manifest ]]; then bits=2048; fi
  if [[ ! -e "$name.pk8" && ! -e "$name.x509.pem" && ! -e "$name.pem" ]]; then
    openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:$bits -out "$name.pem"
    openssl req -new -x509 -sha256 -days 7300 -key "$name.pem" -subj "/CN=vOS $name/O=vOS development/" -out "$name.x509.pem"
    openssl pkcs8 -topk8 -nocrypt -in "$name.pem" -outform DER -out "$name.pk8"
  fi
  test -s "$name.pk8" && test -s "$name.x509.pem" || exit 1
  if [[ "$name" = com.* && ! -e "$name.avb.pem" ]]; then
    openssl genpkey -quiet -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out "$name.avb.pem"
  fi
done
test "$(for key in *.pem; do [[ "$key" = *.x509.pem ]] || openssl pkey -in "$key" -pubout -outform DER|sha256sum; done|sort -u|wc -l)" = 8
