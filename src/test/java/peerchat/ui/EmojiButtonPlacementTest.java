package peerchat.ui;

import org.junit.jupiter.api.Test;

import java.awt.Component;
import java.awt.Container;
import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmojiButtonPlacementTest {
    private static <T> T find(Container container, Class<T> type) {
        for (Component child : container.getComponents()) {
            if (type.isInstance(child)) return type.cast(child);
            if (child instanceof Container inner) {
                T found = find(inner, type);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Test
    void theEmojiButtonSitsInsideTheInputBoxOnTheCentreOfItsLastLine() {
        ChatPanel.Handler handler = (ChatPanel.Handler) Proxy.newProxyInstance(
                ChatPanel.Handler.class.getClassLoader(), new Class<?>[]{ChatPanel.Handler.class}, (proxy, method, args) -> null);
        ChatPanel panel = new ChatPanel(handler);
        EmojiButton button = find(panel, EmojiButton.class);
        EmojiTextArea input = find(panel, EmojiTextArea.class);
        assertNotNull(button);
        assertNotNull(input);
        Container composer = button.getParent();
        int lineHeight = input.getFontMetrics(input.getFont()).getHeight();
        for (int lines = 1; lines <= 3; lines++) {
            composer.setSize(700, lines * lineHeight + Theme.px(36));
            composer.doLayout();
            int boxTop = Theme.px(12);
            int boxBottom = composer.getHeight() - Theme.px(12);
            String where = lines + " line(s)";
            assertTrue(button.getY() >= boxTop, "sticks out above the box with " + where);
            assertTrue(button.getY() + button.getHeight() <= boxBottom, "sticks out below the box with " + where);
            double expected = boxBottom - (lineHeight + Theme.px(12)) / 2.0;
            assertEquals(expected, button.getY() + button.getHeight() / 2.0, 1.0, "centre with " + where);
        }
    }
}
