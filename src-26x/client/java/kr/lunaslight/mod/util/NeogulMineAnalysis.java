package kr.lunaslight.mod.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * 49-823차(사용자: "광물 분석 - 광물마다 y좌표 몇에서 나오는지, 한 번 캐면 보통 몇 개 나오는지, 누적 몇 번 캤는지"):
 * 광산 알림 줄(캔 블록 하나당 한 줄)을 볼 때마다 광물 이름별로 쌓는다 - 캔 횟수, 얻은 개수, 캘 때 높이(Y)별 횟수.
 * 높이는 캘 때 바라보던 블록의 Y(없으면 서 있던 Y). 저장: config/lunaslight/neogul-mine-analysis.json. 지우지 않는다(초기화 버튼만).
 */
public final class NeogulMineAnalysis {
	private NeogulMineAnalysis() {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** 높이를 이만큼 모이면 범위를 보여 준다("분석이 많이 되면 슬슬"). */
	public static final int Y_MIN_SAMPLES = 8;

	private static final class Rec {
		long events, qty, dia;
		final TreeMap<Integer, Integer> y = new TreeMap<>();
		int ySamples;
	}

	private static final Map<String, Rec> DATA = new HashMap<>();
	private static boolean loaded, dirty;
	private static long savedAt;

	// 바라보던 블록 높이(캘 때 알림은 조금 늦게 와서 마지막으로 바라본 것을 쓴다)
	private static int aimY = Integer.MIN_VALUE;
	private static long aimAt;

	private static Path file() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul-mine-analysis.json");
	}

	private static void load() {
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
			for (var e : o.entrySet()) {
				JsonObject r = e.getValue().getAsJsonObject();
				Rec rec = new Rec();
				rec.events = r.has("n") ? r.get("n").getAsLong() : 0;
				rec.qty = r.has("q") ? r.get("q").getAsLong() : 0;
				rec.dia = r.has("d") ? r.get("d").getAsLong() : 0;
				if (r.has("y")) {
					for (var ye : r.getAsJsonObject("y").entrySet()) {
						int c = ye.getValue().getAsInt();
						rec.y.put(Integer.parseInt(ye.getKey()), c);
						rec.ySamples += c;
					}
				}
				DATA.put(e.getKey(), rec);
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("mineAnalysis:load", t);
		}
	}

	/** 매 틱: 캐는 중이면 바라보는 블록의 Y를 기억한다. */
	public static void trackAim(net.minecraft.client.Minecraft mc) {
		try {
			if (mc.player == null || mc.level == null) {
				return;
			}
			if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr
					&& bhr.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
				aimY = bhr.getBlockPos().getY();
				aimAt = System.currentTimeMillis();
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("mineAnalysis:aim", t);
		}
	}

	/** 캔 블록 하나(광물 줄 하나): 이름(머리표 뺀 것), 얻은 개수. */
	public static void record(net.minecraft.client.Minecraft mc, String ore, int qty) {
		load();
		if (ore == null || ore.isEmpty() || qty <= 0) {
			return;
		}
		int y;
		long now = System.currentTimeMillis();
		if (aimY != Integer.MIN_VALUE && now - aimAt < 4000) {
			y = aimY;
		} else if (mc != null && mc.player != null) {
			y = mc.player.getBlockY();
		} else {
			return;
		}
		Rec r = DATA.computeIfAbsent(ore, k -> new Rec());
		r.events++;
		r.qty += qty;
		if (NeogulDiamondMine.inside()) {   // 49-824차: 다이아 광산에서 캔 횟수는 따로
			r.dia++;
			NeogulDiamondMine.onMined(qty);
		}
		r.y.merge(y, 1, Integer::sum);
		r.ySamples++;
		dirty = true;
	}

	/** 10초에 한 번만 저장(틱에서 부름). */
	public static void flush() {
		if (!dirty || System.currentTimeMillis() - savedAt < 10_000) {
			return;
		}
		dirty = false;
		savedAt = System.currentTimeMillis();
		try {
			JsonObject o = new JsonObject();
			for (var e : DATA.entrySet()) {
				JsonObject r = new JsonObject();
				r.addProperty("n", e.getValue().events);
				r.addProperty("q", e.getValue().qty);
				r.addProperty("d", e.getValue().dia);
				JsonObject y = new JsonObject();
				for (var ye : e.getValue().y.entrySet()) {
					y.addProperty(Integer.toString(ye.getKey()), ye.getValue());
				}
				r.add("y", y);
				o.add(e.getKey(), r);
			}
			Files.createDirectories(file().getParent());
			Files.writeString(file(), GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (Throwable t) {
			LunaCompat.warnOnce("mineAnalysis:save", t);
		}
	}

	public static void reset() {
		load();
		DATA.clear();
		dirty = true;
		savedAt = 0;
	}

	/** 누적으로 캔 횟수. 모르면 0. */
	public static long events(String ore) {
		load();
		Rec r = DATA.get(ore);
		return r == null ? 0 : r.events;
	}

	/** 다이아 광산에서 캔 횟수. */
	public static long diaEvents(String ore) {
		load();
		Rec r = DATA.get(ore);
		return r == null ? 0 : r.dia;
	}

	/** 한 번 캘 때 보통 나오는 개수(평균). 5번 미만이면 -1. */
	public static double avg(String ore) {
		load();
		Rec r = DATA.get(ore);
		return r == null || r.events < 5 ? -1 : r.qty / (double) r.events;
	}

	/** 나오는 높이 범위("-12~34") - 가운데 80%(아래 10%, 위 10%는 이상한 값으로 보고 뺌). 덜 모였으면 null. */
	public static String yRange(String ore) {
		load();
		Rec r = DATA.get(ore);
		if (r == null || r.ySamples < Y_MIN_SAMPLES) {
			return null;
		}
		int lo = percentile(r, 0.10), hi = percentile(r, 0.90);
		return lo == hi ? Integer.toString(lo) : lo + "~" + hi;
	}

	private static int percentile(Rec r, double p) {
		long target = Math.max(1, Math.round(r.ySamples * p));
		long acc = 0;
		int last = 0;
		for (var e : r.y.entrySet()) {
			acc += e.getValue();
			last = e.getKey();
			if (acc >= target) {
				return last;
			}
		}
		return last;
	}
}
