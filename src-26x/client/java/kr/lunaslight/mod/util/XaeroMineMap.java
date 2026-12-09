package kr.lunaslight.mod.util;

import java.lang.reflect.Method;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 49-823차(사용자: "미니맵을 직접 만드는 게 아니라 이 미니맵 모드(Xaero's Minimap)가 있어야 사용 가능하고 이걸 이용한 모드, 다른 사람들도 깔면 쓸 수 있게"):
 * <b>광산 미니맵 연동</b>의 상태. Xaero 쪽 클래스는 컴파일에 쓰지 않는다(리플렉션과 선택 믹스인만) - Xaero가 없으면 아무 일도 안 한다.
 * 믹스인(XaeroMinimapMixin, XaeroCompassMixin, XaeroRadarListMixin)은 여기 깃발만 본다.
 */
public final class XaeroMineMap {
	private XaeroMineMap() {
	}

	/** Xaero's Minimap 이 깔려 있나. */
	public static boolean installed() {
		try {
			return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("xaerominimap");
		} catch (Throwable t) {
			return false;
		}
	}

	// ---- 깃발(연동 모듈이 틱마다 채운다)
	public static volatile boolean hideMap;
	public static volatile boolean noItems;
	public static volatile boolean noCompass;
	public static volatile boolean northLock;
	public static volatile boolean showY;
	/** 내 위치를 화살표 대신 얼굴로. */
	public static volatile boolean face;
	/** 걸어온 길(발자취) 점 끄기. */
	public static volatile boolean noTrail;
	public static volatile int faceDx, faceDy;
	/** 동굴 테두리(전체=회색, 내 동굴=초록). */
	public static volatile boolean caves, cavesAll;
	public static volatile int caveScale = 100;

	private static volatile Object northOpt;
	private static volatile boolean northLooked;

	private static volatile Object footOpt;
	private static volatile boolean footLooked;

	/** 이 설정 항목을 덮어쓸 값(없으면 null = Xaero 값 그대로). */
	public static Object override(Object option) {
		if (option == null) {
			return null;
		}
		if (northLock && isNorthOption(option)) {
			return Boolean.TRUE;
		}
		if (noTrail) {
			if (!footLooked) {
				footLooked = true;
				try {
					footOpt = Class.forName("xaero.map.common.config.option.WorldMapProfiledConfigOptions", false, option.getClass().getClassLoader())
						.getField("FOOTSTEPS").get(null);
				} catch (Throwable t) {
					footOpt = null;
				}
			}
			if (footOpt != null && option == footOpt) {
				return Boolean.FALSE;
			}
		}
		return null;
	}

	/** 이 Xaero 설정 항목이 "미니맵 북쪽 고정"인가. */
	public static boolean isNorthOption(Object option) {
		if (option == null) {
			return false;
		}
		if (!northLooked) {
			northLooked = true;
			try {
				northOpt = Class.forName("xaero.hud.minimap.common.config.option.MinimapProfiledConfigOptions", false, option.getClass().getClassLoader())
					.getField("NORTH_LOCKED").get(null);
			} catch (Throwable t) {
				northOpt = null;
			}
		}
		return option == northOpt;
	}

	private static boolean installTried;
	private static int attempts;

	/** Xaero 설정 값 덮어쓰기 창구(redirector)에 "북쪽 고정"을 한 번 등록. HudMod가 아직 없으면 다음 틱에 다시. */
	public static void ensureInstalled() {
		if (installTried || attempts > 200 || !installed()) {
			return;
		}
		attempts++;
		try {
			Class<?> hudMod = Class.forName("xaero.common.HudMod");
			Object inst = hudMod.getField("INSTANCE").get(null);
			if (inst == null) {
				return;
			}
			Object configs = inst.getClass().getMethod("getHudConfigs").invoke(inst);
			Object cm = configs.getClass().getMethod("getClientConfigManager").invoke(configs);
			Object rm = cm.getClass().getMethod("getRedirectorManager").invoke(cm);
			Object option = Class.forName("xaero.hud.minimap.common.config.option.MinimapProfiledConfigOptions").getField("NORTH_LOCKED").get(null);
			Method reg = null;
			for (Method m : rm.getClass().getMethods()) {
				if (m.getName().equals("register") && m.getParameterCount() == 3) {
					reg = m;
					break;
				}
			}
			if (reg == null) {
				installTried = true;
				return;
			}
			Supplier<Boolean> value = () -> Boolean.TRUE;
			Predicate<Object> on = ch -> northLock;
			reg.invoke(rm, option, value, on);
			installTried = true;
		} catch (Throwable t) {
			if (attempts > 200) {
				LunaCompat.warnOnce("xaeroMineMap:install", t);
			}
		}
	}

	private static java.lang.reflect.Field fw, fh;

	/** ModuleRenderContext 의 {x, y, w, h}. 못 읽으면 null. */
	public static int[] sizeOf(Object rc) {
		try {
			int[] p = posOf(rc);
			if (p == null) {
				return null;
			}
			if (fw == null || fh == null) {
				fw = rc.getClass().getField("w");
				fh = rc.getClass().getField("h");
			}
			return new int[]{p[0], p[1], fw.getInt(rc), fh.getInt(rc)};
		} catch (Throwable t) {
			return null;
		}
	}

	private static java.lang.reflect.Field fx, fy;
	private static boolean fieldsTried;

	/** ModuleRenderContext 의 {x, y}(화면 좌표). 못 읽으면 null. */
	public static int[] posOf(Object rc) {
		try {
			if (rc == null) {
				return null;
			}
			if (!fieldsTried) {
				fieldsTried = true;
				fx = rc.getClass().getField("x");
				fy = rc.getClass().getField("y");
			}
			if (fx == null || fy == null) {
				return null;
			}
			return new int[]{fx.getInt(rc), fy.getInt(rc)};
		} catch (Throwable t) {
			return null;
		}
	}
}
