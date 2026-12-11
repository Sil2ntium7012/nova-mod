package kr.lunaslight.mod.util;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 49-133차(사용자: "너굴 아이템 - 너굴마을에 존재하는 모든 아이템 및 도구 등의 출처, 아이템의 경로를 모두 확인할 수 있음,
 * 모든 정보는 직접 기입 + 위키를 토대로"): 너굴마을 아이템 자료.
 *
 * <p>자료는 모드 안의 {@code assets/lunaslight/neogul/items.json}(위키 기준)을 읽고, 설정 폴더의
 * {@code lunaslight/neogul_items.json}이 있으면 그 위에 덮어쓴다(같은 key는 교체, 제작법은 추가, "replace": true면 통째로 교체).
 *
 * <p>서버 아이템은 리소스팩 모양이라 바닐라 아이콘은 대체품일 뿐이다. 그래서 인벤토리에 <b>이름이 같은 아이템</b>이 들어오면
 * 그 아이템을 그대로 아이콘으로 기억해 쓴다({@link #learn}) - 한 번 들어 본 것은 실제 서버 모양으로 보인다.
 */
public final class NeogulData {

	public record Station(String id, String name, String note, List<String> icons, String model) {
	}

	public record Category(String id, String name, List<String> icons, String model) {
	}

	/** 기본 출처 하나: 어디서(station id) + 덧붙임(몬스터, 확률 등). */
	public record Source(String at, String note) {
	}

	/** 49-391차: model = 너굴마을 리소스팩의 아이템 모델 id(예: nexo:farmer_tool_1). 있으면 그 모양으로 그린다. */
	public record Entry(String key, String name, String cat, List<String> icons, List<Source> from, String model, boolean hidden) {
	}

	public record Ing(String key, int count) {
	}

	public record Recipe(String at, String out, int count, List<Ing> in, String note) {
	}

	private static final String BUNDLED = "/assets/lunaslight/neogul/items.json";

	private static boolean loaded;
	private static final Map<String, Station> STATIONS = new LinkedHashMap<>();
	private static final List<Category> CATEGORIES = new ArrayList<>();
	private static final Map<String, Entry> ITEMS = new LinkedHashMap<>();
	private static final List<Recipe> RECIPES = new ArrayList<>();
	private static final Map<String, List<Recipe>> BY_OUT = new HashMap<>();
	private static final Map<String, List<Recipe>> BY_IN = new HashMap<>();
	private static final Map<String, String> KEY_BY_NAME = new HashMap<>();

	/** 아이콘 캐시(바닐라 대체품) + 게임에서 배운 실제 아이템. */
	private static final Map<String, ItemStack> ICON_CACHE = new HashMap<>();
	private static final Map<String, ItemStack> LEARNED = new HashMap<>();

	private NeogulData() {
	}

	// ==================== 읽기 ====================

	private static synchronized void ensure() {
		if (loaded) {
			return;
		}
		loaded = true;
		STATIONS.clear();
		CATEGORIES.clear();
		ITEMS.clear();
		USES.clear();
		RECIPES.clear();
		try (InputStream in = NeogulData.class.getResourceAsStream(BUNDLED)) {
			if (in != null) {
				merge(read(new InputStreamReader(in, StandardCharsets.UTF_8)));
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogul:bundled", t);
		}
		try {
			Path p = FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul_items.json");
			if (Files.isRegularFile(p)) {
				try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
					JsonObject o = read(r);
					if (o != null && o.has("replace") && o.get("replace").getAsBoolean()) {
						STATIONS.clear();
						CATEGORIES.clear();
						ITEMS.clear();
						RECIPES.clear();
					}
					merge(o);
				}
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogul:override", t);
		}
		index();
	}

	/** 자료를 다시 읽는다(설정 폴더 파일을 고친 뒤). */
	public static synchronized void reload() {
		loaded = false;
		ICON_CACHE.clear();
		MODEL_ICONS.clear();
		ensure();
	}

	private static JsonObject read(Reader r) {
		return new Gson().fromJson(r, JsonObject.class);
	}

	private static List<String> strings(JsonElement e) {
		List<String> out = new ArrayList<>();
		if (e == null || e.isJsonNull()) {
			return out;
		}
		if (e.isJsonArray()) {
			for (JsonElement x : e.getAsJsonArray()) {
				out.add(x.getAsString());
			}
		} else {
			out.add(e.getAsString());
		}
		return out;
	}

	/** "from": ["farm", {"at": "dg_farm", "note": "닭 Lv.1~3 100%"}] 둘 다 받는다. */
	private static List<Source> sources(JsonElement e) {
		List<Source> out = new ArrayList<>();
		if (e == null || e.isJsonNull()) {
			return out;
		}
		JsonArray arr;
		if (e.isJsonArray()) {
			arr = e.getAsJsonArray();
		} else {
			arr = new JsonArray();
			arr.add(e);
		}
		for (JsonElement x : arr) {
			if (x.isJsonObject()) {
				JsonObject o = x.getAsJsonObject();
				out.add(new Source(str(o, "at", ""), str(o, "note", "")));
			} else if (!x.isJsonNull()) {
				out.add(new Source(x.getAsString(), ""));
			}
		}
		return out;
	}

	private static String str(JsonObject o, String k, String def) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() ? def : e.getAsString();
	}

	private static void merge(JsonObject root) {
		if (root == null) {
			return;
		}
		if (root.has("stations")) {
			for (Map.Entry<String, JsonElement> m : root.getAsJsonObject("stations").entrySet()) {
				JsonObject o = m.getValue().getAsJsonObject();
				STATIONS.put(m.getKey(), new Station(m.getKey(), str(o, "name", m.getKey()), str(o, "note", ""), strings(o.get("icon")),
						str(o, "model", null)));
			}
		}
		if (root.has("categories")) {
			for (JsonElement e : root.getAsJsonArray("categories")) {
				JsonObject o = e.getAsJsonObject();
				String id = str(o, "id", "");
				CATEGORIES.removeIf(c -> c.id().equals(id));
				CATEGORIES.add(new Category(id, str(o, "name", id), strings(o.get("icon")), str(o, "model", null)));
			}
		}
		if (root.has("items")) {
			for (JsonElement e : root.getAsJsonArray("items")) {
				JsonObject o = e.getAsJsonObject();
				String key = str(o, "key", null);
				if (key == null) {
					continue;
				}
				ITEMS.put(key, new Entry(key, str(o, "name", key), str(o, "cat", ""), strings(o.get("icon")), sources(o.get("from")),
						str(o, "model", null), o.has("hidden") && o.get("hidden").getAsBoolean()));
				// 49-533차: 위키 기준 사용처(설명 상자의 "사용처" 줄을 이걸로 고쳐 쓴다 - NeogulLoreFix)
				if (o.has("uses")) {
					USES.put(key, strings(o.get("uses")));
				}
			}
		}
		if (root.has("recipes")) {
			for (JsonElement e : root.getAsJsonArray("recipes")) {
				JsonObject o = e.getAsJsonObject();
				List<Ing> ins = new ArrayList<>();
				JsonArray arr = o.has("in") ? o.getAsJsonArray("in") : new JsonArray();
				for (JsonElement x : arr) {
					JsonArray pair = x.getAsJsonArray();
					ins.add(new Ing(pair.get(0).getAsString(), pair.size() > 1 ? pair.get(1).getAsInt() : 1));
				}
				String out = str(o, "out", null);
				if (out != null) {
					RECIPES.add(new Recipe(str(o, "at", "craft"), out, o.has("n") ? o.get("n").getAsInt() : 1, ins, str(o, "note", "")));
				}
			}
		}
	}

	private static void index() {
		BY_OUT.clear();
		BY_IN.clear();
		KEY_BY_NAME.clear();
		for (Recipe r : RECIPES) {
			BY_OUT.computeIfAbsent(r.out(), k -> new ArrayList<>()).add(r);
			for (Ing i : r.in()) {
				List<Recipe> l = BY_IN.computeIfAbsent(i.key(), k -> new ArrayList<>());
				if (!l.contains(r)) {
					l.add(r);
				}
			}
		}
		for (Entry e : ITEMS.values()) {
			KEY_BY_NAME.put(normalize(e.name()), e.key());
		}
	}

	// ==================== 조회 ====================

	public static List<Entry> items() {
		ensure();
		return new ArrayList<>(ITEMS.values());
	}

	/** 49-392차: 목록에 보일 것만(hidden = 조약돌, 막대기 같은 바닐라 재료는 제작법 안에서만 보임). */
	public static List<Entry> listItems() {
		ensure();
		List<Entry> out = new ArrayList<>();
		for (Entry e : ITEMS.values()) {
			if (!e.hidden()) {
				out.add(e);
			}
		}
		return out;
	}

	private static final Map<String, List<String>> USES = new java.util.concurrent.ConcurrentHashMap<>();

	/** 49-533차: 위키 기준 사용처 줄(없으면 null). */
	public static List<String> uses(String key) {
		ensure();
		return key == null ? null : USES.get(key);
	}

	public static Entry get(String key) {
		ensure();
		return key == null ? null : ITEMS.get(key);
	}

	public static List<Category> categories() {
		ensure();
		return Collections.unmodifiableList(CATEGORIES);
	}

	public static Station station(String id) {
		ensure();
		return id == null ? null : STATIONS.get(id);
	}

	/** 이걸 만드는 방법들. */
	public static List<Recipe> recipesFor(String key) {
		ensure();
		return BY_OUT.getOrDefault(key, Collections.emptyList());
	}

	/** 이걸 재료로 쓰는 것들. */
	public static List<Recipe> usesOf(String key) {
		ensure();
		return BY_IN.getOrDefault(key, Collections.emptyList());
	}

	// ==================== 49-432차: 관리자 싱글 테스트 ====================
	// 사용자: "LNR_Sil2ntium 이 계정은 관리자여서 이 계정은 너굴마을 기능이 싱글에서도 보이거나 가능하게 버튼을 따로 넣어줘 서버에".
	// 설정 > 서버 > 너굴마을 카드에 이 계정일 때만 "싱글에서도 켜기" 버튼이 보이고, 켜 두면 싱글 월드를 너굴마을로 친다.
	// 다른 계정이면 저장값이 켜져 있어도 무시. 값은 config/lunaslight/neogul_admin.properties.

	public static final String ADMIN = "LNR_Sil2ntium";
	private static Boolean singleTest;

	/** 지금 계정이 관리자(LNR_Sil2ntium)인가. */
	public static boolean isAdmin(Minecraft client) {
		try {
			return client != null && client.getUser() != null && ADMIN.equalsIgnoreCase(client.getUser().getName());
		} catch (Throwable t) {
			return false;
		}
	}

	private static Path adminFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul_admin.properties");
	}

	/** 저장된 "싱글에서도 켜기" 값. */
	public static synchronized boolean singleTest() {
		if (singleTest == null) {
			singleTest = false;
			try {
				Path p = adminFile();
				if (Files.isRegularFile(p)) {
					java.util.Properties pr = new java.util.Properties();
					try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
						pr.load(r);
					}
					singleTest = Boolean.parseBoolean(pr.getProperty("single", "false"));
				}
			} catch (Throwable t) {
				LunaCompat.warnOnce("neogul:adminLoad", t);
			}
		}
		return singleTest;
	}

	public static synchronized void setSingleTest(boolean on) {
		singleTest = on;
		try {
			Path p = adminFile();
			Files.createDirectories(p.getParent());
			java.util.Properties pr = new java.util.Properties();
			pr.setProperty("single", Boolean.toString(on));
			try (java.io.Writer w = Files.newBufferedWriter(p, StandardCharsets.UTF_8)) {
				pr.store(w, "Nova - 너굴마을 관리자 싱글 테스트");
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogul:adminSave", t);
		}
	}

	/** 관리자 계정 + "싱글에서도 켜기" + 지금 싱글 월드. */
	public static boolean singleActive(Minecraft client) {
		return client != null && singleTest() && isAdmin(client) && LunaCompat.isSinglePlayer(client);
	}

	/** 너굴마을(mcng.kr)에 접속해 있는지 - 서버 주소로 판단. 49-432차: 관리자 싱글 테스트 중이면 싱글도. */
	public static boolean onNeogul(Minecraft client) {
		if (singleActive(client)) {
			return true;
		}
		try {
			String a = LunaCompat.currentServerAddress(client);
			if (a != null && a.toLowerCase(java.util.Locale.ROOT).contains("mcng")) {
				return true;
			}
			return a != null && fallbackNeogul(client);
		} catch (Throwable t) {
			return false;
		}
	}

	// 49-579차(사용자 사진: 허수아비 확률이 편집기에선 예시만, 게임에선 안 뜸 - 주소에 mcng가 없는 주소(IP, 다른 도메인)로 들어온 사람):
	// 주소로 못 알아보면 서버 목록 이름에 "너굴"이 있거나, 서버 리소스팩의 너굴 HUD 글꼴(ng:font/hud.json)이 올라와 있으면 너굴마을로 본다.
	// 리소스 찾기가 가볍지 않아 같은 접속에선 2초에 한 번만 다시 본다.
	private static Object fbConn;
	private static long fbAt;
	private static boolean fbVal;

	private static boolean fallbackNeogul(Minecraft client) {
		Object conn = client.getConnection();
		long now = System.currentTimeMillis();
		if (conn == fbConn && now - fbAt < 2000L) {
			return fbVal;
		}
		boolean v = false;
		try {
			String n = LunaCompat.currentServerName(client);
			v = n != null && (n.contains("너굴") || n.toLowerCase(java.util.Locale.ROOT).contains("neogul"));
		} catch (Throwable ignored) {
		}
		if (!v) {
			try {
				v = client.getResourceManager().getResource(
						net.minecraft.resources.Identifier.fromNamespaceAndPath("ng", "font/hud.json")).isPresent();
			} catch (Throwable ignored) {
			}
		}
		fbConn = conn;
		fbAt = now;
		fbVal = v;
		return v;
	}

	// ==================== 아이콘 ====================

	/** 아이템 아이콘(배운 실제 아이템 우선, 없으면 바닐라 대체품). count가 1보다 크면 그 개수로. */
	public static ItemStack icon(Entry e, int count) {
		if (e == null) {
			return ItemStack.EMPTY;
		}
		// 사용자: "빵 리팩이 안 입혀졌잖아" - 바닐라 빵의 한글 이름도 "빵"이라 인벤토리의 진짜 바닐라 빵이 "배운 모양"으로 들어가 서버 팩 모양을 가렸다.
		// 서버 팩 모델이 있으면 그것을 먼저 쓰고, 없을 때만 배운 모양을 쓴다.
		ItemStack base = modelIcon("i:" + e.key(), e.model());
		if (base == null) {
			base = LEARNED.get(e.key());
		}
		if (base == null) {
			base = ICON_CACHE.computeIfAbsent("i:" + e.key(), k -> vanilla(e.icons()));
		}
		return withCount(base, count);
	}

	// ==================== 49-391차: 너굴마을 리소스팩 모양 ====================
	// 사용자: "너굴마을 리소스팩 이용해서 다 적용 좀 시켜줘". 서버 아이템은 Nexo(아이템 모델 nexo:<id>)라, 자료에 적어 둔 모델 id를
	// 종이 아이템의 item_model 부품에 넣어 그리면 서버 리소스팩이 켜져 있을 때 실제 모양으로 보인다. 팩이 없으면(다른 서버, 거절)
	// 모델이 없어 보라·검정 칸이 되므로, 팩에 그 모델이 있는지 2초마다 한 번 보고 없으면 바닐라 대체품으로.
	private static final Map<String, ItemStack> MODEL_ICONS = new HashMap<>();
	private static long modelCheckAt;
	private static boolean modelPackOn;

	private static ItemStack modelIcon(String cacheKey, String model) {
		if (model == null || model.isEmpty()) {
			return null;
		}
		try {
			long now = System.currentTimeMillis();
			if (now - modelCheckAt > 2000) {
				modelCheckAt = now;
				boolean on = hasItemModel(model);
				if (on != modelPackOn) {
					modelPackOn = on;
					MODEL_ICONS.clear();
				}
			}
			if (!modelPackOn) {
				return null;
			}
			ItemStack st = MODEL_ICONS.get(cacheKey);
			if (st == null) {
				net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(model);
				st = ItemStack.EMPTY;
				if (id != null && hasItemModel(model)) {
					st = new ItemStack(net.minecraft.world.item.Items.PAPER);
					st.set(net.minecraft.core.component.DataComponents.ITEM_MODEL, id);
				}
				MODEL_ICONS.put(cacheKey, st);
			}
			return st.isEmpty() ? null : st;
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogul:model", t);
			return null;
		}
	}

	/** 49-431차: 치장 창 - 모델 id(nexo:&lt;id&gt;)만으로 아이템 모양. 팩이 꺼져 있으면 null. */
	public static ItemStack modelStack(String model) {
		return modelIcon("m:" + model, model);
	}

	/** 지금 켜진 리소스팩에 이 아이템 모델(assets/<ns>/items/<path>.json)이 있나. */
	private static boolean hasItemModel(String model) {
		try {
			net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(model);
			if (id == null) {
				return false;
			}
			net.minecraft.resources.Identifier file = net.minecraft.resources.Identifier.fromNamespaceAndPath(id.getNamespace(), "items/" + id.getPath() + ".json");
			return Minecraft.getInstance().getResourceManager().getResource(file).isPresent();
		} catch (Throwable t) {
			return false;
		}
	}

	/** 49-443차: 이름으로 자료 아이템 찾기(던전 몬스터 창 전리품 아이콘). 없으면 null. */
	public static Entry byName(String name) {
		if (name == null) {
			return null;
		}
		ensure();
		String k = KEY_BY_NAME.get(normalize(name));
		return k == null ? null : ITEMS.get(k);
	}

	/** 49-391차: 게임 아이템이 자료의 어느 아이템인지(이름으로). 없으면 null. */
	public static String keyOf(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return null;
		}
		ensure();
		try {
			return KEY_BY_NAME.get(normalize(stack.getHoverName().getString()));
		} catch (Throwable t) {
			return null;
		}
	}

	public static ItemStack icon(Station s) {
		if (s == null) {
			return ItemStack.EMPTY;
		}
		ItemStack m = modelIcon("s:" + s.id(), s.model());
		return m != null ? m : ICON_CACHE.computeIfAbsent("s:" + s.id(), k -> vanilla(s.icons()));
	}

	public static ItemStack icon(Category c) {
		if (c == null) {
			return ItemStack.EMPTY;
		}
		ItemStack m = modelIcon("c:" + c.id(), c.model());
		return m != null ? m : ICON_CACHE.computeIfAbsent("c:" + c.id(), k -> vanilla(c.icons()));
	}

	/** 아무 바닐라 id 목록에서 먼저 있는 것. */
	public static ItemStack vanilla(List<String> ids) {
		if (ids != null) {
			for (String id : ids) {
				try {
					Item item = LunaCompat.itemById(id);
					if (item != null) {
						return new ItemStack(item);
					}
				} catch (Throwable ignored) {
				}
			}
		}
		Item fallback = LunaCompat.itemById("minecraft:paper");
		return fallback == null ? ItemStack.EMPTY : new ItemStack(fallback);
	}

	private static ItemStack withCount(ItemStack base, int count) {
		if (base.isEmpty() || count <= 1) {
			return base;
		}
		ItemStack c = base.copy();
		c.setCount(Math.min(99, count));
		return c;
	}

	/** 게임에서 본 아이템 - 이름이 자료의 아이템과 같으면 그 모양을 아이콘으로 기억한다. */
	public static void learn(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return;
		}
		ensure();
		String name;
		try {
			name = stack.getHoverName().getString();
		} catch (Throwable t) {
			return;
		}
		String key = KEY_BY_NAME.get(normalize(name));
		if (key == null) {
			return;
		}
		learnLore(key, stack);
		if (LEARNED.containsKey(key)) {
			return;
		}
		ItemStack c = stack.copy();
		c.setCount(1);
		LEARNED.put(key, c);
	}

	// ==================== 49-588차: 게임에서 본 아이템 설명의 쓰임새 ====================
	// 사용자(황금 마늘 바게트 쓰임새 "이 아이템이 쓰이는 곳은 아직 없어요" 사진): "황금 요리 같은 거 가져다 대면 토벌 피로도 줄여 주는데 그런 사용처
	// 만들어 줘야지, 각종 다른 아이템들도 다". 위키에 없는 효과(황금 요리의 토벌 피로도 등)는 서버 아이템 설명에만 있다 - 인벤토리나 상자에서 본
	// 아이템 설명의 "사용처", "효과" 같은 머리 아래 줄("- …")과 "피로도"가 들어간 줄을 기억해 [쓰임새]에 보여 준다.
	// 파일: config/lunaslight/neogul-learned-uses.json (아이템 key → 줄 목록).

	private static final Map<String, List<String>> LORE_USES = new java.util.concurrent.ConcurrentHashMap<>();
	private static final Map<String, Integer> LORE_SEEN = new java.util.concurrent.ConcurrentHashMap<>();
	private static boolean loreLoaded;
	private static final java.util.regex.Pattern USE_HEAD = java.util.regex.Pattern.compile(
		"^(사용처|사용 ?효과|효과|사용 ?방법|사용법|섭취 ?효과|기능)\\s*:?$");

	private static final java.util.regex.Pattern USE_INLINE = java.util.regex.Pattern.compile(
		"^(사용처|사용 ?효과|효과|섭취 ?효과)\\s*:\\s*(.+)$");

	private static Path loreFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul-learned-uses.json");
	}

	private static synchronized void loadLore() {
		if (loreLoaded) {
			return;
		}
		loreLoaded = true;
		try {
			Path p = loreFile();
			if (!Files.isRegularFile(p)) {
				return;
			}
			try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
				JsonObject o = read(r);
				if (o == null) {
					return;
				}
				for (Map.Entry<String, JsonElement> e : o.entrySet()) {
					List<String> l = strings(e.getValue());
					if (!l.isEmpty()) {
						LORE_USES.put(e.getKey(), l);
					}
				}
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogul:loreLoad", t);
		}
	}

	private static synchronized void saveLore() {
		try {
			JsonObject o = new JsonObject();
			for (Map.Entry<String, List<String>> e : new java.util.TreeMap<>(LORE_USES).entrySet()) {
				JsonArray a = new JsonArray();
				e.getValue().forEach(a::add);
				o.add(e.getKey(), a);
			}
			Path p = loreFile();
			Files.createDirectories(p.getParent());
			Files.writeString(p, new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8);
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogul:loreSave", t);
		}
	}

	private static String plainLine(String s) {
		StringBuilder sb = new StringBuilder(s.length());
		s.codePoints().filter(cp -> !((cp >= 0xE000 && cp <= 0xF8FF) || cp >= 0xF0000 || (cp >= 0xA000 && cp <= 0xA4CF)))
			.forEach(sb::appendCodePoint);
		return ChatState.stripFormatting(sb.toString()).trim();
	}

	private static void learnLore(String key, ItemStack stack) {
		try {
			var lore = stack.get(net.minecraft.core.component.DataComponents.LORE);
			if (lore == null) {
				return;
			}
			List<String> raw = new ArrayList<>();
			for (net.minecraft.network.chat.Component c : lore.lines()) {
				raw.add(plainLine(c.getString()));
			}
			int h = raw.hashCode();
			Integer seen = LORE_SEEN.put(key, h);
			if (seen != null && seen == h) {
				return;   // 같은 설명은 다시 안 본다
			}
			List<String> out = new ArrayList<>();
			boolean inBlock = false;
			for (String l : raw) {
				if (l.isEmpty()) {
					inBlock = false;
					continue;
				}
				if (USE_HEAD.matcher(l).matches()) {
					inBlock = true;
					continue;
				}
				java.util.regex.Matcher im = USE_INLINE.matcher(l);
				if (im.matches()) {
					String b = im.group(2).trim();
					if (!b.isEmpty() && !out.contains(b)) {
						out.add(b);
					}
					inBlock = false;
					continue;
				}
				boolean dash = l.startsWith("-") || l.startsWith("└") || l.startsWith("•") || l.startsWith("·");
				String body = dash ? l.substring(1).trim() : l;
				if (inBlock && dash) {
					if (!body.isEmpty() && !out.contains(body)) {
						out.add(body);
					}
					continue;
				}
				inBlock = false;
				if (l.contains("피로도") && !l.contains("획득") && !out.contains(body)) {
					out.add(body);
				}
			}
			if (out.isEmpty()) {
				return;
			}
			loadLore();
			if (!out.equals(LORE_USES.get(key))) {
				LORE_USES.put(key, out);
				saveLore();
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogul:learnLore", t);
		}
	}

	/** 49-588차: 게임에서 본 설명으로 배운 쓰임새 줄(없으면 빈 목록). */
	public static List<String> learnedUses(String key) {
		loadLore();
		List<String> l = key == null ? null : LORE_USES.get(key);
		return l == null ? List.of() : l;
	}

	/** 비교용 이름: 색 코드, 앞의 [말머리], 공백 제거. */
	public static String normalize(String s) {
		String t = ChatState.stripFormatting(s).trim();
		while (t.startsWith("[")) {
			int close = t.indexOf(']');
			if (close < 0) {
				break;
			}
			t = t.substring(close + 1).trim();
		}
		return t.replace(" ", "");
	}
}
