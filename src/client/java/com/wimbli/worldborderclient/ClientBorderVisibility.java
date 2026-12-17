package com.wimbli.worldborderclient;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;

/** Samples the viewer once per tick, including passengers whose own motion fields are zero. */
public final class ClientBorderVisibility
{
    private static final BorderVisibilityRange RANGE = new BorderVisibilityRange();
    private static Object world;
    private static Entity viewer;
    private static boolean mounted;
    private static double lastX, lastZ;

    private ClientBorderVisibility() {}

    public static void clear()
    {
        world = null;
        viewer = null;
        RANGE.reset(ClientBorderState.get().renderDistance);
    }

    public static void tick()
    {
        Minecraft mc = Minecraft.getMinecraft();
        ClientBorderState.Snapshot border = ClientBorderState.get();
        if (mc.theWorld == null || !border.enabled)
        {
            clear();
            return;
        }
        if (mc.isGamePaused()) return;
        Entity camera = mc.renderViewEntity != null ? mc.renderViewEntity : mc.thePlayer;
        if (camera == null) { clear(); return; }
        boolean riding = camera.ridingEntity != null;
        if (world != mc.theWorld || viewer != camera)
        {
            world = mc.theWorld;
            viewer = camera;
            mounted = riding;
            RANGE.reset(border.renderDistance);
            lastX = camera.posX; lastZ = camera.posZ;
            return;
        }
        // Boarding/seating can reposition the viewer; don't count that as vehicle speed.
        double speed = riding == mounted
            ? BorderVisibilityRange.sampledSpeed(camera.posX - lastX, camera.posZ - lastZ) : 0.0D;
        RANGE.tick(border.renderDistance, speed, riding);
        lastX = camera.posX; lastZ = camera.posZ;
        mounted = riding;
    }

    public static double renderRange(float partialTicks)
    {
        return Math.max(BorderVisibilityRange.baseRange(ClientBorderState.get().renderDistance),
            RANGE.interpolated(partialTicks));
    }

    public static double captureRange()
    {
        // The depth snapshot precedes border rendering. Cover both interpolation endpoints
        // so a shrinking range cannot skip occlusion at the outer edge for one frame.
        return Math.max(renderRange(0.0F), RANGE.current()) + 2.0D;
    }
}
