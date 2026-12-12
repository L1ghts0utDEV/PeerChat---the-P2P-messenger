package peerchat.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import peerchat.dbus.Connection;
import peerchat.dbus.DBusException;
import peerchat.dbus.Message;
import peerchat.dbus.TestBus;
import peerchat.dbus.Variant;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Plays the part of the desktop (watcher, notifications) on a real throwaway bus and checks what the tray does. */
class StatusNotifierTrayTest {
    private static final String WATCHER = "org.kde.StatusNotifierWatcher";

    @TempDir
    Path dir;

    private TestBus bus;
    private final List<Connection> toClose = new CopyOnWriteArrayList<>();
    private final List<Object> registered = new CopyOnWriteArrayList<>();
    private final List<List<Object>> notifications = new CopyOnWriteArrayList<>();
    private final CountDownLatch opened = new CountDownLatch(1);
    private final CountDownLatch openedTwice = new CountDownLatch(2);
    private final CountDownLatch quit = new CountDownLatch(1);

    @BeforeEach
    void startBus() {
        bus = TestBus.start(dir).orElse(null);
        assumeTrue(bus != null, "needs dbus-daemon on Linux");
    }

    @AfterEach
    void stopBus() {
        for (Connection connection : toClose) connection.close();
        if (bus != null) bus.close();
    }

    private Connection connection() throws Exception {
        Connection connection = bus.connect();
        toClose.add(connection);
        return connection;
    }

    private Connection desktop(List<Object> registrations) throws Exception {
        Connection desktop = connection();
        desktop.export("/StatusNotifierWatcher", call -> {
            registrations.addAll(call.args());
            return Connection.Reply.EMPTY;
        });
        desktop.export("/org/freedesktop/Notifications", call -> {
            notifications.add(call.args());
            return Connection.Reply.of("u", 1L);
        });
        assertTrue(desktop.requestName(WATCHER));
        assertTrue(desktop.requestName("org.freedesktop.Notifications"));
        return desktop;
    }

    private StatusNotifierTray tray() {
        return new StatusNotifierTray(new BufferedImage(48, 48, BufferedImage.TYPE_INT_ARGB), () -> {
            opened.countDown();
            openedTwice.countDown();
        }, quit::countDown, () -> bus.connect());
    }

    private Message call(Connection client, String service, String path, String iface, String member,
                         String signature, Object... args) throws Exception {
        return client.call(Message.methodCall(service, path, iface, member, signature, List.of(args)), 3000);
    }

    private String registeredService() {
        assertEquals(1, registered.size());
        String service = (String) registered.get(0);
        assertTrue(service.startsWith("org.kde.StatusNotifierItem-"), service);
        return service;
    }

