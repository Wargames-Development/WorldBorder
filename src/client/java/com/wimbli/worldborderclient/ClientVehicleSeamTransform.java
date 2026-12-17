package com.wimbli.worldborderclient;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;


/** Applies a server seam once to the matching mount. Legacy clients use yaw only. */
public class ClientVehicleSeamTransform
{
    private static Pending pending;

    public static synchronized void queue(float targetYaw, float yawDelta, int aircraftId, double[] state)
    {
        yawDelta = normalizeYaw(yawDelta);
        if (state == null && Math.abs(yawDelta) < 0.001F)
            return;
        pending = new Pending(normalizeYaw(targetYaw), yawDelta, aircraftId, state);
    }

    public static synchronized void clear()
    {
        pending = null;
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event)
    {
        if (event.phase == TickEvent.Phase.END)
            applyPending();
    }

    private static synchronized void applyPending()
    {
        if (pending == null)
            return;

        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc == null ? null : mc.thePlayer;
        if (player == null || player.ridingEntity == null)
        {
            if (--pending.retries <= 0)
                pending = null;
            return;
        }

        Object root = resolveRoot(player.ridingEntity);
        if (root == null)
        {
            if (--pending.retries <= 0)
                pending = null;
            return;
        }

        if (pending.state != null && ((Entity)root).getEntityId() != pending.aircraftId)
        {
            pending = null;
            return;
        }

        try
        {
            if (pending.state != null)
            {
                Method seam = findMethod(root.getClass(), "wdgWorldBorderClientSeam", 3);
                if (seam != null)
                {
                    if (!Boolean.TRUE.equals(seam.invoke(root, pending.state, pending.targetYaw, pending.yawDelta)))
                    {
                        if (--pending.retries <= 0)
                            pending = null;
                        return;
                    }
                    rotateLocalPlayer(player, pending.yawDelta);
                    pending = null;
                    return;
                }
                if (pending.yawDelta == 0.0F)
                {
                    pending = null;
                    return;
                }
            }
            if (!pending.playerRotated)
            {
                rotateLocalPlayer(player, pending.yawDelta);
                pending.playerRotated = true;
            }

            applyAircraftYaw(root, pending.targetYaw);

            if (--pending.holdTicks <= 0)
                pending = null;
        }
        catch (ReflectiveOperationException | LinkageError ex)
        {
            // A hook may have moved the aircraft already. Never repeat the yaw delta.
            pending = null;
            cpw.mods.fml.common.FMLLog.warning("WorldBorder vehicle correction failed: %s", ex.toString());
        }
    }

    private static Object resolveRoot(Object riding)
    {
        if (riding == null)
            return null;

        if (isMCHeliAircraft(riding))
            return riding;

        try
        {
            Method parent = findMethod(riding.getClass(), "getParent", 0);
            if (parent == null)
                return null;
            Object root = parent.invoke(riding, new Object[0]);
            return isMCHeliAircraft(root) ? root : null;
        }
        catch (Throwable ignored)
        {
            return null;
        }
    }

    private static boolean isMCHeliAircraft(Object value)
    {
        return value instanceof Entity && value.getClass().getName().startsWith("mcheli.") &&
            findMethod(value.getClass(), "setRotYaw", 1) != null;
    }

    private static void applyAircraftYaw(Object root, float targetYaw) throws ReflectiveOperationException
    {
        Method setYaw = findMethod(root.getClass(), "setRotYaw", 1);
        if (setYaw == null)
            return;

        setYaw.invoke(root, new Object[] {Float.valueOf(targetYaw)});

        // MCHeli sends MCH_PacketIndRotation when this flag is set.  Reasserting it
        // during the short latch makes the corrected client yaw authoritative again
        // without moving the aircraft/seat graph locally.
        Field changed = findField(root.getClass(), "aircraftRotChanged");
        if (changed != null)
            changed.setBoolean(root, true);
    }

    private static Method findMethod(Class<?> type, String name, int parameterCount)
    {
        Class<?> current = type;
        while (current != null)
        {
            Method[] methods = current.getDeclaredMethods();
            for (int i = 0; i < methods.length; i++)
            {
                Method method = methods[i];
                if (method.getName().equals(name) && method.getParameterTypes().length == parameterCount)
                {
                    method.setAccessible(true);
                    return method;
                }
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private static Field findField(Class<?> type, String name)
    {
        Class<?> current = type;
        while (current != null)
        {
            try
            {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            }
            catch (NoSuchFieldException ignored) {}
            current = current.getSuperclass();
        }
        return null;
    }

    private static void rotateLocalPlayer(EntityPlayer player, float delta)
    {
        player.rotationYaw += delta;
        player.prevRotationYaw += delta;
        player.rotationYawHead += delta;
        player.prevRotationYawHead += delta;
        player.renderYawOffset += delta;
        player.prevRenderYawOffset += delta;
    }

    private static float normalizeYaw(float yaw)
    {
        yaw %= 360.0F;
        while (yaw <= -180.0F)
            yaw += 360.0F;
        while (yaw > 180.0F)
            yaw -= 360.0F;
        return yaw;
    }

    private static final class Pending
    {
        final float targetYaw;
        final float yawDelta;
        final int aircraftId;
        final double[] state;
        int retries = 10;
        int holdTicks = 3;
        boolean playerRotated;

        Pending(float targetYaw, float yawDelta, int aircraftId, double[] state)
        {
            this.targetYaw = targetYaw;
            this.yawDelta = yawDelta;
            this.aircraftId = aircraftId;
            this.state = state;
        }
    }
}
