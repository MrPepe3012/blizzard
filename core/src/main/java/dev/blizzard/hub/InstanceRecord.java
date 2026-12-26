package dev.blizzard.hub;

/** What Blizzard remembers about an instance. Saved as JSON, field by field. */
public final class InstanceRecord {
    public String id;
    public String name;
    public String path;
    /** The data version of its Minecraft. */
    public int gameVersion;
    /** Whether it takes the latest saved options when it starts. */
    public boolean loadOnStart = true;
    /** The state that its options were last equal to, or null. */
    public String lastState;
    /** The order of the latest save that it has already taken or skipped. */
    public long lastOrder;
    /** The state that the player has asked this instance to load, or null. */
    public String pendingState;
    /** The order of the latest save at that moment. A later one replaces the request. */
    public long pendingOrder;

    InstanceRecord copy() {
        InstanceRecord copy = new InstanceRecord();
        copy.id = id;
        copy.name = name;
        copy.path = path;
        copy.gameVersion = gameVersion;
        copy.loadOnStart = loadOnStart;
        copy.lastState = lastState;
        copy.lastOrder = lastOrder;
        copy.pendingState = pendingState;
        copy.pendingOrder = pendingOrder;
        return copy;
    }
}
