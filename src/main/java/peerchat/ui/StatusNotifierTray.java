package peerchat.ui;

import peerchat.dbus.Connection;
import peerchat.dbus.Connection.Reply;
import peerchat.dbus.DBusException;
import peerchat.dbus.Message;
import peerchat.dbus.Variant;

import javax.swing.SwingUtilities;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * The tray icon the way KDE Plasma (and GNOME with the AppIndicator extension) wants it: a "StatusNotifierItem" that
 * talks to the desktop over D-Bus, with its menu as a "dbusmenu". Java's own tray support only reaches Plasma through
 * an old translation layer that loses the clicks, so on Linux this is tried first.
 */
final class StatusNotifierTray implements Tray {
    private static final System.Logger LOG = System.getLogger(StatusNotifierTray.class.getName());

    static final String ITEM_IFACE = "org.kde.StatusNotifierItem";
    static final String ITEM_PATH = "/StatusNotifierItem";
    static final String MENU_IFACE = "com.canonical.dbusmenu";
    static final String MENU_PATH = "/MenuBar";
    private static final String PROPERTIES = "org.freedesktop.DBus.Properties";
    private static final String INTROSPECTABLE = "org.freedesktop.DBus.Introspectable";
    private static final String WATCHER_PATH = "/StatusNotifierWatcher";
    private static final String[] WATCHERS = {"org.kde.StatusNotifierWatcher", "org.freedesktop.StatusNotifierWatcher"};
    private static final int OPEN_ID = 1;
    private static final int SEPARATOR_ID = 2;
    private static final int QUIT_ID = 3;
    private static final String NOTIFICATIONS = "org.freedesktop.Notifications";

    private static final String ITEM_XML = """
            <!DOCTYPE node PUBLIC "-//freedesktop//DTD D-BUS Object Introspection 1.0//EN" "http://www.freedesktop.org/standards/dbus/1.0/introspect.dtd">
            <node>
              <interface name="org.freedesktop.DBus.Introspectable"><method name="Introspect"><arg type="s" direction="out"/></method></interface>
              <interface name="org.freedesktop.DBus.Properties">
                <method name="Get"><arg type="s" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="out"/></method>
                <method name="GetAll"><arg type="s" direction="in"/><arg type="a{sv}" direction="out"/></method>
              </interface>
              <interface name="org.kde.StatusNotifierItem">
                <property name="Category" type="s" access="read"/>
                <property name="Id" type="s" access="read"/>
                <property name="Title" type="s" access="read"/>
                <property name="Status" type="s" access="read"/>
                <property name="WindowId" type="u" access="read"/>
                <property name="IconName" type="s" access="read"/>
                <property name="IconPixmap" type="a(iiay)" access="read"/>
                <property name="OverlayIconName" type="s" access="read"/>
                <property name="OverlayIconPixmap" type="a(iiay)" access="read"/>
                <property name="AttentionIconName" type="s" access="read"/>
                <property name="AttentionIconPixmap" type="a(iiay)" access="read"/>
                <property name="AttentionMovieName" type="s" access="read"/>
                <property name="ToolTip" type="(sa(iiay)ss)" access="read"/>
                <property name="ItemIsMenu" type="b" access="read"/>
                <property name="Menu" type="o" access="read"/>
                <method name="ContextMenu"><arg type="i" direction="in"/><arg type="i" direction="in"/></method>
                <method name="Activate"><arg type="i" direction="in"/><arg type="i" direction="in"/></method>
                <method name="SecondaryActivate"><arg type="i" direction="in"/><arg type="i" direction="in"/></method>
                <method name="Scroll"><arg type="i" direction="in"/><arg type="s" direction="in"/></method>
                <signal name="NewTitle"/><signal name="NewIcon"/><signal name="NewToolTip"/><signal name="NewStatus"><arg type="s"/></signal>
              </interface>
            </node>
            """;

