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
import kr.lunaslight.mod.util.MapTiles;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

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
	// 49-842차(사용자: "재접속하고 나면 갑자기 그림이 보임"): 항상 띄우던 것을 서버 그림판(/그림)을 연 동안에만 띄운다. 감지를 못 할 때를 위해 켜고 끄는 키와 [항상 보이기]도 둔다.
	private final BooleanSetting always = register(new BooleanSetting(
			"always", "항상 보이기", "그림판을 안 열어도 항상 띄웁니다. 끄면 서버 그림판(/그림)을 연 동안에만 뜹니다.", false));
	private final KeybindSetting keyToggle = register(new KeybindSetting(
			"key_toggle", "그림 켜고 끄기 키", "그림판 감지가 안 될 때 손으로 켜고 끄는 키입니다. 비워 두면 안 씁니다.", -1));
	private volatile boolean boardOpen;
	private boolean dT;
	private int col = 1, row = 1;
	private boolean spotRead;
	private boolean dL, dR, dU, dD;
	private long changedAt;
	private volatile String picked;

	private static final long SHOW_MS = 2200L, FADE_MS = 500L;

	public MapTilesModule() {
		super("map_tiles", "그림", ModuleCategory.FEATURE, "그림을 띄우고 화살표로 넘기기");
		spot.hidden();
		try {
			kr.lunaslight.mod.util.ChatState.addLoggedListener(this::onChat);   // 채팅창에 들어간 줄 전부(시스템 줄 포함)
			net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((net.minecraft.network.chat.Component m, boolean overlay) -> {
				if (m != null) {   // 화면 아래 알림줄(overlay)로 오는 "이어서 그립니다"도 받는다
					onChat(m.getString());
				}
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("mapTiles:chat", t);
		}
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

	private long lastDbg;

	private void dbgState() {
		try {
			java.nio.file.Path f = java.nio.file.Path.of(System.getProperty("user.home"), "Desktop", "Nova-Mod", "map-debug.txt");
			if (java.nio.file.Files.isDirectory(f.getParent())) {
				java.nio.file.Files.writeString(f, java.time.LocalTime.now().withNano(0) + " 상태 shown=" + shown() + " boardOpen=" + boardOpen + " always=" + always.get()
						+ " ready=" + MapTiles.ready() + " error=" + MapTiles.error() + " path=" + path.get() + "\n",
						java.nio.charset.StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			}
		} catch (Throwable ignored) {
		}
	}

	private void onChat(String raw) {
		if (raw == null) {
			return;
		}
		String t = raw.replace(" ", "");
		if (!t.contains("그림")) {
			return;
		}
		boolean before = boardOpen;
		// 49-846차(사용자: "그림기능에 갑자기 아무것도 안 뜬다"): 열림 문구가 달라져도 되게 넓혔다. "그림판" 줄에 접/닫/멀어져가 있으면 닫힘, 없으면 열림.
		if (t.contains("그림판") && (t.contains("접었") || t.contains("닫았") || t.contains("닫혔") || t.contains("접혔") || t.contains("멀어져"))) {
			boardOpen = false;
		} else if (t.contains("왼쪽은도구") || t.contains("/그림닫기") || t.contains("그림판을열") || t.contains("그림판이열") || t.contains("그림판을펼")
				|| t.contains("그림판을폈") || t.contains("그림판을꺼") || t.contains("그림판이펼") || t.contains("그림판을사용")
				|| t.contains("다시불러왔") || t.contains("불러왔습니다") || t.contains("이어서그립") || t.contains("그림판을펼") || t.contains("그림판이열")
				|| t.contains("그림을열") || t.contains("그림을펼") || t.contains("그림을시작")) {
			boardOpen = true;
		}
		// 안 될 때 원인을 볼 수 있게 "그림" 줄을 바탕화면 Nova-Mod\\map-debug.txt 에만 남긴다(채팅에는 안 띄움).
		try {
			java.nio.file.Path f = java.nio.file.Path.of(System.getProperty("user.home"), "Desktop", "Nova-Mod", "map-debug.txt");
			if (java.nio.file.Files.isDirectory(f.getParent())) {
				java.nio.file.Files.writeString(f, java.time.LocalTime.now().withNano(0) + " [" + before + "→" + boardOpen + "] " + raw.replace("\n", " ") + "\n",
						java.nio.charset.StandardCharsets.UTF_8, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			}
		} catch (Throwable ignored) {
		}
	}

	/** 그림판이 열려 있을 때(또는 항상 보이기, 설정 화면 미리보기). */
	private boolean shown() {
		return always.get() || boardOpen || isPreview();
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
		boolean tg = keyToggle.isBound() && LunaCompat.screenOf(client) == null && keyToggle.isDown(client);
		if (tg && !dT) {
			boardOpen = !boardOpen;
		}
		dT = tg;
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
		dL = l;
		dR = r;
		dU = u;
		dD = d;
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
		int sw = client.getWindow().getGuiScaledWidth(), sh = client.getWindow().getGuiScaledHeight();
		MapTiles.ensure(path.get());
		MapTiles.targetH = Math.round(size.get() * (float) client.getWindow().getGuiScale());
		long nowMs = System.currentTimeMillis();
		if (nowMs - lastDbg > 5000) {   // 안 뜰 때 원인을 보려고 5초마다 상태를 Nova-Mod\\map-debug.txt 에만 남긴다
			lastDbg = nowMs;
			dbgState();
		}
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

	@Override
	public boolean hasPreview() {
		return true;
	}
}
