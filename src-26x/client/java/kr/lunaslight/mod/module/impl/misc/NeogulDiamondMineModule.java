package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.HudPosition;
import kr.lunaslight.mod.module.setting.PositionSetting;
import kr.lunaslight.mod.util.NeogulData;
import kr.lunaslight.mod.util.NeogulDiamondMine;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 49-824차(사용자: "다이아 광산 체크기 - 광산을 간 후로 몇 개를 캤고 몇 분이 흘렀고 여태까지 몇 번 갔는지"): <b>다이아 광산 체크</b> HUD.
 * <pre>
 *  다이아 광산
 *  캔 광물 38개  ·  0:07
 *  지금까지 47번 방문
 * </pre>
 * 방문 횟수는 채팅 줄로 세고, 지난 기록(logs)에서도 한 번 합산한다({@link NeogulDiamondMine}).
 */
public class NeogulDiamondMineModule extends Module {

	private final PositionSetting position = register(new PositionSetting(
			"position", "위치", "표시 위치입니다.", HudPosition.of(HudPosition.Anchor.TOP_LEFT, 1, 130)));
	private final BooleanSetting always = register(new BooleanSetting(
			"always2", "밖에서도 표시", "다이아 광산 밖에서도 마지막 방문 결과와 방문 횟수를 보여 줍니다. 끄면 광산 안에서만 보입니다.", true));

	private final BooleanSetting showHud = register(new BooleanSetting(
			"hud_on", "화면에 표시", "다이아 광산 정보를 화면에 보여 줍니다. 꺼 두어도 방문 횟수는 계속 셉니다. 기본은 꺼져 있습니다.", false));

	private boolean scanStarted;

	public NeogulDiamondMineModule() {
		super("neogul_diamond_mine", "다이아 광산 체크", ModuleCategory.SERVER, "다이아 광산에 들어간 뒤 캔 개수, 흐른 시간, 지금까지 간 횟수 (지난 채팅 기록까지 합산)");
		serverGroup("너굴마을");
		newFeature("49-824");
		defaultEnabled(true);
		enableHudStyle();
		kr.lunaslight.mod.util.ChatState.addLoggedListener(line -> {
			try {
				if (isEnabled()) {
					NeogulDiamondMine.onChat(line);
				}
			} catch (Throwable t) {
				kr.lunaslight.mod.util.LunaCompat.warnOnce("diaMine:chat", t);
			}
		});
	}

	@Override
	public void onTick() {
		if (client == null || client.player == null) {
			NeogulDiamondMine.finish();   // 접속이 끊김
			return;
		}
		if (!scanStarted && NeogulData.onNeogul(client)) {
			scanStarted = true;
			NeogulDiamondMine.scanOnce();
		}
	}

	private static String clock(long sec) {
		return String.format(Locale.ROOT, "%d:%02d", sec / 60, sec % 60);
	}

	private List<String> lines(boolean sample) {
		List<String> out = new ArrayList<>();
		long total = sample ? 47 : NeogulDiamondMine.total();
		String tail = NeogulDiamondMine.scanning() && !sample ? " §7(지난 기록 세는 중)" : "";
		if (sample || NeogulDiamondMine.inside()) {
			long mined = sample ? 38 : NeogulDiamondMine.minedNow();
			long sec = sample ? 7 : NeogulDiamondMine.secondsNow();
			out.add("§b다이아 광산");
			out.add("§f캔 광물 §e" + String.format(Locale.ROOT, "%,d", mined) + "§f개  §7·  §f" + clock(sec) + " 경과");
			out.add("§7지금까지 §f" + String.format(Locale.ROOT, "%,d", total) + "§7번 방문" + tail);
			return out;
		}
		if (!always.get()) {
			return null;
		}
		long lm = NeogulDiamondMine.lastMined(), ls = NeogulDiamondMine.lastSeconds();
		out.add("§b다이아 광산");
		if (ls > 0 || lm > 0) {
			out.add("§7지난 방문  §f" + String.format(Locale.ROOT, "%,d", lm) + "§7개  ·  " + clock(ls));
		}
		out.add("§7지금까지 §f" + String.format(Locale.ROOT, "%,d", total) + "§7번 방문" + tail);
		return out;
	}

	@Override
	public boolean hasPreview() {
		return true;
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tick) {
		boolean sample = isPreview();
		if (!sample && !showHud.get()) {
			return;
		}
		if (!sample && (client.player == null || !NeogulData.onNeogul(client))) {
			return;
		}
		List<String> ls = lines(sample);
		if (ls == null) {
			return;
		}
		int w = hudLinesWidth(ls), h = hudLinesHeight(ls);
		int x = position.get().resolveX(client.getWindow().getGuiScaledWidth(), w);
		int y = position.get().resolveY(client.getWindow().getGuiScaledHeight(), h);
		drawHudLines(ctx, ls, x, y, 0xFFFFFFFF);
	}

	@Override
	public boolean hasNewFeaturePreview() {
		return true;
	}

	@Override
	public void drawNewFeaturePreview(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
		List<String> ls = lines(true);
		int lw = hudLinesWidth(ls), lh = hudLinesHeight(ls);
		drawHudLines(ctx, ls, x + (w - lw) / 2, y + (h - lh) / 2, 0xFFFFFFFF);
	}
}
