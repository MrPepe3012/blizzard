package dev.blizzardmod.momentum;

/** Details of the last jump: when sprinting started, the takeoff speed and the distance to the edge. */
final class JumpTracker {
    enum Sprint {
        /** Sprint started in the air, lateTicks after the takeoff. */
        LATE,
        /** Already sprinting at the takeoff. */
        BEFORE,
        /** Not sprinting so far in this jump. */
        MISSING,
        /** Chained jump after a sprinting one: there is no timing to judge. */
        NONE
    }

    /** A jump within this many ticks of landing is part of a chain. */
    private static final int CHAIN_GROUND_TICKS = 2;

    private boolean hasJump;
    private boolean airborne;
    private boolean startedWithoutSprint;
    private int ticksSinceTakeoff;
    private int groundTicks;
    private int lateTicks;
    private Sprint sprint = Sprint.NONE;
    private double takeoffSpeed;
    private double edge = Double.NaN;

    void update(boolean tookOff, boolean onGround, boolean sprinting, double speed, double edge) {
        if (tookOff) {
            boolean chained = hasJump && groundTicks <= CHAIN_GROUND_TICKS;
            if (!sprinting) {
                sprint = Sprint.MISSING;
            } else if (!chained || sprint == Sprint.MISSING) {
                // MISSING here means that the previous jump had no sprint at all, so it started on the ground.
                sprint = Sprint.BEFORE;
            } else if (!startedWithoutSprint) {
                sprint = Sprint.NONE;
            }
            // Otherwise the previous jump's LATE is kept: it is the one being judged in this chain.
            startedWithoutSprint = !sprinting;
            hasJump = true;
            airborne = true;
            ticksSinceTakeoff = 0;
            groundTicks = 0;
            takeoffSpeed = speed;
            this.edge = edge;
        } else if (onGround) {
            airborne = false;
            groundTicks++;
        } else if (airborne) {
            ticksSinceTakeoff++;
            if (sprint == Sprint.MISSING && sprinting) {
                sprint = Sprint.LATE;
                lateTicks = ticksSinceTakeoff;
            }
        }
    }

    boolean hasJump() {
        return hasJump;
    }

    Sprint sprint() {
        return sprint;
    }

    int lateTicks() {
        return lateTicks;
    }

    double takeoffSpeed() {
        return takeoffSpeed;
    }

    /** Blocks left to the edge at takeoff, or NaN when there was none nearby. */
    double edge() {
        return edge;
    }
}
