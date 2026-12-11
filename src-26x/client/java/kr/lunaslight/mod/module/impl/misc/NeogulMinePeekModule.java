package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.gui.LunaDraw;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.HudPosition;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.module.setting.PositionSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulData;
import kr.lunaslight.mod.util.NeogulDungeonHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * 49-613차(사용자: "광물창고 광물 미리보기 띄우는 기능 만들어 줘"): <b>광물 창고 미리보기</b> - 광물 창고(/광물창고)에 든 광물을 아이콘 격자로 화면에.
 * 개수는 광물 획득({@link NeogulMineModule})이 기억한 것(창고를 열면 맞춰지고, 캘 때마다 늘어남, 꺼낸 것도 반영). 꽉 찬 광물은 개수를 빨갛게.
 */
public class NeogulMinePeekModule extends Module {

	private final PositionSetting position = register(new PositionSetting(
			"position", "위치", "표시 위치입니다.", HudPosition.of(HudPosition.Anchor.TOP_LEFT, 1, 64)));
	private final BooleanSetting onlyMine = register(new BooleanSetting(
			"only_mine", "광산에서만", "광산에 있을 때만 보여 줍니다.", true));
	/** 49-623차(사용자: "광물 창고 좀 더 예쁘게나 배경 없이 리스트 형식으로 안 되나?"): 목록(기본) / 격자. */
	public enum Style {
		LIST("목록"), GRID("격자");

		private final String label;

		Style(String label) {
			this.label = label;
		}

		@Override
		public String toString() {
			return label;
		}
	}

	private final kr.lunaslight.mod.module.setting.EnumSetting<Style> style = register(new kr.lunaslight.mod.module.setting.EnumSetting<>(
			"style", "모양", "목록은 아이콘, 이름, 개수를 한 줄씩, 격자는 아이콘 칸으로 보여 줍니다.", Style.LIST, Style.class));
	private final BooleanSetting background = register(new BooleanSetting(
			"background", "배경", "목록 뒤에 어두운 판을 깝니다. 끄면 글자만 떠 있습니다.", false));
	private final IntSetting columns = register(new IntSetting(
			"columns", "한 줄 칸 수", "한 줄에 놓을 광물 수입니다.", 5, 3, 9, 1));
	/** 49-823차(사용자: "광창은 이름 빼고 그림만 일단 하는 걸 기본으로, 따로 띄울 수 있게"): 목록 모양에서 이름 글자. */
	private final BooleanSetting showNames = register(new BooleanSetting(
			"show_names2", "이름 표시", "목록에서 광물 이름을 보여 줍니다. 끄면 그림과 개수만 나옵니다.", true));
	/** 49-823차(사용자: "오팔 아쿠아마린 같은 보석 끌 수 있게, 기본 비활"): 보석 줄. */
	private final BooleanSetting showGems = register(new BooleanSetting(
			"show_gems", "보석 표시", "오팔 조각, 아쿠아마린, 루비 수정, 페리도트, 사파이어 줄을 보여 줍니다. 끄면 목록에서 빠집니다.", true));   // 49-824차(사용자: "기본이 활성화여야지")

	public NeogulMinePeekModule() {
		super("neogul_mine_peek", "광물 창고 미리보기", ModuleCategory.SERVER, "광물 창고에 든 광물과 개수를 화면에 (광물 획득이 기억한 개수)");
		serverGroup("너굴마을");
		newFeature("49-613");
	}

	private static final int CELL = 18;


