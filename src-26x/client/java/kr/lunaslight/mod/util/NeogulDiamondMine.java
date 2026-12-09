package kr.lunaslight.mod.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 49-824차(사용자: "다이아 광산 체크기 - 광산을 간 후로 몇 개를 캤고 몇 분이 흘렀고 여태까지 몇 번 갔는지, 간 횟수는 채팅 로그로 합산해서 이전 것도 포함"):
 * 다이아 광산(다이아 광맥) 방문을 채팅 줄로 센다.
 * <pre>
 *  "다이아 광맥 발견! 3초 뒤에 다이아 광산으로 이동합니다."
 *  "다이아 광산에 도착했습니다! 10초 동안 마음껏 캐주세요."      ← 한 번 간 것으로 센다
 *  "다이아 광맥이 무너졌습니다! 캐던 자리로 돌아갑니다."          ← 끝
 * </pre>
 * 지난 방문 수는 게임 기록(logs)에서 한 번만 센다(지금 실행 중인 latest.log는 빼고 - 지금 것은 직접 센다). 다른 런처 기록까지 합친다.
 * 저장: config/lunaslight/neogul-diamond-mine.json {past, live, scanned, lastMined, lastSec}.
 */
public final class NeogulDiamondMine {
	private NeogulDiamondMine() {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Pattern GZ = Pattern.compile("\\d{4}-\\d{2}-\\d{2}-\\d+\\.log\\.gz");
	private static final Set<String> SEEN_FILES = ConcurrentHashMap.newKeySet();

	private static boolean loaded, dirty;
	private static long past, live;
	private static boolean scanned;
	private static volatile boolean scanning;
	private static long lastMined, lastSec;

	private static volatile boolean inside;
	private static volatile long enteredAt;
	private static volatile long mined;

	private static Path file() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul-diamond-mine.json");
	}

	private static synchronized void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		try {
			Path f = file();
			if (!Files.exists(f)) {
				return;
			}
			JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
			past = o.has("past") ? o.get("past").getAsLong() : 0;
			live = o.has("live") ? o.get("live").getAsLong() : 0;
			scanned = o.has("scanned") && o.get("scanned").getAsBoolean();
			lastMined = o.has("lastMined") ? o.get("lastMined").getAsLong() : 0;
			lastSec = o.has("lastSec") ? o.get("lastSec").getAsLong() : 0;
		} catch (Throwable t) {
			LunaCompat.warnOnce("diaMine:load", t);
		}
	}

	private static synchronized void save() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("past", past);
			o.addProperty("live", live);
			o.addProperty("scanned", scanned);
			o.addProperty("lastMined", lastMined);
			o.addProperty("lastSec", lastSec);
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
			dirty = false;
		} catch (Throwable t) {
			LunaCompat.warnOnce("diaMine:save", t);
		}
	}

	public static boolean inside() {
		return inside;
	}

	public static long minedNow() {
		return mined;
	}

	/** 들어간 지 몇 초. 안 들어가 있으면 0. */
	public static long secondsNow() {
		return inside ? Math.max(0, (System.currentTimeMillis() - enteredAt) / 1000) : 0;
	}

	public static long total() {
		load();
		return past + live;
	}

	public static boolean scanning() {
		return scanning;
	}

	public static long lastMined() {
		load();
		return lastMined;
	}

	public static long lastSeconds() {
		load();
		return lastSec;
	}

	/** 광물을 하나 캤다(NeogulMineAnalysis.record가 다이아 광산 안에서 부름). */
	public static void onMined(int qty) {
		if (inside && qty > 0) {
			mined += qty;
		}
	}

	/** 채팅 줄 하나(기록에 찍히는 줄). */
	public static void onChat(String line) {
		if (line == null || playerChat(line)) {
			return;
		}
		load();
		if (line.contains("다이아 광산에 도착했습니다")) {
			inside = true;
			enteredAt = System.currentTimeMillis();
			mined = 0;
			live++;
			dirty = true;
			save();
		} else if (line.contains("다이아 광맥이 무너졌습니다")) {
			finish();
		}
	}

	/** 끝났다(무너짐, 접속 끊김). */
	public static void finish() {
		if (!inside) {
			return;
		}
		lastMined = mined;
		lastSec = Math.max(0, (System.currentTimeMillis() - enteredAt) / 1000);
		inside = false;
		dirty = true;
		save();
	}

	private static boolean playerChat(String line) {
		return line.contains("[전체]") || line.contains("[귓속말]") || line.contains("[확성기]") || line.contains("[섬]")
				|| line.contains("명)") || line.contains("[질문]") || line.contains("[답변]");
	}

	/** 아직 지난 기록을 안 셌으면 뒤에서 센다(한 번만). */
	public static void scanOnce() {
		load();
		if (scanned || scanning) {
			return;
		}
		scanning = true;
		Thread th = new Thread(() -> {
			try {
				Path dir = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("logs");
				SEEN_FILES.clear();
				long n = scan(dir, false, true);
				try {
					for (Path od : OtherLogDirs.find(dir)) {
						n += scan(od, !OtherLogDirs.known(od), false);
					}
				} catch (Throwable t) {
					LunaCompat.warnOnce("diaMine:others", t);
				}
				synchronized (NeogulDiamondMine.class) {
					past = n;
					scanned = true;
				}
				save();
			} catch (Throwable t) {
				LunaCompat.warnOnce("diaMine:scan", t);
			} finally {
				scanning = false;
			}
		}, "Nova-DiamondMineScan");
		th.setDaemon(true);
		th.start();
	}

	/** dir 안 기록의 도착 줄 수. skipLatest면 latest.log는 빼고(지금 실행 중인 것). */
	private static long scan(Path dir, boolean needVer, boolean skipLatest) throws java.io.IOException {
		if (!Files.isDirectory(dir)) {
			return 0;
		}
		List<Path> list = new ArrayList<>();
		try (var ls = Files.list(dir)) {
			ls.forEach(list::add);
		}
		long n = 0;
		for (Path f : list) {
			String name = f.getFileName().toString();
			boolean gz = GZ.matcher(name).matches();
			if (!gz && !(name.equals("latest.log") && !skipLatest)) {
				continue;
			}
			try {
				if (Files.size(f) > 300L * 1024 * 1024) {
					continue;
				}
				if (!SEEN_FILES.add(name + "|" + Files.size(f))) {
					continue;
				}
				if (needVer && !OtherLogDirs.is26(f)) {
					continue;
				}
				n += countFile(f, gz);
			} catch (Throwable t) {
				LunaCompat.warnOnce("diaMine:file", t);
			}
		}
		return n;
	}

	private static long countFile(Path f, boolean gz) throws java.io.IOException {
		long n = 0;
		try (InputStream in0 = Files.newInputStream(f);
				InputStream in = gz ? new java.util.zip.GZIPInputStream(in0) : in0;
				BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				if (line.contains("[CHAT]") && line.contains("다이아 광산에 도착했습니다") && !playerChat(line)) {
					n++;
				}
			}
		}
		return n;
	}
}
