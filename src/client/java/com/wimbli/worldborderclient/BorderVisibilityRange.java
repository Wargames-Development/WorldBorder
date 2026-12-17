package com.wimbli.worldborderclient;

/** Pure presentation math. Speed is horizontal blocks per client tick (20 ticks/second). */
public final class BorderVisibilityRange
{
    public static final double MINIMUM_RANGE = 160.0D;
    public static final double MAXIMUM_RANGE = 480.0D;
    private static final double LOOKAHEAD_TICKS = 80.0D;
    private static final double GROW_TIME_SECONDS = 0.25D;
    private static final double SHRINK_TIME_SECONDS = 3.0D;
    private double previous = MINIMUM_RANGE;
    private double current = MINIMUM_RANGE;

    public static double baseRange(int configured)
    {
        return Math.max(MINIMUM_RANGE, Math.min(512.0D, configured));
    }

    public static double targetRange(int configured, double speed, boolean mounted)
    {
        double base = baseRange(configured);
        if (Double.isNaN(speed) || Double.isInfinite(speed) || speed < 0.0D)
            speed = 0.0D;
        // A lower vehicle threshold gives tanks a little extra room and helicopters
        // medium warning. Unmounted flight stays at baseline through about flyspeed 2.
        double threshold = mounted ? 0.35D : 2.25D;
        return Math.min(Math.max(base, MAXIMUM_RANGE),
            base + Math.max(0.0D, speed - threshold) * LOOKAHEAD_TICKS);
    }

    public void reset(int configured)
    {
        previous = current = baseRange(configured);
    }

    public void tick(int configured, double speed, boolean mounted)
    {
        double base = baseRange(configured);
        current = Math.max(base, Math.min(Math.max(base, MAXIMUM_RANGE), current));
        previous = current;
        double target = targetRange(configured, speed, mounted);
        double seconds = target > current ? GROW_TIME_SECONDS : SHRINK_TIME_SECONDS;
        double weight = 1.0D - Math.exp(-0.05D / seconds);
        current += (target - current) * weight;
        // Finish the tail instead of retaining an invisible fractional extension forever.
        if (Math.abs(current - target) < 0.01D) current = target;
    }

    public double interpolated(float partialTicks)
    {
        double partial = Math.max(0.0D, Math.min(1.0D, partialTicks));
        return previous + (current - previous) * partial;
    }

    public double current() { return current; }

    public static double sampledSpeed(double dx, double dz)
    {
        double speed = Math.hypot(dx, dz);
        // Reject seam wraps/large teleports rather than treating them as acceleration.
        return Double.isNaN(speed) || Double.isInfinite(speed) || speed > 32.0D ? 0.0D : speed;
    }
}
