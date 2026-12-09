package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.gui.LunaDraw;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.HudPosition;
import kr.lunaslight.mod.module.setting.PositionSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulSkillKeys;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 49-431차(사용자: "스킬 키 세팅 호환해 줘 - 가능하면 예쁘게"): <b>너굴 스킬 키</b>. 키 처리는 {@link NeogulSkillKeys}(NG-SkillKeydown 대신)가
 * 늘 하고, 이 기능은 던전 스킬 모드일 때 핫바 위에 1~4번 스킬 키캡(키 + 스킬 이름)을 띄운다. 누르면 키캡이 눌리며 반짝인다.
 * 서버가 키를 알려 준 때(F1~F4, R F C V, 직접 고른 키)만 뜬다 - 숫자키(2~5) 방식은 핫바와 겹치므로 안 띄운다.
 */
public class NeogulSkillKeysModule extends Module {

	/** 너굴마을 /스킬키세팅의 1~4번(돌진, 회전, 사슬 모으기, 큐브). */
	private static final String[] NAMES = {"돌진", "회전", "모으기", "큐브"};
	private static final int CAP = 20;
	private static final int GAP = 4;

	// 49-824차(사용자: "너굴 스킬 키 저게 왜 있는지 모르겠음 HUD에서 없애"): HUD 편집기에 칩이 안 뜨도록 위치 설정을 등록하지 않는다(그리지도 않음).
	private final PositionSetting position = new PositionSetting(
			"position", "위치", "표시 위치입니다.", HudPosition.of(HudPosition.Anchor.BOTTOM_CENTER, 0, 66));

	// 49-520차(사용자: "스킬 키 세팅이 원래 1~4번인데 여기서 더 많이 변경 가능하게 노바 설정에서"): 스킬별 키 직접 지정.
	// 서버 /스킬키세팅은 고를 수 있는 키가 정해져 있다(F1~F10, 숫자, 글자 몇 개) - 여기서는 아무 키, Ctrl/Shift/Alt 조합, 마우스 옆 버튼까지.
	private final kr.lunaslight.mod.module.setting.KeybindSetting[] skillKey = new kr.lunaslight.mod.module.setting.KeybindSetting[4];
	private final boolean[] wasDown = new boolean[4];
	// 49-529차(사용자 사진: 노바 키캡 F 3 4 R이 서버 스킬 카드 위에 겹침): 키캡 HUD는 기본 끔 - 서버가 스킬 카드에 키를 이미 보여 준다.
	// 49-535차(사용자: "그 키가 쿨타임일 때 작동하는 거 세부 설정 넣어 주고 기본 비활"): 켜면 던전에서 스킬 키의 원래 마크 동작(F 손 바꾸기 등)을 막지 않는다.
	private final kr.lunaslight.mod.module.setting.BooleanSetting vanillaOnCooldown = register(new kr.lunaslight.mod.module.setting.BooleanSetting(
			"vanilla_on_cooldown", "쿨타임일 때 원래 키 동작", "던전에서 스킬이 쿨타임이라 안 나갈 때 그 키의 원래 마크 동작(F 손 바꾸기 등)이 되게 합니다. 끄면 던전 동안 막습니다(Shift + F는 늘 됨).", false));
	private final kr.lunaslight.mod.module.setting.BooleanSetting showHud = (kr.lunaslight.mod.module.setting.BooleanSetting) register(new kr.lunaslight.mod.module.setting.BooleanSetting(
			"show_hud", "키캡 HUD", "쓰지 않음(49-550차)", false)).hidden();

	public NeogulSkillKeysModule() {
		super("neogul_skill_keys", "너굴 스킬 키", ModuleCategory.SERVER, "던전 스킬 키 세팅 | 따로 모드 없이 동작");
		serverGroup("너굴마을");
		defaultEnabled(!kr.lunaslight.mod.util.LunaSocial.nugulient);   // 49-620차(사용자: "너굴라이언트는 던전 비활성화 및 여러 개 비활성화, 유저 문의가 너무 많이 올 것 같아"): 너굴라이언트로 켜면 처음엔 꺼짐
		for (int i = 0; i < 4; i++) {
			skillKey[i] = register(new kr.lunaslight.mod.module.setting.KeybindSetting("skill_key_" + (i + 1), (i + 1) + "번 스킬 키 (" + NAMES[i] + ")",
				"비워 두면 서버 /스킬키세팅 키를 씁니다. 정하면 이 키(조합키, 마우스 옆 버튼도 됨)로 씁니다. NG-SkillKeydown 모드가 깔려 있으면 그 모드 키를 따릅니다.", -1));
		}
	}

