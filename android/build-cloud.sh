set -eu
out=$1
ndk=$2
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp "$(dirname "$0")/relay.go" "$work/relay.go"
cd "$work"
curl -fsSL --retry 3 https://dl.google.com/go/go1.27.5.linux-amd64.tar.gz -o go.tar.gz
echo '174b28eaedab04ef98bf14ee72d24122d14f66fcde618c76028b61d9f88fff91  go.tar.gz' | sha256sum -c -
curl -fsSL --retry 3 https://codeload.github.com/cloudflare/cloudflared/tar.gz/refs/tags/2026.12.2 -o src.tar.gz
echo 'e3d378cd68010c3f911b9ca33b3b3ea434de21ad5b0863ed5ceecaa311247a4a  src.tar.gz' | sha256sum -c -
tar -xzf go.tar.gz
tar -xzf src.tar.gz
cd cloudflared-2026.12.2
export GOROOT="$work/go" GOTOOLCHAIN=local GOOS=android GOARCH=arm64 CGO_ENABLED=1
export CC="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
export CGO_LDFLAGS="-Wl,-z,max-page-size=16384"
export GOMODCACHE="$work/mod" GOCACHE="$work/cache"
export GOFLAGS=-modcacherw
mkdir -p "$out/jni/arm64-v8a" "$out/assets/cloudflared"
"$GOROOT/bin/go" build -p 3 -mod=readonly -buildmode=pie -trimpath -ldflags="-s -w -X main.Version=2026.12.2" -o "$out/jni/arm64-v8a/libamcloud.so" ./cmd/cloudflared
mkdir -p cmd/amrelay
cp "$work/relay.go" cmd/amrelay/main.go
"$GOROOT/bin/go" build -p 3 -mod=readonly -buildmode=pie -trimpath -ldflags="-s -w" -o "$out/jni/arm64-v8a/libamrelay.so" ./cmd/amrelay
"$GOROOT/bin/go" mod verify
cp LICENSE "$out/assets/cloudflared/LICENSE"
cp "$GOROOT/LICENSE" "$out/assets/cloudflared/GO-LICENSE"
"$GOROOT/bin/go" list -deps -mod=readonly -f '{{if .Module}}{{.Module.Dir}}{{end}}' ./cmd/cloudflared ./cmd/amrelay | sort -u > "$work/modules"
while read -r dir; do
    [ -n "$dir" ] || continue
    for license in "$dir"/LICENSE* "$dir"/COPYING* "$dir"/NOTICE*; do
        [ -f "$license" ] || continue
        printf '\n%s\n' "$(basename "$dir")" >> "$out/assets/cloudflared/NOTICES"
        cat "$license" >> "$out/assets/cloudflared/NOTICES"
    done
done < "$work/modules"
