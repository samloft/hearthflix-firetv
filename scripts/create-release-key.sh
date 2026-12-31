#!/usr/bin/env bash
# Creates the key that signs release builds, once, and tells Gradle where it is.
# The key lives outside the project so that cleaning or deleting the project can't lose it.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -e keystore.properties ]; then
    echo "keystore.properties already exists. Keeping the current key."
    exit 0
fi

dir="${STREAMFLIX_KEY_DIR:-$HOME/.streamflix-firetv}"
store="$dir/release.jks"
saved="$dir/keystore.properties"

umask 077
if [ -e "$store" ]; then
    # The project was set up again on the same computer.
    [ -e "$saved" ] || { echo "$store exists but $saved is missing. Restore it, or write keystore.properties by hand." >&2; exit 1; }
    cp "$saved" keystore.properties
    echo "Using the existing key in $store."
    exit 0
fi

keytool="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"
command -v "$keytool" >/dev/null || { echo "keytool wasn't found. Install JDK 17 and set JAVA_HOME." >&2; exit 1; }

mkdir -p "$dir"
STREAMFLIX_KEY_PASS="$(LC_ALL=C tr -dc 'A-Za-z0-9' </dev/urandom | head -c 32 || true)"
export STREAMFLIX_KEY_PASS
[ "${#STREAMFLIX_KEY_PASS}" -eq 32 ] || { echo "Couldn't generate a password." >&2; exit 1; }

"$keytool" -genkeypair -noprompt -storetype PKCS12 -keystore "$store" -alias streamflix \
    -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=HearthFlix for Fire TV" \
    -storepass:env STREAMFLIX_KEY_PASS -keypass:env STREAMFLIX_KEY_PASS

cat > "$saved" <<PROPS
storeFile=$store
storePassword=$STREAMFLIX_KEY_PASS
keyAlias=streamflix
keyPassword=$STREAMFLIX_KEY_PASS
PROPS
cp "$saved" keystore.properties
echo "Created $store. Back up the whole of $dir: updates must be signed with the same key."
