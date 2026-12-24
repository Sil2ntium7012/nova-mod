package kr.lunaslight.mod.util;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

/**
 * 어깨 시점(3인칭)에서 내 캐릭터의 손동작을 직업(무기)별로 바꾼다. 마인크래프트 모델 클래스에 직접 기대지 않고
 * 필드를 리플렉션으로 만져서, 이름이 달라도 컴파일이 깨지지 않고 그냥 안 바뀔 뿐이다.
 *
 * <p>직업은 너굴마을 장비 설명의 "착용 직업: 마법사/전사/궁수" 줄로 알고, 없으면 이름(지팡이/활/검)과 기본 아이템 종류로 짐작한다.
 */
public final class WeaponPose {

	public enum Job {
		NONE, SWORD, BOW, STAFF
	}

	/** 모듈이 매 틱 넣는 값. */
	public static volatile boolean on;
	public static volatile boolean swordOn = true;
	public static volatile boolean bowOn = true;
	public static volatile boolean staffOn = true;
	public static volatile float strength = 1f;
	/** true면 어깨 시점일 때만, false면 3인칭(뒤/앞) 어디서든 내 캐릭터에 적용한다. */
	public static volatile boolean shoulderOnly;

	private static ItemStack lastStack;
	private static Job lastJob = Job.NONE;

	private static java.lang.reflect.Field fRight, fLeft, fBody, fHead;
	private static boolean armsResolved;
	private static java.lang.reflect.Field fAttack, fId;
	private static boolean stateResolved;
	private static Class<?> stateCls;

	private WeaponPose() {
	}

	public static boolean wants() {
		return on && (!shoulderOnly || ShoulderCam.active());
	}

