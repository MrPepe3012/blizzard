package dev.blizzardmod.momentum;

/** Real speed in blocks per second, measured from how far the player moved in each tick. */
final class MomentumTracker {
    /** Horizontal takeoff speed, in blocks per second, from which a jump counts as force momentum. */
    static final double FORCE_MOMENTUM = 10.2;

    private static final double TICKS_PER_SECOND = 20;
    private static final double TELEPORT_BLOCKS_PER_TICK = 10;

    private boolean hasPrevious;
    private boolean wasOnGround;
    private boolean tookOff;
    private boolean forceMomentum;
    private double lastX;
    private double lastY;
    private double lastZ;
    private double horizontal;
    private double vertical;

    void update(double x, double y, double z, boolean onGround) {
        double dx = x - lastX;
        double dy = y - lastY;
        double dz = z - lastZ;
        boolean moved = hasPrevious
                && dx * dx + dy * dy + dz * dz <= TELEPORT_BLOCKS_PER_TICK * TELEPORT_BLOCKS_PER_TICK;

        horizontal = moved ? Math.sqrt(dx * dx + dz * dz) * TICKS_PER_SECOND : 0;
        vertical = moved ? dy * TICKS_PER_SECOND : 0;
        tookOff = moved && wasOnGround && !onGround && dy > 0;
        if (!moved || onGround) {
            forceMomentum = false;
        } else if (tookOff) {
            forceMomentum = horizontal >= FORCE_MOMENTUM;
        }

        wasOnGround = onGround;
        lastX = x;
        lastY = y;
        lastZ = z;
        hasPrevious = true;
    }

    void reset() {
        hasPrevious = false;
        wasOnGround = false;
        tookOff = false;
        forceMomentum = false;
        horizontal = 0;
        vertical = 0;
    }

    boolean tookOff() {
        return tookOff;
    }

    /** Whether the current jump took off with force momentum. */
    boolean forceMomentum() {
        return forceMomentum;
    }

    double horizontal() {
        return horizontal;
    }

    double vertical() {
        return vertical;
    }
}
