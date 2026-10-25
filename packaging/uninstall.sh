#!/bin/bash
# Removes what install.sh put in place. Your chats and keys (~/.peerchat) are NOT deleted.
set -eu

data="${XDG_DATA_HOME:-$HOME/.local/share}"
rm -rf "$data/peerchat" "$data/homehub"   # homehub: the old name of this app
rm -f "$HOME/.local/bin/peerchat" "$HOME/.local/bin/homehub"
rm -f "$data/applications/peerchat.desktop" "$data/applications/homehub.desktop"
rm -f "$data"/icons/hicolor/*/apps/peerchat.png "$data/icons/hicolor/scalable/apps/peerchat.svg" \
      "$data"/icons/hicolor/*/apps/homehub.png "$data/icons/hicolor/scalable/apps/homehub.svg"

command -v update-desktop-database >/dev/null 2>&1 && update-desktop-database "$data/applications" >/dev/null 2>&1 || true
command -v gtk-update-icon-cache >/dev/null 2>&1 && gtk-update-icon-cache -f -t "$data/icons/hicolor" >/dev/null 2>&1 || true

echo "PeerChat is removed. Your chats and keys are still in ~/.peerchat (delete that folder yourself to remove them too)."
