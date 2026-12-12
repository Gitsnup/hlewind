#!/bin/sh
# Makes the signing key for the release workflow.
#
#   tools/make-keystore.sh [path]
#
# Then keep it out of git and put it in the repository secrets:
#   base64 < deskhle-release.jks     -> DESKHLE_KEYSTORE_BASE64
#   DESKHLE_STORE_PASSWORD, DESKHLE_KEY_ALIAS, DESKHLE_KEY_PASSWORD
set -eu
OUT=${1:-deskhle-release.jks}
ALIAS=${DESKHLE_KEY_ALIAS:-deskhle}
STOREPASS=${DESKHLE_STORE_PASSWORD:-changeit}

if [ -f "$OUT" ]; then
    echo "$OUT exists. Remove it first to make a new key."
    exit 1
fi

keytool -genkeypair -keystore "$OUT" -storepass "$STOREPASS" -keypass "$STOREPASS" \
    -alias "$ALIAS" -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=DeskHLE, O=DeskHLE"

echo "Made $OUT (alias $ALIAS)."
echo "Keep it out of git. Add its base64 form as the DESKHLE_KEYSTORE_BASE64 secret."
