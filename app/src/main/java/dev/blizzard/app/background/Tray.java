package dev.blizzard.app.background;

import java.awt.AWTException;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.io.IOException;
import java.net.URL;
import javax.imageio.ImageIO;

/** The icon next to the clock. */
public final class Tray {
    private final TrayIcon icon;
    private boolean shown;

    /** Its actions run in another thread than that of the window. */
    public Tray(URL image, String openText, String quitText, Runnable open, Runnable quit) throws IOException {
        Image picture = ImageIO.read(image);
        PopupMenu menu = new PopupMenu();
        menu.add(item(openText, open));
        menu.add(item(quitText, quit));
        icon = new TrayIcon(picture, "Blizzard", menu);
        icon.setImageAutoSize(true);
        icon.addActionListener(event -> open.run());
    }

    private static MenuItem item(String text, Runnable action) {
        MenuItem item = new MenuItem(text);
        item.addActionListener(event -> action.run());
        return item;
    }

    public static boolean isSupported() {
        return SystemTray.isSupported();
    }

    /** Whether the icon has more than 16 pixels, as when Windows makes everything larger. */
    public static boolean isLarge() {
        return SystemTray.getSystemTray().getTrayIconSize().width > 16;
    }

    /** False if there is nowhere to show it yet, which happens while Windows is starting. */
    public boolean show() {
        if (!shown) {
            try {
                SystemTray.getSystemTray().add(icon);
                shown = true;
            } catch (AWTException e) {
                return false;
            }
        }
        return true;
    }

    public void say(String text) {
        icon.displayMessage("Blizzard", text, TrayIcon.MessageType.NONE);
    }
}
