package adris.altoclef.tasks.container;

/** Compile with SmeltFuel.java and run without Minecraft or a server. */
public final class SmeltFuelContract {
    private static void check(int remaining, int loaded, boolean loadedOnly, double supplied, double expected) {
        double missing = SmeltFuel.missing(remaining, loaded, loadedOnly, supplied);
        if (missing != expected) {
            throw new AssertionError("remaining=" + remaining + " loaded=" + loaded
                    + " loadedOnly=" + loadedOnly + " supplied=" + supplied
                    + " expected=" + expected + " actual=" + missing);
        }
    }

    public static void main(String[] args) {
        // Three porkchops in the smoker. Coal was transferred before the first burn update.
        check(3, 3, true, 32, 0);
        check(3, 3, true, 0, 3);
        check(3, 3, true, 1.5, 1.5);
        check(9, 3, true, 0, 3);
        check(9, 3, false, 1.5, 7.5);
        check(9, 0, true, 0, 0);
        check(9, 0, false, 0, 9);
        check(2, 6, true, 0, 2);
        check(0, 1, true, 0, 0);
        check(-1, 0, false, 0, 0);
    }
}
