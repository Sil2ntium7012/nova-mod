package kr.lunaslight.mod.util;

import com.mojang.blaze3d.platform.InputConstants;
import kr.lunaslight.mod.gui.LunaDraw;
import kr.lunaslight.mod.gui.NeogulItemsScreen;
import kr.lunaslight.mod.mixin.ContainerScreenAccessorMixin;
import kr.lunaslight.mod.module.impl.misc.NeogulItemsModule;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * 49-391차 너굴 아이템 목록 → 49-394차(사용자: "카테고리가 이런 걸 말한 게 아냐, 저 화면 자체에서 나눠져 있어야 해. 위에서 고르는 게 아니라
 * 열고 닫기로 해서 서랍처럼 장비별, 작물들, 낚싯대나 도구, 광물 등 모두 제각각으로", "이 창(보기 창)에서도 옆에 JEI처럼"):
 * <b>서랍식 아이템 목록</b>. 인벤토리(아이템 창 전부)와 너굴 아이템 보기 창 오른쪽에 뜬다.
 * <ul>
 *   <li>묶음마다 서랍 머리(▶/▼ + 대표 아이템 + 이름 + 개수). 머리를 누르면 열리고 닫힌다. 처음엔 다 닫혀 있다.</li>
 *   <li>휠로 위아래. 맨 아래 검색 칸(한글 됨) - 검색 중엔 맞는 아이템이 있는 서랍만, 다 연 채로.</li>
 *   <li>아이템 좌클릭/R = 얻는 법, 우클릭/U = 쓰임새. 인벤토리 칸에 마우스를 올리고 R/U도 된다.</li>
 * </ul>
 */
public final class NeogulJei {
	private NeogulJei() {
	}

	private static final int SLOT = 18;
	private static final int TOP = 4;
	private static final int SEARCH_H = 14;

	private static String query = "";
	private static boolean focused;
	private static Screen owner;
	private static int scroll;   // 줄 단위
	private static final Set<String> OPEN = new HashSet<>();

	/** 서랍 하나. */
	private record Group(String id, String name, List<NeogulData.Entry> items) {
	}

	/** 화면 한 줄(18px): 서랍 머리 또는 아이템 줄. */
	private record Line(Group g, int row) {
		boolean header() {
			return row < 0;
		}
	}

	/** 이번 프레임의 자리. */
	private static int gx, cols, sy, sw, bottom, visLines;
	private static boolean shown;
	private static List<Line> lines = new ArrayList<>();
	private static List<Group> groups = new ArrayList<>();
	private static String groupsFor;

	public static void init() {
		try {
			ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
				if (!(screen instanceof AbstractContainerScreen<?>)) {
					return;
				}
				ScreenEvents.afterExtract(screen).register((s, g, mx, my, d) -> {
					if (drawnEarly) {
						drawnEarly = false;   // 49-399차: 툴팁 전에 이미 그렸다(ScreenJeiLayerMixin)
					} else {
						drawContainer(s, g, mx, my);
					}
				});
				ScreenMouseEvents.allowMouseClick(screen).register((s, e) -> !clickContainer(s, e.x(), e.y(), e.button()));
				ScreenMouseEvents.allowMouseScroll(screen).register((s, mx, my, ha, va) -> !(on() && scrollIn(mx * ck(), my * ck(), va)));
				ScreenKeyboardEvents.allowKeyPress(screen).register((s, e) -> !keyContainer(s, e.key()));
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulJei:init", t);
		}
	}

	public static boolean on() {
		return NeogulItemsModule.listOn() && NeogulData.onNeogul(Minecraft.getInstance());
	}

	// ==================== 서랍 묶기 ====================

	private static final String[][] GROUPS = {
		{"crop", "작물"}, {"gather", "채집물"}, {"ember", "잉걸불"}, {"coin", "채집 코인"}, {"tool", "채집 도구"},
		{"rod", "낚싯대"}, {"fish", "물고기"}, {"gem", "광물"}, {"dungeon", "던전 전리품"}, {"mat", "요리 재료"},
		{"food", "요리"}, {"food_gold", "황금 요리"}, {"plate", "플레이팅"}, {"enhance", "강화 재료"}, {"ticket", "티켓"}, {"consume", "소모품"}, {"conv", "편의 도구"},
		{"set_elder", "엘더우드 장비"}, {"set_lotus", "블랙로터스 장비"}, {"set_nord", "노르드 장비"},
		{"set_burgonet", "버거넷 장비"}, {"set_oakhark", "오크하크 장비"}, {"gear", "장비"},
		{"cos_hat", "치장 모자"}, {"cos_back", "치장 등"}, {"cos_offhand", "치장 왼손"}, {"cos_wear", "치장 옷"}, {"etc", "기타"}};

	private static String groupOf(NeogulData.Entry e) {
		String k = e.key();
		String c = e.cat() == null ? "" : e.cat();
		if (k.startsWith("tool_")) {
			return "tool";
		}
		if (k.matches("rod\\d+")) {
			return "rod";
		}
		if (k.startsWith("coin_") || k.startsWith("fcoin")) {
			return "coin";
		}
		if (k.startsWith("ember_")) {
			return "ember";
		}
		for (String set : new String[]{"elder", "lotus", "nord", "burgonet", "oakhark"}) {
			if (k.startsWith(set + "_")) {
				return "set_" + set;
			}
		}
		// 49-431차: 위키 업데이트 - 플레이팅(주괴, 그릇)은 황금 요리보다 먼저 가른다(gold_ingot, gold_bowl)
		if ("food".equals(c) && (k.endsWith("_ingot") || k.endsWith("_bowl"))) {
			return "plate";
		}
		if (k.startsWith("gold_") && "food".equals(c)) {
			return "food_gold";
		}
		if (k.startsWith("ex_") || k.equals("sugar") || k.equals("flour") || k.equals("rice") || k.equals("bread")) {
			return "mat";
		}
		for (String[] g : GROUPS) {
			if (g[0].equals(c)) {
				return c;
			}
		}
		return "etc";
	}

	private static List<Group> groups() {
		if (query.equals(groupsFor)) {
			return groups;
		}
		groupsFor = query;
		String q = NeogulData.normalize(query).toLowerCase(Locale.ROOT);
		Map<String, List<NeogulData.Entry>> by = new LinkedHashMap<>();
		for (String[] g : GROUPS) {
			by.put(g[0], new ArrayList<>());
		}
		for (NeogulData.Entry e : NeogulData.listItems()) {
			if (!q.isEmpty() && !NeogulData.normalize(e.name()).toLowerCase(Locale.ROOT).contains(q)) {
				continue;
			}
			by.get(groupOf(e)).add(e);
		}
		List<Group> out = new ArrayList<>();
		for (String[] g : GROUPS) {
			List<NeogulData.Entry> l = by.get(g[0]);
			if (!l.isEmpty()) {
				out.add(new Group(g[0], g[1], l));
			}
		}
		groups = out;
		scroll = 0;
		return out;
	}

	private static boolean isOpen(Group g) {
		return !query.isEmpty() || OPEN.contains(g.id());
	}

	private static List<Line> buildLines() {
		List<Line> out = new ArrayList<>();
		for (Group g : groups()) {
			out.add(new Line(g, -1));
			if (isOpen(g)) {
				int rows = (g.items().size() + cols - 1) / cols;
				for (int r = 0; r < rows; r++) {
					out.add(new Line(g, r));
				}
			}
		}
		return out;
	}

	// ==================== 자리 ====================

	/** x0 = 목록이 시작할 수 있는 왼쪽 끝. 화면 오른쪽 끝에 붙는다. */
	private static boolean layout(int x0, int w, int h) {
		shown = false;
		int x1 = w - 4;
		cols = Math.min(9, (x1 - x0) / SLOT);
		if (cols < 3) {
			return false;
		}
		gx = x1 - cols * SLOT;
		sy = h - SEARCH_H - 6;
		bottom = sy - 4;
		visLines = (bottom - TOP) / SLOT;
		if (visLines < 2) {
			return false;
		}
		sw = cols * SLOT;
		lines = buildLines();
		scroll = Math.max(0, Math.min(Math.max(0, lines.size() - visLines), scroll));
		shown = true;
		return true;
	}

	/** 마우스 아래 줄(없으면 null). */
	private static Line lineAt(double mx, double my) {
		if (!shown || mx < gx || mx >= gx + sw || my < TOP) {
			return null;
		}
		int i = (int) ((my - TOP) / SLOT);
		if (i >= visLines || scroll + i >= lines.size()) {
			return null;
		}
		return lines.get(scroll + i);
	}

	/** 마우스 아래 목록 아이템(없으면 null). 보기 창의 R/U도 쓴다. */
	/** 49-517차: 지난 프레임에 그린 목록의 왼쪽 끝(안 그렸으면 -1) - 창고 판이 목록과 겹치지 않게. */
	public static int listLeft() {
		return shown ? gx : -1;
	}

	public static NeogulData.Entry itemAt(double mx, double my) {
		Line l = lineAt(mx, my);
		if (l == null || l.header()) {
			return null;
		}
		int c = (int) ((mx - gx) / SLOT);
		int i = l.row() * cols + c;
		return c < cols && i < l.g().items().size() ? l.g().items().get(i) : null;
	}

	// ==================== 그리기 ====================

	/** 목록을 그린다(x0 = 쓸 수 있는 왼쪽 끝). 화면에 들어갈 자리가 없으면 false. */
	public static boolean drawIn(GuiGraphicsExtractor g, int mx, int my, int x0, int w, int h) {
		try {
			if (!layout(x0, w, h)) {
				return false;
			}
			Font font = Minecraft.getInstance().font;
			NeogulData.Entry hover = null;
			for (int i = 0; i < visLines && scroll + i < lines.size(); i++) {
				Line l = lines.get(scroll + i);
				int y = TOP + i * SLOT;
				if (l.header()) {
					// 49-443차(사용자: "카테고리도 막 검정 배경 만들어가면서 하지 말고 깔끔하게"): 띠 배경 없이 글자 줄만 -
					// 왼쪽 삼각형(닫힘 ▶ / 열림 ▼) + 이름 + 오른쪽 개수, 아래 얇은 선(열리면 강조색). 마우스를 올리면 옅은 하이라이트만.
					boolean h2 = LunaDraw.in(mx, my, gx, y, sw, SLOT - 1);
					boolean open = isOpen(l.g());
					int accent = LunaDraw.ACCENT | 0xFF000000;
					if (h2) {
						LunaDraw.roundRect(g, gx, y + 1, sw, SLOT - 2, 3, 0x18FFFFFF);
					}
					int tc = open ? accent : (h2 ? 0xFFFFFFFF : 0xFFC8CDD4);
					int ax = gx + 4;
					int ay = y + SLOT / 2;
					if (open) {
						for (int r = 0; r < 3; r++) {
							g.fill(ax + r, ay - 1 + r, ax + 5 - r, ay + r, tc);
						}
					} else {
						for (int r = 0; r < 3; r++) {
							g.fill(ax + 1 + r, ay - 2 + r, ax + 2 + r, ay + 3 - r, tc);
						}
					}
					String name = LunaDraw.ellipsize(font, l.g().name(), sw - 34);
					String cnt = String.valueOf(l.g().items().size());
					g.text(font, LunaCompat.textLiteral(name), gx + 12, y + 5, tc, true);
					g.text(font, LunaCompat.textLiteral(cnt), gx + sw - 4 - font.width(cnt), y + 5, 0xFF7D848F, false);
					g.fill(gx + 2, y + SLOT - 2, gx + sw - 2, y + SLOT - 1, open ? (accent & 0x00FFFFFF) | 0x90000000 : 0x22FFFFFF);
					continue;
				}
				// 열린 서랍의 아이템 줄: 바탕 없이 칸마다 아주 옅은 자리만
				List<NeogulData.Entry> items = l.g().items();
				for (int c = 0; c < cols; c++) {
					int idx = l.row() * cols + c;
					if (idx >= items.size()) {
						break;
					}
					NeogulData.Entry e = items.get(idx);
					int x = gx + c * SLOT;
					boolean hv = LunaDraw.in(mx, my, x, y, SLOT, SLOT);
					LunaDraw.roundRect(g, x + 1, y + 1, 16, 16, 3, hv ? 0x50FFFFFF : 0x12FFFFFF);
					if (hv) {
						hover = e;
					}
					ItemStack st = NeogulData.icon(e, 1);
					if (!st.isEmpty()) {
						g.item(st, x + 1, y + 1);
					}
				}
			}
			// 스크롤 막대(목록 왼쪽 바깥에 얇게)
			if (lines.size() > visLines) {
				int bh = visLines * SLOT;
				int th = Math.max(10, bh * visLines / lines.size());
				int ty = TOP + (bh - th) * scroll / Math.max(1, lines.size() - visLines);
				LunaDraw.roundRect(g, gx - 4, TOP, 2, bh, 1, 0x26FFFFFF);
				LunaDraw.roundRect(g, gx - 4, ty, 2, th, 1, 0xB0FFFFFF);
			}
			// 검색 칸(바닐라 입력 칸)
			// 49-443차: 검정 칸 대신 옅은 테두리 + 아주 옅은 속
			LunaDraw.roundRect(g, gx, sy, sw, SEARCH_H, 4, focused ? (LunaDraw.ACCENT | 0xFF000000) : 0x50FFFFFF);
			LunaDraw.roundRect(g, gx + 1, sy + 1, sw - 2, SEARCH_H - 2, 3, 0x60101318);
			String shownQ = query;
			while (!shownQ.isEmpty() && font.width(shownQ) > sw - 8) {
				shownQ = shownQ.substring(1);
			}
			// 49-485차: 쪽 번호(검색 칸 오른쪽 끝)
			int pages = Math.max(1, (lines.size() + Math.max(1, visLines) - 1) / Math.max(1, visLines));
			if (pages > 1) {
				int cur = Math.min(pages, (scroll + Math.max(1, visLines) - 1) / Math.max(1, visLines) + 1);
				String pg = cur + "/" + pages;
				g.text(font, LunaCompat.textLiteral(pg), gx + sw - 4 - font.width(pg), sy + 3, 0xFF7D848F, false);
			}
			if (shownQ.isEmpty() && !focused) {
				g.text(font, LunaCompat.textLiteral("검색"), gx + (sw - font.width("검색")) / 2, sy + 3, 0xFF6E7580, false);
			} else {
				g.text(font, LunaCompat.textLiteral(shownQ), gx + 4, sy + 3, 0xFFE0E0E0, true);
			}
			if (focused && (System.currentTimeMillis() / 500) % 2 == 0) {
				int cx = gx + 4 + font.width(shownQ);
				g.fill(cx, sy + 2, cx + 1, sy + SEARCH_H - 2, 0xFFD0D0D0);
			}
			if (hover != null) {
				List<Component> tip = new ArrayList<>();
				tip.add(LunaCompat.textLiteral(hover.name()));
				tip.add(LunaCompat.textLiteral("§7좌클릭/R 얻는 법  우클릭/U 쓰임새"));
				try {   // 49-829차: 요리 점수(무역 포인트)와 유저상점 시세도 같이
					long[] tp = NeogulTradePoints.ofName(hover.name());
					if (tp != null) {
						int c = tp[1] == Long.MIN_VALUE || tp[1] == 0 ? 0xE3B55A : (tp[1] > 0 ? 0x7ED957 : 0xE0645A);
						tip.add(Component.literal(NeogulTradePoints.text(tp)).withColor(c));
					}
					long[] mk = NeogulTradePoints.marketOfName(hover.name());
					if (mk != null) {
						tip.add(Component.literal(String.format(java.util.Locale.ROOT, "유저상점 시세 %,d ~ %,d원", mk[0], mk[1])).withColor(0x8FD3FF));
					}
				} catch (Throwable t) {
					LunaCompat.warnOnce("neogulJei:tip", t);
				}
				// 49-481차: 툴팁은 나중에 행렬 없이 그려지므로 실제 화면 좌표로
				g.setComponentTooltipForNextFrame(font, tip, (int) Math.round(mx / tipK), (int) Math.round(my / tipK));
			}
			return true;
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulJei:draw", t);
			return false;
		}
	}

	/** 클릭. 처리했으면 true. 아이템을 누르면 onItem(key, 쓰임새?). */
	public static boolean clickIn(Screen s, double mx, double my, int button, BiConsumer<String, Boolean> onItem) {
		if (!shown) {
			return false;
		}
		if (LunaDraw.in(mx, my, gx, sy, sw, SEARCH_H)) {
			focus(s, true);
			if (button == 1) {
				query = "";
			}
			return true;
		}
		focus(s, false);
		Line l = lineAt(mx, my);
		if (l != null && l.header()) {
			if (!OPEN.remove(l.g().id())) {
				OPEN.add(l.g().id());
			}
			LunaCompat.playUiSound(Minecraft.getInstance(), "UI_BUTTON_CLICK", 1.0f);
			return true;
		}
		NeogulData.Entry e = itemAt(mx, my);
		if (e != null) {
			LunaCompat.playUiSound(Minecraft.getInstance(), "UI_BUTTON_CLICK", 1.0f);
			onItem.accept(e.key(), button == 1);
			return true;
		}
		return mx >= gx - 4 && mx < gx + sw && my >= TOP && my < sy + SEARCH_H;   // 목록 빈자리 클릭은 아이템 던지기가 되지 않게
	}

	public static boolean scrollIn(double mx, double my, double v) {
		if (!shown || mx < gx - 4 || mx >= gx + sw || v == 0) {
			return false;
		}
		// 49-485차(사용자: "휠로 페이지 넘어가게 JEI처럼"): 휠 한 칸 = 한 쪽(보이는 줄 수만큼)
		int pageLines = Math.max(1, visLines);
		int page = scroll / pageLines + (v > 0 ? -1 : 1);
		scroll = Math.max(0, Math.min(Math.max(0, lines.size() - visLines), page * pageLines));
		return true;
	}

	// ==================== 인벤토리 창 ====================

	private static int containerX0(Screen s) {
		if (s instanceof ContainerScreenAccessorMixin acc) {
			return acc.lunaslight$leftPos() + acc.lunaslight$imageWidth() + 8;
		}
		return s.width;
	}

	/** 49-399차: 이번 프레임에 툴팁 전에 그렸다(afterExtract에서 또 그리지 않게). */
	private static boolean drawnEarly;

	/** ScreenJeiLayerMixin: 화면을 다 그리고 아이템 설명(툴팁)을 그리기 바로 전 - 설명이 목록 위에 뜬다. */
	public static void beforeTooltip(Screen s, GuiGraphicsExtractor g, int mx, int my) {
		if (!(s instanceof AbstractContainerScreen<?>)) {
			return;
		}
		try {
			drawContainer(s, g, mx, my);
			drawnEarly = true;
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulJei:layer", t);
		}
	}

	/**
	 * 49-481차(사용자: "GUI 비율 크면 오른쪽에 너무 크게 나옴, 2가 딱 적당"): 인벤토리 옆 목록은 GUI 배율과 상관없이 GUI 2 크기로 그린다.
	 * 화면 좌표에 이 값을 곱하면 목록 좌표(GUI 3이면 1.5 - 목록은 작게, GUI 1이면 0.5 - 크게). 행렬을 못 쓰는 버전은 1.
	 */
	private static boolean xformOk = true;
	/** 지금 그리는 목록 좌표 / 실제 화면 좌표(툴팁 자리 되돌리기). drawIn을 행렬 안에서 부르는 쪽이 넣고 1로 되돌린다. */
	public static double tipK = 1.0;

	private static double ck() {
		if (!xformOk) {
			return 1.0;
		}
		try {
			double gs = Minecraft.getInstance().getWindow().getGuiScale();
			if (!(gs > 0)) {
				return 1.0;
			}
			double k = gs / 2.0;
			return Math.abs(k - 1.0) < 0.01 ? 1.0 : k;
		} catch (Throwable t) {
			return 1.0;
		}
	}

	private static void drawContainer(Screen s, GuiGraphicsExtractor g, int mx, int my) {
		shown = false;
		if (!on()) {
			return;
		}
		xformOk = LunaCompat.guiTransformSupported(g);
		double k = ck();
		if (k == 1.0) {
			drawIn(g, mx, my, containerX0(s), s.width, s.height);
			return;
		}
		LunaCompat.guiPush(g);
		try {
			LunaCompat.guiScale(g, (float) (1.0 / k), (float) (1.0 / k));
			tipK = k;
			drawIn(g, (int) Math.floor(mx * k), (int) Math.floor(my * k), (int) Math.ceil(containerX0(s) * k),
				(int) Math.floor(s.width * k), (int) Math.floor(s.height * k));
		} finally {
			tipK = 1.0;
			LunaCompat.guiPop(g);
		}
	}

	private static boolean clickContainer(Screen s, double mx, double my, int button) {
		try {
			double k = ck();
			return on() && clickIn(s, mx * k, my * k, button, (kk, u) -> open(s, kk, u));
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulJei:click", t);
			return false;
		}
	}

	private static boolean keyContainer(Screen s, int key) {
		try {
			if (!on()) {
				return false;
			}
			boolean recipe = key == NeogulItemsModule.recipeKey() && key > 0;
			boolean uses = key == NeogulItemsModule.usesKey() && key > 0;
			if (!recipe && !uses) {
				return false;
			}
			if (HangulInput.textFocused()) {
				return false;   // 크리에이티브 검색, 모루 이름 칸 등에서 글을 쓰는 중
			}
			Minecraft mc = Minecraft.getInstance();
			double mx = mc.mouseHandler.xpos() * s.width / Math.max(1, mc.getWindow().getScreenWidth()) * ck();
			double my = mc.mouseHandler.ypos() * s.height / Math.max(1, mc.getWindow().getScreenHeight()) * ck();
			String k = null;
			NeogulData.Entry e = itemAt(mx, my);
			if (e != null) {
				k = e.key();
			} else if (s instanceof ContainerScreenAccessorMixin acc) {
				Slot slot = acc.lunaslight$hoveredSlot();
				if (slot != null && slot.hasItem()) {
					k = NeogulData.keyOf(slot.getItem());
				}
			}
			if (k == null) {
				return false;
			}
			open(s, k, uses);
			return true;
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulJei:key", t);
			return false;
		}
	}

	private static void open(Screen parent, String key, boolean uses) {
		focus(parent, false);
		LunaCompat.setScreen(new NeogulItemsScreen(key, uses, parent));
	}

	// ==================== 검색 칸 글자(TextCapture) ====================

	private static final TextCapture.Target TARGET = new TextCapture.Target() {
		@Override
		public boolean wants() {
			return focused && owner != null && LunaCompat.screenOf(Minecraft.getInstance()) == owner && on();
		}

		@Override
		public void onChar(int codePoint) {
			if (codePoint >= ' ' && query.length() < 40) {
				query += new String(Character.toChars(codePoint));
			}
		}

		@Override
		public boolean onKey(int key, int action, int modifiers) {
			if (action == 0) {
				return true;
			}
			if (key == InputConstants.KEY_BACKSPACE) {
				if (!query.isEmpty()) {
					int cut = query.offsetByCodePoints(query.length(), -1);
					query = query.substring(0, cut);
				}
				return true;
			}
			if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				focused = false;
				return true;
			}
			return true;   // E 같은 글자 키로 인벤토리가 닫히지 않게
		}
	};

	public static void focus(Screen s, boolean f) {
		focused = f;
		if (f) {
			owner = s;
			TextCapture.setTarget(TARGET);
		}
	}
}
