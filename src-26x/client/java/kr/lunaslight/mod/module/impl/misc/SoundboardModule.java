package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.module.setting.KeybindSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.Soundboard;

/**
 * 사운드보드(사용자: "너굴 보이스모드 꼈을 때 사운드보드 쓸 수 있게 - 처음엔 비활성, 오른쪽 Alt로 메뉴를 열어서 실행").
 * 오른쪽 Alt를 누르면 소리 목록 화면이 열리고, 소리를 누르면 보이스챗 마이크로 그 소리가 나간다. 소리 파일은 게임 폴더의 nova-soundboard.
 */
public class SoundboardModule extends Module {

	private final KeybindSetting menuKey = register(new KeybindSetting(
			"menu_key", "메뉴 키", "누르면 사운드보드 메뉴가 열립니다.", 346));   // GLFW_KEY_RIGHT_ALT
	private final IntSetting volume = register(new IntSetting(
			"volume", "소리 크기", "보이스챗으로 나가는 사운드보드 소리 크기입니다.", 100, 10, 200, 10).unit("%"));

	private final kr.lunaslight.mod.module.setting.BooleanSetting hearSelf = register(new kr.lunaslight.mod.module.setting.BooleanSetting(
			"hear_self", "내 귀에도 들리기", "사운드보드 소리를 나도 같이 듣습니다.", true));

	private boolean lastDown;

	public SoundboardModule() {
		super("soundboard", "사운드보드", ModuleCategory.FEATURE, "오른쪽 Alt로 메뉴를 열어 보이스챗에 소리 재생");
		defaultEnabled(false);
	}

	@Override
	protected void onDisable() {
		Soundboard.enabled = false;
		Soundboard.stop();
	}

	@Override
	public void onTick() {
		Soundboard.enabled = true;
		Soundboard.volume = volume.get() / 100f;
		Soundboard.hearSelf = hearSelf.get();
		if (client == null || client.player == null) {
			lastDown = false;
			return;
		}
		boolean down = menuKey.isBound() && menuKey.isDown(client);
		boolean noScreen = LunaCompat.screenOf(client) == null;
		if (down && !lastDown && noScreen) {
			LunaCompat.openScreenReflectively("kr.lunaslight.mod.gui.SoundboardScreen", null);
		}
		lastDown = down;
	}
}
