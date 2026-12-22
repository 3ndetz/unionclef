package adris.altoclef.tasks.speedrun.beatgame;

/** Estimate tool use before committing to a Nether tunnel. */
final class TunnelSupplies {
    private TunnelSupplies() {}

    // MovementTraverse.java:103-107 clears feet and head. MovementAscend.java:145-153
    // also clears the block above the takeoff. Budget the solid case without
    // claiming to know which blocks will be air or how the path will bend.
    static int cuts(int dx, int dy, int dz) {
        int rise = Math.abs(dy);
        return 2 * Math.max(Math.abs(dx) + Math.abs(dz), rise) + rise;
    }

    // Even if every blaze drops a rod, we still have to deal 20 HP per
    // target. A sword spends one use per hit, an axe two. The last hit
    // still lands if it breaks the weapon.
    static int blazes(int uses, boolean axe, float damage) {
        if (damage <= 0 || uses <= 0) return 0;
        int hits = axe ? (uses + 1) / 2 : uses;
        return hits / (int) Math.ceil(20.0 / damage);
    }

    static int picks(int cuts, int uses, int capacity, int reserve) {
        // Keep at most two fresh picks in rotation. Wait until less than a
        // full pick remains to avoid a new table at each point of wear.
        if (uses >= capacity) return 0;
        int missing = cuts + reserve - uses;
        if (missing <= 0) return 0;
        return missing <= capacity ? 1 : 2;
    }

    // Only interrupt the approach for a known, closer source whose own
    // tunnel could exhaust the kit. A long speculative wood hunt defeats
    // the purpose of preparing the route.
    static boolean fetchWood(int woodCuts, int routeCuts, int uses, int capacity, int reserve) {
        return woodCuts < routeCuts && woodCuts <= capacity && uses <= woodCuts + reserve;
    }
}
