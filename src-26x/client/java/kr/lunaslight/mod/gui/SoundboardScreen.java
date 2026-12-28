package kr.lunaslight.mod.gui;

import com.mojang.blaze3d.platform.InputConstants;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.Soundboard;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 사운드보드 메뉴. 소리 이름을 누르면 보이스챗으로 재생, 재생 중인 걸 다시 누르면 멈춘다. ESC 또는 메뉴 키로 닫는다.
 * 소리는 게임 폴더의 nova-soundboard 안의 파일들({@link Soundboard}).
 */
public class SoundboardScreen extends LunaScreenBase {

	private final Screen parent;
	private List<String> sounds = new ArrayList<>();
	private int scroll;
	private long shownFrames;
	private long openedAt = System.currentTimeMillis();
	private static final int COLS = 3;
	private static final int BTN_H = 22;
	private static final int GAP = 4;

	public SoundboardScreen(Screen parent) {
		super(LunaCompat.textLiteral("사운드보드"));
		this.parent = parent;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		LunaCompat.setScreen(parent);
	}

	@Override
	protected void init() {
		super.init();
		sounds = Soundboard.list();
		scroll = 0;
		shownFrames = Soundboard.mixedFrames;
	}

	private int panelW() {
		return Math.min(width - 20, 360);
	}

	private int panelH() {
		return Math.min(height - 20, 230);
	}

	private int panelX() {
		return (width - panelW()) / 2;
	}

	private int panelY() {
		return (height - panelH()) / 2;
	}

	private int listTop() {
		return panelY() + 28;
	}

	private int listBottom() {
		return panelY() + panelH() - 28;
	}

	private int btnW() {
		return (panelW() - 16 - GAP * (COLS - 1)) / COLS;
	}

	private int rows() {
		return (sounds.size() + COLS - 1) / COLS;
	}

	private int maxScroll() {
		int visible = Math.max(1, (listBottom() - listTop()) / (BTN_H + GAP));
		return Math.max(0, rows() - visible);
	}

	private String shortName(String file) {
		int dot = file.lastIndexOf('.');
		return dot > 0 ? file.substring(0, dot) : file;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0x88000000);
		int px = panelX(), py = panelY(), pw = panelW(), ph = panelH();
		LunaDraw.roundRect(ctx, px, py, pw, ph, 6, 0xF0181410);
		LunaDraw.text(ctx, font, "사운드보드", px + 8, py + 9, 0xFFFFA84A);
		boolean voice = Soundboard.voiceChatPresent();
		String hint = voice ? "소리를 누르면 보이스챗으로 나갑니다" : "§c보이스챗(Simple Voice Chat)이 없습니다";
		LunaDraw.text(ctx, font, hint, px + pw - 8 - LunaCompat.getTextWidth(font, hint), py + 9, 0xFFAAAAAA);