	public static Job jobOf(ItemStack st) {
		if (st == null || st.isEmpty()) {
			return Job.NONE;
		}
		if (st == lastStack) {
			return lastJob;
		}
		Job j = Job.NONE;
		try {
			String text = "";
			try {
				net.minecraft.world.item.component.ItemLore lore = st.get(net.minecraft.core.component.DataComponents.LORE);
				if (lore != null) {
					StringBuilder sb = new StringBuilder();
					for (net.minecraft.network.chat.Component c : lore.lines()) {
						sb.append(c.getString()).append('\n');
					}
					text = sb.toString();
				}
			} catch (Throwable ignored) {
			}
			int at = text.indexOf("착용 직업");
			String line = at >= 0 ? text.substring(at, Math.min(text.length(), at + 20)) : "";
			String name = st.getHoverName().getString();
			String id = String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()));
			if (line.contains("마법") || name.contains("지팡이") || name.contains("스태프") || name.contains("완드")) {
				j = Job.STAFF;
			} else if (line.contains("궁수") || line.contains("활") || name.endsWith("활") || id.endsWith("bow")) {
				j = Job.BOW;
			} else if (line.contains("전사") || line.contains("검") || name.endsWith("검") || id.endsWith("_sword")) {
				j = Job.SWORD;
			}
		} catch (Throwable ignored) {
		}
		lastStack = st;
		lastJob = j;
		return j;
	}

	private static void resolveArms(Object model) {
		armsResolved = true;
		for (Class<?> c = model.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
			for (java.lang.reflect.Field f : c.getDeclaredFields()) {
				try {
					switch (f.getName()) {
						case "rightArm" -> {
							f.setAccessible(true);
							fRight = f;
						}
						case "leftArm" -> {
							f.setAccessible(true);
							fLeft = f;
						}
						case "body" -> {
							f.setAccessible(true);
							fBody = f;
						}
						case "head" -> {
							f.setAccessible(true);
							fHead = f;
						}
						default -> {
						}
					}
				} catch (Throwable ignored) {
				}
			}
		}
	}

	private static void resolveState(Object state) {
		stateResolved = true;
		stateCls = state.getClass();
		for (Class<?> c = stateCls; c != null && c != Object.class; c = c.getSuperclass()) {
			for (java.lang.reflect.Field f : c.getDeclaredFields()) {
				try {
					if (f.getName().equals("attackTime") && f.getType() == float.class) {
						f.setAccessible(true);
						fAttack = f;
					} else if (f.getName().equals("id") && f.getType() == int.class) {
						f.setAccessible(true);
						fId = f;
					}
				} catch (Throwable ignored) {
				}
			}
		}
	}

	/** PlayerModel.setupAnim이 끝난 뒤 불린다. 내 캐릭터일 때만 팔을 바꾼다. */
	public static void apply(Object model, Object state) {
		if (!wants()) {
			return;
		}
		try {
			Minecraft mc = Minecraft.getInstance();
			if (mc == null || mc.player == null) {
				return;
			}
			if (!stateResolved) {
				resolveState(state);
			}
			if (fId == null || fAttack == null || fId.getInt(state) != mc.player.getId()) {
				return;
			}
			Job job = jobOf(mc.player.getMainHandItem());
			if (job == Job.NONE || (job == Job.SWORD && !swordOn) || (job == Job.BOW && !bowOn) || (job == Job.STAFF && !staffOn)) {
				return;
			}
			if (!armsResolved) {
				resolveArms(model);
			}
			if (fRight == null || fLeft == null) {
				return;
			}
			Object right = fRight.get(model);
			Object left = fLeft.get(model);
			if (right == null || left == null) {
				return;
			}
			float t = Math.max(0f, Math.min(1f, fAttack.getFloat(state)));
			boolean swing = t > 0f;
			trackCombo(t);
			float k = strength;
			switch (job) {
				case SWORD -> sword(right, left, t, swing, k);
				case STAFF -> staff(right, left, t, swing, k);
				case BOW -> {
					float hx = 0f;
					float hy = 0f;
					try {
						Object head = fHead == null ? null : fHead.get(model);
						if (head != null) {
							hx = head.getClass().getField("xRot").getFloat(head);
							hy = head.getClass().getField("yRot").getFloat(head);
						}
					} catch (Throwable ignored) {
					}
					bow(right, left, t, swing, k, hx, hy);
				}
				default -> {
				}
			}
		} catch (Throwable ignored) {
		}
	}

	private static void set(Object part, float x, float y, float z, float k) {
		try {
			Class<?> c = part.getClass();
			java.lang.reflect.Field fx = c.getField("xRot");
			java.lang.reflect.Field fy = c.getField("yRot");
			java.lang.reflect.Field fz = c.getField("zRot");
			// k로 원래 값과 섞는다(1이면 완전히 내 동작)
			fx.setFloat(part, fx.getFloat(part) * (1 - k) + x * k);
			fy.setFloat(part, fy.getFloat(part) * (1 - k) + y * k);
			fz.setFloat(part, fz.getFloat(part) * (1 - k) + z * k);
		} catch (Throwable ignored) {
		}
	}

	private static float ease(float t) {
		return 1f - (1f - t) * (1f - t) * (1f - t);
	}

	// ---- 평타 콤보: 휘두를 때마다 동작이 3가지로 돈다. 첫 타는 늘 0번, 잠깐(1.6초) 쉬면 다시 0번부터. ----
	private static int variant;
	private static float lastT;
	private static long lastSwingNanos;
	private static boolean swungOnce;

	private static void trackCombo(float t) {
		boolean newSwing = t > 0f && (lastT <= 0f || t < lastT - 0.2f);
		if (newSwing) {
			long now = System.nanoTime();
			if (!swungOnce || now - lastSwingNanos > 1_600_000_000L) {
				variant = 0;
			} else {
				variant = (variant + 1) % 3;
			}
			swungOnce = true;
			lastSwingNanos = now;
		}
		lastT = t;
	}

	/** 검: 어깨 높이로 비스듬히 치켜들고 있다가, 휘두르면 0) 위에서 아래 대각선 베기 1) 옆으로 크게 쓸어 베기 2) 머리 위에서 내려찍기. */
	private static void sword(Object right, Object left, float t, boolean swing, float k) {
		if (!swing) {
			set(right, -0.55f, -0.25f, 0.18f, k);
			set(left, -0.25f, 0.2f, -0.12f, k);
			return;
		}
		float e = ease(t);
		float s = (float) Math.sin(t * Math.PI);
		switch (variant) {
			case 1 -> {   // 옆으로 쓸어 베기: 오른쪽 바깥에서 왼쪽 앞으로 수평에 가깝게
				set(right, -1.35f + 0.1f * s, -1.1f + 2.0f * e, 0.15f, k);
				set(left, -0.5f, 0.5f - 0.5f * e, -0.3f, k);
			}
			case 2 -> {   // 내려찍기: 머리 위로 번쩍 들었다가 정면으로 내리꽂기
				float down = t < 0.35f ? 0f : ease((t - 0.35f) / 0.65f);
				float up = t < 0.35f ? ease(t / 0.35f) : 1f;
				set(right, -0.6f - 2.0f * up + 3.0f * down, -0.1f, 0.1f * (1f - down), k);
				set(left, -0.5f - 1.6f * up + 2.0f * down, 0.2f, -0.2f, k);
			}
			default -> {  // 대각선 베기
				set(right, -2.5f + 2.9f * e, -0.55f + 0.9f * e, 0.6f * (1f - e), k);
				set(left, -0.4f - 0.4f * s, 0.35f, -0.2f, k);
			}
		}
	}

	/** 지팡이: 위로 세워 들고 있다가, 휘두르면 0) 앞으로 쭉 내밀어 시전 1) 머리 위로 크게 휘두르기 2) 두 팔로 앞으로 밀어내기. */
	private static void staff(Object right, Object left, float t, boolean swing, float k) {
		if (!swing) {
			set(right, -0.95f, -0.12f, 0.1f, k);
			set(left, 0.1f, 0.12f, -0.1f, k);
			return;
		}
		float s = (float) Math.sin(t * Math.PI);
		float e = ease(t);
		switch (variant) {
			case 1 -> {   // 크게 휘두르기: 뒤로 젖혔다가 위에서 앞으로 크게 호를 그리며
				set(right, -2.8f + 2.3f * e, -0.6f + 1.0f * e, 0.35f * (1f - e), k);
				set(left, -0.3f - 0.5f * s, 0.4f, -0.3f, k);
			}
			case 2 -> {   // 두 팔 밀어내기: 양팔이 같이 앞으로 쭉
				set(right, -1.45f - 0.2f * s, -0.25f * s, 0.05f, k);
				set(left, -1.5f * s - 0.1f, 0.55f * s, -0.1f, k);
			}
			default -> {  // 한 손 내밀기
				set(right, -1.45f - 0.5f * s, -0.08f, 0.05f, k);
				set(left, -0.6f * s, 0.5f * s, -0.3f * s, k);
			}
		}
	}

	/**
	 * 활: 평소에는 시위를 당기지 않고 그냥 활을 앞쪽에 편하게 들고 있는다(오른팔이 활을 살짝 앞으로, 왼팔은 느슨하게).
	 * 좌클릭하면 그때만 활 든 오른팔이 정면으로 뻗고 왼팔이 시위를 당겼다가 다시 편한 자세로 돌아온다.
	 * 0) 시위를 당겼다 놓기 1) 빠르게 두 번 당기기 2) 당긴 뒤 놓을 때 반동으로 활 든 팔이 튀기.
	 */
	private static void bow(Object right, Object left, float t, boolean swing, float k, float headX, float headY) {
		float d = 0f;   // 0 = 편하게 든 자세, 1 = 시위를 끝까지 당긴 자세
		float flick = 0f;
		if (swing) {
			float s = (float) Math.sin(t * Math.PI);
			switch (variant) {
				case 1 -> d = Math.abs((float) Math.sin(t * Math.PI * 2f));
				case 2 -> {
					d = Math.min(1f, s * 1.4f);
					flick = t > 0.6f ? s : 0f;
				}
				default -> d = Math.min(1f, s * 1.4f);
			}
		}
		float aimX = -1.5708f + headX;
		// 편하게 든 자세(고정값에 머리 각도를 조금만 따라가게)
		float idleRx = -1.0f + headX * 0.5f;
		float idleRy = -0.15f + headY * 0.5f;
		float idleLx = -0.1f;
		float idleLy = 0.12f;
		float rx = idleRx + (aimX - idleRx) * d - 0.35f * flick;
		float ry = idleRy + (-0.1f + headY - idleRy) * d;
		float lx = idleLx + (aimX - idleLx) * d;
		float ly = idleLy + (headY + 1.0f - idleLy) * d;
		set(right, rx, ry, 0.05f * (1f - d), k);
		set(left, lx, ly, -0.08f * (1f - d), k);
	}
}
