package peerchat.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.awt.Font;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ThemeTest {
    @AfterEach
    void backToNormal() {
        Theme.setScale(1.0);
    }

    @Test
    void normalScaleLeavesSizesAlone() {
        assertEquals(38, Theme.px(38));
        assertEquals(0, Theme.px(0));
        assertEquals(1, Theme.px(1));
    }

    @Test
    void sizesFollowTheScale() {
        Theme.setScale(1.5);
        assertEquals(57, Theme.px(38));
        assertEquals(0, Theme.px(0));
        Theme.setScale(0.8);
        assertEquals(30, Theme.px(38));
    }

    @Test
    void theScaleStaysInASaneRange() {
        Theme.setScale(100);
        assertEquals(3.0f, Theme.scale());
        Theme.setScale(0.01);
        assertEquals(0.5f, Theme.scale());
    }

    @Test
    void fontsGrowWithTheScaleUnlessTheSizeIsAlreadyScaled() {
        Theme.setScale(2.0);
        float factor = Fonts.sizeFactor(); // Comic Neue is drawn a little larger than the size asked for
        assertEquals(28f * factor, Theme.font(Font.PLAIN, 14f).getSize2D(), 0.01f);
        assertEquals(14f * factor, Theme.fontPx(Font.PLAIN, 14f).getSize2D(), 0.01f);
    }
}
