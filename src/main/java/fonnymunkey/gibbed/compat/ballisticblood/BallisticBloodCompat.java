package fonnymunkey.gibbed.compat.ballisticblood;

import fonnymunkey.gibbed.config.ConfigHandler;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.math.Vec3d;

import java.lang.reflect.Method;

/** Reflection-only BallisticBlood bridge so Gibbed compiles/runs without that mod present. */
public class BallisticBloodCompat {
	private static Method getParticleType;
	private static Method spawnProjectiles;
	private static boolean resolved;

	private static void resolve() {
		if(resolved) return;
		resolved = true;
		try {
			Class<?> common = Class.forName("com.beckadam.ballisticblood.helpers.CommonHelper");
			getParticleType = common.getMethod("GetParticleTypeForEntity", EntityLivingBase.class);
		} catch(Throwable ignored) { }
		try {
			Class<?> client = Class.forName("com.beckadam.ballisticblood.helpers.ClientHelper");
			for(Method m : client.getMethods()) {
				if(m.getName().equals("spawnProjectiles") && m.getParameterTypes().length == 5) {
					spawnProjectiles = m;
					break;
				}
			}
		} catch(Throwable ignored) { }
	}

	public static int getBloodParticleType(EntityLivingBase entity) {
		if(entity == null) return -1;
		if(ConfigHandler.PARTICLES.useGenericBloodType) return 0;
		resolve();
		if(getParticleType == null) return -1;
		try {
			Object value = getParticleType.invoke(null, entity);
			return value instanceof Integer ? (Integer)value : -1;
		} catch(Throwable ignored) {
			return -1;
		}
	}

	public static void spawnBloodParticle(int particleType, double x, double y, double z, double motionX, double motionY, double motionZ, float particleAmountScale) {
		if(particleType == -1) return;
		resolve();
		if(spawnProjectiles == null) return;
		try {
			spawnProjectiles.invoke(null, particleType, new Vec3d(x, y, z), new Vec3d(motionX, motionY, motionZ), particleAmountScale, null);
		} catch(Throwable ignored) { }
	}
}