package kr.lunaslight.mod.util;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 49-831차(사용자: "내가 띄운 그림을 어떻게 칠해야 하는지 번호로 알려줘 - 32x32에 칸수를 네가 나눠서 어디에 뭐 칠할지 뜨게").
 * 조각 그림 한 장을 n×n 칸으로 나누고, 칸마다 평균색을 구한 뒤 k가지 색으로 줄여(k-평균) 칸마다 번호를 붙인다.
 * 번호는 많이 쓰는 색부터 1, 2, 3… 이다. 그림이 커서 다른 스레드에서 계산하고, 끝나기 전에는 null.
 */
public final class MapPaint {
	private MapPaint() {
	}

	public static final class Result {
		public final int n;
		/** 칸 번호(1부터). 비어 있는(투명한) 칸은 0. 가로로 먼저, n*n. */
		public final int[] idx;
		/** 번호별 색(0xRRGGBB). 인덱스 0은 번호 1. */
		public final int[] pal;
		/** 번호별 칸 수. */
		public final int[] cnt;

		Result(int n, int[] idx, int[] pal, int[] cnt) {
			this.n = n;
			this.idx = idx;
			this.pal = pal;
			this.cnt = cnt;
		}
	}

	private static final Map<String, Result> DONE = new ConcurrentHashMap<>();
	private static final Set<String> BUSY = ConcurrentHashMap.newKeySet();

	public static void clear() {
		DONE.clear();
	}

	/** 계산이 끝났으면 결과, 아니면 계산을 시작하고 null. 렌더 스레드에서 매 프레임 불러도 된다. */
	public static Result get(int col, int row, int n, int k) {
		String key = col + "," + row + "," + n + "," + k;
		Result r = DONE.get(key);
		if (r != null) {
			return r;
		}
		byte[] b = MapTiles.tileBytes(col, row);
		if (b == null || !BUSY.add(key)) {
			return null;
		}
		Thread th = new Thread(() -> {
			try {
				Result res = compute(b, n, k);
				if (DONE.size() > 24) {
					DONE.clear();
				}
				DONE.put(key, res);
			} catch (Throwable t) {
				LunaCompat.warnOnce("mapPaint", t);
			} finally {
				BUSY.remove(key);
			}
		}, "Nova-MapPaint");
		th.setDaemon(true);
		th.start();
		return null;
	}

