package kr.lunaslight.mod.util;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/**
 * 어깨 시점(배그식 3인칭): F5 3인칭(뒤에서 보기)일 때 카메라를 한쪽 어깨 뒤로 옮기고 조금 앞으로 당긴다.
 * 값은 ShoulderCamModule이 매 틱 넣고, Camera.alignWithEntity가 끝난 뒤 CameraFreeViewMixin이 {@link #apply}를 부른다.
 * 실패해도 조용히 넘어간다(카메라가 안 옮겨질 뿐 게임은 그대로).
 */
public final class ShoulderCam {

	private static volatile boolean on;
	private static volatile double side;   // 오른쪽이 +, 블록 단위
	private static volatile double pull;   // 플레이어 쪽으로 당기는 거리
	private static volatile double lift;   // 위로 올리는 높이
	private static volatile double aimDist = 30;   // 카메라가 모이는 조준 거리(블록)

	private static java.lang.reflect.Method setPos;
	private static java.lang.reflect.Field posField;
	private static boolean resolved;

	private ShoulderCam() {
	}

	public static void setAimDistance(double blocks) {
		aimDist = blocks;
	}

	public static void set(boolean enabled, double sideBlocks, double pullBlocks, double liftBlocks) {
		on = enabled;
		side = sideBlocks;
		pull = pullBlocks;
		lift = liftBlocks;
	}

	public static boolean active() {
		return on;
	}

	private static void resolve() {
		if (resolved) {
			return;
		}
		resolved = true;
		try {
			for (java.lang.reflect.Method m : Camera.class.getDeclaredMethods()) {
				if (m.getName().equals("setPosition") && m.getParameterCount() == 1 && m.getParameterTypes()[0] == Vec3.class) {
					m.setAccessible(true);
					setPos = m;
					return;
				}
			}
			for (java.lang.reflect.Field f : Camera.class.getDeclaredFields()) {
				if (f.getType() == Vec3.class && !java.lang.reflect.Modifier.isStatic(f.getModifiers())) {
					f.setAccessible(true);
					posField = f;
					if (f.getName().equals("position")) {
						return;
					}
				}
			}
		} catch (Throwable ignored) {
		}
	}

