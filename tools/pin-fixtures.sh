#!/usr/bin/env bash
# The certificates swift/pincheck reads (swift/pincheck/certs.txt), made again: a line each, its name, the base64 of its
# key's SHA-256 as openssl works it out, and its DER in base64. Their dates are fixed, so the checks say the same in any
# year; their private keys are thrown away. Needs OpenSSL 3.4 or later (`req -not_before`), so not a Mac's own.
#
#   bash tools/pin-fixtures.sh
set -euo pipefail

OUT=$(cd "$(dirname "$0")/.." && pwd)/swift/pincheck/certs.txt
WORK=$(mktemp -d)
trap 'rm -rf "$WORK"' EXIT
cd "$WORK"
: > certs.txt

# <name> <key file> <from> <to> [extension]...
cert() {
  local name=$1 key=$2 from=$3 to=$4 pin der
  shift 4
  { printf '[req]\ndistinguished_name=dn\nprompt=no\nx509_extensions=ext\n[dn]\nCN=pincheck %s\n[ext]\n' "$name"
    [ $# = 0 ] || printf '%s\n' "$@"; } > cert.cnf
  openssl req -new -x509 -key "$key" -config cert.cnf -not_before "$from" -not_after "$to" -outform DER -out cert.der
  pin=$(openssl x509 -inform DER -in cert.der -noout -pubkey | openssl pkey -pubin -outform DER |
    openssl dgst -sha256 -binary | openssl base64 -A)
  der=$(openssl base64 -A -in cert.der)
  echo "$name $pin $der" >> certs.txt
}
key() { openssl genpkey -quiet -out "$1.pem" "${@:2}"; }

key ec256 -algorithm EC -pkeyopt ec_paramgen_curve:P-256
key ec384 -algorithm EC -pkeyopt ec_paramgen_curve:P-384
key ed25519 -algorithm ED25519
for bits in 2048 3072 4096; do key rsa$bits -algorithm RSA -pkeyopt rsa_keygen_bits:$bits; done

SINCE=20260101000000Z
# past 2049 a date is a GeneralizedTime
UNTIL=20900101000000Z
HOME_IP=subjectAltName=IP:192.168.1.20
SERVER=extendedKeyUsage=serverAuth

for k in ec256 ec384 ed25519 rsa2048 rsa3072 rsa4096; do cert $k $k.pem $SINCE $UNTIL $HOME_IP $SERVER; done
cert renewed ec256.pem $SINCE $UNTIL $HOME_IP $SERVER
cert until2049 ec256.pem $SINCE 20491231235959Z $HOME_IP $SERVER
cert expired ec256.pem 20200101000000Z 20210301123456Z $HOME_IP $SERVER
cert future ec256.pem 20800229120000Z $UNTIL $HOME_IP $SERVER
cert authority ec256.pem $SINCE $UNTIL $HOME_IP $SERVER basicConstraints=critical,CA:TRUE
cert not-authority ec256.pem $SINCE $UNTIL $HOME_IP $SERVER basicConstraints=critical,CA:FALSE
cert wrong-ip ec256.pem $SINCE $UNTIL subjectAltName=IP:192.168.1.21 $SERVER
cert named-alike ec256.pem $SINCE $UNTIL subjectAltName=DNS:192.168.1.20 $SERVER
cert two-ips ec256.pem $SINCE $UNTIL subjectAltName=DNS:media.local,IP:10.0.0.1,IP:192.168.1.20 $SERVER
cert ipv6 ec256.pem $SINCE $UNTIL subjectAltName=IP:fe80::1 $SERVER
cert client ec256.pem $SINCE $UNTIL $HOME_IP extendedKeyUsage=clientAuth
cert client-and-server ec256.pem $SINCE $UNTIL $HOME_IP extendedKeyUsage=clientAuth,serverAuth
cert no-use ec256.pem $SINCE $UNTIL $HOME_IP
cert no-names ec256.pem $SINCE $UNTIL $SERVER

mv certs.txt "$OUT"
echo "$OUT: $(wc -l < "$OUT") certificates"
