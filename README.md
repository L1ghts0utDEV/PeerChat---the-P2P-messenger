# PeerChat

Peer-to-peer messenger for the home network: no internet, no accounts. Version 0.7.0 (step 7: encrypted messages,
private data folder, KDE packaging, notifications).
The wire protocol is described in `PROTOCOL.md`.
Source: https://github.com/L1ghts0utDEV/PeerChat---the-P2P-messenger

PeerChat was called HomeHub until version 0.7.0. The first time PeerChat starts it moves your data over by itself:
`~/.homehub` becomes `~/.peerchat` and `HomeHub.db` becomes `PeerChat.db`, so chats, keys and paired devices stay.
Close the old HomeHub first (the move is refused while its port is in use), and run `packaging/install.sh` to replace
its launcher and menu entry. The network protocol did not change, so a device still running HomeHub 0.7.0 can chat
with PeerChat 0.7.0.

## Requirements
- JDK 21 (Temurin 21 is fine)
- Maven: `sudo dnf install maven`
- VS Code with the "Extension Pack for Java" (includes Maven support)

## Run from VS Code
Open the `peerchat` folder itself in VS Code (File > Open Folder), then Run and Debug (Ctrl+Shift+D):
- **PeerChat (this device)**: normal start, port 8888, data in `~/.peerchat`
- **PeerChat (fake second device, port 8889)**: second instance on the same PC, data in `~/.peerchat-b`

## Run from the terminal
```
mvn package            # builds target/peerchat.jar and runs the tests
java -jar target/peerchat.jar
java -jar target/peerchat.jar --port 8889 --data-dir ~/.peerchat-b --name Test-B
```

## Install on Linux (KDE and others)
Build once, then install for your user (no sudo, nothing outside your home folder):
```
mvn package -DskipTests
packaging/install.sh
```
This puts PeerChat in the application menu (Network), adds its icon, and creates the command `~/.local/bin/peerchat`.
The launcher starts Java with the right options and finds `peerchat.jar` by itself. Run `packaging/install.sh` again
after every new build to update; `packaging/uninstall.sh` removes it (your chats and keys in `~/.peerchat` stay).
To use the jar on another computer, copy `target/peerchat.jar` plus the whole `packaging` folder there and run
`install.sh` from that folder (it also finds a `peerchat.jar` placed right next to it). Java 21 must be installed
(`sudo apt install openjdk-21-jre` on Debian and Ubuntu).

The window is registered under the class name `PeerChat`, so the taskbar groups it with the menu entry.

## The window
`java -jar target/peerchat.jar` opens the PeerChat window. Left: your chats (Notes to self, Everyone, and one chat per
paired device). The round "+" button (or Ctrl+N) opens **Add device**: it scans the home network, lists the devices it
finds, and pairs with the one you pick; the other device shows a 6-digit code that you type here. If the scan finds
nothing, use "Connect by IP address". Right-click a device in the list, or use the menu in the chat header, to unpair.
The menu **PeerChat > Diagnostics** shows this device's address, port and data folder.

**PeerChat > Settings** (the three-dot button next to "+", or Ctrl+,) has a size slider from 80 to 200 percent for this
device. The new size is used the next time you start PeerChat. The choice is kept in `settings.properties` in the data
folder. There is no menu bar; Ctrl+N (add device), Ctrl+, (settings) and Ctrl+Q (quit) work anywhere in the window.

**Online status.** A device counts as online while PeerChat is running and its window is not minimized. In the chat list a
green dot sits on the avatar of an online device (grey when it is offline). In the header of an open chat the line
reads `Online · Linux · 192.168.178.58` or `Offline · Linux · ...`. A device that has been quiet for 90 seconds, or that
quit, shows as offline.

**Remembered between starts:** the chat that was open, the unread counts, and the size and position of the window.

**Desktop notifications.** While the window is minimized or behind other windows, a new message shows a pop-up with the
sender's name and the start of the message (at most one per chat every 3 seconds). On Linux this uses the `notify-send`
program (`sudo apt install libnotify-bin` if it is missing); elsewhere the system tray is used. Switch it off in the
three-dot menu (**Desktop notifications**). If neither is available, the entry is not shown and only the window title
counts unread messages.

**Unread badge on the taskbar icon.** The number of unread messages also appears on the taskbar icon: as a red overlay
on Windows, as the dock badge on macOS, and on Linux through the Unity launcher signal that KDE Plasma (and some other
docks) show as a count. On Linux the menu entry made by `packaging/install.sh` must be installed for the badge to appear.
Where the system has no way to show a badge, nothing is shown and the window title still counts.

Messages that could not be delivered are shown in red with a **Retry** link. The window title shows `(n)` when there are
unread messages. Start with `--console` to get the text console below instead of the window.

