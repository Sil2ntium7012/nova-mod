package kr.lunaslight.mod.util;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 49-825차(사용자: "내가 속한 동굴은 초록 테두리, 모든 동굴은 최대 크기 회색 테두리"): Xaero 미니맵 위에 동굴 테두리를 그린다.
 * 주변 블록을 직접 읽어 동굴(바닥과 천장이 있는 빈 공간)을 2칸 단위로 기록한다. 기록은 높이가 달라져도 지우지 않고 합쳐서(최대 크기) 쌓는다.
 * 내가 있는 동굴은 내 위치에서 이어진 빈 공간만 따로 찾는다.
 */
public final class CaveOutline {
	private CaveOutline() {
	}

	private static final int R = 64, YR = 30, MAXN = 120000, CAP = 150000;
	private static final Set<Long> all = new HashSet<>();
	private static final Set<Long> cur = new HashSet<>();
	private static Object lastLevel;
	private static int scx, scz;
	private static int tick;
	private static java.lang.reflect.Method zoomM, procM;

	private static long key(int cx, int cz) {
		return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
	}

	private static boolean open(Level lv, BlockPos.MutableBlockPos p) {
		BlockState s = lv.getBlockState(p);
		return s.isAir() || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.getCollisionShape(lv, p).isEmpty();
	}

	/** 위에 천장(굳은 블록 3칸 이상)이 있나 = 동굴 안. */
	private static boolean roofed(Level lv, BlockPos.MutableBlockPos p, int x, int y, int z) {
		for (int d = 1; d <= 10; d++) {
			p.set(x, y + d, z);
			if (!open(lv, p)) {
				for (int k = 1; k <= 2; k++) {
					p.set(x, y + d + k, z);
					if (open(lv, p)) {
						return false;
					}
				}
				return true;
			}
		}
		return false;
	}

