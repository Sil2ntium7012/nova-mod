package kr.lunaslight.mod.util;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 49-826차(사용자: "추측으로 그리지 말고 지도에 직접 그려"): Xaero 지도(미니맵/전체맵)에 <b>실제로 그려진 그림</b>을 읽어서
 * 내가 서 있는 동굴(지도에서 어두운 배경이 아닌 칸이 이어진 덩어리)의 테두리를 초록으로 따라 그린다.
 * 월드를 직접 훑어 짐작하지 않으므로 지도 크기·줌·모양·회전이 어떻든 지도와 정확히 겹친다.
 * 화면 읽기는 {@link LunaCompat#captureFramebufferAsync}(통계 캡처와 같은 길)로 몇 틱에 한 번만 한다.
 */
public final class CaveTrace {
	private CaveTrace() {
	}

	private static final int GREEN = 0xFF5CE05C;
	private static final int THRESH = 22;   // 이보다 어두우면 빈 배경(미탐사/단단한 곳)

	/** 한 지도의 읽는 구역(실제 화면 픽셀)과 결과(테두리 가로줄 {x, y, 길이}, 실제 픽셀). */
	private static final class Slot {
		volatile long seen;           // 마지막으로 이 지도가 그려진 시각
		volatile int bx, by, bw, bh, step;
		volatile int[] runs = new int[0];
		volatile int runStep = 1;
	}

	private static final Slot MINI = new Slot(), WORLD = new Slot();
	private static final AtomicBoolean busy = new AtomicBoolean();
	/** 사용자: "Y 60 밑에서만" - 지상(풀밭 지도)에서는 아무것도 안 한다. */
	private static final int MAX_Y = 60;

	private static boolean deep(Minecraft mc) {
		return mc != null && mc.player != null && mc.player.getY() < MAX_Y;
	}

	private static int tick, idle;
	private static double lastX, lastZ;

	/** 지도가 그려질 때마다 부른다(구역 갱신 + 지난번 결과 그리기). box = GUI 좌표 {x, y, w, h}. */
	private static void draw(GuiGraphicsExtractor g, Minecraft mc, Slot s, double bx, double by, double bw, double bh, int step) {
		double gs = mc.getWindow().getGuiScale();
		s.bx = (int) Math.round(bx * gs);
		s.by = (int) Math.round(by * gs);
		s.bw = (int) Math.round(bw * gs);
		s.bh = (int) Math.round(bh * gs);
		s.step = step;
		s.seen = System.currentTimeMillis();
		int[] r = s.runs;
		int st = s.runStep;
		if (r.length == 0) {
			return;
		}
		LunaCompat.guiPush(g);
		try {
			LunaCompat.guiScale(g, (float) (1.0 / gs), (float) (1.0 / gs));
			for (int i = 0; i + 2 < r.length; i += 3) {
				g.fill(r[i], r[i + 1], r[i] + r[i + 2], r[i + 1] + st, GREEN);
			}
		} finally {
			LunaCompat.guiPop(g);
		}
	}

	/** Xaero's Minimap 의 지도 상자 {x, y, w}(GUI). 테두리 안쪽만 읽는다. */
	public static void drawMini(GuiGraphicsExtractor g, Minecraft mc, int[] box) {
		if (box == null || !deep(mc)) {
			return;
		}
		double inset = box[2] * 0.08;   // 틀(테두리) 제외
		draw(g, mc, MINI, box[0] + inset, box[1] + inset, box[2] - inset * 2, box[2] - inset * 2, 2);
	}

	/** Xaero's World Map 전체 화면. */
	public static void drawWorld(GuiGraphicsExtractor g, Minecraft mc) {
		if (!deep(mc)) {
			return;
		}
		int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
		draw(g, mc, WORLD, W * 0.04, H * 0.06, W * 0.92, H * 0.88, 3);
	}

	/** 틱마다. 몇 틱에 한 번, 최근에 그려진 지도 하나를 읽는다. */
	public static void tick(Minecraft mc) {
		if (!deep(mc) || mc.level == null || busy.get()) {
			return;
		}
		// 움직일 때만 자주(10틱), 가만히 있으면 드물게(40틱) - 화면 읽기가 FPS를 깎기 때문
		double px = mc.player.getX(), pz = mc.player.getZ();
		boolean moved = Math.abs(px - lastX) + Math.abs(pz - lastZ) > 0.05;
		lastX = px;
		lastZ = pz;
		if (moved) {
			idle = 0;
		} else {
			idle++;
		}
		if (++tick % (moved || idle < 4 ? 10 : 40) != 0) {
			return;
		}
		long now = System.currentTimeMillis();
		Slot s = now - WORLD.seen < 400 ? WORLD : now - MINI.seen < 400 ? MINI : null;
		if (s == null) {
			return;
		}
		final Slot slot = s;
		final int bx = s.bx, by = s.by, bw = s.bw, bh = s.bh, step = s.step;
		final double gs = mc.getWindow().getGuiScale();
		final int fbW = Math.max(1, mc.getWindow().getWidth()), fbH = Math.max(1, mc.getWindow().getHeight());
		if (!busy.compareAndSet(false, true)) {
			return;
		}
		boolean started = LunaCompat.captureFramebufferAsync(mc, img -> {
			try {
				// 창 크기를 바꾸면 읽은 그림 크기와 창 픽셀이 다를 수 있어 비율로 맞춘다
				double rx = img.getWidth() / (double) fbW, ry = img.getHeight() / (double) fbH;
				int[] res = trace(img, (int) Math.round(bx * rx), (int) Math.round(by * ry), (int) Math.round(bw * rx), (int) Math.round(bh * ry), step, rx, ry, slot == MINI ? 12 * gs : 0);
				slot.runStep = Math.max(1, (int) Math.round(step / ry));
				slot.runs = res;
			} catch (Throwable t) {
				LunaCompat.warnOnce("caveTrace", t);
			} finally {
				try {
					img.close();
				} catch (Throwable ignored) {
				}
				busy.set(false);
			}
		});
		if (!started) {
			busy.set(false);
		}
	}

	private static boolean lit(int p) {
		int a = (p >> 16) & 255, b = p & 255, c = (p >> 8) & 255;
		int mx = Math.max(a, Math.max(b, c)), mn = Math.min(a, Math.min(b, c));
		// 동굴 바닥은 회색(색이 거의 없음). 풀/흙/물처럼 색이 있는 칸은 동굴이 아니다
		return mx >= THRESH && mx - mn <= 14;
	}

	/** 구역을 step 칸씩 건너뛰어 읽고, 가운데에서 이어진 밝은 덩어리의 테두리 줄들을 돌려준다. */
	private static int[] trace(NativeImage img, int bx, int by, int bw, int bh, int step, double rx, double ry, double maskGui) {
		int iw = img.getWidth(), ih = img.getHeight();
		int x0 = Math.max(0, bx), y0 = Math.max(0, by), x1 = Math.min(iw, bx + bw), y1 = Math.min(ih, by + bh);
		int w = (x1 - x0) / step, h = (y1 - y0) / step;
		if (w < 8 || h < 8) {
			return new int[0];
		}
		boolean[] on = new boolean[w * h];
		for (int j = 0; j < h; j++) {
			for (int i = 0; i < w; i++) {
				on[j * w + i] = lit(img.getPixel(x0 + i * step, y0 + j * step));
			}
		}
		// 내 얼굴 표시(미니맵 가운데)의 어두운 픽셀이 동굴로 읽히지 않게 가운데 작은 네모는 비운다
		if (maskGui > 0) {
			double half = maskGui * rx;
			for (int j = 0; j < h; j++) {
				for (int i = 0; i < w; i++) {
					if (Math.abs((i - w / 2) * step) <= half && Math.abs((j - h / 2) * step) <= half) {
						on[j * w + i] = false;
					}
				}
			}
		}
		// 씨앗: 가운데에서 가장 가까운 밝은 칸(반경 안)
		int cx = w / 2, cy = h / 2, seed = -1;
		// 가운데 근처(반경 안)에 닿는 덩어리들 중 가장 큰 것을 내 동굴로 본다(작은 점이나 아이템 점을 잡지 않게)
		int maxR = Math.min(w, h) / 3;
		boolean[] vis = new boolean[w * h];
		int[] q = new int[w * h];
		int qh = 0, qt = 0, bestS = 0, bestE = 0;
		for (int dj = -maxR; dj <= maxR; dj++) {
			for (int di = -maxR; di <= maxR; di++) {
				int i0 = cx + di, j0 = cy + dj;
				if (di * di + dj * dj > maxR * maxR || i0 < 0 || j0 < 0 || i0 >= w || j0 >= h) {
					continue;
				}
				int s0 = j0 * w + i0;
				if (!on[s0] || vis[s0]) {
					continue;
				}
				int start = qt;
				q[qt++] = s0;
				vis[s0] = true;
				while (qh < qt) {
					int c = q[qh++], i = c % w, j = c / w;
					if (i > 0 && on[c - 1] && !vis[c - 1]) {
						vis[c - 1] = true;
						q[qt++] = c - 1;
					}
					if (i < w - 1 && on[c + 1] && !vis[c + 1]) {
						vis[c + 1] = true;
						q[qt++] = c + 1;
					}
					if (j > 0 && on[c - w] && !vis[c - w]) {
						vis[c - w] = true;
						q[qt++] = c - w;
					}
					if (j < h - 1 && on[c + w] && !vis[c + w]) {
						vis[c + w] = true;
						q[qt++] = c + w;
					}
				}
				if (qt - start > bestS) {
					bestS = qt - start;
					bestE = qt;
				}
			}
		}
		if (bestS < 40) {
			return new int[0];
		}
		boolean[] comp = new boolean[w * h];
		for (int k = bestE - bestS; k < bestE; k++) {
			comp[q[k]] = true;
		}
		qt = bestS;
		if (qt > w * h * 0.85) {
			return new int[0];   // 거의 전부면 동굴이 아니라 배경이 밝은 것
		}
		// 구멍 메우기: 지도 밖(가장자리)에서 닿지 않는 어두운 칸(얼굴, 화살표, 기둥 등)은 동굴 안쪽으로 친다
		boolean[] ext = new boolean[w * h];
		qh = 0;
		qt = 0;
		for (int i = 0; i < w; i++) {
			for (int j : new int[]{0, h - 1}) {
				int c = j * w + i;
				if (!comp[c] && !ext[c]) {
					ext[c] = true;
					q[qt++] = c;
				}
			}
		}
		for (int j = 0; j < h; j++) {
			for (int i : new int[]{0, w - 1}) {
				int c = j * w + i;
				if (!comp[c] && !ext[c]) {
					ext[c] = true;
					q[qt++] = c;
				}
			}
		}
		while (qh < qt) {
			int c = q[qh++], i = c % w, j = c / w;
			if (i > 0 && !comp[c - 1] && !ext[c - 1]) {
				ext[c - 1] = true;
				q[qt++] = c - 1;
			}
			if (i < w - 1 && !comp[c + 1] && !ext[c + 1]) {
				ext[c + 1] = true;
				q[qt++] = c + 1;
			}
			if (j > 0 && !comp[c - w] && !ext[c - w]) {
				ext[c - w] = true;
				q[qt++] = c - w;
			}
			if (j < h - 1 && !comp[c + w] && !ext[c + w]) {
				ext[c + w] = true;
				q[qt++] = c + w;
			}
		}
		// 선은 동굴 바깥쪽 한 줄에 긋는다(동굴 칸을 덮지 않으므로 다음에 읽을 때 되먹임이 없다)
		java.util.ArrayList<Integer> out = new java.util.ArrayList<>();
		for (int j = 1; j < h - 1; j++) {
			int runStart = -1;
			for (int i = 0; i <= w; i++) {
				boolean edge = false;
				if (i > 0 && i < w - 1) {
					int c = j * w + i;
					boolean in = comp[c] || !ext[c];
					if (!in) {
						edge = comp[c - 1] || !ext[c - 1] || comp[c + 1] || !ext[c + 1] || comp[c - w] || !ext[c - w] || comp[c + w] || !ext[c + w];
					}
				}
				if (edge) {
					if (runStart < 0) {
						runStart = i;
					}
				} else if (runStart >= 0) {
					out.add((int) Math.round((x0 + runStart * step) / rx));
					out.add((int) Math.round((y0 + j * step) / ry));
					out.add(Math.max(1, (int) Math.round((i - runStart) * step / rx)));
					runStart = -1;
				}
			}
		}
		int[] res = new int[out.size()];
		for (int k = 0; k < res.length; k++) {
			res[k] = out.get(k);
		}
		return res;
	}
}
