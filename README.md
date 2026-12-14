# PeerChat

Peer-to-peer messenger for the home network: no internet, no accounts. Version 0.9.0 (pre-release, close to 1.0.0).
The wire protocol is described in `PROTOCOL.md`.
Source: https://github.com/L1ghts0utDEV/PeerChat---the-P2P-messenger

## Download
Get PeerChat from the [Releases](https://github.com/L1ghts0utDEV/PeerChat---the-P2P-messenger/releases) page:
- **Windows:** `PeerChat-Setup-<version>.exe`. It brings its own Java, so nothing else has to be installed (see
  "Install on Windows").
- **Linux, macOS and others:** `peerchat.jar`. Start it with `java -jar peerchat.jar` (needs Java 21, see below). To
  get a menu entry on Linux, the jar has to be placed by hand, see "Install on Linux".
- `peerchat.zip` is the whole project folder with `peerchat.jar` already placed in `packaging/windows`, for the
  script installer on Windows.

## Requirements
To run PeerChat:
- **All systems:** the devices must be on the same home network, and port 8888/tcp must reach this computer (see
  "Firewall").
- **Windows:** 64-bit Windows 10 or newer. The setup program needs nothing else; the script installer (`install.bat`)
  needs Java 21 or newer.
- **Linux:** Java 21 or newer (`sudo apt install openjdk-21-jre` on Debian and Ubuntu; on other systems the Java 21 package of
  your distribution, or Temurin 21 from https://adoptium.net) and a desktop session. Pop-ups for new messages use `notify-send` (`sudo apt install
  libnotify-bin`); without it they go through the tray icon, and without a tray icon the window title still counts unread messages.
- **macOS:** Java 21 or newer. There is no installer: start the jar with `java -jar peerchat.jar`.

PeerChat is tested on Linux with KDE Plasma and on Windows. macOS has not been tested (see [TESTING.md](TESTING.md)).

To build it yourself (the two "Run" sections below):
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

Without Maven there is nothing to build:

> [!IMPORTANT]
> **The jar has to be placed by hand.** `install.sh` does not download it, and the release zip keeps its jar in
> `packaging/windows`, where `install.sh` does not look. So download `peerchat.jar` from the
> [Releases](https://github.com/L1ghts0utDEV/PeerChat---the-P2P-messenger/releases) page and copy it **next to
> `install.sh`** (into the `packaging` folder), then run `packaging/install.sh`. To only try PeerChat, without a menu
> entry, `java -jar peerchat.jar` is enough.

The window is registered under the class name `PeerChat`, so the taskbar groups it with the menu entry.

## The window
`java -jar target/peerchat.jar` opens the PeerChat window. Left: your chats (Notes to self, Everyone, and one chat per
paired device). The round "+" button (or Ctrl+N) opens **Add device**: it scans the home network, lists the devices it
finds, and pairs with the one you pick; the other device shows a 6-digit code that you type here. If the scan finds
nothing, use "Connect by IP address". Right-click a device in the list, or use the menu in the chat header, to unpair or
to give it a **nickname**. A nickname is a private name that only you see: it replaces the device's own name in the chat
list, the chat header, the sender names in the Everyone chat and in notifications (the real name stays in the small
text under the name in the header). It is kept on this device only and never sent to anyone. Setting an empty
nickname, or "Use device name", brings the real name back.

The smiley button at the right end of the input opens the **emoji picker**: search by name, or browse the categories
and the emoji you used most recently. A click puts the emoji at the cursor; hold Shift to pick several in a row. Emoji
are drawn as pictures in the input too.
The window text uses the Comic Neue font, which is built in (see [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md)).
The menu **PeerChat > Diagnostics** shows this device's address, port and data folder.

**PeerChat > Settings** (the three-dot button next to "+", or Ctrl+,) has a size slider from 80 to 200 percent for this
device. The new size is used the next time you start PeerChat. The choice is kept in `settings.properties` in the data
folder. There is no menu bar; Ctrl+N (add device), Ctrl+, (settings) and Ctrl+Q (quit) work anywhere in the window.

**Online status.** A device counts as online while PeerChat is running and its window is not minimized (a window hidden in the tray
counts as online, because the device can still be reached). In the chat list a
green dot sits on the avatar of an online device (grey when it is offline). In the header of an open chat the line
reads `Online · Linux · 192.168.178.58` or `Offline · Linux · ...`. A device that has been quiet for 90 seconds, or that
quit, shows as offline.

**Remembered between starts:** the chat that was open, the unread counts, and the size and position of the window.

**Background mode and the tray.** Closing the window does not quit PeerChat: it keeps running as an icon in the system
tray, so messages still arrive and show a pop-up. Click the icon to open the window again, or right-click it for **Open
PeerChat** and **Quit**. Ctrl+Q and **Quit** in the three-dot menu really quit. Starting PeerChat a second time while it
waits in the tray (from the application menu, say) just brings the window up. In **Settings** you can turn "Keep running
when I close the window" off, and turn on "Start PeerChat when I log in" (it then starts hidden in the tray; on Linux this
is a file in `~/.config/autostart`, on Windows an entry for your user under `Run` in the registry). If the system has no
tray icon, closing the window quits PeerChat as before.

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
help                         list these commands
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
  it sends is stored or shown. Both devices need PeerChat 0.7.0 or newer to chat. If one is older, the sender is told that device needs an update.
- The data folder (`~/.peerchat`) is private to your user account (permissions 700, files 600).
- `unpair` removes the pairing on both devices (if the other one is on); old chats are kept.

A fake second device on the same PC is not found by `scan` (it scans the home network, not this computer).
Use `pair 127.0.0.1 8889` and `whois 127.0.0.1 8889` for it.

## Start-up options
```
--port N         TCP port to listen on (default 8888)
--data-dir PATH  folder for identity and database (default ~/.peerchat)
--name NAME      device name shown to others (default: computer name)
--console        use the text console instead of the window
--hidden         start without showing the window (it waits in the tray)
```

## Where things live
- `~/.peerchat/identity`: this device's permanent ID (never copy it to another device)
- `~/.peerchat/PeerChat.db`: this device's database (each device has its own). It holds all messages as readable text
  and the keys of your paired devices.
- `~/.peerchat/settings.properties`: the size setting

The folder is private to your user (permissions 700, files 600), also when it already existed from an older version.
Other user accounts on the same computer cannot read it.

## Coming from HomeHub
PeerChat was called HomeHub until version 0.7.0. The first time PeerChat starts it moves your data over by itself:
`~/.homehub` becomes `~/.peerchat` and `HomeHub.db` becomes `PeerChat.db`, so chats, keys and paired devices stay.
Close the old HomeHub first (the move is refused while its port is in use), and run `packaging/install.sh` to replace
its launcher and menu entry. The network protocol did not change, so a device still running HomeHub 0.7.0 can chat
with PeerChat 0.7.0.

## Limits
One other address may have at most 16 connections open at once and 100 new ones in 10 seconds; more are answered with
`ERROR BUSY`. Normal use never gets near that.

## Install on Windows
The easy way is the setup program, `PeerChat-Setup-<version>.exe`, from the
[Releases](https://github.com/L1ghts0utDEV/PeerChat---the-P2P-messenger/releases) page. It brings its own Java, so
nothing else has to be installed. It installs for the current user only (no administrator rights), adds **PeerChat**
to the Start menu and to Settings > Apps, and updates an older PeerChat when you run it again; if PeerChat is
running, the setup asks to close it. A PeerChat installed with `install.bat` is replaced, and its entry under
Settings > Apps is removed. To install for all users, start the setup from a command line with `/ALLUSERS`. The setup
program is not signed, so Windows may show a warning first (**More info**, then **Run anyway**).

**With a script instead** (needs Java 21 or newer, for example Temurin 21 from https://adoptium.net). Put `peerchat.jar` (from `mvn package
-DskipTests`, in `target`) next to `packaging/windows/install.bat`, or build in place, then double-click
`install.bat`. It copies the program to `%LOCALAPPDATA%\PeerChat`, adds **PeerChat** to the Start menu and to
Settings > Apps. No administrator rights are needed. Run it again to update; if it says PeerChat is running, close
it first. The Java location is stored in the Start menu entry, so run the installer again after changing Java.
**If Windows says "Smart App Control has blocked this file".** On Windows 11, Smart App Control blocks scripts such as
`install.bat` when they come from the internet. Before you extract the ZIP, right-click it, choose **Properties**, tick
**Unblock** at the bottom, click OK, and then extract it again. Files that were not downloaded (from a USB stick, say) are
not affected. There is no need to turn Smart App Control off.

The first time PeerChat starts, Windows Firewall asks whether Java may use the network: allow it on private
networks. To remove PeerChat, use Settings > Apps (or `uninstall.bat` after a script install); your chats and keys stay in
`C:\Users\<you>\.peerchat`.

## Known limitations
- Messages are encrypted on the network, but stored as plain text on each device.
- The scan covers only the local /24 network and port 8888. Finding a device that changed its address probes every
  address of that network.
- Unpairing while the other device is off leaves it paired until it is told.
- Text in message bubbles cannot be selected with the mouse.
- About 500 common emoji are built in and drawn as pictures. Other emoji (skin tones, most flags) are drawn as text, so they depend on the fonts installed.
- A new size setting applies after a restart.
- Pairing by a typed IP address still reaches a device in Ghost Mode (its user must confirm the code).
- Devices older than 0.7.0 cannot chat with newer ones (0.7.0 changed the message format). A newer PeerChat tells you
  when the other device needs an update; an older one cannot. The rules for future versions are in
  [PROTOCOL.md](PROTOCOL.md) ("Compatibility between versions").
- The taskbar badge is tested on KDE Plasma and Windows; the macOS badge uses Java's own dock support and is untested.
- The tray icon talks to the desktop directly on KDE Plasma (and on GNOME with the AppIndicator extension). On other
  systems it uses Java's own tray support, which depends on the desktop; if no icon shows up, turn off "Keep running
  when I close the window" in Settings.
- The Windows setup program is not code-signed, so Windows may warn before running it. The script installer (`install.bat`) needs Java 21 installed.

See [TESTING.md](TESTING.md) for what has been tested on real devices and what has not.

## Firewall
Other devices must be able to reach port 8888/tcp on this computer. If a scan from the other device finds
nothing, check the firewall on this one (on Nobara: `sudo firewall-cmd --list-all`) and, if needed:
```
sudo firewall-cmd --add-port=8888/tcp --permanent
sudo firewall-cmd --reload
```
On Ubuntu or Debian with `ufw`: `sudo ufw allow 8888/tcp`.

## License
PeerChat is released under the [MIT License](LICENSE). The libraries it bundles keep their own licenses, see
[THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