    private static final String MENU_XML = """
            <!DOCTYPE node PUBLIC "-//freedesktop//DTD D-BUS Object Introspection 1.0//EN" "http://www.freedesktop.org/standards/dbus/1.0/introspect.dtd">
            <node>
              <interface name="org.freedesktop.DBus.Introspectable"><method name="Introspect"><arg type="s" direction="out"/></method></interface>
              <interface name="org.freedesktop.DBus.Properties">
                <method name="Get"><arg type="s" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="out"/></method>
                <method name="GetAll"><arg type="s" direction="in"/><arg type="a{sv}" direction="out"/></method>
              </interface>
              <interface name="com.canonical.dbusmenu">
                <property name="Version" type="u" access="read"/>
                <property name="TextDirection" type="s" access="read"/>
                <property name="Status" type="s" access="read"/>
                <property name="IconThemePath" type="as" access="read"/>
                <method name="GetLayout"><arg type="i" direction="in"/><arg type="i" direction="in"/><arg type="as" direction="in"/><arg type="u" direction="out"/><arg type="(ia{sv}av)" direction="out"/></method>
                <method name="GetGroupProperties"><arg type="ai" direction="in"/><arg type="as" direction="in"/><arg type="a(ia{sv})" direction="out"/></method>
                <method name="GetProperty"><arg type="i" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="out"/></method>
                <method name="Event"><arg type="i" direction="in"/><arg type="s" direction="in"/><arg type="v" direction="in"/><arg type="u" direction="in"/></method>
                <method name="EventGroup"><arg type="a(isvu)" direction="in"/><arg type="ai" direction="out"/></method>
                <method name="AboutToShow"><arg type="i" direction="in"/><arg type="b" direction="out"/></method>
                <method name="AboutToShowGroup"><arg type="ai" direction="in"/><arg type="ai" direction="out"/><arg type="ai" direction="out"/></method>
                <signal name="ItemsPropertiesUpdated"><arg type="a(ia{sv})"/><arg type="a(ia{sv})"/></signal>
                <signal name="LayoutUpdated"><arg type="u"/><arg type="i"/></signal>
              </interface>
            </node>
            """;

    private final Image image;
    private final Runnable onOpen;
    private final Runnable onQuit;
    private final Callable<Connection> connector;
    private Connection bus;
    private String watcher;
    private String serviceName;
    private boolean registered;
    private volatile String toolTip = "PeerChat";
    private volatile List<Object> pixmaps;

    StatusNotifierTray(Image image, Runnable onOpen, Runnable onQuit) {
        this(image, onOpen, onQuit, Connection::connectToSession);
    }

    StatusNotifierTray(Image image, Runnable onOpen, Runnable onQuit, Callable<Connection> connector) {
        this.image = image;
        this.onOpen = onOpen;
        this.onQuit = onQuit;
        this.connector = connector;
    }

    static boolean possible() {
        return Connection.sessionBusPresent();
    }

    // ------------------------------------------------------------------ the Tray interface