	private static Result compute(byte[] png, int n, int k) throws Exception {
		BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
		int w = img.getWidth(), h = img.getHeight();
		int[] r = new int[n * n], g = new int[n * n], bl = new int[n * n];
		boolean[] has = new boolean[n * n];
		List<Integer> cells = new ArrayList<>();
		for (int cy = 0; cy < n; cy++) {
			int y0 = cy * h / n, y1 = Math.max(y0 + 1, (cy + 1) * h / n);
			for (int cx = 0; cx < n; cx++) {
				int x0 = cx * w / n, x1 = Math.max(x0 + 1, (cx + 1) * w / n);
				long sa = 0, sr = 0, sg = 0, sb = 0;
				int cnt = 0;
				for (int y = y0; y < y1 && y < h; y++) {
					for (int x = x0; x < x1 && x < w; x++) {
						int p = img.getRGB(x, y);
						int a = p >>> 24;
						sa += a;
						sr += (long) a * ((p >> 16) & 0xFF);
						sg += (long) a * ((p >> 8) & 0xFF);
						sb += (long) a * (p & 0xFF);
						cnt++;
					}
				}
				int i = cy * n + cx;
				if (cnt > 0 && sa > 0 && sa / (double) (cnt * 255L) >= 0.35) {
					r[i] = (int) (sr / sa);
					g[i] = (int) (sg / sa);
					bl[i] = (int) (sb / sa);
					has[i] = true;
					cells.add(i);
				}
			}
		}
		int[] idx = new int[n * n];
		if (cells.isEmpty()) {
			return new Result(n, idx, new int[0], new int[0]);
		}
		// k-평균: 처음 중심은 가장 먼 점을 차례로 고른다(같은 그림이면 늘 같은 결과).
		int kk = Math.min(k, cells.size());
		int[] cr = new int[kk], cg = new int[kk], cb = new int[kk];
		int first = cells.get(0);
		cr[0] = r[first];
		cg[0] = g[first];
		cb[0] = bl[first];
		int[] dist = new int[n * n];
		Arrays.fill(dist, Integer.MAX_VALUE);
		int made = 1;
		while (made < kk) {
			int best = -1, bd = -1;
			for (int c : cells) {
				int d = d2(r[c], g[c], bl[c], cr[made - 1], cg[made - 1], cb[made - 1]);
				if (d < dist[c]) {
					dist[c] = d;
				}
				if (dist[c] > bd) {
					bd = dist[c];
					best = c;
				}
			}
			if (bd <= 0) {
				break;   // 서로 다른 색이 kk개보다 적다
			}
			cr[made] = r[best];
			cg[made] = g[best];
			cb[made] = bl[best];
			made++;
		}
		kk = made;
		int[] as = new int[n * n];
		for (int it = 0; it < 15; it++) {
			long[] sr = new long[kk], sg = new long[kk], sb = new long[kk];
			int[] sc = new int[kk];
			for (int c : cells) {
				int q = nearest(r[c], g[c], bl[c], cr, cg, cb, kk);
				as[c] = q;
				sr[q] += r[c];
				sg[q] += g[c];
				sb[q] += bl[c];
				sc[q]++;
			}
			boolean moved = false;
			for (int q = 0; q < kk; q++) {
				if (sc[q] > 0) {
					int nr = (int) (sr[q] / sc[q]), ng = (int) (sg[q] / sc[q]), nb = (int) (sb[q] / sc[q]);
					if (nr != cr[q] || ng != cg[q] || nb != cb[q]) {
						moved = true;
					}
					cr[q] = nr;
					cg[q] = ng;
					cb[q] = nb;
				}
			}
			if (!moved) {
				break;
			}
		}
		int[] total = new int[kk];
		for (int c : cells) {
			as[c] = nearest(r[c], g[c], bl[c], cr, cg, cb, kk);
			total[as[c]]++;
		}
		// 많이 쓰는 색부터 1번
		Integer[] order = new Integer[kk];
		for (int q = 0; q < kk; q++) {
			order[q] = q;
		}
		Arrays.sort(order, (a, b) -> total[b] != total[a] ? Integer.compare(total[b], total[a]) : Integer.compare(a, b));
		int used = 0;
		for (int q = 0; q < kk; q++) {
			if (total[order[q]] > 0) {
				used++;
			}
		}
		int[] rank = new int[kk], pal = new int[used], cnt = new int[used];
		int num = 0;
		for (int q = 0; q < kk; q++) {
			int o = order[q];
			if (total[o] > 0) {
				rank[o] = num + 1;
				pal[num] = (cr[o] << 16) | (cg[o] << 8) | cb[o];
				cnt[num] = total[o];
				num++;
			}
		}
		for (int c : cells) {
			idx[c] = rank[as[c]];
		}
		return new Result(n, idx, pal, cnt);
	}

	private static int d2(int r1, int g1, int b1, int r2, int g2, int b2) {
		int dr = r1 - r2, dg = g1 - g2, db = b1 - b2;
		return 2 * dr * dr + 4 * dg * dg + 3 * db * db;   // 눈이 초록에 민감한 만큼 가중
	}

	private static int nearest(int r, int g, int b, int[] cr, int[] cg, int[] cb, int kk) {
		int best = 0, bd = Integer.MAX_VALUE;
		for (int q = 0; q < kk; q++) {
			int d = d2(r, g, b, cr[q], cg[q], cb[q]);
			if (d < bd) {
				bd = d;
				best = q;
			}
		}
		return best;
	}
}
