#!/bin/bash
# Installs PeerChat for the current user (no sudo): launcher, menu entry and icon.
# Run it from the project folder after "mvn package -DskipTests", or from a folder that has peerchat.jar next to it.
# Your chats and keys (~/.peerchat) are never touched.
set -eu

here="$(cd -P "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

jar=""
for candidate in "$here/peerchat.jar" "$here/../target/peerchat.jar"; do
    if [ -f "$candidate" ]; then jar="$candidate"; break; fi
done
if [ -z "$jar" ]; then
    echo "peerchat.jar not found. Build it first:  mvn package -DskipTests" >&2
    exit 1
fi

data="${XDG_DATA_HOME:-$HOME/.local/share}"
app_dir="$data/peerchat"
bin_dir="$HOME/.local/bin"
mkdir -p "$app_dir" "$bin_dir" "$data/applications"

install -m 644 "$jar" "$app_dir/peerchat.jar.new"
mv -f "$app_dir/peerchat.jar.new" "$app_dir/peerchat.jar"   # replacing in one step is safe while PeerChat runs
install -m 755 "$here/peerchat.sh" "$app_dir/peerchat"
ln -sfn "$app_dir/peerchat" "$bin_dir/peerchat"

for png in "$here"/icons/peerchat-*.png; do
    size="${png##*/peerchat-}"; size="${size%.png}"
    install -D -m 644 "$png" "$data/icons/hicolor/${size}x${size}/apps/peerchat.png"
done
install -D -m 644 "$here/icons/peerchat.svg" "$data/icons/hicolor/scalable/apps/peerchat.svg"

exec_value="$app_dir/peerchat"
case "$exec_value" in *" "*) exec_value="\"$exec_value\"" ;; esac
sed "s|@EXEC@|$exec_value|" "$here/peerchat.desktop.in" > "$data/applications/peerchat.desktop"
chmod 644 "$data/applications/peerchat.desktop"

# an old HomeHub install (this app's former name) is replaced: remove its launcher, menu entry and icons.
# Your chats are not touched; PeerChat moves ~/.homehub to ~/.peerchat the first time it starts.
legacy=""
for old in "$data/homehub" "$bin_dir/homehub" "$data/applications/homehub.desktop"; do
    if [ -e "$old" ] || [ -L "$old" ]; then legacy="yes"; fi
done
rm -rf "$data/homehub"
rm -f "$bin_dir/homehub" "$data/applications/homehub.desktop" \
      "$data"/icons/hicolor/*/apps/homehub.png "$data/icons/hicolor/scalable/apps/homehub.svg"

# make the menu and icon appear without logging out (all optional)
command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$data/applications" >/dev/null 2>&1 || true
command -v gtk-update-icon-cache >/dev/null 2>&1 && gtk-update-icon-cache -f -t "$data/icons/hicolor" >/dev/null 2>&1 || true
if command -v kbuildsycoca6 >/dev/null 2>&1; then kbuildsycoca6 >/dev/null 2>&1 || true
elif command -v kbuildsycoca5 >/dev/null 2>&1; then kbuildsycoca5 >/dev/null 2>&1 || true; fi

echo "PeerChat is installed."
[ -n "$legacy" ] && echo "  The old HomeHub launcher and menu entry were removed."
echo "  Start it from the application menu (Network or Internet), or run: $bin_dir/peerchat"
case ":$PATH:" in
    *":$bin_dir:"*) ;;
    *) echo "  Note: $bin_dir is not in your PATH, so the plain command 'peerchat' will not work in a terminal." ;;
esac
if ! command -v notify-send >/dev/null 2>&1; then
    echo "  Tip: for desktop notifications install notify-send (Debian/Ubuntu: sudo apt install libnotify-bin)."
fi