## Console mode (`--console`)
```
scan                         find other PeerChat devices in the home network (numbered)
pair <number|host> [port]    pair with a scanned device (by number) or a host
reject                       refuse the pairing request that is showing a code on this device
peers                        list paired devices (numbered)
send <me|all|number> <text>  send a message: me = note to yourself, all = every paired device,
                             number = one paired device from the peers list
history <me|all|number> [n]  show a chat (default: the last 20 messages)
retry                        send messages again that did not arrive
unpair <number>              remove a paired device here and tell it to remove this one too
whois <host> [port]          ask one device who it is
info                         show this device
quit                         stop
```

### How to pair two devices
1. Start PeerChat on both. On device A type `scan`, then `pair 1` (the number of the other device).
2. Device B now prints `*** Code: 123456`. Type that code on device A at the `code>` prompt.
3. Both print that they are paired. `peers` on either device shows the other.

The code is never sent over the network (see PROTOCOL.md). You have 2 minutes and 3 tries.

### How messages work
- `send 1 hello` sends to the first paired device. `send all hello` sends to every paired device.
  `send me buy milk` is a note to yourself and never leaves this computer.
- Every message is saved before it is sent. You are told whether it arrived. If a device was switched off,
  the message stays saved as "NOT delivered" and `retry` sends it again later (it never shows up twice).
- Message text is **encrypted** (AES-256-GCM) and signed with keys made while pairing, so nobody on the home
  network can read or change it. A device that is not paired, or that cannot prove it, is turned away and nothing
  it sends is stored or shown. Both devices need the same PeerChat version to chat.
- The data folder (`~/.peerchat`) is private to your user account (permissions 700, files 600).
- `unpair` removes the pairing on both devices (if the other one is on); old chats are kept.

A fake second device on the same PC is not found by `scan` (it scans the home network, not this computer).
Use `pair 127.0.0.1 8889` and `whois 127.0.0.1 8889` for it.

## Start-up options
```
--port N         TCP port to listen on (default 8888)
--data-dir PATH  folder for identity and database (default ~/.peerchat)
--name NAME      device name shown to others (default: computer name)
```

## Where things live
- `~/.peerchat/identity`: this device's permanent ID (never copy it to another device)
- `~/.peerchat/PeerChat.db`: this device's database (each device has its own). It holds all messages as readable text
  and the keys of your paired devices.
- `~/.peerchat/settings.properties`: the size setting

The folder is private to your user (permissions 700, files 600), also when it already existed from an older version.
Other user accounts on the same computer cannot read it.

## Limits
One other address may have at most 16 connections open at once and 100 new ones in 10 seconds; more are answered with
`ERROR BUSY`. Normal use never gets near that.

## Install on Windows
Needs Java 21 or newer (for example Temurin 21 from https://adoptium.net). Put `peerchat.jar` (from `mvn package
-DskipTests`, in `target`) next to `packaging/windows/install.bat`, or build in place, then double-click
`install.bat`. It copies the program to `%LOCALAPPDATA%\PeerChat`, adds **PeerChat** to the Start menu and to
Settings > Apps. No administrator rights are needed. Run it again to update; if it says PeerChat is running, close
it first. The Java location is stored in the Start menu entry, so run the installer again after changing Java.
The first time PeerChat starts, Windows Firewall asks whether Java may use the network: allow it on private
networks. To remove PeerChat, use Settings > Apps or `uninstall.bat`; your chats and keys stay in
`C:\Users\<you>\.peerchat`.

## Known limitations
- Messages are encrypted on the network, but stored as plain text on each device.
- The scan covers only the local /24 network and port 8888. Finding a device that changed its address probes every
  address of that network.
- Unpairing while the other device is off leaves it paired until it is told.
- Text in message bubbles cannot be selected with the mouse.
- Emoji display depends on the fonts installed.
- A new size setting applies after a restart.
- Pairing by a typed IP address still reaches a device in Ghost Mode (its user must confirm the code).
- Devices need the same PeerChat version to chat (0.7.0 changed the message format).
- The taskbar badge is tested on KDE Plasma and Windows; the macOS badge uses Java's own dock support and is untested.
- The Windows installer is a script (it needs Java 21 installed), not a setup program with Java included.

See [TESTING.md](TESTING.md) for what has been tested on real devices and what has not.

## Firewall
Other devices must be able to reach port 8888/tcp on this computer. If a scan from the other device finds
nothing, check the firewall on this one (on Nobara: `sudo firewall-cmd --list-all`) and, if needed:
```
sudo firewall-cmd --add-port=8888/tcp --permanent
sudo firewall-cmd --reload
```

## License
PeerChat is released under the [MIT License](LICENSE). The libraries it bundles keep their own licenses, see
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
