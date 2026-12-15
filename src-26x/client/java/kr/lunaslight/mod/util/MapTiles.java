package kr.lunaslight.mod.util;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 49-830차(사용자: "지도10x4.zip - 집파일을 고르면 사진을 원하는 자리에 띄우고, 화살표로 메인 사진을 바꾸고, 바꿀 때 전체 사진을 흐리게 + 보는 곳만 밝게"):
 * 지도 조각 압축 파일 읽기. 이름이 {@code 지도_NN_가로X_세로Y.png}인 조각들과 {@code 00_전체.png}(전체 그림)를 읽는다.
 * 압축 파일 크기가 작아(수 MB) 바이트로 들고 있다가, 보는 조각만 그림으로 풀어 올리고 오래된 것은 내린다(그림 40장을 한꺼번에 올리지 않는다).
 */
public final class MapTiles {
	private MapTiles() {
	}

	public static final class Tex {
		public final Identifier id;
		public final int w, h;

		Tex(Identifier id, int w, int h) {
			this.id = id;
			this.w = w;
			this.h = h;
		}
	}

	private static final Pattern TILE = Pattern.compile("지도_(\\d+)_가로(\\d+)_세로(\\d+)\\.png", Pattern.CASE_INSENSITIVE);
	private static final int KEEP = 6;

	private static volatile String wanted = "";
	private static volatile String loaded = "";
	private static volatile boolean loading;
	private static volatile int cols, rows;
	private static volatile String error;
	private static volatile Map<Integer, byte[]> tiles = new HashMap<>();
	private static volatile byte[] overview;
	private static final LinkedHashMap<String, Tex> CACHE = new LinkedHashMap<>(16, 0.75f, true);
	private static int seq;

	public static int cols() {
		return cols;
	}

	public static int rows() {
		return rows;
	}

	public static String error() {
		return error;
	}

	public static boolean ready() {
		return !loading && cols > 0 && rows > 0 && !tiles.isEmpty();
	}

	/** 압축 파일 경로가 바뀌었으면 다른 스레드에서 새로 읽는다. 렌더 스레드에서 매 프레임 불러도 된다. */
	public static void ensure(String path) {
		path = path == null ? "" : path.trim();
		if (path.equals(wanted) || loading) {
			return;
		}
		wanted = path;
		clearTextures();
		MapPaint.clear();
		tiles = new HashMap<>();
		overview = null;
		cols = rows = 0;
		error = null;
		loaded = "";
		if (path.isEmpty()) {
			return;
		}
		loading = true;
		final String p = path;
		Thread th = new Thread(() -> {
			try {
				read(Path.of(p));
				loaded = p;
			} catch (Throwable t) {
				error = "그림 압축 파일을 읽지 못했습니다";
				LunaCompat.warnOnce("mapTiles:read", t);
			} finally {
				loading = false;
			}
		}, "Nova-MapTiles");
		th.setDaemon(true);
		th.start();
	}

	private static void read(Path file) throws Exception {
		if (!Files.isRegularFile(file)) {
			throw new java.io.FileNotFoundException(file.toString());
		}
		Map<Integer, byte[]> found = null;
		for (Charset cs : new Charset[]{StandardCharsets.UTF_8, Charset.forName("x-windows-949")}) {
			Map<Integer, byte[]> m = new HashMap<>();
			byte[] ov = null;
			int c = 0, r = 0;
			try (ZipFile z = new ZipFile(file.toFile(), cs)) {
				var en = z.entries();
				while (en.hasMoreElements()) {
					ZipEntry e = en.nextElement();
					if (e.isDirectory()) {
						continue;
					}
					String name = e.getName().substring(e.getName().lastIndexOf('/') + 1);
					Matcher mt = TILE.matcher(name);
					boolean isOverview = !mt.matches() && name.toLowerCase(java.util.Locale.ROOT).endsWith(".png")
						&& (name.startsWith("00") || name.contains("전체"));
					if (!mt.matches() && !isOverview) {
						continue;
					}
					byte[] data;
					try (InputStream in = z.getInputStream(e)) {
						data = in.readAllBytes();
					}
					if (isOverview) {
						ov = data;
					} else {
						int x = Integer.parseInt(mt.group(2)), y = Integer.parseInt(mt.group(3));
						m.put(key(x, y), data);
						c = Math.max(c, x);
						r = Math.max(r, y);
					}
				}
			}
			if (!m.isEmpty()) {
				found = m;
				overview = ov;
				cols = c;
				rows = r;
				break;
			}
		}
		if (found == null) {
			throw new IllegalStateException("조각 그림(지도_NN_가로X_세로Y.png)이 없음");
		}
		tiles = found;
	}