	/** 틱마다 호출. 20틱에 한 번 주변을 훑는다. */
	public static void tick(Minecraft mc) {
		if (mc.level == null || mc.player == null) {
			return;
		}
		if (lastLevel != mc.level) {
			lastLevel = mc.level;
			all.clear();
			cur.clear();
		}
		if (++tick % 20 != 0) {
			return;
		}
		Level lv = mc.level;
		int px = mc.player.getBlockX(), py = mc.player.getBlockY(), pz = mc.player.getBlockZ();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		int y0 = Math.max(lv.getMinY() + 1, py - YR), y1 = Math.min(lv.getMaxY() - 2, py + YR);
		// 내가 있는 동굴: 내 위치에서 이어진 빈 공간(내가 천장 아래에 있을 때만)
		cur.clear();
		scx = px;
		scz = pz;
		if (!roofed(lv, p, px, py, pz)) {
			return;
		}
		java.util.ArrayDeque<int[]> q = new java.util.ArrayDeque<>();
		Set<Long> seen = new HashSet<>();
		q.add(new int[]{px, py, pz});
		seen.add(BlockPos.asLong(px, py, pz));
		int n = 0;
		int[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		while (!q.isEmpty() && n < MAXN) {
			int[] c = q.poll();
			n++;
			cur.add(key(c[0], c[2]));
			for (int[] d : dirs) {
				int nx = c[0] + d[0], ny = c[1] + d[1], nz = c[2] + d[2];
				if (Math.abs(nx - px) > R || Math.abs(nz - pz) > R || ny < py - 3 || ny > py + 6) {
					continue;
				}
				p.set(nx, ny, nz);
				if (!lv.hasChunkAt(p) || !open(lv, p) || !seen.add(p.asLong())) {
					continue;
				}
				q.add(new int[]{nx, ny, nz});
			}
		}
		if (n >= MAXN) {
			cur.clear();   // 끝없이 이어지면 동굴이 아니라 열린 공간
		}
	}

	private static double zoomOf(Object session) {
		try {
			if (procM == null) {
				procM = session.getClass().getMethod("getProcessor");
			}
			Object proc = procM.invoke(session);
			if (zoomM == null) {
				zoomM = proc.getClass().getMethod("getMinimapZoom");
			}
			return ((Number) zoomM.invoke(proc)).doubleValue();
		} catch (Throwable t) {
			return 1.0;
		}
	}

	/** 지도 상자({x,y,w}) 안에 테두리를 그린다. 북쪽 고정일 때만 위치가 맞는다. */
	public static void draw(GuiGraphicsExtractor g, Minecraft mc, Object session, int[] box, int scalePct, boolean showAll) {
		if (mc.player == null || box == null || cur.isEmpty()) {
			return;
		}
		double ppb = zoomOf(session) * (box[2] / 64.0) * (scalePct / 100.0);
		if (ppb < 0.4) {
			return;
		}
		double cs = ppb;
		double cx0 = box[0] + box[2] / 2.0, cy0 = box[1] + box[2] / 2.0, half = box[2] / 2.0 * 0.85;
		double px = mc.player.getX(), pz = mc.player.getZ();
		int span = (int) Math.ceil(half / cs) + 2;
		if (span > 200) {
			return;
		}
		int pcx = (int) Math.floor(px), pcz = (int) Math.floor(pz);
		drawSet(g, cur, pcx, pcz, span, px, pz, cx0, cy0, half, cs, 0xFF5CE05C);
	}

	private static boolean has(Set<Long> set, int cx, int cz) {
		return set.contains(key(cx, cz)) || Math.abs(cx - scx) > R || Math.abs(cz - scz) > R;   // 훑은 범위 밖은 선을 긋지 않는다
	}

	private static void drawSet(GuiGraphicsExtractor g, Set<Long> set, int pcx, int pcz, int span, double px, double pz,
			double cx0, double cy0, double half, double cs, int color) {
		for (int dx = -span; dx <= span; dx++) {
			for (int dz = -span; dz <= span; dz++) {
				int cx = pcx + dx, cz = pcz + dz;
				if (!set.contains(key(cx, cz))) {
					continue;
				}
				double sx = cx0 + (cx - px) * cs, sy = cy0 + (cz - pz) * cs;
				int x0 = (int) Math.round(sx), y0 = (int) Math.round(sy);
				int x1 = (int) Math.round(sx + cs), y1 = (int) Math.round(sy + cs);
				int L = (int) Math.round(cx0 - half), Rr = (int) Math.round(cx0 + half);
				int T = (int) Math.round(cy0 - half), B = (int) Math.round(cy0 + half);
				if (x1 <= L || x0 >= Rr || y1 <= T || y0 >= B) {
					continue;
				}
				int a = Math.max(x0, L), b = Math.min(x1, Rr), c = Math.max(y0, T), d = Math.min(y1, B);
				if (!has(set, cx, cz - 1) && y0 >= T) {
					g.fill(a, y0, b, y0 + 1, color);
				}
				if (!has(set, cx, cz + 1) && y1 <= B) {
					g.fill(a, y1 - 1, b, y1, color);
				}
				if (!has(set, cx - 1, cz) && x0 >= L) {
					g.fill(x0, c, x0 + 1, d, color);
				}
				if (!has(set, cx + 1, cz) && x1 <= Rr) {
					g.fill(x1 - 1, c, x1, d, color);
				}
			}
		}
	}

	/** 전체 지도(Xaero World Map): 카메라 위치(camX, camZ)와 배율(scale = 실제 화면 픽셀/블록)로 테두리를 그린다. */
	public static void drawWorld(GuiGraphicsExtractor g, Minecraft mc, double camX, double camZ, double scale) {
		if (cur.isEmpty() || mc.getWindow() == null) {
			return;
		}
		double gs = mc.getWindow().getGuiScale();
		double cs = scale / gs;
		if (cs < 0.3) {
			return;
		}
		int W = mc.getWindow().getGuiScaledWidth(), H = mc.getWindow().getGuiScaledHeight();
		double cx0 = W / 2.0, cy0 = H / 2.0;
		int color = 0xFF5CE05C;
		for (Long k : cur) {
			int cx = (int) (k >> 32), cz = (int) (long) k;
			double sx = cx0 + (cx - camX) * cs, sy = cy0 + (cz - camZ) * cs;
			if (sx < -4 || sy < -4 || sx > W + 4 || sy > H + 4) {
				continue;
			}
			int x0 = (int) Math.round(sx), y0 = (int) Math.round(sy), x1 = Math.max(x0 + 1, (int) Math.round(sx + cs)), y1 = Math.max(y0 + 1, (int) Math.round(sy + cs));
			if (!has(cur, cx, cz - 1)) {
				g.fill(x0, y0, x1, y0 + 1, color);
			}
			if (!has(cur, cx, cz + 1)) {
				g.fill(x0, y1 - 1, x1, y1, color);
			}
			if (!has(cur, cx - 1, cz)) {
				g.fill(x0, y0, x0 + 1, y1, color);
			}
			if (!has(cur, cx + 1, cz)) {
				g.fill(x1 - 1, y0, x1, y1, color);
			}
		}
	}
}