    @Test
    void itRegistersWithTheDesktopAndAnswersTheIconAndTheMenu() throws Exception {
        desktop(registered);
        StatusNotifierTray tray = tray();
        assertTrue(tray.available());
        assertTrue(tray.ensure());
        assertTrue(tray.ensure(), "asking again does not register twice");
        String service = registeredService();

        Connection client = connection();
        Map<?, ?> all = (Map<?, ?>) call(client, service, "/StatusNotifierItem", "org.freedesktop.DBus.Properties",
                "GetAll", "s", "org.kde.StatusNotifierItem").args().get(0);
        assertEquals(Variant.string("peerchat"), all.get("Id"));
        assertEquals(Variant.string("Active"), all.get("Status"));
        assertEquals(Variant.bool(false), all.get("ItemIsMenu"));
        assertEquals(new Variant("o", "/MenuBar"), all.get("Menu"));
        assertEquals(3, ((List<?>) ((Variant) all.get("IconPixmap")).value()).size(), "three sizes as a fallback");

        Message layout = call(client, service, "/MenuBar", "com.canonical.dbusmenu", "GetLayout", "iias", 0, -1, List.of());
        List<?> root = (List<?>) layout.args().get(1);
        List<?> children = (List<?>) root.get(2);
        assertEquals(3, children.size());
        assertEquals(Variant.string("Open PeerChat"), props(children.get(0)).get("label"));
        assertEquals(Variant.string("separator"), props(children.get(1)).get("type"));
        assertEquals(Variant.string("Quit"), props(children.get(2)).get("label"));

        call(client, service, "/MenuBar", "com.canonical.dbusmenu", "Event", "isvu", 1, "clicked", Variant.uint32(0), 0L);
        assertTrue(opened.await(3, TimeUnit.SECONDS), "Open in the menu shows the window");
        call(client, service, "/StatusNotifierItem", "org.kde.StatusNotifierItem", "Activate", "ii", 5, 5);
        assertTrue(openedTwice.await(3, TimeUnit.SECONDS), "a click on the icon shows the window too");
        assertEquals(1, quit.getCount());
        call(client, service, "/MenuBar", "com.canonical.dbusmenu", "Event", "isvu", 3, "clicked", Variant.uint32(0), 0L);
        assertTrue(quit.await(3, TimeUnit.SECONDS), "Quit in the menu quits");

        DBusException unknown = assertThrows(DBusException.class, () -> call(client, service, "/StatusNotifierItem",
                "org.kde.StatusNotifierItem", "Nope", ""));
        assertEquals("org.freedesktop.DBus.Error.UnknownMethod", unknown.name());
        DBusException noObject = assertThrows(DBusException.class, () -> call(client, service, "/Nothing",
                "org.kde.StatusNotifierItem", "Activate", "ii", 1, 1));
        assertEquals("org.freedesktop.DBus.Error.UnknownObject", noObject.name());
        tray.close();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> props(Object variantItem) {
        return (Map<String, Object>) ((List<?>) ((Variant) variantItem).value()).get(1);
    }

    @Test
    void aNewToolTipIsAnnouncedAndAnswered() throws Exception {
        desktop(registered);
        StatusNotifierTray tray = tray();
        assertTrue(tray.ensure());
        String service = registeredService();

        Connection client = connection();
        CountDownLatch announced = new CountDownLatch(1);
        client.onSignal(signal -> {
            if ("NewToolTip".equals(signal.member())) announced.countDown();
        });
        client.addMatch("type='signal',interface='org.kde.StatusNotifierItem',member='NewToolTip'");
        tray.setToolTip("PeerChat (2 unread)");
        assertTrue(announced.await(3, TimeUnit.SECONDS));

        Variant toolTip = (Variant) call(client, service, "/StatusNotifierItem", "org.freedesktop.DBus.Properties",
                "Get", "ss", "org.kde.StatusNotifierItem", "ToolTip").args().get(0);
        assertEquals("PeerChat (2 unread)", ((List<?>) toolTip.value()).get(2));
        tray.close();
    }

    @Test
    void messagesBecomeDesktopNotificationsWithTheTextEscaped() throws Exception {
        desktop(registered);
        StatusNotifierTray tray = tray();
        tray.showMessage("ignored", "before the icon exists");
        assertTrue(notifications.isEmpty());
        assertTrue(tray.ensure());
        tray.showMessage("Anna", "a <b>bold</b> & more");
        assertEquals(1, notifications.size());
        assertEquals("Anna", notifications.get(0).get(3));
        assertEquals("a &lt;b&gt;bold&lt;/b&gt; &amp; more", notifications.get(0).get(4));
        tray.close();
    }

    @Test
    void withoutADesktopTrayNothingIsShown() {
        StatusNotifierTray tray = tray();
        assertFalse(tray.available());
        assertFalse(tray.ensure());
        tray.close();
    }

    @Test
    void itRegistersAgainWhenTheDesktopTrayRestarts() throws Exception {
        Connection first = desktop(registered);
        StatusNotifierTray tray = tray();
        assertTrue(tray.ensure());
        registeredService();

        first.close();
        List<Object> afterRestart = new CopyOnWriteArrayList<>();
        desktop(afterRestart);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (afterRestart.isEmpty() && System.nanoTime() < deadline) Thread.sleep(50);
        assertEquals(registered, afterRestart, "the restarted tray was told about the icon again");
        tray.close();
    }

    @Test
    void closingRemovesTheIcon() throws Exception {
        desktop(registered);
        StatusNotifierTray tray = tray();
        assertTrue(tray.ensure());
        String service = registeredService();
        Connection client = connection();
        assertTrue(client.nameHasOwner(service));
        tray.close();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (client.nameHasOwner(service) && System.nanoTime() < deadline) Thread.sleep(50);
        assertFalse(client.nameHasOwner(service), "the desktop drops the icon when the name goes away");
    }
}