	/** 49-614차(사용자: "차면 찰수록 초록에서 빨강으로 그라데이션"): 한도 대비 초록 → 노랑 → 빨강. 한도를 모르면 흰색. */
	private static int fillColor(int n, int max) {
		if (max <= 0) {
			return 0xFFFFFFFF;
		}
		float t = Math.max(0f, Math.min(1f, n / (float) max));
		// 49-825차(사용자: "적을수록 하양, 다 차갈수록 빨강"): 하양 → 빨강(칸마다 자기 한도 기준, 95%에서 완전 빨강)
		int a = 0xFFFFFF, b = 0xFF4A4A;
		float k = Math.min(1f, t / 0.95f);
		int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * k);
		int gg = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * k);
		int bb = Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
		return 0xFF000000 | (r << 16) | (gg << 8) | bb;
	}

	private static String compact(int n) {
		if (n < 1000) {
			return Integer.toString(n);
		}
		if (n < 10_000) {
			String s = String.format("%.1f", n / 1000f);
			return (s.endsWith(".0") ? s.substring(0, s.length() - 2) : s) + "k";
		}
		if (n < 1_000_000) {
			return (n / 1000) + "k";
		}
		return String.format("%.1fm", n / 1_000_000f);
	}

	private static ItemStack ng(String key, net.minecraft.world.item.Item fb) {
		try {
			ItemStack st = NeogulData.icon(NeogulData.get(key), 1);
			if (st != null && !st.isEmpty()) {
				return st;
			}
		} catch (Throwable ignored) {
		}
		return new ItemStack(fb);
	}

	private static List<Object[]> sample() {
		List<Object[]> l = new ArrayList<>();
		long t = System.currentTimeMillis();
		l.add(new Object[]{new ItemStack(Items.STONE), "돌", 1452, 200000, new long[]{3, t}, NeogulMineAnalysisModule.sampleLine()});
		l.add(new Object[]{new ItemStack(Items.COAL), "석탄", 2209, 20000, null, NeogulMineAnalysisModule.sampleLine()});
		l.add(new Object[]{new ItemStack(Items.IRON_INGOT), "철 주괴", 7071, 12000, null, NeogulMineAnalysisModule.sampleLine()});
		l.add(new Object[]{new ItemStack(Items.COPPER_INGOT), "구리 주괴", 4300, 4752, new long[]{28, t}, NeogulMineAnalysisModule.sampleLine()});
		l.add(new Object[]{new ItemStack(Items.GOLD_INGOT), "금 주괴", 1463, 5000, null, NeogulMineAnalysisModule.sampleLine()});
		l.add(new Object[]{new ItemStack(Items.LAPIS_LAZULI), "청금석", 5197, 80000, null, NeogulMineAnalysisModule.sampleLine()});
		l.add(new Object[]{new ItemStack(Items.DIAMOND), "다이아몬드", 899, 2000, null, NeogulMineAnalysisModule.sampleLine()});
		l.add(new Object[]{ng("cook_coal", Items.CHARCOAL), "요리용 석탄", 293, -1, null, null});
		l.add(new Object[]{ng("ruby", Items.REDSTONE), "루비 수정", 14, -1, null, null});
		return l;
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tick) {
		List<Object[]> items;
		if (isPreview()) {
			items = sample();
		} else {
			if (client.player == null || !NeogulData.onNeogul(client)) {
				return;
			}
			if (onlyMine.get() && !"mine".equals(NeogulDungeonHud.location)) {
				return;
			}
			// 49-793차(사용자 사진: 누적 개수가 뜸 - "이 수치를 누적하라는 게 아니라 옆에 % 계산할 때만 말한 건데"):
			// 개수는 지금 광물 창고에 든 개수 그대로. 여태 얻은 적이 있는 종류(7일 안)는 창고에 없어도 0개로 줄을 남기고, 확률만 누적으로 셈한다.
			items = NeogulMineModule.storage();
			if (items != null) {
				List<Object[]> all = new java.util.ArrayList<>(items);
				for (Object[] t : NeogulMineModule.totals()) {
					boolean has = false;
					for (Object[] it : items) {
						if (shortName(String.valueOf(it[1])).equals(shortName(String.valueOf(t[1])))) {   // 49-818차: 머리표("[재료] ")만 다른 이름은 같은 광물
							has = true;
							break;
						}
					}
					// 49-803차(사용자 사진: "사암 0" 줄 - "광창에 사암이 왜 쌓이냐"): 사암은 캐는 블록이지 광물 창고에 들어가는 것이 아니다
					// 49-826차(사용자: "일반 원석들은 없으면 안 뜨게"): 구리/철/금 원석 같은 원석은 창고에 없으면 0개 줄도 만들지 않는다
					String tn = shortName(String.valueOf(t[1]));
					if (!has && !"사암".equals(tn) && !tn.endsWith("원석")) {
						all.add(new Object[]{t[0], t[1], 0, -1});
					}
				}
				items = all;
			}
			items = arrange(items);
			totalsMode = false;
			if (items == null) {
				// 49-615차(사용자: "광물 창고 미리보기도 광창 한 번 열어 보라 해야 해"): 아직 창고를 안 열어 개수를 모름 - 판 자리에 안내
				drawHint(ctx);
				return;
			}
			if (items.isEmpty()) {
				return;
			}
		}
		int sw = client.getWindow().getGuiScaledWidth(), sh = client.getWindow().getGuiScaledHeight();
		if (style.get() == Style.LIST) {
			int[] wh = listSize(items);
			int lx = position.get().resolveX(sw, wh[0]);
			int ly = position.get().resolveY(sh, wh[1]);
			drawList(ctx, lx, ly, wh[0], wh[1], items, background.get(), hudOnRight(lx, wh[0]));
			return;
		}
		int cols = Math.max(1, Math.min(columns.get(), items.size()));
		int rows = (items.size() + cols - 1) / cols;
		int w = cols * CELL + 8, h = 15 + rows * CELL + 4;
		int x = position.get().resolveX(sw, w);
		int y = position.get().resolveY(sh, h);
		draw(ctx, x, y, w, h, cols, items);
	}

	@Override
	public void onTick() {
		NeogulMineModule.readForPeek();
	}

	private static final int ROW = 12, TITLE = 12;
	/** 49-783차: 지금 누적 목록을 그리는 중인지(제목 "얻은 광물", 창고 다시 열기 안내 없음). */
	private boolean totalsMode;

	private boolean staleShown() {
		return !totalsMode && NeogulMineModule.stale();
	}

	private String titleText() {
		// 49-815차: 창고를 직접 읽은 지 오래됐으면 알린다(그 사이 개수는 알림 줄로 센 값이라 실제와 다를 수 있다)
		String note = NeogulMineModule.syncNote();
		return totalsMode ? "얻은 광물" : note.isEmpty() ? "광물 창고" : "광물 창고 · " + note;
	}

	/** 이 줄의 최근 "+n"(미리보기 예시는 5번째 칸). */
	private static long[] gainOf(Object[] it) {
		return it.length > 4 && it[4] instanceof long[] ga ? ga : NeogulMineModule.recentGain((String) it[1]);
	}

	private static final String[] GEM_WORDS = {"오팔", "아쿠아마린", "루비", "페리도트", "사파이어"};

	private static boolean isGem(String name) {
		String n = shortName(name);
		for (String g : GEM_WORDS) {
			if (n.contains(g)) {
				return true;
			}
		}
		return false;
	}

	/** 정렬 순서: 보통 광물 → 에메랄드 → 다이아몬드 → 보석 → 요리용 석탄(49-823차: 보석은 에메랄드 아래, 에메랄드가 다이아몬드 위). 같은 순서끼리는 그대로. */
	private static int orderOf(String name) {
		String n = shortName(name);
		if (n.contains("에메랄드")) {
			return 1;
		}
		if (n.contains("다이아몬드")) {
			return 2;
		}
		if (isGem(n)) {
			return 3;
		}
		if (n.contains("요리용 석탄")) {
			return 4;
		}
		return 0;
	}

	/** 보석 끄기(기본), 정렬. */
	private List<Object[]> arrange(List<Object[]> in) {
		List<Object[]> out = new ArrayList<>();
		for (Object[] it : in) {
			if (!showGems.get() && isGem(String.valueOf(it[1]))) {
				continue;
			}
			out.add(it);
		}
		out.sort(java.util.Comparator.comparingInt(it -> orderOf(String.valueOf(it[1]))));
		return out;
	}

	/** 49-823차: 이 줄에 덧붙일 광물 분석 글(미리보기 예시는 6번째 칸). 광물 분석이 꺼져 있으면 null. */
	private String extraOf(Object[] it) {
		if (!NeogulMineAnalysisModule.on()) {
			return null;
		}
		if (it.length > 5 && "돌".equals(it[1])) {
			return null;   // 49-824차: 돌은 분석 정보 없음(미리보기 예시도)
		}
		return it.length > 5 ? (String) it[5] : NeogulMineAnalysisModule.line((String) it[1], (Integer) it[2]);
	}

	private static final float SMALL = 0.85f;

	private int rowH(Object[] it) {
		return NeogulMineAnalysisModule.below() && extraOf(it) != null ? ROW + 12 : ROW;
	}

	private static String shortName(String n) {
		return n.replaceAll("\\[[^\\]]*\\]", "").trim();
	}

	/** 안내 줄(켜 둔 분석 항목 이름)이 필요한가: 아래 모양이고 값이 있는 줄이 있을 때만. */
	private String legendOf(List<Object[]> items) {
		if (!NeogulMineAnalysisModule.below()) {
			return null;
		}
		for (Object[] it : items) {
			if (extraOf(it) != null) {
				return NeogulMineAnalysisModule.legend();
			}
		}
		return null;
	}

	private int legendH(List<Object[]> items) {
		return legendOf(items) != null ? 8 : 0;
	}

	/** 이름 칸 폭(이름을 켰을 때만, 이름 + (+n)). */
	private int nameColW(List<Object[]> items) {
		if (!showNames.get()) {
			return 0;
		}
		int m = 0;
		for (Object[] it : items) {
			int w = LunaDraw.width(client.font, shortName((String) it[1]));
			long[] g = gainOf(it);
			if (g != null) {
				w += 3 + LunaDraw.width(client.font, "+" + g[0]);
			}
			m = Math.max(m, w);
		}
		return m;
	}

	private int countColW(List<Object[]> items) {
		int m = 0;
		for (Object[] it : items) {
			m = Math.max(m, LunaDraw.width(client.font, String.format("%,d", (Integer) it[2])));
		}
		return m;
	}

	private int sideColW(List<Object[]> items) {
		int m = 0;
		if (!NeogulMineAnalysisModule.below()) {
			for (Object[] it : items) {
				String e = extraOf(it);
				if (e != null) {
					m = Math.max(m, Math.round(partsW(e) * SMALL) + 8);
				}
			}
		}
		return m;
	}

	/** 목록 크기 {폭, 높이}: 아이콘 14 + (이름 칸) + 개수 칸 + (옆 분석 글). 아래 분석 글은 줄 높이만 늘린다. */
	private int[] listSize(List<Object[]> items) {
		boolean below = NeogulMineAnalysisModule.below();
		int nameW = nameColW(items), countW = countColW(items), sideW = sideColW(items), h = TITLE + legendH(items);
		int mN = 0, mC = 0, mG = 0, mK = 0;
		for (Object[] it : items) {
			mN = Math.max(mN, showNames.get() ? LunaDraw.width(client.font, shortName((String) it[1])) + 4 : 0);
			mC = Math.max(mC, LunaDraw.width(client.font, String.format("%,d", (Integer) it[2])));
			String coal0 = it.length > 5 ? (NeogulMineAnalysisModule.on() && !"돌".equals(it[1]) ? "3.2%" : null) : NeogulMineAnalysisModule.coal((String) it[1]);
			long[] g0 = gainOf(it);
			if (g0 != null) {
				mG = Math.max(mG, LunaDraw.width(client.font, "+" + g0[0]));
			}
			if (coal0 != null) {
				mK = Math.max(mK, LunaDraw.width(client.font, coal0));
			}
		}
		int rowMax = mN + mC + (mG > 0 ? 4 + mG : 0) + (mK > 0 ? 5 + mK : 0);
		int w = 14 + rowMax + (sideW > 0 ? sideW + 8 : 0);
		w = Math.max(w, 14 + LunaDraw.width(client.font, staleShown() ? "광물 창고 다시 열어 주십시오" : titleText()) - 14);
		String lg = legendOf(items);
		if (lg != null) {
			w = Math.max(w, 14 + Math.round(LunaDraw.width(client.font, lg) * SMALL));
		}
		for (Object[] it : items) {
			String e = extraOf(it);
			if (e != null && below) {
				w = Math.max(w, 14 + Math.round(LunaDraw.width(client.font, e) * SMALL));
			}
			h += rowH(it);
		}
		return new int[]{w, h};
	}

	/**
	 * 49-623차: 목록 모양 - 배경 없이(설정으로 판 깔기) 줄마다 [아이콘 0.75배] (이름) 개수(찰수록 초록 → 빨강) (옆 분석 글).
	 * 오른쪽에 두면 거울처럼. 49-823차: 이름은 설정(기본 꺼짐)이고 개수는 아이콘 바로 옆에 붙는다.
	 * 광물 분석 글은 기본으로 줄 아래 작은 회색 글씨(옆으로 고르면 개수 오른쪽).
	 */
	private void drawList(GuiGraphicsExtractor ctx, int x, int y, int w, int h, List<Object[]> items, boolean bg, boolean right) {
		if (bg) {
			drawHudPanel(ctx, x, y, w, h);
		}
		boolean below = NeogulMineAnalysisModule.below();
		boolean names = showNames.get();
		String title = titleText();
		int tw = LunaDraw.width(client.font, title);
		LunaCompat.drawHudText(ctx, client.font, title, right ? x + w - tw : x, y + 1, 0xFFFFD36A);
		if (staleShown()) {
			// 49-727차: 일부만 꺼낸 줄을 다 못 맞춤 - 창고를 다시 열면 맞춰진다
			String st = "다시 열어 주십시오";
			int sw0 = LunaDraw.width(client.font, st);
			LunaCompat.drawHudText(ctx, client.font, st, right ? x + w - tw - 5 - sw0 : x + tw + 5, y + 1, 0xFFFF9A9C);
		}
		int nameW = nameColW(items), countW = countColW(items), sideW = sideColW(items);
		String legend = legendOf(items);
		int ryStart = y + TITLE;
		if (legend != null) {
			LunaCompat.guiPush(ctx);
			try {
				int lw = Math.round(LunaDraw.width(client.font, legend) * SMALL);
				LunaCompat.guiTranslate(ctx, right ? x + w - lw : x, ryStart);
				LunaCompat.guiScale(ctx, SMALL, SMALL);
				LunaCompat.drawHudText(ctx, client.font, legend, 0, 0, 0xFF7C8594);
			} finally {
				LunaCompat.guiPop(ctx);
			}
			ryStart += 8;
		}
		long now = System.currentTimeMillis();
		int ry = ryStart;
		// 사용자: "광물 수 라인은 맞춰줘, 딱 붙이지 말고" - 이름/개수/(+n)/석탄%/Y 분석을 줄마다 같은 칸에 세운다(왼쪽 배치)
		int colNW = 0, colCW = 0, colGW = 0, colKW = 0;
		for (Object[] q : items) {
			colNW = Math.max(colNW, names ? LunaDraw.width(client.font, shortName((String) q[1])) : 0);
			colCW = Math.max(colCW, LunaDraw.width(client.font, String.format("%,d", (Integer) q[2])));
			long[] qg = gainOf(q);
			if (qg != null) {
				colGW = Math.max(colGW, LunaDraw.width(client.font, "+" + qg[0]));
			}
			String qk = q.length > 5 ? (NeogulMineAnalysisModule.on() && !"돌".equals(q[1]) ? "3.2%" : null) : NeogulMineAnalysisModule.coal((String) q[1]);
			if (qk != null) {
				colKW = Math.max(colKW, LunaDraw.width(client.font, qk));
			}
		}
		for (int i = 0; i < items.size(); i++) {
			Object[] it = items.get(i);
			int ix = right ? x + w - 12 : x;
			LunaCompat.guiPush(ctx);
			try {
				LunaCompat.guiTranslate(ctx, ix, ry);
				LunaCompat.guiScale(ctx, 0.75f, 0.75f);
				ctx.item((ItemStack) it[0], 0, 0);
			} finally {
				LunaCompat.guiPop(ctx);
			}
			int ty = ry + 2;
			int off = 14;   // 아이콘에서 안쪽으로 뗀 거리
			String name = shortName((String) it[1]);
			int nw = names ? LunaDraw.width(client.font, name) : 0;
			int nameX = right ? x + w - off - nw : x + off;
			if (names) {
				LunaCompat.drawHudText(ctx, client.font, name, nameX, ty, 0xFFF2F4F7);
			}
			int n = (Integer) it[2], max = (Integer) it[3];
			String c = String.format("%,d", n);
			int cw = LunaDraw.width(client.font, c);
			// 개수는 이름(없으면 아이콘) 바로 뒤에 붙인다
			int cx0 = names ? (right ? nameX - 3 - cw : x + off + colNW + 4) : (right ? x + w - off - cw : x + off);
			LunaCompat.drawHudText(ctx, client.font, c, cx0, ty, fillColor(n, max));
			long[] g = gainOf(it);
			if (g != null) {
				long age = now - g[1];
				float a = it.length > 4 ? 1f : age < 1700 ? 1f : Math.max(0f, (2500 - age) / 800f);
				String plus = "+" + g[0];
				int pw = LunaDraw.width(client.font, plus);
				int px = right ? cx0 - 3 - pw : cx0 + colCW + 4;
				float base = LunaDraw.alpha();
				LunaDraw.setAlpha(base * a);
				try {
					LunaCompat.drawHudText(ctx, client.font, plus, px, ty, 0xFF7EE08A);
				} finally {
					LunaDraw.setAlpha(base);
				}
			}
			// 49-824차(사용자: "요리용 석탄은 광물 옆으로 옛날처럼"): 개수(+n) 오른쪽에 노란 글씨로
			String coal = it.length > 5 ? (NeogulMineAnalysisModule.on() && !"돌".equals(it[1]) ? "3.2%" : null) : NeogulMineAnalysisModule.coal((String) it[1]);
			if (coal != null) {
				int gw = g != null ? 3 + LunaDraw.width(client.font, "+" + g[0]) : 0;
				String ct = coal;
				int cwid = LunaDraw.width(client.font, ct);
				int kx = right ? cx0 - gw - 4 - cwid : cx0 + colCW + (colGW > 0 ? 4 + colGW : 0) + 5;
				LunaCompat.drawHudText(ctx, client.font, ct, kx, ty, 0xFFE6D8A0);   // 파스텔 노랑
			}
			String e = extraOf(it);
			if (e != null) {
				if (below) {
					LunaCompat.guiPush(ctx);
					try {
						int ew = Math.round(LunaDraw.width(client.font, e) * SMALL);
						LunaCompat.guiTranslate(ctx, right ? x + w - off - ew : x + off, ry + ROW);
						LunaCompat.guiScale(ctx, SMALL, SMALL);
						drawParts(ctx, e);
					} finally {
						LunaCompat.guiPop(ctx);
					}
				} else {
					// 49-826차(사용자: "광물 옆에만"): 개수(+n), 석탄 % 바로 뒤에 이름표 색 분석을 작게 붙인다
					int gw2 = g != null ? 3 + LunaDraw.width(client.font, "+" + g[0]) : 0;
					int cw2 = coal != null ? 4 + LunaDraw.width(client.font, coal) : 0;
					int ew = Math.round(partsW(e) * SMALL);
					int sx = right ? cx0 - gw2 - cw2 - 6 - ew : cx0 + colCW + (colGW > 0 ? 4 + colGW : 0) + (colKW > 0 ? 5 + colKW : 0) + 7;
					LunaCompat.guiPush(ctx);
					try {
						LunaCompat.guiTranslate(ctx, sx, ty + 1);
						LunaCompat.guiScale(ctx, SMALL, SMALL);
						drawParts(ctx, e);
					} finally {
						LunaCompat.guiPop(ctx);
					}
				}
			}
			ry += rowH(it);
		}
	}

	/** 광물 아래 분석 줄: "높이 9~29   평균 5.7개   판매 4.7만원" - 이름표마다 파스텔 색, 값은 연한 흰색. */
	private void drawParts(GuiGraphicsExtractor ctx, String e) {
		int x = 0;
		for (String part : e.split("   ")) {
			int sp = part.indexOf(' ');
			String label = sp < 0 ? part : part.substring(0, sp), val = sp < 0 ? "" : part.substring(sp + 1);
			int lc = label.equals("Y") ? 0xFF9CC4DC : label.equals("평균") ? 0xFFA9D2A4 : 0xFFE0C58E;
			LunaCompat.drawHudText(ctx, client.font, label, x, 0, lc);
			x += LunaCompat.getTextWidth(client.font, label) + 1;
			LunaCompat.drawHudText(ctx, client.font, val, x, 0, 0xFFD9DEE5);
			x += LunaCompat.getTextWidth(client.font, val) + 3;
		}
	}

	/** drawParts 가 그릴 폭(작게 줄이기 전). */
	private int partsW(String e) {
		int x = 0;
		for (String part : e.split("   ")) {
			int sp = part.indexOf(' ');
			String label = sp < 0 ? part : part.substring(0, sp), val = sp < 0 ? "" : part.substring(sp + 1);
			x += LunaCompat.getTextWidth(client.font, label) + 1 + LunaCompat.getTextWidth(client.font, val) + 3;
		}
		return Math.max(0, x - 3);
	}

	private void drawHint(GuiGraphicsExtractor ctx) {
		int sw = client.getWindow().getGuiScaledWidth(), sh = client.getWindow().getGuiScaledHeight();
		String l1 = "광물 창고";
		String l2 = "/광물창고 를 한 번 열어 주십시오";
		int w = Math.max(LunaDraw.width(client.font, l1), LunaDraw.width(client.font, l2)) + 10, h = 26;
		int x = position.get().resolveX(sw, w);
		int y = position.get().resolveY(sh, h);
		drawHudPanel(ctx, x, y, w, h);
		LunaCompat.drawHudText(ctx, client.font, l1, x + 5, y + 4, 0xFFFFD36A);
		LunaCompat.drawHudText(ctx, client.font, l2, x + 5, y + 15, 0xFFE6E8EC);
	}

	private void draw(GuiGraphicsExtractor ctx, int x, int y, int w, int h, int cols, List<Object[]> items) {
		drawHudPanel(ctx, x, y, w, h);
		LunaCompat.drawHudText(ctx, client.font, "광물 창고", x + 5, y + 4, 0xFFFFD36A);
		for (int i = 0; i < items.size(); i++) {
			Object[] it = items.get(i);
			int cx = x + 4 + (i % cols) * CELL, cy = y + 15 + (i / cols) * CELL;
			LunaDraw.roundRect(ctx, cx, cy, CELL - 1, CELL - 1, 2, 0x22FFFFFF);
			ctx.item((ItemStack) it[0], cx, cy);
			int n = (Integer) it[2], max = (Integer) it[3];
			String c = compact(n);
			LunaCompat.guiPush(ctx);
			try {
				LunaCompat.guiTranslate(ctx, cx + CELL - 1, cy + CELL - 6);
				LunaCompat.guiScale(ctx, 0.75f, 0.75f);
				LunaCompat.drawHudText(ctx, client.font, c, -LunaDraw.width(client.font, c), 0, fillColor(n, max));
			} finally {
				LunaCompat.guiPop(ctx);
			}
			// 49-614차(사용자: "광창에 추가될 때마다 광물 옆에 +n"): 칸 안 오른쪽 위에 초록 +n, 0.8초 떠 있다가 위로 올라가며 사라짐
			long[] g = it.length > 4 && it[4] instanceof long[] ga ? ga : NeogulMineModule.recentGain((String) it[1]);
			if (g != null) {
				long age = System.currentTimeMillis() - g[1];
				float a = age < 1700 ? 1f : Math.max(0f, (2500 - age) / 800f);
				if (it.length > 4) {
					a = 1f;
				}
				int lift = age < 1700 || it.length > 4 ? 0 : Math.round((age - 1700) / 160f);
				String plus = "+" + g[0];
				float base = LunaDraw.alpha();
				LunaDraw.setAlpha(base * a);
				LunaCompat.guiPush(ctx);
				try {
					LunaCompat.guiTranslate(ctx, cx + CELL - 1, cy + 1 - lift);   // 칸 안 오른쪽 위(옆 칸 숫자를 안 가리게)
					LunaCompat.guiScale(ctx, 0.75f, 0.75f);
					int pw = LunaDraw.width(client.font, plus);
					LunaDraw.roundRect(ctx, -pw - 2, -1, pw + 3, 10, 2, 0xC0102414);
					LunaCompat.drawHudText(ctx, client.font, plus, -pw, 0, 0xFF7EE08A);
				} finally {
					LunaCompat.guiPop(ctx);
					LunaDraw.setAlpha(base);
				}
			}
		}
	}

	@Override
	public boolean hasPreview() {
		return true;
	}

	@Override
	public boolean hasNewFeaturePreview() {
		return true;
	}

	@Override
	public String newFeatureScene() {
		return "stone";
	}

	@Override
	public void drawNewFeaturePreview(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
		List<Object[]> items = sample();
		if (style.get() == Style.LIST) {
			List<Object[]> few = items.subList(0, Math.min(6, items.size()));
			int[] wh = listSize(few);
			drawList(ctx, x + 8, y + 6, wh[0], wh[1], few, false, false);
			return;
		}
		int cols = 5;
		int rows = (items.size() + cols - 1) / cols;
		int pw = cols * CELL + 8, ph = 15 + rows * CELL + 4;
		draw(ctx, x + 6, y + 6, pw, ph, cols, items);
	}
}
