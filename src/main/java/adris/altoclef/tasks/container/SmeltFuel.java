package adris.altoclef.tasks.container;

/** Fuel in smelting operations, including fractional burn time and progress. */
final class SmeltFuel {
    private SmeltFuel() {}

    static double missing(int remaining, int loaded, boolean loadedOnly, double supplied) {
        // After a transfer the fuel slot can update before the burn timer.
        // Count that stack in both modes or the bot leaves a lit smoker for coal.
        int operations = loadedOnly ? Math.min(remaining, loaded) : remaining;
        return Math.max(0, operations - supplied);
    }
}
