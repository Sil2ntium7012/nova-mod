package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.gui.LunaDraw;
import kr.lunaslight.mod.gui.LunaGfx;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.ActionSetting;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.HudPosition;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.module.setting.KeybindSetting;
import kr.lunaslight.mod.module.setting.PositionSetting;
import kr.lunaslight.mod.module.setting.StringSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.MapPaint;
import kr.lunaslight.mod.util.MapTiles;
import net.minecraft.client.DeltaTracker;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * 49-830차(사용자: "지도 압축 파일을 고르면 그 사진을 원하는 자리에 띄우고, 화살표로 메인 사진을 바꾸고, 바꿀 때 전체 사진을 흐리게 띄워
 * 어디를 보는지 밝기로 보이게. 기본 자리는 오른쪽 위, 조금 크게").
 *
 * <p>설정에서 [압축 파일 고르기]로 지도 조각 zip을 고른다({@link MapTiles}). 화면 오른쪽 위에 지금 조각을 띄우고,
 * 화살표 키(바꿀 수 있음)로 가로/세로 조각을 옮기면 잠깐(약 2초) 아래에 전체 그림이 흐리게 뜨고 보는 칸만 밝게 보인다.
 */
public class MapTilesModule extends Module {

	private final StringSetting path = register(new StringSetting(
			"zip", "그림 압축 파일", "그림이 든 zip 파일 경로입니다. 아래 [압축 파일 고르기]로 고를 수 있습니다.", ""));
	private final IntSetting size = register(new IntSetting(
			"size", "그림 높이", "화면에 띄우는 그림의 높이입니다(픽셀).", 220, 80, 600, 10));
	private final KeybindSetting keyLeft = register(new KeybindSetting("key_left", "왼쪽 그림", "왼쪽 그림으로 옮깁니다.", 263));
	private final KeybindSetting keyRight = register(new KeybindSetting("key_right", "오른쪽 그림", "오른쪽 그림으로 옮깁니다.", 262));
	private final KeybindSetting keyUp = register(new KeybindSetting("key_up", "위 그림", "위쪽 그림으로 옮깁니다.", 265));
	private final KeybindSetting keyDown = register(new KeybindSetting("key_down", "아래 그림", "아래쪽 그림으로 옮깁니다.", 264));
	private final PositionSetting position = register(new PositionSetting(
			"position", "위치", "그림이 뜨는 자리입니다.", HudPosition.of(HudPosition.Anchor.TOP_RIGHT, 6, 6)));
	private final StringSetting spot = register(new StringSetting("spot", "보던 자리", "", "1,1"));
	// 49-831차: 번호 칠하기(사용자: "어떻게 칠해야 하는지 번호로 알려줘, 32x32로 칸을 나눠서")
	private final BooleanSetting numbers = register(new BooleanSetting(
			"numbers", "번호로 칠하기", "그림을 칸으로 나누고 칸마다 칠할 색 번호를 보여 줍니다. 번호는 많이 쓰는 색부터 1, 2, 3…입니다.", false));
	private final KeybindSetting keyNumbers = register(new KeybindSetting(
			"key_numbers", "그림 설정 키(번호 안내 켜고 끄기)", "그림판을 연 동안 이 키로 번호 안내를 켜고 끕니다. 이 동안은 설계도 키(같은 O)가 설계도를 열지 않습니다.", com.mojang.blaze3d.platform.InputConstants.KEY_O));
	private final IntSetting grid = register(new IntSetting(
			"grid", "칸 수", "가로·세로로 나눌 칸 수입니다(32면 32×32).", 32, 4, 64, 1));
	private final IntSetting colors = register(new IntSetting(
			"colors", "색 수", "그림을 몇 가지 색으로 줄일지입니다. 팔레트 색 수에 맞추십시오.", 16, 2, 32, 1));
	private final IntSetting focus = register(new IntSetting(
			"focus", "강조 번호", "0이면 전부, 1 이상이면 그 번호의 칸만 밝게 보이고 나머지는 흐려집니다.", 0, 0, 32, 1));
	// 번호는 서버 그림판(체크무늬 판) 위에 겹쳐 뜬다 - 판의 화면 자리에 맞추는 값(화면 크기에 대한 %)
	private final IntSetting boardW = register(new IntSetting(
			"board_w", "판 가로 %", "그림판(체크무늬 판)의 가로 길이입니다(화면 가로 대비 %). 번호 칸이 판에 딱 맞게 조절하십시오.", 61, 10, 100, 1));
	private final IntSetting boardH = register(new IntSetting(
			"board_h", "판 세로 %", "그림판(체크무늬 판)의 세로 길이입니다(화면 세로 대비 %).", 74, 10, 100, 1));
	private final IntSetting boardX = register(new IntSetting(
			"board_x", "판 가로 이동 %", "판의 가운데가 화면 가운데에서 얼마나 오른쪽(+)/왼쪽(-)인지입니다.", 0, -50, 50, 1));
	private final IntSetting boardY = register(new IntSetting(
			"board_y", "판 세로 이동 %", "판의 가운데가 화면 가운데에서 얼마나 아래(+)/위(-)인지입니다.", 0, -50, 50, 1));
	private final IntSetting fillAlpha = register(new IntSetting(
			"fill_alpha", "칸 색 진하기 %", "번호 칸에 칠하는 색의 진하기입니다. 낮을수록 판이 비쳐 보입니다.", 45, 0, 100, 5));

	// 49-832차: 서버의 그림판(/그림)이 열려 있는 동안에만 보이기
	private final BooleanSetting onlyOpen = register(new BooleanSetting(
			"only_open", "그림판 켰을 때만", "서버의 그림판(/그림)을 연 동안에만 그림을 띄웁니다. 끄면 항상 띄웁니다.", true));
	private volatile boolean boardOpen;
	private static volatile MapTilesModule instance;

	/** 서버 그림판이 열려 있는 동안 true - 설계도 키(O)가 이때는 열리지 않게 한다. */
	public static boolean boardActive() {
		MapTilesModule m = instance;
		return m != null && m.isEnabled() && m.boardOpen;
	}

	private int col = 1, row = 1;
	private boolean spotRead;
	private boolean dL, dR, dU, dD, dN;
	private long changedAt;
	private volatile String picked;

	private static final long SHOW_MS = 2200L, FADE_MS = 500L;

	public MapTilesModule() {
		super("map_tiles", "그림", ModuleCategory.FEATURE, "그림을 띄우고 화살표로 넘기기");
		spot.hidden();
		instance = this;
		ClientReceiveMessageEvents.GAME.register((Component message, boolean overlay) -> {
			if (overlay) {
				return;
			}
			String t = message.getString();
			if (t.contains("그림판을 접었습니다")) {
				boardOpen = false;
			} else if (t.contains("왼쪽은 도구, 오른쪽은 색입니다") || t.contains("/그림 닫기 또는 왼쪽 도구")) {
				boardOpen = true;
			}
		});
		register(new ActionSetting("pick", "압축 파일 고르기", "그림이 든 zip 파일을 고릅니다(윈도우 파일 창).", "고르기", this::pickFile));
	}

	@Override
	protected void onDisable() {
		MapTiles.clearTextures();
		dL = dR = dU = dD = false;
	}

	/** 파일 창은 기다려야 하니 다른 스레드에서 띄우고, 고른 경로는 다음 틱에 설정에 넣는다. */
	private void pickFile() {
		Thread th = new Thread(() -> {
			try {
				Class<?> c = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs");
				Class<?> pb = Class.forName("org.lwjgl.PointerBuffer");
				Object r = c.getMethod("tinyfd_openFileDialog", CharSequence.class, CharSequence.class, pb, CharSequence.class, boolean.class)
					.invoke(null, "그림 압축 파일(zip)", System.getProperty("user.home") + java.io.File.separator, null, null, false);
				if (r != null && !r.toString().isEmpty()) {
					picked = r.toString();
				}
			} catch (Throwable t) {
				LunaCompat.warnOnce("mapTiles:pick", t);
			}
		}, "Nova-MapTiles-Pick");
		th.setDaemon(true);
		th.start();
	}

	/** 그림판이 열려 있거나(또는 설정에서 항상 보이기), 설정 화면 미리보기일 때. */
	private boolean shown() {
		return !onlyOpen.get() || boardOpen || isPreview();
	}

	private void readSpot() {
		if (spotRead) {
			return;
		}
		spotRead = true;
		try {
			String[] p = spot.get().split(",");
			col = Math.max(1, Integer.parseInt(p[0].trim()));
			row = Math.max(1, Integer.parseInt(p[1].trim()));
		} catch (Throwable t) {
			col = row = 1;
		}
	}

	private void move(int dc, int dr) {
		int nc = Math.max(1, Math.min(Math.max(1, MapTiles.cols()), col + dc));
		int nr = Math.max(1, Math.min(Math.max(1, MapTiles.rows()), row + dr));
		if (nc != col || nr != row) {
			col = nc;
			row = nr;
			spot.setValue(col + "," + row);
		}
		changedAt = System.currentTimeMillis();   // 끝에 닿아도 전체 그림은 보여 준다
	}

	@Override
	public void onTick() {
		if (client == null || client.getWindow() == null) {
			return;
		}
		String pk = picked;
		if (pk != null) {
			picked = null;
			path.setValue(pk);
			col = row = 1;
			spot.setValue("1,1");
			changedAt = System.currentTimeMillis();
		}
		if (client.player == null) {
			boardOpen = false;   // 서버를 나가면 닫힌 것으로
		}
		readSpot();
		MapTiles.ensure(path.get());
		boolean free = LunaCompat.screenOf(client) == null && MapTiles.ready() && shown();   // 화면(채팅·설정)이 떠 있으면 키를 가로채지 않는다
		boolean l = free && keyLeft.isDown(client), r = free && keyRight.isDown(client);
		boolean u = free && keyUp.isDown(client), d = free && keyDown.isDown(client);
		if (l && !dL) {
			move(-1, 0);
		}
		if (r && !dR) {
			move(1, 0);
		}
		if (u && !dU) {
			move(0, -1);
		}
		if (d && !dD) {
			move(0, 1);
		}
		boolean nk = free && keyNumbers.isDown(client);
		if (nk && !dN) {
			numbers.setValue(!numbers.get());
		}
		dN = nk;
		dL = l;
		dR = r;
		dU = u;
		dD = d;
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
		int sw = client.getWindow().getGuiScaledWidth(), sh = client.getWindow().getGuiScaledHeight();
		MapTiles.ensure(path.get());
		if (!shown()) {
			return;
		}
		if (!MapTiles.ready()) {
			if (isPreview() || MapTiles.error() != null) {
				String t = MapTiles.error() != null ? "§c" + MapTiles.error() : "§7그림 압축 파일을 골라 주십시오";
				int w = LunaCompat.getTextWidth(client.font, t) + 12, h = 20;
				int x = position.get().resolveX(sw, w), y = position.get().resolveY(sh, h);
				LunaDraw.roundRect(ctx, x, y, w, h, 4, 0x99101318);
				LunaCompat.drawHudText(ctx, client.font, t, x + 6, y + 6, 0xFFFFFFFF);
			}
			return;
		}
		readSpot();
		col = Math.min(col, MapTiles.cols());
		row = Math.min(row, MapTiles.rows());
		MapTiles.Tex main = MapTiles.tile(client, col, row);
		if (main == null) {
			return;
		}
		if (numbers.get()) {
			drawNumbers(ctx, sw, sh);
			return;
		}
		int h = size.get();
		int w = Math.max(1, Math.round(h * (main.w / (float) main.h)));
		long since = System.currentTimeMillis() - changedAt;
		boolean showOv = isPreview() || (changedAt > 0 && since < SHOW_MS);
		MapTiles.Tex ov = showOv ? MapTiles.overview(client) : null;
		int gap = 4, ovH = ov == null ? 0 : Math.max(1, Math.round(w * (ov.h / (float) ov.w)));
		int totalH = h + (ov == null ? 0 : gap + ovH);
		int x = position.get().resolveX(sw, w), y = position.get().resolveY(sh, totalH);
		LunaGfx.drawImage(ctx, main.id, x, y, w, h, main.w, main.h, 0xFFFFFFFF);
		if (ov == null) {
			return;
		}
		// 전체 그림: 흐리게 깔고, 지금 보는 칸만 밝게(+ 얇은 테두리). 끝날 때 서서히 사라진다.
		float fade = isPreview() ? 1f : since > SHOW_MS - FADE_MS ? Math.max(0f, (SHOW_MS - since) / (float) FADE_MS) : 1f;
		int oy = y + h + gap;
		int cols = Math.max(1, MapTiles.cols()), rows = Math.max(1, MapTiles.rows());
		LunaGfx.drawImage(ctx, ov.id, x, oy, w, ovH, ov.w, ov.h, ((int) (0x55 * fade) << 24) | 0xFFFFFF);
		int cx0 = x + Math.round((col - 1) * w / (float) cols), cx1 = x + Math.round(col * w / (float) cols);
		int cy0 = oy + Math.round((row - 1) * ovH / (float) rows), cy1 = oy + Math.round(row * ovH / (float) rows);
		int u = Math.round((col - 1) * ov.w / (float) cols), v = Math.round((row - 1) * ov.h / (float) rows);
		int rw = Math.round(ov.w / (float) cols), rh = Math.round(ov.h / (float) rows);
		LunaGfx.drawImageRegion(ctx, ov.id, cx0, cy0, cx1 - cx0, cy1 - cy0, u, v, rw, rh, ov.w, ov.h, ((int) (0xFF * fade) << 24) | 0xFFFFFF);
		int bc = ((int) (0xE0 * fade) << 24) | 0xFFE9A8;
		ctx.fill(cx0, cy0, cx1, cy0 + 1, bc);
		ctx.fill(cx0, cy1 - 1, cx1, cy1, bc);
		ctx.fill(cx0, cy0, cx0 + 1, cy1, bc);
		ctx.fill(cx1 - 1, cy0, cx1, cy1, bc);
	}

	/** 번호로 칠하기: 서버 그림판 위에 겹쳐 칸마다 칠할 색 번호를 쓴다. 범례(번호별 색·칸 수)는 판 아래(자리가 없으면 위). */
	private void drawNumbers(GuiGraphicsExtractor ctx, int sw, int sh) {
		int n = grid.get();
		int bw = Math.max(40, sw * boardW.get() / 100), bh = Math.max(40, sh * boardH.get() / 100);
		int x = (sw - bw) / 2 + sw * boardX.get() / 100, y = (sh - bh) / 2 + sh * boardY.get() / 100;
		MapPaint.Result res = MapPaint.get(col, row, n, colors.get());
		if (res == null) {
			LunaCompat.drawHudText(ctx, client.font, "§7번호 계산 중…", x + 6, y + 6, 0xFFFFFFFF);
			return;
		}
		float csx = bw / (float) n, csy = bh / (float) n;
		int fo = Math.min(focus.get(), res.pal.length);
		int fa = Math.max(0, Math.min(255, fillAlpha.get() * 255 / 100));
		boolean canScale = LunaCompat.guiTransformSupported(ctx);
		for (int cy = 0; cy < n; cy++) {
			for (int cx = 0; cx < n; cx++) {
				int v = res.idx[cy * n + cx];
				if (v <= 0) {
					continue;
				}
				int x0 = x + Math.round(cx * csx), x1 = x + Math.round((cx + 1) * csx) - 1;
				int y0 = y + Math.round(cy * csy), y1 = y + Math.round((cy + 1) * csy) - 1;
				boolean on = fo == 0 || fo == v;
				int rgb = res.pal[v - 1];
				ctx.fill(x0, y0, x1, y1, ((on ? fa : fa / 4) << 24) | rgb);
				if (!on) {
					continue;
				}
				String t = Integer.toString(v);
				int tw = LunaCompat.getTextWidth(client.font, t);
				float s = Math.min(1f, Math.min((x1 - x0) / (float) (tw + 1), (y1 - y0) / 9f));
				if ((s < 0.45f) || (s < 1f && !canScale)) {
					continue;
				}
				// 판이 흰색/체크무늬라 색이 옅으면 검정, 색이 진하면(진하기 높음 + 어두운 색) 흰색
				int lum = (((rgb >> 16) & 0xFF) * 299 + ((rgb >> 8) & 0xFF) * 587 + (rgb & 0xFF) * 114) / 1000;
				int tc = (lum < 110 && fa >= 150) ? 0xFFFFFFFF : 0xFF000000;
				float tx = x0 + ((x1 - x0) - tw * s) / 2f, ty = y0 + ((y1 - y0) - 8 * s) / 2f;
				if (s < 1f) {
					LunaCompat.guiPush(ctx);
					LunaCompat.guiTranslate(ctx, tx, ty);
					LunaCompat.guiScale(ctx, s, s);
					LunaCompat.drawHudText(ctx, client.font, t, 0, 0, tc);
					LunaCompat.guiPop(ctx);
				} else {
					LunaCompat.drawHudText(ctx, client.font, t, Math.round(tx), Math.round(ty), tc);
				}
			}
		}
		// 안내: 십자선(화면 가운데)이 가리키는 칸의 색 번호
		int mx = sw / 2, my = sh / 2;
		if (mx >= x && mx < x + bw && my >= y && my < y + bh) {
			int gx = Math.min(n - 1, (int) ((mx - x) / csx)), gy = Math.min(n - 1, (int) ((my - y) / csy));
			int v = res.idx[gy * n + gx];
			int x0 = x + Math.round(gx * csx), x1 = x + Math.round((gx + 1) * csx);
			int y0 = y + Math.round(gy * csy), y1 = y + Math.round((gy + 1) * csy);
			ctx.fill(x0, y0, x1, y0 + 1, 0xFFFFE9A8);
			ctx.fill(x0, y1 - 1, x1, y1, 0xFFFFE9A8);
			ctx.fill(x0, y0, x0 + 1, y1, 0xFFFFE9A8);
			ctx.fill(x1 - 1, y0, x1, y1, 0xFFFFE9A8);
			String g = v <= 0 ? "§7비움 (칠하지 않음)" : "§e" + v + "번 §7#" + String.format("%06X", res.pal[v - 1]) + " (이 색을 고르십시오)";
			String lab = (gx + 1) + "," + (gy + 1) + "칸  " + g;
			int lw = LunaCompat.getTextWidth(client.font, lab) + 8;
			int lx = Math.max(2, Math.min(sw - lw - 2, mx - lw / 2)), lyy = Math.max(2, my - 26);
			ctx.fill(lx, lyy, lx + lw, lyy + 12, 0xCC101318);
			LunaCompat.drawHudText(ctx, client.font, lab, lx + 4, lyy + 2, 0xFFFFFFFF);
		}
		// 범례: ■ 번호·칸 수
		int per = Math.max(1, Math.min(res.pal.length, Math.max(bw, 200) / 46));
		int rows = (res.pal.length + per - 1) / per, lh = rows * 11 + 4;
		int ly = y + bh + 4 + lh <= sh ? y + bh + 4 : Math.max(0, y - lh);
		ctx.fill(x - 2, ly - 2, x + per * 46, ly + rows * 11, 0xB0101318);
		for (int i = 0; i < res.pal.length; i++) {
			int lx = x + (i % per) * 46, lyy = ly + (i / per) * 11;
			boolean on = fo == 0 || fo == i + 1;
			ctx.fill(lx, lyy, lx + 8, lyy + 8, (on ? 0xFF000000 : 0x60000000) | res.pal[i]);
			LunaCompat.drawHudText(ctx, client.font, (i + 1) + "§7·" + res.cnt[i], lx + 11, lyy, on ? 0xFFFFFFFF : 0x80FFFFFF);
		}
	}

	@Override
	public boolean hasPreview() {
		return true;
	}
}
