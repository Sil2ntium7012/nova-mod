package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulData;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 49-823차(사용자: "광물 가득참 알림도 새로 만들어서 광물창고 중에 다 찰 것 같은 게 90% 넘기면 알림 줘"): <b>광물 창고 가득참 알림</b>.
 * 광물 획득({@link NeogulMineModule})이 기억한 창고 개수와 한도를 1초마다 보고, 어떤 광물이 기준(기본 90%)을 넘으면 소리와
 * 화면 가운데 글씨로 알려 준다. 한 번 알린 광물은 기준보다 5% 아래로 내려갈 때까지(꺼내거나 팔 때까지) 다시 알리지 않는다.
 */
public class NeogulMineFullModule extends Module {

	private static final long SHOW_MS = 5000L;

	private final IntSetting percent = register(new IntSetting(
			"percent", "알림 기준", "창고 한도에서 이 비율(%)을 넘으면 알려 줍니다.", 90, 50, 100, 1));
	private final BooleanSetting sound = register(new BooleanSetting(
			"sound", "알림음", "알릴 때 소리를 냅니다.", true));
	private final BooleanSetting onlyMine = register(new BooleanSetting(
			"only_mine", "광산에서만", "광산에 있을 때만 알립니다. 끄면 너굴마을 어디서든 알립니다.", false));

	private final Set<String> alerted = new HashSet<>();
	private final List<String> lines = new ArrayList<>();
	private volatile long shownAt;
	private int tick;

	public NeogulMineFullModule() {
		super("neogul_mine_full", "광물 창고 가득참 알림", ModuleCategory.SERVER, "광물 창고의 어떤 광물이 한도의 90%를 넘으면 소리와 글씨로 알림");
		serverGroup("너굴마을");
		newFeature("49-823");
		defaultEnabled(true);
	}

	@Override
	public void onTick() {
		if (++tick % 20 != 0 || client == null || client.player == null || !NeogulData.onNeogul(client)) {
			return;
		}
		if (onlyMine.get() && !"mine".equals(kr.lunaslight.mod.util.NeogulDungeonHud.location)) {
			return;
		}
		List<Object[]> items = NeogulMineModule.storage();
		if (items == null) {
			return;
		}
		int th = percent.get();
		List<String> now = new ArrayList<>();
		for (Object[] it : items) {
			int n = (Integer) it[2], max = (Integer) it[3];
			if (max <= 0) {
				continue;
			}
			String name = String.valueOf(it[1]).replaceAll("\\[[^\\]]*\\]", "").trim();
			int pct = (int) Math.floor(n * 100.0 / max);
			if (pct >= th) {
				if (alerted.add(name)) {
					now.add(name + " " + pct + "%");
				}
			} else if (pct < th - 5) {
				alerted.remove(name);
			}
		}
		if (now.isEmpty()) {
			return;
		}
		synchronized (lines) {
			lines.clear();
			lines.addAll(now);
		}
		shownAt = System.currentTimeMillis();
		if (sound.get()) {
			LunaCompat.playUiSound(client, "BLOCK_NOTE_BLOCK_PLING", 1.2f);
			LunaCompat.playUiSound(client, "BLOCK_NOTE_BLOCK_PLING", 1.6f);
		}
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tick) {
		long now = System.currentTimeMillis();
		boolean preview = isPreview();
		if (!preview && (shownAt == 0 || now - shownAt > SHOW_MS)) {
			return;
		}
		long age = preview ? 1000 : now - shownAt;
		float a = age < 200 ? age / 200f : age > SHOW_MS - 700 ? Math.max(0f, (SHOW_MS - age) / 700f) : 1f;
		if (a <= 0.02f) {
			return;
		}
		String detail;
		synchronized (lines) {
			detail = preview || lines.isEmpty() ? "돌 93%, 철 주괴 91%" : String.join(", ", lines);
		}
		int alpha = Math.round(255 * a) << 24;
		int sw = client.getWindow().getGuiScaledWidth();
		int sh = client.getWindow().getGuiScaledHeight();
		String l1 = "광물 창고가 거의 찼습니다";
		int w1 = LunaCompat.getTextWidth(client.font, l1), w2 = LunaCompat.getTextWidth(client.font, detail);
		int cy = sh / 2 - 60;
		LunaCompat.drawHudText(ctx, client.font, l1, sw / 2 - w1 / 2, cy, alpha | 0xFF6B5A);
		LunaCompat.drawHudText(ctx, client.font, detail, sw / 2 - w2 / 2, cy + 12, alpha | 0xFFFFFF);
	}
}