    @Override
    public synchronized boolean available() {
        try {
            return connect() && findWatcher() != null;
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public synchronized boolean ensure() {
        if (registered && bus != null && bus.isOpen()) return true;
        registered = false;
        try {
            if (!connect()) return false;
            watcher = findWatcher();
            if (watcher == null) return false;
            register();
            registered = true;
            return true;
        } catch (IOException e) {
            LOG.log(System.Logger.Level.DEBUG, "The tray icon could not be registered: {0}", e.getMessage());
            return false;
        }
    }

    @Override
    public void setToolTip(String text) {
        toolTip = text;
        Connection connection;
        synchronized (this) {
            connection = registered ? bus : null;
        }
        if (connection == null) return;
        try {
            connection.emit(ITEM_PATH, ITEM_IFACE, "NewToolTip", "", List.of());
        } catch (IOException e) {
            // the desktop will show the new text the next time it asks
        }
    }

    @Override
    public void showMessage(String title, String body) {
        Connection connection;
        synchronized (this) {
            connection = registered ? bus : null;
        }
        if (connection == null) return;
        try {
            connection.call(Message.methodCall(NOTIFICATIONS, "/org/freedesktop/Notifications", NOTIFICATIONS, "Notify",
                    "susssasa{sv}i", List.of("PeerChat", 0L, "peerchat", title, escape(body), List.of(), Map.of(), -1)), 2000);
        } catch (IOException e) {
            // a missing pop-up is not worth an error
        }
    }

    @Override
    public synchronized void close() {
        if (bus != null) bus.close(); // the desktop removes the icon as soon as our name disappears
        bus = null;
        registered = false;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------------ connecting and registering

    private boolean connect() {
        if (bus != null && bus.isOpen()) return true;
        bus = null;
        registered = false;
        Connection connection = null;
        try {
            connection = connector.call();
            connection.export(ITEM_PATH, this::handleItem);
            connection.export(MENU_PATH, this::handleMenu);
            connection.onSignal(this::onSignal);
            String name = "org.kde.StatusNotifierItem-" + ProcessHandle.current().pid() + "-1";
            if (!connection.requestName(name)) {
                connection.close();
                return false;
            }
            for (String candidate : WATCHERS) {
                connection.addMatch("type='signal',sender='org.freedesktop.DBus',interface='org.freedesktop.DBus',"
                        + "member='NameOwnerChanged',arg0='" + candidate + "'");
            }
            serviceName = name;
            bus = connection;
            return true;
        } catch (Exception e) {
            LOG.log(System.Logger.Level.DEBUG, "No session bus for the tray icon: {0}", e.getMessage());
            if (connection != null) connection.close();
            return false;
        }
    }

    private String findWatcher() throws IOException {
        for (String candidate : WATCHERS) {
            if (bus.nameHasOwner(candidate)) return candidate;
        }
        return null;
    }

    private void register() throws IOException {
        bus.call(Message.methodCall(watcher, WATCHER_PATH, watcher, "RegisterStatusNotifierItem", "s",
                List.of(serviceName)), 2000);
    }

    /** If the desktop's tray restarts, it forgets the icons, so it is registered again. */
    private void onSignal(Message signal) {
        if (!"NameOwnerChanged".equals(signal.member()) || signal.args().size() != 3) return;
        String name = String.valueOf(signal.args().get(0));
        String newOwner = String.valueOf(signal.args().get(2));
        if (newOwner.isEmpty()) return;
        for (String candidate : WATCHERS) {
            if (!candidate.equals(name)) continue;
            synchronized (this) {
                if (!registered || bus == null) return;
                try {
                    watcher = candidate;
                    register();
                } catch (IOException e) {
                    registered = false;
                }
            }
        }
    }

    // ------------------------------------------------------------------ the icon object

    private Reply handleItem(Message call) throws Exception {
        String iface = call.iface() == null ? ITEM_IFACE : call.iface();
        switch (iface) {
            case PROPERTIES:
                return properties(call, ITEM_IFACE, itemProperties());
            case INTROSPECTABLE:
                return Reply.of("s", ITEM_XML);
            case ITEM_IFACE:
                switch (call.member()) {
                    case "Activate", "SecondaryActivate" -> SwingUtilities.invokeLater(onOpen);
                    case "ContextMenu", "Scroll" -> { }
                    default -> throw unknownMethod(call);
                }
                return Reply.EMPTY;
            default:
                throw unknownMethod(call);
        }
    }

    private Map<String, Variant> itemProperties() {
        Map<String, Variant> properties = new LinkedHashMap<>();
        properties.put("Category", Variant.string("ApplicationStatus"));
        properties.put("Id", Variant.string("peerchat"));
        properties.put("Title", Variant.string("PeerChat"));
        properties.put("Status", Variant.string("Active"));
        properties.put("WindowId", Variant.uint32(0));
        properties.put("IconName", Variant.string("peerchat"));
        properties.put("IconPixmap", new Variant("a(iiay)", pixmaps()));
        properties.put("OverlayIconName", Variant.string(""));
        properties.put("OverlayIconPixmap", new Variant("a(iiay)", List.of()));
        properties.put("AttentionIconName", Variant.string(""));
        properties.put("AttentionIconPixmap", new Variant("a(iiay)", List.of()));
        properties.put("AttentionMovieName", Variant.string(""));
        properties.put("ToolTip", new Variant("(sa(iiay)ss)", List.of("", List.of(), toolTip, "")));
        properties.put("ItemIsMenu", Variant.bool(false));
        properties.put("Menu", new Variant("o", MENU_PATH));
        return properties;
    }

    /** The icon as pictures, for desktops that do not have a "peerchat" icon in their theme. */
    private List<Object> pixmaps() {
        List<Object> cached = pixmaps;
        if (cached != null) return cached;
        List<Object> sizes = new ArrayList<>();
        for (int size : new int[] {22, 32, 48}) {
            BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.drawImage(image, 0, 0, size, size, null);
            g.dispose();
            int[] argb = scaled.getRGB(0, 0, size, size, null, 0, size);
            byte[] bytes = new byte[size * size * 4];
            for (int i = 0; i < argb.length; i++) {
                bytes[4 * i] = (byte) (argb[i] >>> 24);
                bytes[4 * i + 1] = (byte) (argb[i] >>> 16);
                bytes[4 * i + 2] = (byte) (argb[i] >>> 8);
                bytes[4 * i + 3] = (byte) argb[i];
            }
            sizes.add(List.of(size, size, bytes));
        }
        pixmaps = sizes;
        return sizes;
    }

    // ------------------------------------------------------------------ the menu object

    private Reply handleMenu(Message call) throws Exception {
        String iface = call.iface() == null ? MENU_IFACE : call.iface();
        switch (iface) {
            case PROPERTIES: {
                Map<String, Variant> properties = new LinkedHashMap<>();
                properties.put("Version", Variant.uint32(3));
                properties.put("TextDirection", Variant.string("ltr"));
                properties.put("Status", Variant.string("normal"));
                properties.put("IconThemePath", new Variant("as", List.of()));
                return properties(call, MENU_IFACE, properties);
            }
            case INTROSPECTABLE:
                return Reply.of("s", MENU_XML);
            case MENU_IFACE:
                return menuMethod(call);
            default:
                throw unknownMethod(call);
        }
    }

    private Reply menuMethod(Message call) throws DBusException {
        List<Object> args = call.args();
        switch (call.member()) {
            case "GetLayout": {
                int parent = (Integer) args.get(0);
                if (parent == 0) {
                    List<Object> children = new ArrayList<>();
                    for (int id : new int[] {OPEN_ID, SEPARATOR_ID, QUIT_ID}) {
                        children.add(new Variant("(ia{sv}av)", item(id, List.of())));
                    }
                    Map<String, Variant> rootProperties = Map.of("children-display", Variant.string("submenu"));
                    return Reply.of("u(ia{sv}av)", 1L, List.of(0, rootProperties, children));
                }
                if (itemProperties(parent) == null) throw new DBusException("org.freedesktop.DBus.Error.InvalidArgs", "No menu item " + parent);
                return Reply.of("u(ia{sv}av)", 1L, item(parent, List.of()));
            }
            case "GetGroupProperties": {
                List<Object> wanted = new ArrayList<>((List<?>) args.get(0));
                if (wanted.isEmpty()) wanted = List.of(0, OPEN_ID, SEPARATOR_ID, QUIT_ID);
                List<Object> found = new ArrayList<>();
                for (Object id : wanted) {
                    Map<String, Variant> properties = itemProperties((Integer) id);
                    if (properties != null) found.add(List.of(id, properties));
                }
                return Reply.of("a(ia{sv})", found);
            }
            case "GetProperty": {
                Map<String, Variant> properties = itemProperties((Integer) args.get(0));
                Variant value = properties == null ? null : properties.get((String) args.get(1));
                if (value == null) throw new DBusException("org.freedesktop.DBus.Error.InvalidArgs", "No such property");
                return Reply.of("v", value);
            }
            case "Event": {
                activate((Integer) args.get(0), (String) args.get(1));
                return Reply.EMPTY;
            }
            case "EventGroup": {
                for (Object entry : (List<?>) args.get(0)) {
                    List<?> event = (List<?>) entry;
                    activate((Integer) event.get(0), (String) event.get(1));
                }
                return Reply.of("ai", List.of());
            }
            case "AboutToShow":
                return Reply.of("b", false);
            case "AboutToShowGroup":
                return Reply.of("aiai", List.of(), List.of());
            default:
                throw unknownMethod(call);
        }
    }

    private static List<Object> item(int id, List<Object> children) {
        return List.of(id, itemProperties(id), children);
    }

    private static Map<String, Variant> itemProperties(int id) {
        Map<String, Variant> properties = new LinkedHashMap<>();
        switch (id) {
            case 0 -> properties.put("children-display", Variant.string("submenu"));
            case OPEN_ID -> {
                properties.put("label", Variant.string("Open PeerChat"));
                properties.put("enabled", Variant.bool(true));
                properties.put("visible", Variant.bool(true));
            }
            case SEPARATOR_ID -> properties.put("type", Variant.string("separator"));
            case QUIT_ID -> {
                properties.put("label", Variant.string("Quit"));
                properties.put("enabled", Variant.bool(true));
                properties.put("visible", Variant.bool(true));
            }
            default -> {
                return null;
            }
        }
        return properties;
    }

    private void activate(int id, String event) {
        if (!"clicked".equals(event)) return;
        if (id == OPEN_ID) SwingUtilities.invokeLater(onOpen);
        else if (id == QUIT_ID) SwingUtilities.invokeLater(onQuit);
    }

    // ------------------------------------------------------------------ shared pieces

    private static Reply properties(Message call, String ownInterface, Map<String, Variant> all) throws DBusException {
        List<Object> args = call.args();
        switch (call.member()) {
            case "Get": {
                if (!ownInterface.equals(args.get(0))) throw new DBusException("org.freedesktop.DBus.Error.UnknownInterface", String.valueOf(args.get(0)));
                Variant value = all.get((String) args.get(1));
                if (value == null) throw new DBusException("org.freedesktop.DBus.Error.UnknownProperty", String.valueOf(args.get(1)));
                return Reply.of("v", value);
            }
            case "GetAll":
                return Reply.of("a{sv}", ownInterface.equals(args.get(0)) ? all : Map.of());
            case "Set":
                throw new DBusException("org.freedesktop.DBus.Error.PropertyReadOnly", "read-only");
            default:
                throw unknownMethod(call);
        }
    }

    private static DBusException unknownMethod(Message call) {
        return new DBusException("org.freedesktop.DBus.Error.UnknownMethod", String.valueOf(call.member()));
    }
}
