#!/usr/bin/env bash
# Sign an already built, unsigned 0.21.6 release with the existing 0.21.5 key.
# Pass paths and the alias only. apksigner prompts on the local console for secrets.
set -euo pipefail
umask 077

die() { printf 'Error: %s\n' "$*" >&2; exit 1; }
[ "$#" -eq 3 ] || die "Usage: $0 /path/to/DramaViewer-0.21.5.apk /path/to/keystore key-alias"
previous=$1
keystore=$2
alias_name=$3
[ -f "$previous" ] || die "The trusted v0.21.5 APK is required."
[ -f "$keystore" ] || die "The original signing keystore is required. Do not create a replacement."
[ -n "$alias_name" ] || die "Specify a key alias."

root=$(cd "$(dirname "$0")/.." && pwd)
tools=${ANDROID_BUILD_TOOLS:-${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/build-tools/35.0.0}
for binary in apksigner aapt zipalign; do
    [ -x "$tools/$binary" ] || die "Set ANDROID_HOME or ANDROID_BUILD_TOOLS to the installed SDK."
done
unsigned="$root/app/build/outputs/apk/release/app-release-unsigned.apk"
[ -f "$unsigned" ] || die "Run ./gradlew clean testDebugUnitTest lintDebug assembleRelease first."
outdir="$root/app/build/outputs/verified/0.21.6"
mkdir -p "$outdir"
tmp=$(mktemp -d "$outdir/.sign.XXXXXXXX")
trap 'rm -f "$tmp/unsigned.apk" "$tmp/signed.apk" "$tmp/signed.apk.idsig"; rmdir "$tmp"' EXIT
out="$outdir/DramaViewer-0.21.6.apk"
[ ! -e "$out" ] || die "Output exists. Move it aside before retrying."

identity() {
    "$tools/aapt" dump badging "$1" | awk -F"'" '/^package: name=/ {print $2, $4, $6}'
}
certificate() {
    "$tools/apksigner" verify --print-certs "$1" | awk '/^Signer #1 certificate SHA-256 digest:/ {print $NF}'
}
[ "$(identity "$previous")" = "kz.shortdrama.nativeviewer 33 0.21.5" ] || die "Unexpected reference package or version."
old=$(certificate "$previous")
[ "$old" = "81b7759e6750462c8388b4b11bcf2331f6c2a166676cfdac3d2e03641df0b19b" ] || die "Unexpected certificate on the reference release."
[ "$(identity "$unsigned")" = "kz.shortdrama.nativeviewer 34 0.21.6" ] || die "Unexpected target package or version."
"$tools/zipalign" -f -P 16 4 "$unsigned" "$tmp/unsigned.apk"
"$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias_name" --v4-signing-enabled false \
    --out "$tmp/signed.apk" "$tmp/unsigned.apk"
"$tools/zipalign" -c -P 16 4 "$tmp/signed.apk"
new=$(certificate "$tmp/signed.apk")
[ "$old" = "$new" ] || die "Certificate mismatch: this APK cannot upgrade 0.21.5. Not publishing."
[ "$(identity "$tmp/signed.apk")" = "kz.shortdrama.nativeviewer 34 0.21.6" ] || die "Wrong signed package."
mv "$tmp/signed.apk" "$out"
cd "$outdir"
if command -v shasum >/dev/null 2>&1; then
    shasum -a 256 "$(basename "$out")" > SHA256SUMS
else
    sha256sum "$(basename "$out")" > SHA256SUMS
fi
printf 'Verified upgrade identity. Output: %s\n' "$out"
cat SHA256SUMS
