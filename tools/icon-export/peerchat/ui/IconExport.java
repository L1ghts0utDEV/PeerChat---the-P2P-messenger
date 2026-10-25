package peerchat.ui;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

/**
 * Writes the window icon (drawn in MainWindow.icons()) as PNG files, one per size, for the installed launcher icon.
 * Run from the project folder, after compiling the project:
 * {@code javac -cp <classes> -d /tmp/x tools/icon-export/peerchat/ui/IconExport.java && java -Djava.awt.headless=true -cp <classes>:/tmp/x peerchat.ui.IconExport packaging/icons}
 */
public final class IconExport {
    public static void main(String[] args) throws Exception {
        File folder = new File(args.length > 0 ? args[0] : "packaging/icons");
        folder.mkdirs();
        List<Image> icons = MainWindow.icons();
        for (Image image : icons) {
            int size = image.getWidth(null);
            ImageIO.write((BufferedImage) image, "png", new File(folder, "peerchat-" + size + ".png"));
            System.out.println("wrote peerchat-" + size + ".png");
        }
    }
}
