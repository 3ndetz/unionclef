package adris.altoclef.tasks.speedrun.beatgame;

public final class TunnelSuppliesContract {
    public static void main(String[] args) {
        check(TunnelSupplies.blazes(24, true, 9) == 4);
        check(TunnelSupplies.blazes(41, true, 9) == 7);
        check(TunnelSupplies.blazes(27, false, 5) == 6);
        check(TunnelSupplies.blazes(28, false, 5) == 7);
        check(TunnelSupplies.blazes(131, false, 5) >= 7);
        check(TunnelSupplies.blazes(1, true, 9) == 0);
        check(TunnelSupplies.cuts(2, 0, -4) == 12);
        check(TunnelSupplies.cuts(0, -5, 1) == 15);
        // dec15-brick-approach. Three worn picks, 53 uses, one stem above.
        int stem = TunnelSupplies.cuts(-4, 14, -19);
        int route = TunnelSupplies.cuts(-77, 35, -71);
        check(stem == 60);
        check(TunnelSupplies.fetchWood(stem, route, 53, 131, 10));
        check(!TunnelSupplies.fetchWood(stem, route, 71, 131, 10));
        check(!TunnelSupplies.fetchWood(stem, 60, 53, 131, 10));
        check(!TunnelSupplies.fetchWood(132, route, 53, 131, 10));
        check(TunnelSupplies.picks(route, 53, 131, 10) == 2);
        check(TunnelSupplies.picks(route, 131, 131, 10) == 0);
        check(TunnelSupplies.picks(43, 53, 131, 10) == 0);
        check(TunnelSupplies.picks(44, 53, 131, 10) == 1);
        check(TunnelSupplies.picks(174, 53, 131, 10) == 1);
        check(TunnelSupplies.picks(175, 53, 131, 10) == 2);
    }

    private static void check(boolean passed) {
        if (!passed) throw new AssertionError();
    }
}
