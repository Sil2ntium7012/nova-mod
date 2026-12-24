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
			// 이미 벽 때문에 가까워졌으면 더 당기지 않는다(플레이어 얼굴 속으로 안 들어가게 0.8 이상 남긴다).
			double dist = pos.distanceTo(eye);
			double want = pull;
			Vec3 np = null;
			// 뒤로 더 멀리/앞으로 당긴 자리가 블록 속이면 거리를 줄여 가며 맞춘다.
			for (double sc : new double[]{1.0, 0.7, 0.4, 0.0}) {
				double pl = want * sc;
				if (pl > 0) {
					pl = Math.max(0, Math.min(pl, dist - 0.8));
				}
				Vec3 base = pos.add(fwd.scale(pl)).add(0, lift, 0);
				double s = side;
				Vec3 c = base.add(right.scale(s));
				for (int i = 0; i < 5 && inSolid(mc, c); i++) {
					s *= 0.6;
					c = base.add(right.scale(s));
				}
				if (!inSolid(mc, c)) {
					np = c;
					break;
				}
			}
			if (np == null) {
				return;
			}
			if (setPos != null) {
				setPos.invoke(cam, np);
			} else if (posField != null) {
				posField.set(cam, np);
			}
			converge(cam, np, eye, fwdLook(cam));
		} catch (Throwable ignored) {
		}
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
