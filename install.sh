#!/bin/sh
# termail-update.sh: downloads the latest Termail release and installs/updates it
# Usage: ./termail-update.sh [-f|--force|--reinstall]   (reinstall .jar even if up to date)
#        ./termail-update.sh [-u|--uninstall]           (remove everything again)
set -eu

FORCE=0
UNINSTALL=0
for arg in "$@"; do
    case "$arg" in
        -f|--force|--reinstall) FORCE=1 ;;
        -u|--uninstall) UNINSTALL=1 ;;
        *) echo "Unknown option: $arg" >&2; exit 2 ;;
    esac
done

REPO="Broetchenenjoyer/termail"
APP="termail"
SHARE="$HOME/.local/share/$APP"
BIN="$HOME/.local/bin"
DESKTOP="$HOME/.local/share/applications"

# Uninstall
if [ "$UNINSTALL" -eq 1 ]; then
    rm -f "$BIN/$APP" "$DESKTOP/$APP.desktop"
    rm -rf "$SHARE"
    command -v update-desktop-database >/dev/null && update-desktop-database "$DESKTOP" || true
    echo "uninstalled."
    exit 0
fi

mkdir -p "$SHARE" "$BIN" "$DESKTOP"

# Query latest release
JSON=$(curl -fsSL "https://api.github.com/repos/$REPO/releases/latest")
TAG=$(printf '%s' "$JSON" | grep -m1 '"tag_name"' | sed 's/.*: *"\(.*\)".*/\1/')
URL=$(printf '%s' "$JSON" | grep '"browser_download_url"' | grep -m1 '\.jar"' | sed 's/.*: *"\(.*\)".*/\1/')

[ -n "$TAG" ] || { echo "Couldn't find a release." >&2; exit 1; }
[ -n "$URL" ] || { echo "No .jar asset in release $TAG." >&2; exit 1; }

# Up to date?
if [ "$FORCE" -eq 0 ] && [ -f "$SHARE/VERSION" ] && [ -f "$SHARE/$APP.jar" ] && [ "$(cat "$SHARE/VERSION")" = "$TAG" ]; then
    echo "already up to date ($TAG). Use --force to reinstall."
    exit 0
fi

echo "installing $TAG ..."
curl -fsSL -o "$SHARE/$APP.jar.tmp" "$URL"
mv "$SHARE/$APP.jar.tmp" "$SHARE/$APP.jar"
printf '%s' "$TAG" > "$SHARE/VERSION"

# Launcher in PATH
cat > "$BIN/$APP" <<EOF
#!/bin/sh
exec java -jar "$SHARE/$APP.jar" "\$@"
EOF
chmod +x "$BIN/$APP"

# Desktop entry (TUI -> Terminal=true)
cat > "$DESKTOP/$APP.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=Termail
Comment=Terminal mail client
Exec=$APP
Terminal=true
Categories=Network;Email;
EOF

command -v update-desktop-database >/dev/null && update-desktop-database "$DESKTOP" || true

command -v java >/dev/null || echo "Warning: java not found in PATH, Termail needs a JRE." >&2

echo "ready: $TAG"
