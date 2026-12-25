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
	/** 활을 들면 몸을 옆으로 돌리고 활을 왼손에 쥔다. */
	public static volatile boolean bowSide = true;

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

	// ---------------- 렌더 상태 단계: 활을 들면 몸을 대각선으로 ----------------
	private static int dbgCount;

	/** 확인용 기록(처음 몇 줄만): Desktop\\Nova-Mod\\weapon-debug.txt */
	private static void dbg(String msg) {
		if (dbgCount > 40) {
			return;
		}
		dbgCount++;
		try {
			java.nio.file.Path f = java.nio.file.Path.of(System.getProperty("user.home"), "Desktop", "Nova-Mod", "weapon-debug.txt");
			java.nio.file.Files.writeString(f, msg + "\n", java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignored) {
		}
	}

	private static boolean sideStance;   // 이번 프레임에 활 대각선 자세를 실제로 적용했는지(setupAnim 쪽이 읽는다)

	private static java.lang.reflect.Field findField(Class<?> start, String name, Class<?> type) {
		for (Class<?> c = start; c != null && c != Object.class; c = c.getSuperclass()) {
			try {
				java.lang.reflect.Field f = c.getDeclaredField(name);
				if (type == null || f.getType() == type || type.isAssignableFrom(f.getType())) {
					f.setAccessible(true);
					return f;
				}
			} catch (Throwable ignored) {
			}
		}
		return null;
	}

	/** 렌더 상태를 다 채운 직후. 내가 활을 들고 있으면 몸을 왼쪽으로 45도 돌린다(머리는 정면 유지) - 오른쪽 어깨가 앞으로 나온 대각선 자세. */
	public static void afterExtract(Object entity, Object state) {
		try {
			Minecraft mc = Minecraft.getInstance();
			// 다른 플레이어를 만들 때는 건드리지 않는다(내 것의 표시를 지우면 안 된다).
			if (mc == null || mc.player == null || !(entity instanceof net.minecraft.world.entity.Entity e) || e.getId() != mc.player.getId()) {
				return;
			}
			sideStance = false;
			if (!wants() || !bowSide) {
				return;
			}
			if (jobOf(mc.player.getMainHandItem()) != Job.BOW || !bowOn) {
				return;
			}
			for (String[] pair : new String[][] {{"rightHandItemState", "leftHandItemState"}, {"rightHandItem", "leftHandItem"}}) {
				java.lang.reflect.Field fr = findField(state.getClass(), pair[0], null);
				java.lang.reflect.Field fl = findField(state.getClass(), pair[1], null);
				if (fr != null && fl != null && fr.getType() == fl.getType() && !fr.getType().isPrimitive()) {
					Object tmp = fr.get(state);
					fr.set(state, fl.get(state));
					fl.set(state, tmp);
					dbg("swap ok " + pair[0] + " type=" + fr.getType().getName());
				} else {
					dbg("swap miss " + pair[0] + " fr=" + fr + " fl=" + fl);
				}
			}
			sideStance = true;
		} catch (Throwable t) {
			dbg("afterExtract error " + t);
		}
	}

	private static final float STANCE = 1.4f;   // 약 80도: 사진 속 궁사처럼 거의 완전히 옆으로 선다

	// ---------------- 모션 타임라인(바닐라 휘두르기와 따로, 더 천천히) + 부드럽게 따라가기 ----------------
	private static boolean lastSwinging;
	private static int lastSwingTime;
	private static int variant;
	private static float lastT;
	private static long startNanos;
	private static long lastSwingNanos;
	private static boolean swungOnce;
	private static float motionT = 1f;      // 0→1 진행도, 1이면 끝(편한 자세)

	/** 새 휘두르기가 시작되면(바닐라 attackTime이 새로 올라감) 우리 동작을 처음부터 시작한다. 진행 중이어도 끊고 새로 시작. */
	private static void trackCombo(float t, float dur) {
		long now = System.nanoTime();
		boolean newSwing = false;
		try {
			var pl = Minecraft.getInstance().player;
			if (pl != null) {
				// 플레이어의 실제 휘두르기 상태로 판정(연타해도 매번 새 동작). swingTime이 줄거나 swinging이 새로 켜지면 새 휘두르기.
				boolean sw = pl.swinging;
				int st = pl.swingTime;
				newSwing = sw && (!lastSwinging || st < lastSwingTime);
				lastSwinging = sw;
				lastSwingTime = st;
			}
		} catch (Throwable ignored) {
		}
		if (!newSwing) {
			newSwing = t > 0f && (lastT <= 0f || t < lastT - 0.15f);
		}
		if (newSwing) {
			if (!swungOnce || now - lastSwingNanos > 2_500_000_000L) {
				variant = 0;
			} else {
				variant = (variant + 1) % 3;
			}
			swungOnce = true;
			lastSwingNanos = now;
			startNanos = now;
		}
		lastT = t;
		float el = (now - startNanos) / 1_000_000_000f;
		motionT = swungOnce ? Math.min(1f, el / dur) : 1f;
	}

	// 목표 각도(팔 둘 × xyz, 몸통 비틀기/기울이기)와 지금 각도(부드럽게 따라가는 값)
	private static final float[][] TARGET = new float[2][3];
	private static final float[][] SHOWN = new float[2][3];
	private static final float[] BODY_TARGET = new float[2];   // yRot 비틀기, xRot 기울이기
	private static final float[] BODY_SHOWN = new float[2];
	private static long lastFrameNanos;
	private static boolean shownValid;

	private static void aim(int arm, float x, float y, float z) {
		TARGET[arm][0] = x;
		TARGET[arm][1] = y;
		TARGET[arm][2] = z;
	}

	private static void aim(int arm, float[] p) {
		aim(arm, p[0], p[1], p[2]);
	}

	private static void bodyAim(float twist, float lean) {
		BODY_TARGET[0] = twist;
		BODY_TARGET[1] = lean;
	}

	private static void write(Object part, int arm, float dt, float k) {
		try {
			Class<?> c = part.getClass();
			java.lang.reflect.Field[] f = {c.getField("xRot"), c.getField("yRot"), c.getField("zRot")};
			float follow = Math.min(1f, dt * 14f);
			for (int i = 0; i < 3; i++) {
				float orig = f[i].getFloat(part);
				float goal = orig * (1 - k) + TARGET[arm][i] * k;
				if (!shownValid) {
					SHOWN[arm][i] = goal;
				} else {
					SHOWN[arm][i] += (goal - SHOWN[arm][i]) * follow;
				}
				f[i].setFloat(part, SHOWN[arm][i]);
			}
		} catch (Throwable ignored) {
		}
	}

	private static void writeBody(Object part, float dt, float k) {
		try {
			if (part == null) {
				return;
			}
			Class<?> c = part.getClass();
			java.lang.reflect.Field fy = c.getField("yRot");
			java.lang.reflect.Field fx = c.getField("xRot");
			float follow = Math.min(1f, dt * 9f);
			for (int i = 0; i < 2; i++) {
				if (!shownValid) {
					BODY_SHOWN[i] = BODY_TARGET[i];
				} else {
					BODY_SHOWN[i] += (BODY_TARGET[i] - BODY_SHOWN[i]) * follow;
				}
			}
			fy.setFloat(part, fy.getFloat(part) + BODY_SHOWN[0] * k);
			fx.setFloat(part, fx.getFloat(part) + BODY_SHOWN[1] * k);
		} catch (Throwable ignored) {
		}
	}

	private static float smooth(float t) {
		t = Math.max(0f, Math.min(1f, t));
		return t * t * (3f - 2f * t);
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	/** 3단 동작: 편한 자세 → 준비(wind) → 내지르기(strike) → 편한 자세. 구간 길이는 앞(준비)·가운데(내지르기)·뒤(되돌림). */
	private static float[] phase(float t, float[] idle, float[] wind, float[] strike, float tw, float ts) {
		float u = smooth(t / tw);
		float v = smooth((t - tw) / ts);
		float w = smooth((t - tw - ts) / (1f - tw - ts));
		float[] o = new float[idle.length];
		for (int i = 0; i < o.length; i++) {
			float x = lerp(idle[i], wind[i], u);
			x = lerp(x, strike[i], v);
			x = lerp(x, idle[i], w);
			o[i] = x;
		}
		return o;
	}

	private static float[] pose(float... v) {
		return v;
	}

	/** PlayerModel.setupAnim이 끝난 뒤 불린다. 내 캐릭터일 때만 팔을 바꾼다. */
	public static void apply(Object model, Object state) {
		if (!wants()) {
			shownValid = false;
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
				shownValid = false;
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
			long now = System.nanoTime();
			float elapsed = (now - lastFrameNanos) / 1_000_000_000f;
			if (lastFrameNanos == 0 || elapsed > 0.3f) {
				shownValid = false;   // 오래 안 불렸으면(다른 무기였다가 돌아옴) 갑자기 휙 돌지 않게 목표로 바로 시작
				elapsed = 0.016f;
			}
			// 한 프레임에 이 함수가 여러 번 불릴 수 있다(그림자 등). 그때마다 dt가 아주 작아져 동작이 터무니없이 느려졌다 -> 프레임당 한 번만 진행.
			float dt = 0f;
			if (elapsed >= 0.004f) {
				dt = Math.min(0.1f, elapsed);
				lastFrameNanos = now;
			}

			float raw = Math.max(0f, Math.min(1f, fAttack.getFloat(state)));
			float dur = job == Job.SWORD ? 0.58f : job == Job.STAFF ? 0.95f : 0.85f;
			trackCombo(raw, dur);
			float t = motionT;
			boolean swing = t < 1f;
			float k = strength;
			bodyAim(0f, 0f);
			switch (job) {
				case SWORD -> sword(t, swing);
				case STAFF -> staff(t, swing);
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
					if (bowSide) {
						bowSideways(t, swing, hx, hy - STANCE);
					} else {
						bow(t, swing, hx, hy);
					}
				}
				default -> {
				}
			}
			write(right, 0, dt, k);
			write(left, 1, dt, k);
			writeBody(fBody == null ? null : fBody.get(model), dt, k);
			if (job == Job.BOW && bowSide) {
				try {
					Object root = null;
					try {
						root = model.getClass().getMethod("root").invoke(model);
					} catch (Throwable t1) {
						java.lang.reflect.Field rf = findField(model.getClass(), "root", null);
						if (rf != null) {
							root = rf.get(model);
						}
					}
					if (root == null) {
						dbg("root null for " + model.getClass().getName());
						throw new IllegalStateException("no root");
					}
					dbg("stance on root=" + root.getClass().getName() + " yRot=" + root.getClass().getField("yRot").getFloat(root) + " sideStance=" + sideStance);
					java.lang.reflect.Field ry = root.getClass().getField("yRot");
					ry.setFloat(root, ry.getFloat(root) + STANCE * k);
					Object head = fHead == null ? null : fHead.get(model);
					if (head != null) {
						java.lang.reflect.Field hy = head.getClass().getField("yRot");
						hy.setFloat(head, hy.getFloat(head) - STANCE * k);
					}
				} catch (Throwable ex) {
					dbg("stance error " + ex);
				}
			}
			shownValid = true;
		} catch (Throwable ignored) {
		}
	}

	// ---------------- 무기별 동작(목표 각도만 정하고, 실제로는 write가 부드럽게 따라간다) ----------------
	// 검(전사)은 묵직하고 빠른 몸통 비틀기 위주, 지팡이(마법사)는 팔을 높이 들고 느리게 그리는 시전 위주로 확 다르게 한다.

	/**
	 * 검(전사): 세 동작이 완전히 다르다.
	 * 0) 내려찍기: 두 손으로 검을 머리 위 높이 들었다가 몸을 크게 숙이며 땅 쪽으로 내리찍는다.
	 * 1) 휩쓸기: 팔을 옆으로 쫙 펴고 몸을 크게 돌려 수평으로 한 바퀴 쓸어 베고, 반대 손은 균형을 잡는다.
	 * 2) 돌진 찌르기: 팔을 뒤로 확 당겼다가 몸을 던지듯 앞으로 곧게 찌른다(찌른 채 잠깐 멈춤).
	 */
	private static void sword(float t, boolean swing) {
		float[] idleR = pose(-0.55f, -0.25f, 0.18f);
		float[] idleL = pose(-0.25f, 0.2f, -0.12f);
		if (!swing) {
			aim(0, idleR);
			aim(1, idleL);
			return;
		}
		switch (variant) {
			case 1 -> {
				// 옆으로 쫙 펴서 오른쪽 뒤로 끌었다가 왼쪽 끝까지 수평으로 쓸기
				aim(0, phase(t, idleR, pose(-1.5f, 2.0f, 0f), pose(-1.5f, -1.5f, 0f), 0.25f, 0.4f));
				aim(1, phase(t, idleL, pose(-0.1f, 0.3f, -1.4f), pose(-0.1f, -0.3f, -1.0f), 0.25f, 0.4f));
				float[] b = phase(t, pose(0f, 0f), pose(-1.1f, 0f), pose(1.2f, 0.1f), 0.25f, 0.4f);
				bodyAim(b[0], b[1]);
			}
			case 2 -> {
				// 뒤로 당김(팔이 몸 뒤로) -> 번개같이 곧게 찌르기
				aim(0, phase(t, idleR, pose(0.7f, -0.2f, 0.5f), pose(-1.57f, 0f, 0f), 0.35f, 0.15f));
				aim(1, phase(t, idleL, pose(0.5f, 0.5f, -0.4f), pose(-0.2f, 0.6f, -0.6f), 0.35f, 0.15f));
				float[] b = phase(t, pose(0f, 0f), pose(0.3f, -0.35f), pose(-0.2f, 0.65f), 0.35f, 0.15f);
				bodyAim(b[0], b[1]);
			}
			default -> {
				// 머리 위로 높이 -> 땅까지 내리찍기
				aim(0, phase(t, idleR, pose(-3.1f, -0.1f, 0.2f), pose(-0.1f, 0f, 0.05f), 0.38f, 0.17f));
				aim(1, phase(t, idleL, pose(-3.0f, 0.1f, -0.2f), pose(-0.2f, 0f, -0.05f), 0.38f, 0.17f));
				float[] b = phase(t, pose(0f, 0f), pose(0f, -0.5f), pose(0f, 0.85f), 0.38f, 0.17f);
				bodyAim(b[0], b[1]);
			}
		}
	}

	/**
	 * 지팡이(마법사): 세 동작이 완전히 다르다.
	 * 0) 하늘 소환: 지팡이 든 팔을 하늘로 곧게, 반대 팔은 옆으로 활짝 펴고 뒤로 젖혔다가 앞을 가리킨다.
	 * 1) 마법진: 팔로 큰 원을 그리며 몸도 천천히 한 바퀴 돈다.
	 * 2) 장풍 발사: 두 손을 가슴으로 모았다가 두 팔을 앞으로 쭉 밀며 몸을 던진다.
	 */
	private static void staff(float t, boolean swing) {
		float[] idleR = pose(-0.95f, -0.12f, 0.1f);
		float[] idleL = pose(0.1f, 0.12f, -0.1f);
		if (!swing) {
			aim(0, idleR);
			aim(1, idleL);
			return;
		}
		switch (variant) {
			case 1 -> {
				float env = (float) Math.sin(Math.min(1f, t) * Math.PI);
				float ang = (float) (t * Math.PI * 2.0);
				aim(0, -1.55f + 0.85f * (float) Math.cos(ang) * env + (-0.95f + 1.55f) * (1f - env) * 0f,
						1.0f * (float) Math.sin(ang) * env, 0.1f);
				aim(1, -1.55f - 0.85f * (float) Math.cos(ang) * env,
						-1.0f * (float) Math.sin(ang) * env, -0.1f);
				bodyAim(0.9f * (float) Math.sin(ang * 0.5f) * env * 2f - 0.0f, -0.12f * env);
			}
			case 2 -> {
				aim(0, phase(t, idleR, pose(-0.7f, -0.9f, 0.1f), pose(-1.57f, 0.05f, 0f), 0.4f, 0.2f));
				aim(1, phase(t, idleL, pose(-0.7f, 0.9f, -0.1f), pose(-1.57f, -0.05f, 0f), 0.4f, 0.2f));
				float[] b = phase(t, pose(0f, 0f), pose(0f, -0.45f), pose(0f, 0.5f), 0.4f, 0.2f);
				bodyAim(b[0], b[1]);
			}
			default -> {
				aim(0, phase(t, idleR, pose(-3.05f, 0f, 0.1f), pose(-1.57f, 0f, 0f), 0.5f, 0.2f));
				aim(1, phase(t, idleL, pose(-1.4f, 0f, -1.7f), pose(-0.7f, 0f, -0.9f), 0.5f, 0.2f));
				float[] b = phase(t, pose(0f, 0f), pose(0f, -0.4f), pose(0f, 0.2f), 0.5f, 0.2f);
				bodyAim(b[0], b[1]);
			}
		}
	}

	/**
	 * 활. 활은 오른손(주 손)에 들린다. 몸을 왼쪽으로 45도 돌려(afterExtract) 오른쪽 어깨가 앞에 나오고, 활이 플레이어 오른쪽 앞에 보인다.
	 * 머리 각도(headY)에 돌린 만큼(+45도)이 이미 들어 있어서 팔 각도를 headY 기준으로 잡으면 조준 방향을 그대로 가리킨다.
	 * 평소에는 두 손이 활을 받쳐 든 느슨한 자세이고, 좌클릭하면 왼손이 시위를 당겼다 놓는다.
	 * 0) 당겼다 놓기 1) 빠르게 두 번 당기기 2) 놓을 때 반동.
	 */
	/**
	 * 옆으로 선 궁사(사진 참고): 왼손이 활을 들고 과녁 쪽으로 곧게 뻗고, 오른손이 시위를 얼굴 옆까지 당긴다(팔이 어깨선과 일직선).
	 * headY는 몸 기준 각도(이미 옆으로 돈 만큼 뺀 값)다.
	 */
	private static void bowSideways(float t, boolean swing, float headX, float headY) {
		float d = 0f;
		float flick = 0f;
		if (swing) {
			float s = (float) Math.sin(t * Math.PI);
			switch (variant) {
				case 1 -> d = Math.abs((float) Math.sin(t * Math.PI * 2f));
				case 2 -> {
					d = Math.min(1f, s * 1.3f);
					flick = t > 0.6f ? s : 0f;
				}
				default -> d = Math.min(1f, s * 1.3f);
			}
		}
		float aimX = -1.5708f + headX;
		// 활 든 왼팔: 평소엔 살짝 낮게, 당길 때 과녁 쪽으로 곧게
		float lx = (-1.2f + headX * 0.6f) + (aimX - (-1.2f + headX * 0.6f)) * d;
		aim(1, lx, headY, 0f);
		// 시위 당기는 오른팔: 평소엔 가슴 앞, 당길 때 어깨선 뒤로 크게 젖힘, 놓을 때 더 뒤로 반동
		float restY = headY + 0.9f;
		float drawY = headY + 2.5f + 0.35f * flick;
		aim(0, -0.7f + (aimX + 0.1f + 0.7f) * d, restY + (drawY - restY) * d, 0f);
		bodyAim(0f, 0f);
	}

	private static void bow(float t, boolean swing, float headX, float headY) {
		float d = 0f;   // 0 = 편하게 든 자세, 1 = 시위를 끝까지 당긴 자세
		float flick = 0f;
		if (swing) {
			float s = (float) Math.sin(t * Math.PI);
			switch (variant) {
				case 1 -> d = Math.abs((float) Math.sin(t * Math.PI * 2f));
				case 2 -> {
					d = Math.min(1f, s * 1.3f);
					flick = t > 0.6f ? s : 0f;
				}
				default -> d = Math.min(1f, s * 1.3f);
			}
		}
		float aimX = -1.5708f + headX;
		float restX = -0.55f + headX * 0.5f;
		// 활 든 오른팔: 평소엔 아래로 느슨하게, 쏠 때 크게 들어 올려 조준. 놓을 때 크게 반동.
		float rx = restX + (aimX - restX) * d - 0.55f * flick;
		aim(0, rx, headY - 0.1f - 0.25f * (1f - d), 0.25f * (1f - d));
		// 왼팔(시위): 평소엔 몸 쪽에 모으고, 당길 때 크게 뒤로 끌어당긴다
		float lxRest = -0.4f + headX * 0.4f;
		float lyRest = headY + 0.7f;
		float lx = lxRest + (aimX - lxRest) * d;
		float ly = lyRest + (headY + 1.6f - lyRest) * d;
		aim(1, lx, ly, -0.35f * d);
		bodyAim(-0.45f * d + 0.25f * flick, -0.18f * d);
	}
}
