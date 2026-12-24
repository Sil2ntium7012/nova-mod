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
		return on && ShoulderCam.active();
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

	/** 검: 어깨 높이로 비스듬히 치켜들고 있다가, 휘두르면 크게 위에서 아래로 베기. */
	private static void sword(Object right, Object left, float t, boolean swing, float k) {
		if (!swing) {
			set(right, -0.55f, -0.25f, 0.18f, k);
			set(left, -0.25f, 0.2f, -0.12f, k);
			return;
		}
		float e = ease(t);
		float x = -2.5f + 2.9f * e;            // 머리 뒤에서 앞 아래로
		float y = -0.55f + 0.9f * e;           // 오른쪽에서 왼쪽으로 가로지르기
		float z = 0.6f * (1f - e);
		set(right, x, y, z, k);
		set(left, -0.4f - 0.4f * (float) Math.sin(t * Math.PI), 0.35f, -0.2f, k);
	}

	/** 지팡이: 위로 세워 들고 있다가, 휘두르면 앞으로 쭉 내밀어 시전. */
	private static void staff(Object right, Object left, float t, boolean swing, float k) {
		if (!swing) {
			set(right, -0.95f, -0.12f, 0.1f, k);
			set(left, 0.1f, 0.12f, -0.1f, k);
			return;
		}
		float s = (float) Math.sin(t * Math.PI);
		set(right, -1.45f - 0.5f * s, -0.08f, 0.05f, k);
		set(left, -0.6f * s, 0.5f * s, -0.3f * s, k);
	}

	/**
	 * 활: 늘 앞을 향해 든다. 활은 오른손(주 손)에 들리므로 <b>오른팔이 활을 앞으로 곧게 뻗고</b>(바닐라 활 자세와 같은 방향이라 활이 정면을 본다),
	 * <b>왼팔이 시위를 당겨</b> 가슴 앞으로 가로질러 온다. 위아래를 보면 두 팔이 같이 들린다.
	 * 좌클릭하면 시위를 놓듯 왼팔이 앞으로 툭 풀렸다가 다시 당겨진다.
	 */
	private static void bow(Object right, Object left, float t, boolean swing, float k, float headX, float headY) {
		float release = swing ? (float) Math.sin(t * Math.PI) : 0f;   // 0(당김) → 1(놓음) → 0
		float aimX = -1.5708f + headX;
		set(right, aimX, -0.1f + headY, 0f, k);
		set(left, aimX + 0.05f * release, headY + 1.0f - 0.6f * release, 0f, k);
	}
}
