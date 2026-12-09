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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 49-826차(사용자: "돋보기 효과로 요리용 석탄 N개가 절약 되었습니다 메시지로 아낀 개수를 알 수 있는 명령어"): 절약한 요리용 석탄 합계.
 * 채팅 줄 "[요리] ... 돋보기 효과로 요리용 석탄 4개가 절약 되었습니다."의 개수를 더한다.
 * 지난 합계는 게임 기록(logs, 다른 런처 기록 포함)에서 한 번만 세고(지금 실행 중인 latest.log는 빼고), 지금부터는 직접 센다.
 * 저장: config/lunaslight/neogul-coal-saved.json {pastSum, pastN, liveSum, liveN, scanned}.
 */
public final class NeogulCoalSaved {
	private NeogulCoalSaved() {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Pattern GZ = Pattern.compile("\\d{4}-\\d{2}-\\d{2}-\\d+\\.log\\.gz");
	private static final Pattern SAVED = Pattern.compile("요리용 석탄 ([\\d,]+)개가 절약");
	private static final Set<String> SEEN_FILES = ConcurrentHashMap.newKeySet();

	private static boolean loaded, scanned;
	private static long pastSum, pastN, liveSum, liveN;
	private static volatile boolean scanning;

	private static Path file() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul-coal-saved.json");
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
			pastSum = o.has("pastSum") ? o.get("pastSum").getAsLong() : 0;
			pastN = o.has("pastN") ? o.get("pastN").getAsLong() : 0;
			liveSum = o.has("liveSum") ? o.get("liveSum").getAsLong() : 0;
			liveN = o.has("liveN") ? o.get("liveN").getAsLong() : 0;
			scanned = o.has("scanned") && o.get("scanned").getAsBoolean();
		} catch (Throwable t) {
			LunaCompat.warnOnce("coalSaved:load", t);
		}
	}

	private static synchronized void save() {
		try {
			JsonObject o = new JsonObject();
			o.addProperty("pastSum", pastSum);
			o.addProperty("pastN", pastN);
			o.addProperty("liveSum", liveSum);
			o.addProperty("liveN", liveN);
			o.addProperty("scanned", scanned);
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (Throwable t) {
			LunaCompat.warnOnce("coalSaved:save", t);
		}
	}

	/** 지금까지 절약한 요리용 석탄 합계(지난 기록 + 이번부터). */
	public static long total() {
		load();
		return pastSum + liveSum;
	}

	/** 절약 메시지가 뜬 횟수. */
	public static long times() {
		load();
		return pastN + liveN;
	}

	public static boolean scanning() {
		return scanning;
	}

	/** 합계를 처음부터 다시(지난 기록도 다시 센다). */
	public static synchronized void reset() {
		load();
		pastSum = pastN = liveSum = liveN = 0;
		scanned = false;
		save();
		scanOnce();
	}

	private static boolean playerChat(String line) {
		return line.contains("[전체]") || line.contains("[귓속말]") || line.contains("[확성기]") || line.contains("[섬]")
				|| line.contains("명)") || line.contains("[질문]") || line.contains("[답변]");
	}

	/** 채팅 줄 하나. */
	public static void onChat(String line) {
		if (line == null || !line.contains("절약") || playerChat(line)) {
			return;
		}
		Matcher m = SAVED.matcher(line);
		if (!m.find()) {
			return;
		}
		load();
		try {
			synchronized (NeogulCoalSaved.class) {
				liveSum += Long.parseLong(m.group(1).replace(",", ""));
				liveN++;
			}
			save();
		} catch (NumberFormatException ignored) {
		}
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
				long[] acc = scan(dir, false, true);
				try {
					for (Path od : OtherLogDirs.find(dir)) {
						long[] a = scan(od, !OtherLogDirs.known(od), false);
						acc[0] += a[0];
						acc[1] += a[1];
					}
				} catch (Throwable t) {
					LunaCompat.warnOnce("coalSaved:others", t);
				}
				synchronized (NeogulCoalSaved.class) {
					pastSum = acc[0];
					pastN = acc[1];
					scanned = true;
				}
				save();
			} catch (Throwable t) {
				LunaCompat.warnOnce("coalSaved:scan", t);
			} finally {
				scanning = false;
			}
		}, "Nova-CoalSavedScan");
		th.setDaemon(true);
		th.start();
	}

	private static long[] scan(Path dir, boolean needVer, boolean skipLatest) throws java.io.IOException {
		long[] acc = new long[2];
		if (!Files.isDirectory(dir)) {
			return acc;
		}
		List<Path> list = new ArrayList<>();
		try (var ls = Files.list(dir)) {
			ls.forEach(list::add);
		}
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
				countFile(f, gz, acc);
			} catch (Throwable t) {
				LunaCompat.warnOnce("coalSaved:file", t);
			}
		}
		return acc;
	}

	private static void countFile(Path f, boolean gz, long[] acc) throws java.io.IOException {
		try (InputStream in0 = Files.newInputStream(f);
				InputStream in = gz ? new java.util.zip.GZIPInputStream(in0) : in0;
				BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				if (!line.contains("[CHAT]") || !line.contains("절약") || playerChat(line)) {
					continue;
				}
				Matcher m = SAVED.matcher(line);
				if (m.find()) {
					try {
						acc[0] += Long.parseLong(m.group(1).replace(",", ""));
						acc[1]++;
					} catch (NumberFormatException ignored) {
					}
				}
			}
		}
	}
}
