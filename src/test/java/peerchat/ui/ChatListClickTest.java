package peerchat.ui;

import org.junit.jupiter.api.Test;

import javax.swing.DefaultListModel;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatListClickTest {
    private static SidebarPanel.ChatList list() {
        DefaultListModel<ChatEntry> model = new DefaultListModel<>();
        for (int i = 0; i < 3; i++) {
            model.addElement(new ChatEntry("room" + i, ChatEntry.Kind.DEVICE, "Device " + i, "Linux", null, "", 0L, 0, false));
        }
        SidebarPanel.ChatList list = new SidebarPanel.ChatList(model);
        list.setSize(300, 700);
        return list;
    }

    private static void click(SidebarPanel.ChatList list, Point at) {
        long now = System.currentTimeMillis();
        for (int id : new int[]{MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED}) {
            list.dispatchEvent(new MouseEvent(list, id, now, InputEvent.BUTTON1_DOWN_MASK, at.x, at.y, 1, false, MouseEvent.BUTTON1));
        }
    }

    @Test
    void theSpaceBelowTheLastRowBelongsToNoRow() {
        SidebarPanel.ChatList list = list();
        Rectangle last = list.getCellBounds(2, 2);
        assertEquals(2, list.locationToIndex(new Point(10, last.y + last.height - 1)));
        assertEquals(-1, list.locationToIndex(new Point(10, last.y + last.height + 20)));
        assertEquals(-1, list.locationToIndex(new Point(10, 690)));
        assertEquals(0, list.locationToIndex(new Point(10, 1)));
    }

    @Test
    void clickingTheEmptySpaceChangesNothingAndClickingARowStillSelectsIt() {
        SidebarPanel.ChatList list = list();
        list.setSelectedIndex(1);
        Rectangle last = list.getCellBounds(2, 2);
        click(list, new Point(10, last.y + last.height + 40));
        assertEquals(1, list.getSelectedIndex(), "empty space must not select the last row");
        click(list, new Point(10, list.getCellBounds(0, 0).y + 5));
        assertEquals(0, list.getSelectedIndex());
        click(list, new Point(10, last.y + 5));
        assertEquals(2, list.getSelectedIndex());
    }
}