	@Override
	public void onTick() {
		for (int i = 0; i < 4; i++) {
			NeogulSkillKeys.OVERRIDE[i] = skillKey[i].getKeyCode();
		}
		NeogulSkillKeys.passVanilla = vanillaOnCooldown.get();
		// 마우스 버튼 지정은 키 이벤트로 안 오므로 여기서 눌린 순간을 본다(창이 열려 있으면 안 함)
		if (client == null || client.player == null || LunaCompat.screenOf(client) != null || !NeogulSkillKeys.inSkillMode()) {
			java.util.Arrays.fill(wasDown, false);
			return;
		}
		for (int i = 0; i < 4; i++) {
			var k = skillKey[i];
			boolean down = k.isBound() && k.isMouse() && LunaCompat.isKeyPressedAny(client, k.getKeyCode());   // 49-541차: isDown은 던전 스킬 키를 막으므로 직접 봄
			if (down && !wasDown[i]) {
				NeogulSkillKeys.cast(i + 1);
			}
			wasDown[i] = down;
		}
	}

	@Override
	protected void onDisable() {
		java.util.Arrays.fill(NeogulSkillKeys.OVERRIDE, -1);
	}

	@Override
	public boolean hasPreview() {
		return false;   // 49-550차(사용자 사진: 키캡 F 3 4 R이 또 서버 스킬 카드 위에): 키캡 HUD는 아예 뺐다 - 미리보기도 없음
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
		if (true) {
			return;   // 49-550차: 키캡 HUD 안 그림(서버 스킬 카드, 노바 던전 UI가 키를 보여 줌)
		}
		if (client == null) {
			return;
		}
		boolean preview = isPreview();
		if (!showHud.get()) {
			return;   // 49-535차: 미리보기(설정 화면, HUD 편집기)에서도 안 그림
		}
		if (!preview && !NeogulSkillKeys.skillMode()) {
			return;
		}
		int[] keys = new int[4];
		for (int i = 0; i < 4; i++) {
			keys[i] = preview ? new int[]{82, 70, 67, 86}[i] : NeogulSkillKeys.keyOf(i + 1);
		}
		int w = CAP * 4 + GAP * 3 + 8;
		int h = CAP + 14;
		int sw = client.getWindow().getGuiScaledWidth();
		int sh = client.getWindow().getGuiScaledHeight();
		int x = isPreviewBoxed() ? previewCenterX() - w / 2 : position.get().resolveX(sw, w);
		int y = isPreviewBoxed() ? previewCenterY() - h / 2 : position.get().resolveY(sh, h);
		drawHudBox(ctx, x, y, w, h);
		long now = System.currentTimeMillis();
		int acc = LunaDraw.ACCENT;
		for (int i = 0; i < 4; i++) {
			int cx = x + 4 + i * (CAP + GAP);
			int cy = y + 3;
			long since = now - NeogulSkillKeys.castAt(i + 1);
			float flash = !preview && since >= 0 && since < 350 ? 1f - since / 350f : 0f;
			int press = flash > 0.5f ? 1 : 0;
			// 키캡: 아래 턱 + 윗면
			LunaDraw.roundRect(ctx, cx, cy + 2, CAP, CAP - 2, 4, 0xC0000000);
			int face = LunaDraw.lerpColor(0xFF2B3038, LunaDraw.withAlpha(acc, 0xFF), 0.15f + 0.6f * flash);
			LunaDraw.roundRect(ctx, cx, cy + press, CAP, CAP - 3, 4, face);
			LunaDraw.roundRect(ctx, cx + 1, cy + press + 1, CAP - 2, 1, 1, 0x30FFFFFF);
			String name = keys[i] < 0 ? "-" : LunaCompat.keySymName(keys[i]);
			if (LunaDraw.width(client.font, name) > CAP - 4) {
				name = name.substring(0, Math.min(2, name.length()));
			}
			LunaDraw.textCentered(ctx, client.font, name, cx + CAP / 2, cy + press + (CAP - 3 - 8) / 2 + 1, 0xFFFFFFFF);
			// 스킬 이름(작게)
			String label = NAMES[i];
			int lw = LunaDraw.width(client.font, label);
			LunaCompat.guiPush(ctx);
			try {
				LunaCompat.guiTranslate(ctx, cx + CAP / 2f - lw * 0.35f, cy + CAP + 1);
				LunaCompat.guiScale(ctx, 0.7f, 0.7f);
				LunaDraw.text(ctx, client.font, label, 0, 0, flash > 0 ? 0xFFFFFFFF : 0xFFB8BEC8);
			} finally {
				LunaCompat.guiPop(ctx);
			}
		}
	}
}
