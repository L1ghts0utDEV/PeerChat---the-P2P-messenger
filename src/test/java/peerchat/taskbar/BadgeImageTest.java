package peerchat.taskbar;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BadgeImageTest {
    @Test
    void labelShowsTheNumberUpTo99() {
        assertEquals("", BadgeImage.label(0));
        assertEquals("", BadgeImage.label(-4));
        assertEquals("1", BadgeImage.label(1));
        assertEquals("99", BadgeImage.label(99));
        assertEquals("99+", BadgeImage.label(100));
        assertEquals("99+", BadgeImage.label(5000));
    }

    @Test
    void overlayIsARoundRedBadge() {
        for (int count : new int[] {1, 42, 250}) {
            BufferedImage image = BadgeImage.overlay(count);
            assertEquals(BadgeImage.SIZE, image.getWidth());
            assertEquals(BadgeImage.SIZE, image.getHeight());
            assertEquals(0, image.getRGB(0, 0) >>> 24, "the corner stays transparent");
            int top = image.getRGB(16, 3);
            assertEquals(255, top >>> 24, "inside the circle");
            assertTrue(((top >> 16) & 0xFF) > 150 && ((top >> 8) & 0xFF) < 100, "red, not white");
        }
    }
}