	/** 카메라 위치를 어깨 쪽으로 옮긴다. */
	public static void apply(Camera cam) {
		if (!on) {
			return;
		}
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.player == null || mc.level == null) {
				return;
			}
			resolve();
			Vec3 pos = cam.position();
			float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
			Vec3 eye = mc.player.getEyePosition(partial);
			double yaw = Math.toRadians(cam.yRot());
			double pit = Math.toRadians(cam.xRot());
			Vec3 fwd = new Vec3(-Math.sin(yaw) * Math.cos(pit), -Math.sin(pit), Math.cos(yaw) * Math.cos(pit));
			Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
			// 기본 3인칭은 눈에서 뒤로 4m. 거기서 당기거나(+) 멀리(-)한 자리를 직접 잡고, 벽은 아래에서 우리가 직접 막는다.
			double back = Math.max(0.8, 4.0 - pull);
			Vec3 want = eye.subtract(fwd.scale(back)).add(0, lift, 0).add(right.scale(side));
			// 눈에서 카메라 자리까지 선을 쏴서, 블록에 닿으면 그 앞에서 멈춘다(벽에 붙었을 때 벽·천장 속으로 들어가지 않게).
			Vec3 np = clipToBlocks(mc, eye, want);
			if (setPos != null) {
				setPos.invoke(cam, np);
			} else if (posField != null) {
				posField.set(cam, np);
			}
			converge(cam, np, eye, fwdLook(cam));
		} catch (Throwable ignored) {
		}
	}

	private static java.lang.reflect.Constructor<?> clipCtor;
	private static boolean clipResolved;
	private static boolean clipEntityArg;
	private static Object blockVisual, fluidNone;

	/** from → to 선이 블록에 닿으면 닿기 0.3 앞 점, 아니면 to. 실패하면 to 그대로(원래 점 검사로 대신한다). */
	private static Vec3 clipToBlocks(Minecraft mc, Vec3 from, Vec3 to) {
		try {
			if (!clipResolved) {
				clipResolved = true;
				Class<?> cc = Class.forName("net.minecraft.world.level.ClipContext");
				for (Class<?> inner : cc.getDeclaredClasses()) {
					if (inner.isEnum()) {
						for (Object k : inner.getEnumConstants()) {
							String n = k.toString();
							if (inner.getSimpleName().equals("Block") && n.equals("VISUAL")) {
								blockVisual = k;
							} else if (inner.getSimpleName().equals("Fluid") && n.equals("NONE")) {
								fluidNone = k;
							}
						}
					}
				}
				for (java.lang.reflect.Constructor<?> c : cc.getConstructors()) {
					if (c.getParameterCount() == 5) {
						Class<?> last = c.getParameterTypes()[4];
						if (last.isAssignableFrom(net.minecraft.world.entity.Entity.class)) {
							clipEntityArg = true;
							clipCtor = c;
							break;
						}
						clipCtor = c;
					}
				}
			}
			if (clipCtor == null || blockVisual == null || fluidNone == null) {
				return fallbackSolid(mc, to);
			}
			Object last;
			if (clipEntityArg) {
				last = mc.player;
			} else {
				Class<?> ctx = Class.forName("net.minecraft.world.phys.shapes.CollisionContext");
				last = ctx.getMethod("of", net.minecraft.world.entity.Entity.class).invoke(null, mc.player);
			}
			Object context = clipCtor.newInstance(from, to, blockVisual, fluidNone, last);
			net.minecraft.world.phys.BlockHitResult hit = (net.minecraft.world.phys.BlockHitResult) mc.level.getClass()
					.getMethod("clip", Class.forName("net.minecraft.world.level.ClipContext")).invoke(mc.level, context);
			if (hit == null || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
				return to;
			}
			Vec3 dir = to.subtract(from);
			double full = dir.length();
			double hitDist = hit.getLocation().distanceTo(from);
			double use = Math.max(0.0, hitDist - 0.35);
			if (full < 1e-6 || use >= full) {
				return to;
			}
			return from.add(dir.scale(use / full));
		} catch (Throwable t) {
			return fallbackSolid(mc, to);
		}
	}

	private static Vec3 fallbackSolid(Minecraft mc, Vec3 to) {
		return inSolid(mc, to) ? mc.player.getEyePosition() : to;
	}

	private static boolean inSolid(Minecraft mc, Vec3 p) {
		try {
			net.minecraft.core.BlockPos bp = net.minecraft.core.BlockPos.containing(p);
			return mc.level.getBlockState(bp).canOcclude();
		} catch (Throwable t) {
			return false;
		}
	}

	private static Vec3 fwdLook(Camera cam) {
		double yaw = Math.toRadians(cam.yRot());
		double pit = Math.toRadians(cam.xRot());
		return new Vec3(-Math.sin(yaw) * Math.cos(pit), -Math.sin(pit), Math.cos(yaw) * Math.cos(pit));
	}

	private static java.lang.reflect.Method setRot;
	private static boolean rotResolved;

	/**
	 * 카메라가 옆으로 옮겨져서 화면 가운데가 실제로 쏘는 선(눈에서 앞으로)과 어긋난다.
	 * 눈에서 aimDist만큼 앞의 점을 카메라가 똑바로 보게 살짝 돌려서, 조준점 자리로 화살·공격이 가게 맞춘다.
	 */
	private static void converge(Camera cam, Vec3 camPos, Vec3 eye, Vec3 look) {
		try {
			if (!rotResolved) {
				rotResolved = true;
				for (java.lang.reflect.Method m : Camera.class.getDeclaredMethods()) {
					if (m.getName().equals("setRotation") && m.getParameterCount() == 2
							&& m.getParameterTypes()[0] == float.class && m.getParameterTypes()[1] == float.class) {
						m.setAccessible(true);
						setRot = m;
						break;
					}
				}
			}
			if (setRot == null) {
				return;
			}
			Vec3 target = eye.add(look.scale(aimDist));
			Vec3 d = target.subtract(camPos);
			double len = d.length();
			if (len < 1.0) {
				return;
			}
			float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
			float pitch = (float) Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, d.y / len))));
			setRot.invoke(cam, yaw, pitch);
		} catch (Throwable ignored) {
		}
	}
}