	private static int key(int col, int row) {
		return col * 1000 + row;
	}

	public static boolean hasTile(int col, int row) {
		return tiles.containsKey(key(col, row));
	}

	/** (가로, 세로) 조각 그림. 1부터. 없으면 null. 렌더 스레드에서만. */
	public static Tex tile(Minecraft client, int col, int row) {
		byte[] b = tiles.get(key(col, row));
		int th = targetH / 16 * 16;   // 크기가 조금씩 바뀔 때마다 다시 만들지 않게 16 단위로
		return b == null ? null : texture(client, "t" + col + "_" + row + "@" + th, b, th);
	}

	/** 조각 그림 PNG 원본(번호 칠하기 계산용). 없으면 null. */
	public static byte[] tileBytes(int col, int row) {
		return tiles.get(key(col, row));
	}

	/** 전체 그림(없으면 null). */
	public static Tex overview(Minecraft client) {
		byte[] b = overview;
		return b == null ? null : texture(client, "ov", b);
	}

	/**
	 * 49-838차(사용자 사진: "격자가 왜 이래" - 가는 격자선이 끊기고 번호가 뭉개짐): 원본이 화면에 그리는 크기보다 훨씬 크면 그냥 줄여 그릴 때 선이 군데군데 빠진다.
	 * 모듈이 매 프레임 화면에 그릴 높이(픽셀)를 알려 주면, 그보다 크게 불러온 그림은 그 크기로 한 번 줄여서(올림 보간) 올린다.
	 */
	public static volatile int targetH;

	private static Tex texture(Minecraft client, String key, byte[] bytes) {
		return texture(client, key, bytes, 0);
	}

	private static Tex texture(Minecraft client, String key, byte[] bytes, int fitH) {
		Tex hit = CACHE.get(key);
		if (hit != null) {
			return hit;
		}
		try {
			NativeImage img = NativeImage.read(new ByteArrayInputStream(bytes));
			int w = pngSize(bytes, 16), h = pngSize(bytes, 20);
			if (fitH >= 64 && h > fitH * 1.25 && w > 0) {
				int nw = Math.max(1, Math.round(w * (fitH / (float) h)));
				NativeImage small = new NativeImage(nw, fitH, false);
				img.resizeSubRectTo(0, 0, w, h, small);
				img.close();
				img = small;
				w = nw;
				h = fitH;
			}
			Identifier id = LunaCompat.registerImageTexture(client, "maptiles/" + key + "_" + (seq++), img);
			if (id == null || w <= 0 || h <= 0) {
				return null;
			}
			Tex t = new Tex(id, w, h);
			CACHE.put(key, t);
			while (CACHE.size() > KEEP) {
				String victim = null;
				for (String k : CACHE.keySet()) {
					if (!"ov".equals(k)) {
						victim = k;
						break;
					}
				}
				if (victim == null) {
					break;
				}
				LunaCompat.unregisterImageTexture(client, CACHE.get(victim).id, null);
				CACHE.remove(victim);
			}
			return t;
		} catch (Throwable t) {
			LunaCompat.warnOnce("mapTiles:tex", t);
			return null;
		}
	}

	private static int pngSize(byte[] b, int off) {
		return b.length < off + 4 ? 0 : ((b[off] & 0xFF) << 24) | ((b[off + 1] & 0xFF) << 16) | ((b[off + 2] & 0xFF) << 8) | (b[off + 3] & 0xFF);
	}

	/** 올려 둔 그림을 모두 내린다(경로가 바뀔 때, 기능을 끌 때). */
	public static void clearTextures() {
		Minecraft mc = Minecraft.getInstance();
		for (Tex t : CACHE.values()) {
			LunaCompat.unregisterImageTexture(mc, t.id, null);
		}
		CACHE.clear();
	}
}
