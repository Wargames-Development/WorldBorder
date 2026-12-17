package com.wimbli.worldborderclient;

/** Run with assertions implemented explicitly; no test framework is required. */
public final class BorderVisibilityRangeTest
{
    private static int checks;
    private static void check(boolean value, String message)
    {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    private static void close(double actual, double expected, String message)
    {
        check(Math.abs(actual - expected) < 0.000001D, message + ": " + actual);
    }
    public static void main(String[] args)
    {
        close(BorderVisibilityRange.targetRange(160, 0.28D, false), 160, "Walking/sprinting baseline");
        close(BorderVisibilityRange.targetRange(160, 2.2D, false), 160, "Low flight baseline");
        close(BorderVisibilityRange.targetRange(160, 8, false), 480, "Fast unmounted flight");
        close(BorderVisibilityRange.targetRange(160, 0.6D, true), 180, "Tank warning");
        close(BorderVisibilityRange.targetRange(160, 1.5D, true), 252, "Helicopter warning");
        close(BorderVisibilityRange.targetRange(160, 4.0D, true), 452, "Jet warning");
        close(BorderVisibilityRange.targetRange(160, 8.0D, true), 480, "Fast jet cap");
        close(BorderVisibilityRange.targetRange(128, 0, false), 160, "Ten chunk minimum");
        close(BorderVisibilityRange.targetRange(320, 0, true), 320, "Larger server baseline");
        close(BorderVisibilityRange.targetRange(512, 8, true), 512, "Configured maximum respected");
        close(BorderVisibilityRange.targetRange(160, Double.NaN, true), 160, "NaN guard");
        close(BorderVisibilityRange.targetRange(160, Double.POSITIVE_INFINITY, true), 160, "Infinity guard");
        close(BorderVisibilityRange.sampledSpeed(3,4), 5, "Horizontal displacement");
        close(BorderVisibilityRange.sampledSpeed(40000,10), 0, "Seam wrap ignored");
        close(BorderVisibilityRange.sampledSpeed(Double.NaN,0), 0, "Bad position ignored");
        BorderVisibilityRange r = new BorderVisibilityRange();
        r.reset(160);
        double previous = 160;
        for (int i=0;i<20;i++)
        {
            r.tick(160,8,true);
            check(r.current() >= previous && r.current() <= 480, "Smooth monotonic expansion");
            close(r.interpolated(0),previous,"Interpolation starts at last tick");
            close(r.interpolated(1),r.current(),"Interpolation ends at this tick");
            previous=r.current();
        }
        check(r.current()>470,"Quick expansion within one second");
        double high=r.current();
        r.tick(160,0,true);
        check(r.current()<high && r.current()>high-6,"Slowdown does not snap range");
        for(int i=0;i<59;i++) r.tick(160,0,true);
        check(r.current()>260 && r.current()<285,"Gradual three-second contraction");
        previous=r.current();
        for(int i=0;i<660;i++)
        {
            r.tick(160,0,false);
            check(r.current()<=previous && r.current()>=160,"Monotonic decay to base");
            previous=r.current();
        }
        close(r.current(),160,"Settles exactly at baseline");
        r.tick(512,8,true); close(r.current(),512,"Increased configured range takes effect immediately");
        r.reset(160); close(r.current(),160,"World/reconnect reset");
        System.out.println("Passed " + checks + " adaptive border range checks.");
    }
}
