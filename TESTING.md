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
- the Windows installer: install, update while running, uninstall

## Not tested yet
- **A device that changed its IP address.** Finding it again by the signed locate step is only tested on one
  computer (loopback). The home router used for testing rarely hands out new addresses, so this has not been seen on
  a real network yet.
- **macOS.** The unread badge uses Java's own dock support and has never run on a Mac.
- **Window sizes between the ones above** (for example 125 and 150 percent).