		if (sounds.isEmpty()) {
			LunaDraw.textCentered(ctx, font, "소리 파일이 없습니다. 아래 폴더 열기로 .ogg / .wav 파일을 넣어 주세요.", px + pw / 2, py + ph / 2 - 8, 0xFFCCCCCC);
		}
		int bw = btnW();
		int visibleRows = Math.max(1, (listBottom() - listTop()) / (BTN_H + GAP));
		String playing = Soundboard.playing();
		for (int r = 0; r < visibleRows; r++) {
			for (int c = 0; c < COLS; c++) {
				int idx = (r + scroll) * COLS + c;
				if (idx >= sounds.size()) {
					break;
				}
				int bx = px + 8 + c * (bw + GAP);
				int by = listTop() + r * (BTN_H + GAP);
				String file = sounds.get(idx);
				boolean on = file.equals(playing);
				boolean hov = LunaDraw.in(mouseX, mouseY, bx, by, bw, BTN_H);
				int fill = on ? 0xFF9A5A1C : (hov ? 0xFF3A322A : 0xFF2A241E);
				LunaDraw.roundRect(ctx, bx, by, bw, BTN_H, 4, fill);
				String label = LunaDraw.ellipsizeFormatted(font, (on ? "▶ " : "") + shortName(file), bw - 10);
				LunaDraw.textCentered(ctx, font, label, bx + bw / 2, by + (BTN_H - 8) / 2, 0xFFFFFFFF);
			}
		}
		// 아래 줄: 폴더 열기 / 멈추기 / 새로 고침
		int fy = py + ph - 24;
		int fw = (pw - 16 - GAP * 2) / 3;
		footerButton(ctx, px + 8, fy, fw, "폴더 열기", mouseX, mouseY);
		footerButton(ctx, px + 8 + fw + GAP, fy, fw, "새로 고침", mouseX, mouseY);
		footerButton(ctx, px + 8 + (fw + GAP) * 2, fy, fw, Soundboard.isPlaying() ? "재생 멈추기" : "멈추기", mouseX, mouseY);
		if (Soundboard.isPlaying() && Soundboard.mixedFrames == shownFrames && System.currentTimeMillis() - openedAt > 1500) {
			LunaDraw.text(ctx, font, "§e보이스챗으로 나가는 중이 아닙니다(보이스챗 연결/마이크 확인)", px + 8, fy - 12, 0xFFFFDD66);
		}
		if (!Soundboard.lastError.isEmpty()) {
			LunaDraw.text(ctx, font, "§c" + LunaDraw.ellipsizeFormatted(font, Soundboard.lastError, pw - 16), px + 8, fy - 12, 0xFFFF6666);
		}
	}

	private void footerButton(GuiGraphicsExtractor ctx, int x, int y, int w, String label, int mx, int my) {
		boolean hov = LunaDraw.in(mx, my, x, y, w, 18);
		LunaDraw.roundRect(ctx, x, y, w, 18, 4, hov ? 0xFF3A322A : 0xFF2A241E);
		LunaDraw.textCentered(ctx, font, label, x + w / 2, y + 5, 0xFFDDDDDD);
	}

	@Override
	protected boolean lunaMouseClicked(double mouseX, double mouseY, int button) {
		int px = panelX(), py = panelY(), pw = panelW(), ph = panelH();
		int fy = py + ph - 24;
		int fw = (pw - 16 - GAP * 2) / 3;
		if (LunaDraw.in(mouseX, mouseY, px + 8, fy, fw, 18)) {
			openFolder();
			return true;
		}
		if (LunaDraw.in(mouseX, mouseY, px + 8 + fw + GAP, fy, fw, 18)) {
			sounds = Soundboard.list();
			scroll = Math.min(scroll, maxScroll());
			return true;
		}
		if (LunaDraw.in(mouseX, mouseY, px + 8 + (fw + GAP) * 2, fy, fw, 18)) {
			Soundboard.stop();
			return true;
		}
		int bw = btnW();
		int visibleRows = Math.max(1, (listBottom() - listTop()) / (BTN_H + GAP));
		for (int r = 0; r < visibleRows; r++) {
			for (int c = 0; c < COLS; c++) {
				int idx = (r + scroll) * COLS + c;
				if (idx >= sounds.size()) {
					break;
				}
				int bx = px + 8 + c * (bw + GAP);
				int by = listTop() + r * (BTN_H + GAP);
				if (LunaDraw.in(mouseX, mouseY, bx, by, bw, BTN_H)) {
					String file = sounds.get(idx);
					if (file.equals(Soundboard.playing())) {
						Soundboard.stop();
					} else {
						Soundboard.play(file);
						shownFrames = Soundboard.mixedFrames;
						openedAt = System.currentTimeMillis();
					}
					return true;
				}
			}
		}
		return true;   // 나머지 클릭은 흡수
	}

	@Override
	protected boolean lunaMouseScrolled(double mouseX, double mouseY, double verticalAmount) {
		scroll = Math.max(0, Math.min(maxScroll(), scroll + (verticalAmount > 0 ? -1 : 1)));
		return true;
	}

	@Override
	protected boolean lunaKeyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == InputConstants.KEY_RALT) {   // 메뉴 키를 다시 누르면 닫는다
			onClose();
			return true;
		}
		return false;
	}

	private void openFolder() {
		try {
			File dir = Soundboard.folder();
			String os = System.getProperty("os.name", "").toLowerCase();
			if (os.contains("win")) {
				new ProcessBuilder("explorer.exe", dir.getAbsolutePath()).start();
			} else if (os.contains("mac")) {
				new ProcessBuilder("open", dir.getAbsolutePath()).start();
			} else {
				new ProcessBuilder("xdg-open", dir.getAbsolutePath()).start();
			}
		} catch (Throwable t) {
			Soundboard.lastError = "폴더를 열지 못했습니다: " + Soundboard.folder();
		}
	}
}
