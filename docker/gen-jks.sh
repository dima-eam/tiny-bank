#!/usr/bin/env bash
# Generates a local certificate authority (CA) and, for each alias, two JKS files: a keystore with the alias's private
# key and a certificate signed by the CA, and a truststore with the CA certificate.
#
# Aliases:
#   tiny-bank  server: the app as a docker service, https://tiny-bank:8443 in the network, https://localhost:8443 from
#              the host
#   localhost  server: the app run locally
#   it         client: the integration tests, which present this certificate because the app asks every caller for one
#              (server.ssl.client-auth=need)
#
# A server certificate is only valid for server authentication and a client certificate only for client
# authentication, so the 'it' key cannot pose as the app and the server keys cannot log in as a client. Java checks this
# during the TLS handshake.
#
# keytool makes each alias's key and certificate signing request (CSR), openssl signs the CSR with the CA key, and
# keytool imports the signed certificate back into the keystore.
#
# Files go to jks/ next to this script, the folder docker-compose.yml mounts into the tiny-bank container:
#   ca.key                  CA private key (PEM, not encrypted), only needed to sign more certificates
#   ca.crt                  CA certificate (PEM), e.g. for curl --cacert
#   <alias>.keystore.jks    alias key and certificate chain
#   <alias>.truststore.jks  CA certificate
#
# Each run deletes jks/ and starts over with a new CA, so stores from an earlier run stop working with the new ones.
#
# Usage: ./gen-jks.sh                          store password 'localtest', as in application.properties
#        STORE_PASSWORD=secret ./gen-jks.sh    another store password

set -euo pipefail

OUT_DIR="$(cd "$(dirname "$0")" && pwd)/jks"
PASSWORD="${STORE_PASSWORD:-localtest}"
CA_DAYS=3650
CERT_DAYS=825
SERVERS=(tiny-bank localhost)
CLIENTS=(it)

# Host names and addresses each server certificate is valid for
san_for() {
    case "$1" in
        tiny-bank) echo "DNS:tiny-bank, DNS:localhost, IP:127.0.0.1" ;;
        *) echo "DNS:localhost, IP:127.0.0.1" ;;
    esac
}

# Certificate extensions in openssl config format, one set for the CA and one per role
ca_config() {
    printf '%s\n' \
        '[ req ]' \
        'prompt = no' \
        'distinguished_name = dn' \
        'x509_extensions = ext' \
        '[ dn ]' \
        'CN = tiny-bank local CA' \
        '[ ext ]' \
        'basicConstraints = critical, CA:TRUE, pathlen:0' \
        'keyUsage = critical, keyCertSign, cRLSign' \
        'subjectKeyIdentifier = hash'
}

server_extensions() {
    printf '%s\n' \
        'basicConstraints = critical, CA:FALSE' \
        'keyUsage = critical, digitalSignature, keyEncipherment' \
        'extendedKeyUsage = serverAuth' \
        "subjectAltName = $(san_for "$1")" \
        'subjectKeyIdentifier = hash' \
        'authorityKeyIdentifier = keyid'
}

client_extensions() {
    printf '%s\n' \
        'basicConstraints = critical, CA:FALSE' \
        'keyUsage = critical, digitalSignature' \
        'extendedKeyUsage = clientAuth' \
        'subjectKeyIdentifier = hash' \
        'authorityKeyIdentifier = keyid'
}

# Runs a command quietly: its output, such as keytool's warning that JKS is a proprietary format, is shown only on
# failure
quiet() {
    local out
    if ! out=$("$@" 2>&1); then
        echo "$out" >&2
        return 1
    fi
}

# Makes the alias's key, has the CA sign it with the given extensions and builds its keystore and truststore
issue() {
    local alias="$1" extensions="$2"
    local keystore="$alias.keystore.jks"
    echo "Generating $keystore and $alias.truststore.jks"

    quiet keytool -genkeypair -alias "$alias" -keyalg RSA -keysize 2048 -validity "$CERT_DAYS" \
        -dname "CN=$alias" \
        -keystore "$keystore" -storetype JKS -storepass "$PASSWORD" -keypass "$PASSWORD"
    quiet keytool -certreq -alias "$alias" -keystore "$keystore" -storepass "$PASSWORD" -file "$alias.csr"

    echo "$extensions" > "$alias.ext"
    quiet openssl x509 -req -in "$alias.csr" -CA ca.crt -CAkey ca.key -set_serial "0x$(openssl rand -hex 16)" \
        -days "$CERT_DAYS" -sha256 -extfile "$alias.ext" -out "$alias.crt"

    # Import the CA first so keytool can build the chain when the signed certificate replaces the self-signed one
    quiet keytool -importcert -noprompt -alias ca -file ca.crt -keystore "$keystore" -storepass "$PASSWORD"
    quiet keytool -importcert -alias "$alias" -file "$alias.crt" \
        -keystore "$keystore" -storepass "$PASSWORD" -keypass "$PASSWORD"

    quiet keytool -importcert -noprompt -alias ca -file ca.crt \
        -keystore "$alias.truststore.jks" -storetype JKS -storepass "$PASSWORD"

    rm "$alias.csr" "$alias.ext" "$alias.crt"
}

for tool in keytool openssl; do
    command -v "$tool" >/dev/null || { echo "$tool not found on PATH" >&2; exit 1; }
done

rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"
cd "$OUT_DIR"

echo "Generating ca.key and ca.crt"
quiet openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:4096 -out ca.key
chmod 600 ca.key
ca_config > ca.cnf
quiet openssl req -x509 -new -key ca.key -config ca.cnf -days "$CA_DAYS" -sha256 -out ca.crt
rm ca.cnf

for alias in "${SERVERS[@]}"; do
    issue "$alias" "$(server_extensions "$alias")"
done
for alias in "${CLIENTS[@]}"; do
    issue "$alias" "$(client_extensions)"
done

echo "Done, files are in $OUT_DIR"