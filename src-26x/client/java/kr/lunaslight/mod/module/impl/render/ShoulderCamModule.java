package kr.lunaslight.mod.module.impl.render;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.EnumSetting;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.module.setting.KeybindSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.ShoulderCam;

/**
 * 어깨 시점(사용자: "배그처럼 3인칭 할 수 있는 기능 - F5로 화면 전환할 때 넣어 줘, 조준점은 마크 기본 그대로"):
 * F5 시점 바꾸기 순서에 하나를 더 끼워 넣는다(1인칭 → 3인칭 → 어깨 시점 → 2인칭). 원래 3인칭은 그대로 있다. 조준점은 새로 그리지 않고 바닐라(또는 크로스헤어 모듈) 그대로 쓴다.
 * 기본은 꺼짐.
 */
public class ShoulderCamModule extends Module {

	public enum Side {
		RIGHT("오른쪽"),
		LEFT("왼쪽");

		private final String label;

		Side(String label) {
			this.label = label;
		}

		@Override
		public String toString() {
			return label;
		}
	}

	private final EnumSetting<Side> side = register(new EnumSetting<>(
			"side", "어깨", "카메라가 놓이는 쪽입니다.", Side.RIGHT, Side.class));
	private final IntSetting offset = register(new IntSetting(
			"offset", "옆으로 옮기기", "카메라를 어깨 쪽으로 옮기는 거리입니다.", 75, 0, 150, 5).unit("cm"));
	private final IntSetting pullIn = register(new IntSetting(
			"pull_in", "가까이", "플레이어 쪽으로 카메라를 당기는 거리입니다(기본 3인칭은 4m). 음수면 더 멀어집니다.", -150, -300, 300, 10).unit("cm"));
	private final IntSetting height = register(new IntSetting(
			"height", "높이", "카메라를 위로 올리는 높이입니다.", 50, -50, 150, 5).unit("cm"));
	private final IntSetting aimDistance = register(new IntSetting(
			"aim_distance", "조준 거리", "조준점이 실제로 맞는 거리입니다. 카메라가 옆에 있어서, 이 거리에서 화면 가운데와 화살이 만나도록 카메라를 살짝 돌립니다.", 30, 5, 100, 5).unit("m"));
	private final KeybindSetting swapKey = register(new KeybindSetting(
			"swap_key", "어깨 바꾸기 키", "누를 때마다 왼쪽/오른쪽 어깨가 바뀝니다. 비워 두면 안 씁니다.", -1));

	private boolean lastSwap;
	/** 어깨 시점이 켜진 상태(F5 순서: 1인칭 → 3인칭 → 어깨 시점 → 2인칭 → 1인칭). */
	private boolean shoulder;
	private boolean prevNormalBack;
	private boolean swapped;

	public ShoulderCamModule() {
		super("shoulder_cam", "어깨 시점", ModuleCategory.VIEW, "F5 시점에 배그식 어깨 시점을 추가");
		defaultEnabled(false);
	}

	@Override
	protected void onDisable() {
		ShoulderCam.set(false, 0, 0, 0);
	}

	@Override
	public void onTick() {
		if (client == null || client.player == null) {
			ShoulderCam.set(false, 0, 0, 0);
			return;
		}
		boolean down = LunaCompat.screenOf(client) == null && swapKey.isBound() && swapKey.isDown(client);
		if (down && !lastSwap) {
			swapped = !swapped;
		}
		lastSwap = down;
		boolean right = (side.get() == Side.RIGHT) != swapped;
		double s = offset.get() / 100.0 * (right ? 1 : -1);
		// F5 순서에 어깨 시점을 하나 끼워 넣는다: 평소 3인칭(뒤)에서 F5를 누르면 2인칭으로 넘어가는 대신 어깨 시점이 되고, 한 번 더 누르면 2인칭.
		Object cur = LunaCompat.getPerspective(client.options);
		boolean back = cur != null && cur == LunaCompat.thirdPersonBackPerspective();
		boolean front = cur != null && cur == LunaCompat.thirdPersonFrontPerspective();
		if (prevNormalBack && front) {
			LunaCompat.setPerspective(client.options, LunaCompat.thirdPersonBackPerspective());
			shoulder = true;
			back = true;
		} else if (!back) {
			shoulder = false;
		}
		prevNormalBack = back && !shoulder;
		ShoulderCam.setAimDistance(aimDistance.get());
		ShoulderCam.set(back && shoulder, s, pullIn.get() / 100.0, height.get() / 100.0);
	}
}
