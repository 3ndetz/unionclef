package kaptainwutax.tungsten.task;

import kaptainwutax.tungsten.util.WindMouseRotation;

/**
 * Pauses every tungsten driver for a few ticks and leaves the route as it is.
 *
 * <p>For a reflex that needs the body and the head for half a second: a fireball in the middle of a
 * bridge. Stopping the navigation drops the goal and the half-built step; not stopping it leaves the
 * movement queue placing its block and turning the head 26 degrees off the ball (nav_ghast_bridge,
 * 2026-12-23). Whoever holds must renew it every tick, so a caller that dies cannot wedge the bot.
 */
public final class DriverHold {

    private DriverHold() {}

    private static volatile int ticksLeft;
    /** Ticks held in total. */
    public static volatile int heldTicks;

    /** Hold for this many player ticks, counting the next one. */
    public static void hold(int ticks) {
        ticksLeft = ticks;
    }

    public static void release() {
        ticksLeft = 0;
    }

    /** Called once per player tick, before the drivers. True: they do not run in this one. */
    public static boolean consume() {
        if (ticksLeft <= 0) return false;
        ticksLeft--;
        heldTicks++;
        WindMouseRotation.INSTANCE.clearTarget();
        return true;
    }
}
