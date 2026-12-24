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
 * F5로 뒤에서 보는 3인칭에 들어가면 카메라가 한쪽 어깨 뒤로 옮겨 간다. 조준점은 새로 그리지 않고 바닐라(또는 크로스헤어 모듈) 그대로 쓴다.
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
			"offset", "옆으로 옮기기", "카메라를 어깨 쪽으로 옮기는 거리입니다.", 55, 0, 120, 5).unit("cm"));
	private final IntSetting pullIn = register(new IntSetting(
			"pull_in", "가까이", "플레이어 쪽으로 카메라를 당기는 거리입니다(기본 3인칭은 4m). 음수면 더 멀어집니다.", 0, -150, 300, 10).unit("cm"));
	private final IntSetting height = register(new IntSetting(
			"height", "높이", "카메라를 위로 올리는 높이입니다.", 40, -50, 150, 5).unit("cm"));
	private final KeybindSetting swapKey = register(new KeybindSetting(
			"swap_key", "어깨 바꾸기 키", "누를 때마다 왼쪽/오른쪽 어깨가 바뀝니다. 비워 두면 안 씁니다.", -1));

	private boolean lastSwap;
	private boolean swapped;

	public ShoulderCamModule() {
		super("shoulder_cam", "어깨 시점", ModuleCategory.VIEW, "F5 3인칭을 배그식 어깨 시점으로");
		defaultEnabled(false);
	}

	@Override
	protected void onDisable() {
		ShoulderCam.set(false, 0, 0, 0);
	}

	private boolean backView() {
		try {
			Object cur = LunaCompat.getPerspective(client.options);
			return cur != null && cur == LunaCompat.thirdPersonBackPerspective();
		} catch (Throwable t) {
			return false;
		}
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
		ShoulderCam.set(backView(), s, pullIn.get() / 100.0, height.get() / 100.0);
	}
}
