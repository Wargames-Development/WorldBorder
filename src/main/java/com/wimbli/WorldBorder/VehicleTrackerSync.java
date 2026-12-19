package com.wimbli.WorldBorder;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Keep Forge 1.7.10's existing watcher relationships intact across a large move. */
final class VehicleTrackerSync
{
	private VehicleTrackerSync() {}

	static void afterMove(Object world, Object entity) throws Exception
	{
		Object tracker = method(world.getClass(), "getEntityTracker", "func_73039_n").invoke(world);
		Object entries = field(tracker.getClass(), "trackedEntityHashTable", "field_72794_c", "trackedEntityIDs").get(tracker);
		Class<?> type = entity.getClass();
		int id = field(type, "entityId", "field_145783_c").getInt(entity);
		Object entry = method(entries.getClass(), "lookup", "func_76041_a", Integer.TYPE).invoke(entries, id);
		// Some auxiliary parts are positioned by the mod but never independently tracked.
		if (entry == null)
			return;
		Class<?> entryType = entry.getClass();
		if (field(entryType, "trackedEntity", "field_73132_a").get(entry) != entity)
			throw new IllegalStateException("Tracker identity mismatch for " + id);

		// updatePlayerList checks range against encoded X/Z BEFORE encoding this
		// tick's movement. Otherwise the rider at the destination loses the mount
		// from its watch list, and a later spawn can replace the client entity.
		Field x = field(entryType, "encodedPosX", "field_73128_d");
		Field z = field(entryType, "encodedPosZ", "field_73126_f");
		int newX = (int)Math.floor(field(type, "posX", "field_70165_t").getDouble(entity) * 32.0D);
		int newZ = (int)Math.floor(field(type, "posZ", "field_70161_v").getDouble(entity) * 32.0D);
		long dx = (long)newX - x.getInt(entry);
		long dz = (long)newZ - z.getInt(entry);
		if (dx >= -128 && dx < 128 && dz >= -128 && dz < 128)
			return;

		// The old client baseline is still on the far side. Force an absolute
		// packet before changing either coordinate, even for slow-updating seats.
		// Mounted riders follow their parent and use the normal riding branch.
		if (field(type, "ridingEntity", "field_70154_o").get(entity) == null)
		{
			Field force = field(entryType, "ticksSinceLastForcedTeleport", "field_73142_u");
			Field update = field(type, "isAirBorne", "field_70160_al");
			force.setInt(entry, 401); // 1.7.10 switches from relative to absolute after 400 ticks
			update.setBoolean(entity, true);
		}
		x.setInt(entry, newX);
		z.setInt(entry, newZ);
	}

	static Field field(Class<?> type, String... names) throws NoSuchFieldException
	{
		for (String name : names)
		{
			Field result = ModVehicleSupport.findField(type, name);
			if (result != null)
				return result;
		}
		throw new NoSuchFieldException(type.getName() + "." + names[0]);
	}

	private static Method method(Class<?> type, String name, String srg, Class<?>... args) throws NoSuchMethodException
	{
		try { return type.getMethod(name, args); }
		catch (NoSuchMethodException ignored) { return type.getMethod(srg, args); }
	}
}
