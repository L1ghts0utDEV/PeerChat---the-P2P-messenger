# Testing

## Automated
`mvn test` runs all tests. Some of them open a window, so on a machine without a screen use
`xvfb-run -a mvn test`. A test that talks to a throwaway D-Bus daemon (the Linux taskbar badge) is skipped when
`dbus-daemon` and `dbus-monitor` are not installed. GitHub runs the tests on every push (see
`.github/workflows/test.yml`).

## Checked by hand on real devices (October 2026)
Linux with KDE Plasma and Windows, several devices on one home network:
- pairing, direct and "everyone" messages, delivery status, retry, unpairing
- a device that goes quiet (locked or asleep) shows as offline after about a minute and a half
- the window at 120 and 130 percent size, on Linux and Windows
- Ghost Mode: a ghost does not show up in "Add a device", not even for paired devices
- the taskbar icon sits in the same place as the menu entry (KDE)
- the unread badge on the taskbar icon (KDE and Windows)
- the Windows script installer (`install.bat`): install, update while running, uninstall
- emoji as pictures in bubbles, the chat list, the header and avatars; a long run of emoji wraps correctly

## Not tested yet
- **A real older device.** Send a message from this version to a device that still runs PeerChat 0.6 or HomeHub
  (for example an old jar on another laptop). The message should say "Their PeerChat needs an update" and the
  sidebar footer should name the device. Automatic tests only use a fake old device that does not know `CHATE`.
- **A device that changed its IP address.** Finding it again by the signed locate step is only tested on one
  computer (loopback). The home router used for testing rarely hands out new addresses, so this has not been seen on
  a real network yet.
- **macOS.** The unread badge uses Java's own dock support and has never run on a Mac.
- **Window sizes between the ones above** (for example 125 and 150 percent).
- **The tray icon on real desktops.** On KDE Plasma the icon is a StatusNotifierItem with a dbusmenu, tested against a
  throwaway D-Bus daemon and GLib's `gdbus` (not against Plasma itself). Still to try on real machines: Plasma on X11
  and on Wayland (click to open, the menu with Open and Quit), GNOME with the AppIndicator extension, and Windows and
  macOS, where Java's own tray support is used.
- **Closing to the tray and waking it again** by starting PeerChat a second time (tested here only with a fake tray
  and with two real programs talking over the local ports).
- **Start at log in.** The Linux autostart file and the Windows registry commands are checked by automatic tests, but
  no real log in was tried on either system.
- **The Windows installer skipping Oracle's `javapath` stub** (found on a laptop where the pinned shortcut showed a
  second taskbar icon).
- **The font in the parts FlatLaf draws** (the three-dot menu, tooltips, the address and port fields). Only the
  plain Swing look can be checked here; FlatLaf is told to use Comic Neue through `setPreferredFontFamily`.
- **Comic Neue on Windows** (sharpness at small sizes), and which system fonts Windows picks for Cyrillic, Chinese and
  emoji text. Characters the font lacks are drawn with Java's SansSerif; about 500 common emoji are built in as pictures (next point).
- **The emoji picker.** Click the smiley at the right end of the input. It must open above the button, close when you
  click somewhere else or press Escape, and a click must put the emoji at the cursor (Shift+click keeps it open). It is
  tested here only without a window manager, so how it takes and gives back the focus under KDE and on Windows is open.
- **Emoji in the input itself.** Type, paste and pick emoji in the input, also in a text that wraps onto several lines:
  the caret must never end up inside an emoji, the arrow keys and Backspace must treat an emoji as one character.
- **Nicknames.** Give a device a nickname (right-click it in the list, or the menu in the chat header) and check the
  chat list, the header, the sender names in the Everyone chat and the notification. "Use device name" must bring the
  real name back, and the nickname must still be there after restarting PeerChat.
- **Smart App Control and `install.bat`.** The "Unblock" steps in the README are from Microsoft's description of how
  the block works and have not been tried on a PC that has Smart App Control on.
- **The setup program (`PeerChat-Setup-<version>.exe`).** GitHub builds it (Actions > windows installer); nobody has
  run it yet. Try it on a PC without Java and on one with Java: install (no administrator prompt), start PeerChat
  from the Start menu, **pair with another device** (pairing fails if the bundled Java lacks the `jdk.crypto.ec`
  module), close to the tray and wake it again, switch on "start at log in" and log in again. Then run a newer setup
  over it while PeerChat is running (it must ask to close it); run it over an `install.bat` install (the old entry
  under Settings > Apps must disappear, and "start at log in" has to be switched on again if it was on); uninstall
  from Settings > Apps (the chats in `.peerchat` stay, the start-up entry goes); and `PeerChat-Setup-<version>.exe
  /ALLUSERS` from a command line (installs to Program Files and asks for administrator rights). Also note what
  Windows says about an unsigned download (SmartScreen, and Smart App Control where it is on).
