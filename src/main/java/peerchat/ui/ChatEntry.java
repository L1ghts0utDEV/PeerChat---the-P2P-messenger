package peerchat.ui;

import peerchat.core.OsType;

/**
 * One line of the chat list.
 *
 * @param roomId   the chat's ID: a device ID, "EVERYONE" or "SELF"
 * @param kind     which kind of chat it is
 * @param title    the name shown
 * @param subtitle small text for the chat header
 * @param os       the device's OS (for device chats)
 * @param preview  the start of the newest message, or empty
 * @param lastTime time of the newest message, or 0 if there is none
 * @param unread   number of unread messages
 */
public record ChatEntry(String roomId, Kind kind, String title, String subtitle, OsType os, String preview,
                        long lastTime, int unread, boolean online) {

    public ChatEntry(String roomId, Kind kind, String title, String subtitle, OsType os, String preview,
                     long lastTime, int unread) {
        this(roomId, kind, title, subtitle, os, preview, lastTime, unread, false);
    }


    public enum Kind { SELF, EVERYONE, DEVICE }
}
