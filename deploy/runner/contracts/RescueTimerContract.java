package adris.altoclef.util.time;

/** Replay the rescue intervals on a connection that is already several minutes old. */
public final class RescueTimerContract extends BaseTimer {
    private int ticks = 225 * 20;

    private RescueTimerContract() {
        super(0);
    }

    @Override
    protected double currentTime() {
        return ticks / 20.0;
    }

    public static void main(String[] args) {
        RescueTimerContract timer = new RescueTimerContract();
        if (!timer.elapsed()) throw new AssertionError("initial delay");
        for (int delay : new int[]{30, 60, 120, 120}) {
            timer.reset(delay);
            timer.ticks += 10 * 20;
            if (timer.elapsed()) throw new AssertionError("early rescue at tick " + timer.ticks);
            timer.ticks += (delay - 10) * 20 - 1;
            if (timer.elapsed()) throw new AssertionError("timer expired a tick early");
            timer.ticks += 2;
            if (!timer.elapsed()) throw new AssertionError("rescue never rearmed");
        }
    }
}
