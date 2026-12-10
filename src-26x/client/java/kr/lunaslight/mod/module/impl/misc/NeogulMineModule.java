package kr.lunaslight.mod.module.impl.misc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import kr.lunaslight.mod.gui.LunaDraw;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.impl.inventory.ItemPickupToastModule;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulData;
import kr.lunaslight.mod.util.NeogulDungeonHud;
import kr.lunaslight.mod.util.NeogulMineFeed;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 49-608차(사용자 사진: 광산에서 캐면 인벤토리 대신 광물 창고로 바로 들어가서 화면 가운데 "돌 1개 +"만 뜨고 아이템 획득이 안 뜸, 광물 창고 사진 -
 * "광물 창고 개수를 토대로 가진 개수 뜨고, 켜면 광창을 열라고 화면에 띄우고, 빼면 뺀 것도 기억, 너굴 기능, 켜면 가운데 알림은 안 뜨게,
 * 오팔 아쿠아마린 루비 페리도트 사파이어는 획득을 강조하고 서브타이틀 쪽에 몇 개 나왔다고" / "대신 아이템 획득이 켜져 있어야 해"):
 * <b>광물 획득</b>.
 * <ul>
 *   <li>서버 광산 알림 줄에서 새로 얻은 것({@link NeogulMineFeed})을 아이템 획득 줄로 띄운다. 보유 개수 = 광물 창고 개수 + 그 뒤로 얻은 것.</li>
 *   <li>광물 창고(/광물창고) 화면이 열려 있는 동안 칸 설명의 "보관 수량 : N개"를 계속 읽어 기억한다(꺼낸 것도 그대로 반영). 섬 광물창고는 따로라 안 읽는다.</li>
 *   <li>한 번도 안 열었으면 화면 위쪽에 "광물 창고를 한 번 열어 주세요".</li>
 *   <li>켜져 있고 아이템 획득도 켜져 있으면 서버 알림(화면 가운데 오른쪽)은 숨긴다(NeogulDungeonHud.hideMine).</li>
 *   <li>보석 5가지(오팔, 아쿠아마린, 루비, 페리도트, 사파이어)는 획득 줄을 금색으로, 화면 가운데 아래(서브타이틀 자리)에 "루비 수정 2개 나왔어요!".</li>
 * </ul>
 * 아이템 획득이 꺼져 있으면 아무것도 안 바꾼다(서버 알림 그대로).
 */
public class NeogulMineModule extends Module {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Pattern STORED = Pattern.compile("보관\\s*수량\\s*[:：]\\s*([\\d,]+)\\s*개(?:\\s*/\\s*([\\d,]+)\\s*개)?");

	/** 광산 알림 그림 이름 → 보통 이름(광물 창고를 안 열었을 때). */
	private static final Map<String, String> KO = new HashMap<>();
	/** 너굴 광물(ng118~123) → 광물 창고 이름에서 찾을 낱말. */
	private static final Map<String, String> NG_WORD = new HashMap<>();
	/** 그림이 없을 때 쓸 바닐라 아이템. */
	private static final Map<String, Item> NG_ICON = new HashMap<>();
	private static final Map<String, String> NG_KEY = Map.of("ng118", "cook_coal", "ng119", "opal", "ng120", "aquamarine", "ng121", "ruby",
			"ng122", "sapphire", "ng123", "peridot");
	private static final Set<String> GEMS = Set.of("ng119", "ng120", "ng121", "ng122", "ng123");
	private static final Map<String, Integer> GEM_COLOR = Map.of("ng119", 0xFFEDE7F6, "ng120", 0xFF7FE3F0, "ng121", 0xFFFF6B86,
			"ng122", 0xFF7D9BFF, "ng123", 0xFF7EE08A);

	static {
		String[][] ko = {{"stone", "돌"}, {"cobblestone", "조약돌"}, {"cobbled_deepslate", "심층암 조약돌"}, {"deepslate", "심층암"},
				{"sandstone", "사암"}, {"coal", "석탄"}, {"coal_ore", "석탄 광석"}, {"copper_ingot", "구리 주괴"}, {"copper_ore", "구리 광석"},
				{"raw_copper", "구리 원석"}, {"iron_ingot", "철 주괴"}, {"iron_ore", "철 광석"}, {"raw_iron", "철 원석"}, {"gold_ingot", "금 주괴"},
				{"gold_ore", "금 광석"}, {"raw_gold", "금 원석"}, {"diamond", "다이아몬드"}, {"diamond_ore", "다이아몬드 광석"},
				{"emerald", "에메랄드"}, {"emerald_ore", "에메랄드 광석"}, {"lapis_lazuli", "청금석"}, {"lapis_ore", "청금석 광석"},
				{"ng118", "요리용 석탄"}, {"ng119", "오팔 조각"}, {"ng120", "아쿠아마린"}, {"ng121", "루비 수정"}, {"ng122", "사파이어"},
				{"ng123", "페리도트"}};
		for (String[] k : ko) {
			KO.put(k[0], k[1]);
		}
		NG_WORD.put("ng118", "요리용");
		NG_WORD.put("ng119", "오팔");
		NG_WORD.put("ng120", "아쿠아마린");
		NG_WORD.put("ng121", "루비");
		NG_WORD.put("ng122", "사파이어");
		NG_WORD.put("ng123", "페리도트");
		NG_ICON.put("ng118", Items.CHARCOAL);
		NG_ICON.put("ng119", Items.QUARTZ);
		NG_ICON.put("ng120", Items.PRISMARINE_CRYSTALS);
		NG_ICON.put("ng121", Items.REDSTONE);
		NG_ICON.put("ng122", Items.LAPIS_LAZULI);
		NG_ICON.put("ng123", Items.EMERALD);
	}

	private final Map<String, Integer> counts = new LinkedHashMap<>();
	/** 49-612차: 창고 한도(보관 수량 N개 / 한도), 꽉 차서 인벤토리로 가는 중인 것. */
	private final Map<String, Integer> maxes = new HashMap<>();
	private final java.util.Set<String> full = new java.util.HashSet<>();
	private final Map<String, JsonElement> iconRaw = new LinkedHashMap<>();
	private final Map<String, ItemStack> icons = new HashMap<>();
	/** 49-635차: 창고 화면에서 읽은 이름(칸 이름) - 그림 읽기와 따로 저장(그림을 못 읽어도 창고 이름인 건 남게). */
	private final java.util.Set<String> store = new java.util.LinkedHashSet<>();
	private boolean opened, loaded, dirty;
	private long dirtyAt;
	/**
	 * 49-815차(카롱: 미리보기에 요리용 석탄 1,100개로 보였는데 서버 기록은 770개 - "노바 클라이언트에서 개수를 표기하는 데에서 오류"):
	 * 미리보기 개수는 창고 화면을 읽은 값에 알림 줄로 본 획득을 더한 "셈"이다. 창고를 마지막으로 읽은 때를 적어 두고 오래됐으면 제목에 알린다.
	 */
	private long syncAt;

	/** 창고를 마지막으로 직접 읽은 지 얼마나 됐는지("35분 전 확인", "3시간 전 확인"). 10분 안이거나 모르면 빈 글. */
	public static String syncNote() {
		NeogulMineModule m = instance;
		if (m == null || m.syncAt <= 0) {
			return "";
		}
		long min = (System.currentTimeMillis() - m.syncAt) / 60_000;
		if (min < 10) {
			return "";
		}
		return min < 60 ? min + "분 전 확인" : min < 48 * 60 ? (min / 60) + "시간 전 확인" : (min / 1440) + "일 전 확인";
	}
	private Object lastConn;
	private int readTick;
	// 49-629차(사용자: "아이템 모두 꺼내기나 따로 꺼내기 했을 때 광창 미리보기가 안 바뀜"): 창고에서 꺼낼 때.
	// 꺼내기 창(한 광물만 보이는 창)도 읽고, 창고를 본 뒤 상자 창이 이어지는 동안(+닫고 1.5초) 인벤토리에 그 광물이 늘면 창고에서 뺀다.
	private long withdrawUntil;
	private Map<String, Integer> invLast;
	/** 창 설명에서 마지막으로 읽은 값, 그 값 이후 꺼낸 개수(서버가 설명을 안 고쳐 줘도 4틱마다 옛 값으로 되돌아가지 않게). */
	private final Map<String, Integer> loreVal = new HashMap<>();
	private final Map<String, Integer> pend = new HashMap<>();

	/** 설명에 적힌 값 v → 실제로 쓸 개수(같은 값이 계속 보이면 그 뒤로 꺼낸 만큼 뺀다, 값이 바뀌면 서버 값 그대로). */
	private int applyLore(String name, int v) {
		Integer lv = loreVal.put(name, v);
		Integer pd = pend.get(name);
		if (lv != null && lv == v && pd != null) {
			return Math.max(0, v - pd);
		}
		pend.remove(name);
		return v;
	}

	/** exp[0] = 그 보석으로 받은 채광 경험치(49-649차: 사용자 "오팔 조각 개당으로 경험치니까 알아서 계산" - 개당 값 x 개수). */
	private record Gem(String name, int color, int[] n, long[] at, double[] exp) {
	}


	private final List<Gem> gems = new ArrayList<>();

	/** 49-823차(사용자: "서버에서도 세부적으로 기능 나눠줘"): 광물 획득의 세부 켜기/끄기. */
	private final kr.lunaslight.mod.module.setting.BooleanSetting hideNotice = register(new kr.lunaslight.mod.module.setting.BooleanSetting(
			"hide_notice", "서버 광산 알림 숨기기", "서버가 화면 가운데 오른쪽에 띄우는 광산 알림을 숨기고 아이템 획득 줄로 대신합니다.", true));
	private final kr.lunaslight.mod.module.setting.BooleanSetting gemAlert = register(new kr.lunaslight.mod.module.setting.BooleanSetting(
			"gem_alert", "보석 획득 강조", "오팔 조각, 아쿠아마린, 루비 수정, 페리도트, 사파이어를 얻으면 화면 가운데 아래에 크게 알려 줍니다.", true));

	public NeogulMineModule() {
		super("neogul_mine", "광물 획득", ModuleCategory.SERVER,
				"광산에서 캔 광물을 아이템 획득에 광물 창고 개수와 함께 표시 | 보석은 강조 (아이템 획득이 켜져 있어야 합니다)");
		serverGroup("너굴마을");
		newFeature("49-608");
		instance = this;
		NeogulMineFeed.listener = this::onGain;
		kr.lunaslight.mod.util.ChatState.addLoggedListener(this::onChatLine);   // 49-727차
		NeogulDungeonHud.mineGain = null;   // 49-649차: 보석 경험치는 개당 값으로 계산(서버 경험치 알림과 엮지 않음)
		NeogulDungeonHud.hideMine = () -> working() && hideNotice.get();
		ItemPickupToastModule.externalOverflow = (name, n) -> {
			// 창고가 꽉 차 인벤토리로 들어온 것 - 창고 개수에 더했던 걸 되돌리고, 창고를 다시 볼 때까지 그 광물은 창고 줄을 안 띄운다
			if (name == null) {
				return;
			}
			if (opened && counts.containsKey(name)) {
				counts.put(name, Math.max(0, counts.get(name) - n));
				markDirty();
			}
			long[] rg0 = recent.remove(name);
			if (rg0 != null) {
				kr.lunaslight.mod.util.LunaStats.addOre(statName(name), -Math.min(n, rg0[0]));   // 창고가 아니라 인벤토리로 간 것
			}
			full.add(name);
		};
	}

	/** 켜져 있고, 아이템 획득도 켜져 있고, 너굴마을. */
	private boolean working() {
		return isEnabled() && ItemPickupToastModule.on() && client.player != null && NeogulData.onNeogul(client);
	}

	// ==================== 저장 ====================

	private Path file() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul-mine-storage.json");
	}

	private void ensureLoaded() {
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
			opened = o.has("opened") && o.get("opened").getAsBoolean();
			syncAt = o.has("syncAt") ? o.get("syncAt").getAsLong() : 0;
			if (o.has("counts")) {
				for (var e : o.getAsJsonObject("counts").entrySet()) {
					counts.put(e.getKey(), e.getValue().getAsInt());
				}
			}
			if (o.has("maxes") && o.get("maxes").isJsonObject()) {   // 49-824차(사용자: "열어야 가득 찼다고 뜨고"): 한도도 기억해 둔다
				for (var e : o.getAsJsonObject("maxes").entrySet()) {
					maxes.put(e.getKey(), e.getValue().getAsInt());
				}
			}
			if (o.has("icons")) {
				for (var e : o.getAsJsonObject("icons").entrySet()) {
					iconRaw.put(e.getKey(), e.getValue());
					iconJson.put(e.getKey(), e.getValue());
				}
			}
			if (o.has("store") && o.get("store").isJsonArray()) {   // 49-635차
				for (var e : o.getAsJsonArray("store")) {
					store.add(e.getAsString());
				}
			} else {
				store.addAll(iconRaw.keySet());
			}
			if (dedupe()) {   // 49-631차
				markDirty();
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulMine:load", t);
		}
	}

	private com.mojang.serialization.DynamicOps<JsonElement> ops() {
		return client.level == null ? null : client.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
	}

	private void save() {
		dirty = false;
		try {
			JsonObject o = new JsonObject();
			o.addProperty("opened", opened);
			o.addProperty("syncAt", syncAt);
			JsonObject c = new JsonObject();
			for (var e : counts.entrySet()) {
				c.addProperty(e.getKey(), e.getValue());
			}
			o.add("counts", c);
			JsonObject mxo = new JsonObject();
			for (var e : maxes.entrySet()) {
				mxo.addProperty(e.getKey(), e.getValue());
			}
			o.add("maxes", mxo);
			var ops = ops();
			iconJson.putAll(iconRaw);
			if (ops != null) {
				for (var e : icons.entrySet()) {
					try {
						ItemStack.CODEC.encodeStart(ops, e.getValue()).result().ifPresent(j -> iconJson.put(e.getKey(), j));
					} catch (Throwable ignored) {
					}
				}
			}
			JsonObject ic = new JsonObject();
			for (var e : iconJson.entrySet()) {
				ic.add(e.getKey(), e.getValue());   // 49-651차: 못 적은 그림도 지난 저장본으로
			}
			o.add("icons", ic);
			com.google.gson.JsonArray sa = new com.google.gson.JsonArray();
			for (String n : store) {
				sa.add(n);
			}
			o.add("store", sa);   // 49-635차
			Path f = file();
			Files.createDirectories(f.getParent());
			Files.writeString(f, GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulMine:save", t);
		}
	}

	private void markDirty() {
		if (!dirty) {
			dirtyAt = System.currentTimeMillis();
		}
		dirty = true;
	}

	/**
	 * 49-651차(사용자: "가끔 광창 안 열면 다 돌로 보이고 그래"): 저장해 둔 칸 그림을 한 번 못 풀면(접속 직후 등록부가 덜 왔을 때) 저장본을 지워 버려
	 * 창고를 다시 열 때까지 돌 그림이었다. 이제 못 풀면 저장본은 두고 2초 뒤 다시 풀고, 그동안은 이름으로 짐작한 그림을 쓴다.
	 * 저장할 때 월드가 없어 그림을 못 적으면 지난 저장본(iconJson)을 그대로 적는다.
	 */
	private final Map<String, JsonElement> iconJson = new HashMap<>();
	private long iconRetryAt;

	private ItemStack icon(String name) {
		ItemStack st = icons.get(name);
		if (st != null) {
			return st;
		}
		JsonElement raw = iconRaw.get(name);
		var ops = ops();
		long now = System.currentTimeMillis();
		if (raw != null && ops != null && now >= iconRetryAt) {
			try {
				st = ItemStack.CODEC.parse(ops, raw).result().orElse(null);
			} catch (Throwable ignored) {
				st = null;
			}
			if (st != null && !st.isEmpty()) {
				iconRaw.remove(name);
				icons.put(name, st);
				return st;
			}
			iconRetryAt = now + 2000;   // 못 풀었다 - 저장본은 두고 나중에 다시
		}
		return guessIcon(name);
	}

	/** 이름으로 짐작한 그림(창고 이름 "[재료] 오팔 조각" → ng119 그림, "철 주괴" → 철 주괴). 모르면 null. */
	private ItemStack guessIcon(String name) {
		if (name == null) {
			return null;
		}
		String sn = statName(name);
		String id = null;
		for (var e : NG_WORD.entrySet()) {
			if (sn.contains(e.getValue())) {
				id = e.getKey();
			}
		}
		if (id == null) {
			for (var e : KO.entrySet()) {
				if (e.getValue().equals(sn)) {
					id = e.getKey();
				}
			}
		}
		if (id != null) {
			String key = NG_KEY.get(id);
			if (key != null) {
				ItemStack ns = NeogulData.icon(NeogulData.get(key), 1);
				if (ns != null && !ns.isEmpty()) {
					return ns;
				}
			}
			Item it = NG_ICON.get(id);
			if (it == null) {
				it = LunaCompat.itemById("minecraft:" + id);
			}
			return it == null ? null : new ItemStack(it);
		}
		return null;
	}

	// ==================== 49-613차: 광물 창고 미리보기(NeogulMinePeekModule)가 읽는 것 ====================

	private static NeogulMineModule instance;

	/** 49-614차: 최근 창고에 들어온 양(이름 → {개수, 마지막 시각}) - 미리보기의 "+n". */
	private final Map<String, long[]> recent = new HashMap<>();

	/** 이름의 최근 "+n"(2.5초 안, 없으면 null): {개수, 마지막 시각}. */
	public static long[] recentGain(String name) {
		NeogulMineModule m = instance;
		if (m == null) {
			return null;
		}
		long[] r = m.recent.get(name);
		return r != null && System.currentTimeMillis() - r[1] < 2500 ? r : null;
	}

	/** 광물 창고 내용 {아이콘, 이름, 개수, 한도(모르면 -1)} - 개수가 0보다 큰 것만, 창고 칸 순서. 한 번도 안 열었으면 null. */
	public static List<Object[]> storage() {
		NeogulMineModule m = instance;
		if (m == null) {
			return null;
		}
		m.ensureLoaded();
		if (!m.opened) {
			return null;
		}
		List<Object[]> out = new ArrayList<>();
		for (var e : m.counts.entrySet()) {
			if (e.getValue() <= 0) {
				continue;
			}
			ItemStack ic = m.icon(e.getKey());
			out.add(new Object[]{ic == null ? new ItemStack(Items.STONE) : ic, e.getKey(), e.getValue(), m.maxes.getOrDefault(e.getKey(), -1)});
		}
		return out;
	}

	// ==================== 광물 창고 읽기 ====================

	/** 통계에 쓸 이름("[재료] 요리용 석탄" → "요리용 석탄"). */
	/** 49-823차(광물 분석): 이름(머리표 뺀 것)별로 지금까지 얻은 개수 합(7일 지난 것도 포함). */
	public static Map<String, Long> totalQtyByStat() {
		coalLoad();
		Map<String, Long> out = new HashMap<>();
		for (var e : COAL.entrySet()) {
			if (e.getKey().startsWith("T|") && e.getValue()[0] > 0) {
				out.merge(statName(e.getKey().substring(2)), e.getValue()[0], Long::sum);
			}
		}
		return out;
	}

	/** 광물 분석 같은 다른 기능이 같은 이름 규칙(머리표 뺌)을 쓰도록. */
	public static String statNameOf(String n) {
		return statName(n);
	}

	private static String statName(String n) {
		return n == null ? "" : n.replaceAll("\\[[^\\]]*\\]", "").replaceAll("\\s+", " ").trim();
	}

	private static String clean(String s) {
		StringBuilder sb = new StringBuilder(s.length());
		s.codePoints().filter(cp -> !((cp >= 0xE000 && cp <= 0xF8FF) || cp >= 0xF0000 || (cp >= 0xA000 && cp <= 0xA4CF)))
				.forEach(sb::appendCodePoint);
		return sb.toString().replaceAll("\\s+", " ").trim();
	}

	private void readStorage(AbstractContainerScreen<?> hs) {
		String title = clean(hs.getTitle().getString());
		if (title.contains("섬") && title.contains("광물")) {
			return;   // 섬 광물창고(광물 생성기)는 따로
		}
		var slots = hs.getMenu().slots;
		int box = Math.max(0, slots.size() - 36);
		Map<String, Integer> found = new LinkedHashMap<>();
		Map<String, ItemStack> stacks = new HashMap<>();
		for (int i = 0; i < box; i++) {
			ItemStack st = slots.get(i).getItem();
			if (st == null || st.isEmpty()) {
				continue;
			}
			String name = clean(st.getHoverName().getString());
			if (name.startsWith("섬 광물창고")) {
				return;
			}
			for (String l : LunaCompat.itemLore(st)) {
				Matcher m = STORED.matcher(l);
				if (m.find()) {
					try {
						found.put(name, Integer.parseInt(m.group(1).replace(",", "")));
						if (m.group(2) != null) {
							Integer oldMx = maxes.put(name, Integer.parseInt(m.group(2).replace(",", "")));
							if (oldMx == null || !oldMx.equals(maxes.get(name))) {
								markDirty();   // 49-824차: 새로 안 한도는 저장
							}
						}
						stacks.put(name, st.copyWithCount(1));
					} catch (NumberFormatException ignored) {
					}
					break;
				}
			}
		}
		if (found.size() < 3) {
			// 49-629차: 꺼내기 창(따로 꺼내기 개수 고르는 창 등) - 이미 아는 광물만 보이면 그 개수만 고친다
			if (!opened || found.isEmpty() || !counts.keySet().containsAll(found.keySet())) {
				return;   // 광물 창고가 아님
			}
			boolean ch = false;
			for (var e : found.entrySet()) {
				Integer mx = maxes.get(e.getKey());
				if (mx == null || e.getValue() < mx) {
					full.remove(e.getKey());
				}
				int v = applyLore(e.getKey(), e.getValue());
				Integer old = counts.put(e.getKey(), v);
				ch |= old == null || old != v;
			}
			if (ch) {
				markDirty();
			}
			return;
		}
		startWithdrawWatch();
		stale = false;   // 49-727차
		if (System.currentTimeMillis() - syncAt > 30_000) {
			dirty = true;   // 확인한 때를 저장
			dirtyAt = System.currentTimeMillis();
		}
		syncAt = System.currentTimeMillis();   // 49-815차
		boolean changed = !opened || !store.containsAll(found.keySet());
		store.addAll(found.keySet());   // 49-635차
		opened = true;
		for (var e : found.entrySet()) {
			Integer mx = maxes.get(e.getKey());
			if (mx == null || e.getValue() < mx) {
				full.remove(e.getKey());   // 자리가 생겼다
			} else {
				full.add(e.getKey());
			}
			int v = applyLore(e.getKey(), e.getValue());   // 49-629차
			Integer old = counts.put(e.getKey(), v);
			if (old == null || old != v) {
				changed = true;
			}
			if (!icons.containsKey(e.getKey())) {
				icons.put(e.getKey(), stacks.get(e.getKey()));
				iconRaw.remove(e.getKey());
				changed = true;
			}
		}
		changed |= dedupe();   // 49-631차
		if (changed) {
			markDirty();
		}
	}

	/** 49-631차: 창고 화면에서 읽은 이름인가(그림을 창고 칸에서 가져온 것). */
	private boolean isStore(String n) {
		return store.contains(n) || icons.containsKey(n) || iconRaw.containsKey(n);
	}

	/** 49-631차: 창고 이름과 같은 광물인데 창고에 없는 이름으로 따로 쌓인 줄을 지운다(창고 값이 맞는 값). */
	private boolean dedupe() {
		boolean ch = false;
		for (var it = counts.keySet().iterator(); it.hasNext(); ) {
			String k = it.next();
			if (isStore(k)) {
				continue;
			}
			if (!store.isEmpty()) {
				// 49-635차(사진: 사암 6, 오팔 조각 두 줄): 창고 칸에 없는 이름은 창고에 든 게 아니다(인벤토리로 감) - 지운다
				it.remove();
				recent.remove(k);
				ch = true;
				continue;
			}
			String sk = statName(k);
			for (String n : new ArrayList<>(counts.keySet())) {
				if (!n.equals(k) && isStore(n) && statName(n).equals(sk)) {
					it.remove();
					recent.remove(k);
					ch = true;
					break;
				}
			}
		}
		return ch;
	}

	// ==================== 49-629차: 꺼냄 ====================

	/** 창고 화면을 읽었다 - 꺼내기 감시를 켜고(꺼져 있었으면 지금 인벤토리를 기준으로). */
	private void startWithdrawWatch() {
		if (invLast == null || System.currentTimeMillis() > withdrawUntil) {
			invLast = invOres();
		}
		withdrawUntil = System.currentTimeMillis() + 1500;
	}

	/** 인벤토리(0~35칸)에 든 창고 광물 이름별 개수. */
	private Map<String, Integer> invOres() {
		Map<String, Integer> out = new HashMap<>();
		try {
			var inv = client.player.getInventory();
			for (int i = 0; i < 36; i++) {
				ItemStack st = inv.getItem(i);
				if (st == null || st.isEmpty()) {
					continue;
				}
				String n = storeNameOf(st);
				if (n != null) {
					out.merge(n, st.getCount(), Integer::sum);
				}
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulMine:inv", t);
		}
		return out;
	}

	/**
	 * 49-678차(사용자: "내가 직접 꺼낸 게 감소가 안 됨, 모두 꺼내기도 다시 열어야 적용"): 인벤토리 아이템이 창고의 어느 광물인지.
	 * 창고 칸 이름("[재료] 요리용 석탄")과 꺼낸 아이템 이름("요리용 석탄")이 다를 수 있어 이름만 맞추면 못 찾았다 -
	 * 이름 그대로 → [머리말]을 뺀 이름 → 같은 아이템(종류 + 모델) 순서로 찾는다.
	 */
	private String storeNameOf(ItemStack st) {
		String n = clean(st.getHoverName().getString());
		if (counts.containsKey(n)) {
			return n;
		}
		String sn = statName(n);
		for (String k : counts.keySet()) {
			if (statName(k).equals(sn)) {
				return k;
			}
		}
		String key = itemKey(st);
		if (key != null) {
			for (var e : icons.entrySet()) {
				if (e.getValue() != null && counts.containsKey(e.getKey()) && key.equals(itemKey(e.getValue()))) {
					return e.getKey();
				}
			}
		}
		return null;
	}

	/** 아이템 종류 + 모델(리소스팩 아이템 구별). */
	private static String itemKey(ItemStack st) {
		try {
			Object model = st.get(net.minecraft.core.component.DataComponents.ITEM_MODEL);
			return st.getItem() + "|" + (model == null ? "" : model);
		} catch (Throwable t) {
			return null;
		}
	}

	/** 매 틱: 감시 중이면 인벤토리에 는 광물만큼 창고 개수를 줄인다(창고 화면을 다시 읽으면 그 값으로 덮어씀). */
	private void withdrawTick() {
		if (invLast == null || client.player == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now > withdrawUntil) {
			invLast = null;
			pend.clear();      // 다음에 창고를 열면 서버 값 그대로
			loreVal.clear();
			return;
		}
		if (LunaCompat.screenOf(client) instanceof AbstractContainerScreen<?> hs && !(hs instanceof InventoryScreen)) {
			withdrawUntil = now + 1500;   // 창고에서 이어진 상자 창(꺼내기 창)이 떠 있는 동안 계속
		}
		Map<String, Integer> cur = invOres();
		boolean ch = false;
		// 49-649차(사용자: "광창은 뺐을 때, 넣었을 때, 캤을 때 모두 체크"): 늘면 창고에서 뺀 것, 줄면 창고에 넣은 것(창고 창이 이어지는 동안만)
		java.util.Set<String> keys = new java.util.HashSet<>(cur.keySet());
		keys.addAll(invLast.keySet());
		for (String k : keys) {
			int d = cur.getOrDefault(k, 0) - invLast.getOrDefault(k, 0);
			Integer have = counts.get(k);
			if (d == 0 || have == null) {
				continue;
			}
			int nv = Math.max(0, have - d);   // d > 0 뺌, d < 0 넣음
			Integer mx = maxes.get(k);
			if (mx != null) {
				nv = Math.min(nv, mx);
			}
			if (nv != have) {
				counts.put(k, nv);
				moves.add(new Object[]{k, have - nv, now});   // 49-727차: 채팅 줄과 겹쳐 두 번 빼지 않게
				pend.merge(k, have - nv, Integer::sum);   // 설명 값에서 뺄 양(넣었으면 음수)
				if (mx == null || nv < mx) {
					full.remove(k);
				} else {
					full.add(k);
				}
				ch = true;
			}
		}
		invLast = cur;
		if (ch) {
			markDirty();
		}
	}

	// ==================== 49-727차: 채팅 줄로 창고 맞추기 ====================
	// 사용자: "광물창고 비웠을 때 다른 맵에서 비워서 그런가 새로고침 안 되는 경우도 있는데 조심해라".
	// 창고 화면(+닫고 1.5초)에서 인벤토리가 는 것만 보고 뺐다 - 화면을 못 읽은 곳에서 비우면 개수가 그대로 남았다.
	// 이제 서버 줄도 본다(1.5초 뒤, 인벤토리로 이미 뺀 만큼은 빼고):
	//   "광물창고에서 광물 2종 1620개를 모두 꺼냈습니다." → 전부 0 (", 일부는 창고에 남았습니다"가 붙으면 다 못 셀 때 "다시 열어 주십시오")
	//   "광물창고에서 돌 1007개를 꺼냈습니다." → 그 광물만 뺌,  "다이아몬드 12개를 광물창고에 넣었습니다." → 더함
	private static final Pattern CHAT_ALL = Pattern.compile("^광물창고에서 광물 (\\d+)종 ([\\d,]+)개를 모두 꺼냈습니다");
	private static final Pattern CHAT_ONE = Pattern.compile("^광물창고에서 (.+?) ([\\d,]+)개를 꺼냈습니다");
	/** 49-826차(사용자: "닫을 때 꺼낸 게 아직도 안 맞다"): "(공간이 부족해 953개는 창고에 남았습니다)" - 창고에 남은 개수를 서버가 직접 알려 준다. */
	private static final Pattern CHAT_REMAIN = Pattern.compile("공간이 부족해 ([\\d,]+)개는 창고에 남았습니다");
	private static final Pattern CHAT_PUT = Pattern.compile("^(.+?) ([\\d,]+)개를 광물창고에 넣었습니다");
	/** 인벤토리로 본 창고 움직임 {이름, 뺀 수(넣었으면 음수), 시각} - 10초 보관. */
	private final List<Object[]> moves = new ArrayList<>();
	/** 기다리는 채팅 줄 {종류 a/o/p, 이름, 개수, 시각, 남음}. */
	private final List<Object[]> chatPend = new ArrayList<>();
	private boolean stale;

	/** 미리보기 제목에 "다시 열어 주십시오"를 붙일지(채팅 줄로 다 못 맞춤). */
	public static boolean stale() {
		NeogulMineModule m = instance;
		return m != null && m.stale;
	}

	private void onChatLine(String line) {
		try {
			if (line == null || client.player == null || !NeogulData.onNeogul(client)) {
				return;
			}
			String l = clean(line).replaceFirst("^\\[\\d{1,2}:\\d{2}(:\\d{2})?\\]\\s*", "");
			if (l.contains("섬 광물창고") || l.contains("[전체]") || l.contains("[귓속말]") || l.contains("[확성기]") || l.contains("명)")
					|| l.contains("[질문]") || l.contains("[답변]") || l.startsWith("<")) {
				return;
			}
			long now = System.currentTimeMillis();
			Matcher a = CHAT_ALL.matcher(l);
			if (a.find()) {
				chatPend.add(new Object[]{"a", null, num(a.group(2)), now, l.contains("남았습니다")});
				return;
			}
			Matcher o = CHAT_ONE.matcher(l);
			if (o.find()) {
				Matcher rm = CHAT_REMAIN.matcher(l);
				chatPend.add(new Object[]{"o", o.group(1).trim(), num(o.group(2)), now, false, rm.find() ? Integer.valueOf(num(rm.group(1))) : null});
				return;
			}
			Matcher p = CHAT_PUT.matcher(l);
			if (p.find()) {
				chatPend.add(new Object[]{"p", p.group(1).trim(), num(p.group(2)), now, false});
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulMine:chat", t);
		}
	}

	private static int num(String s) {
		try {
			return Integer.parseInt(s.replace(",", ""));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** 창고 이름 중 이 이름("돌", "[재료] 요리용 석탄")과 같은 광물. */
	private String storeKey(String name) {
		if (counts.containsKey(name)) {
			return name;
		}
		String sn = statName(name);
		for (String k : counts.keySet()) {
			if (statName(k).equals(sn)) {
				return k;
			}
		}
		return null;
	}

	/** since 뒤로 인벤토리로 본 움직임 합(name이 null이면 모든 광물). out이면 뺀 것, 아니면 넣은 것. */
	private int moved(String name, long since, boolean out) {
		int sum = 0;
		for (Object[] mv : moves) {
			int d = (Integer) mv[1];
			if ((Long) mv[2] >= since && (name == null || name.equals(mv[0])) && (out ? d > 0 : d < 0)) {
				sum += Math.abs(d);
			}
		}
		return sum;
	}

	private void chatTick() {
		long now = System.currentTimeMillis();
		moves.removeIf(mv -> now - (Long) mv[2] > 10_000);
		if (chatPend.isEmpty()) {
			return;
		}
		ensureLoaded();
		boolean ch = false;
		for (var it = chatPend.iterator(); it.hasNext(); ) {
			Object[] c = it.next();
			long at = (Long) c[3];
			if (now - at < 1500) {
				continue;   // 인벤토리 감시가 먼저 반영할 틈
			}
			it.remove();
			if (!opened) {
				continue;
			}
			String kind = (String) c[0];
			int n = (Integer) c[2];
			long since = at - 3000;
			if ("a".equals(kind)) {
				if (!(Boolean) c[4]) {
					for (String k : new ArrayList<>(counts.keySet())) {
						if (counts.get(k) != 0) {
							counts.put(k, 0);
							ch = true;
						}
					}
					full.clear();
					loreVal.clear();
					pend.clear();
					kr.lunaslight.mod.LunaClientMod.LOGGER.info("[Nova] 광물 창고: 모두 꺼냄 줄 - 개수를 0으로 맞춤");
				} else if (moved(null, since, true) < n) {
					stale = true;   // 일부는 남았는데 무엇이 얼마나 남았는지 모름
					kr.lunaslight.mod.LunaClientMod.LOGGER.info("[Nova] 광물 창고: 일부만 꺼냄 줄 - 다시 열어야 맞춰짐");
				}
				continue;
			}
			String key = storeKey((String) c[1]);
			if (key == null) {
				continue;   // 창고에 칸이 없는 것
			}
			int have = counts.getOrDefault(key, 0);
			if ("o".equals(kind) && c.length > 5 && c[5] instanceof Integer remain) {
				// 서버가 알려 준 남은 개수가 정답 - 빼고 더하는 계산 없이 그대로 맞춘다
				Integer oldv = counts.put(key, remain);
				Integer mx = maxes.get(key);
				if (mx == null || remain < mx) {
					full.remove(key);
				} else {
					full.add(key);
				}
				pend.remove(key);
				loreVal.remove(key);
				ch |= oldv == null || !oldv.equals(remain);
				kr.lunaslight.mod.LunaClientMod.LOGGER.info("[Nova] 광물 창고: 꺼냄 줄의 남은 개수로 " + statName(key) + " " + remain + "개로 맞춤");
			} else if ("o".equals(kind)) {
				int d = n - moved(key, since, true);
				if (d > 0) {
					counts.put(key, Math.max(0, have - d));
					full.remove(key);
					ch = true;
					kr.lunaslight.mod.LunaClientMod.LOGGER.info("[Nova] 광물 창고: 꺼냄 줄로 " + statName(key) + " " + d + "개 뺌");
				}
			} else {
				int d = n - moved(key, since, false);
				if (d > 0) {
					Integer mx = maxes.get(key);
					int nv = mx == null ? have + d : Math.min(mx, have + d);
					counts.put(key, nv);
					ch = true;
					kr.lunaslight.mod.LunaClientMod.LOGGER.info("[Nova] 광물 창고: 넣음 줄로 " + statName(key) + " " + d + "개 더함");
				}
			}
		}
		if (ch) {
			markDirty();
		}
	}

	// ==================== 49-727차: 요리용 석탄 확률 ====================
	// 사용자: "광물창고 목록들 바로 옆에 확률 - 요리용 석탄 확률, 광물별로 요리용 석탄이 얼마나 뜨는지".
	// 서버 광산 알림 줄만 본다(짐작 없음): 요리용 석탄 줄(ng118)은 그 블록의 광물 줄보다 먼저 올라온다(기록: ng118 → 돌 → 구리) -
	// 1.5초 안에 다음에 올라온 광물 줄(보석 줄은 건너뜀)에 1번으로 붙인다. 광물마다 {캔 블록 줄 수, 요리용 석탄이 붙은 수}.
	// 섬(광물 생성기)에서는 요리용 석탄이 안 나와 안 센다. 저장: config/lunaslight/neogul-cookcoal.json.
	private static final Map<String, long[]> COAL = new LinkedHashMap<>();
	private static boolean coalLoaded, coalDirty;
	private static long coalPendAt, coalSavedAt;

	private static Path coalFile() {
		return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("lunaslight").resolve("neogul-cookcoal.json");
	}

	private static void coalLoad() {
		if (coalLoaded) {
			return;
		}
		coalLoaded = true;
		try {
			Path f = coalFile();
			if (Files.exists(f)) {
				JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
				for (var e : o.entrySet()) {
					var a = e.getValue().getAsJsonArray();
					COAL.put(e.getKey(), new long[]{a.get(0).getAsLong(), a.get(1).getAsLong()});
				}
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulMine:coalLoad", t);
		}
	}

	private void coalSaveTick() {
		if (!coalDirty || System.currentTimeMillis() - coalSavedAt < 10_000) {
			return;
		}
		coalDirty = false;
		coalSavedAt = System.currentTimeMillis();
		try {
			JsonObject o = new JsonObject();
			for (var e : COAL.entrySet()) {
				com.google.gson.JsonArray a = new com.google.gson.JsonArray();
				a.add(e.getValue()[0]);
				a.add(e.getValue()[1]);
				o.add(e.getKey(), a);
			}
			Files.createDirectories(coalFile().getParent());
			Files.writeString(coalFile(), GSON.toJson(o), StandardCharsets.UTF_8);
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulMine:coalSave", t);
		}
	}

	private void coalCount(String id, String name) {
		if (kr.lunaslight.mod.util.NeogulDungeonHud.onIsland()) {
			return;
		}
		coalLoad();
		long now = System.currentTimeMillis();
		if ("ng118".equals(id)) {
			coalPendAt = now;
			return;
		}
		if (id.startsWith("ng")) {
			return;   // 보석 줄은 블록 줄이 아니다
		}
		long[] r = COAL.computeIfAbsent(statName(name), k -> new long[2]);
		r[0]++;
		if (coalPendAt > 0 && now - coalPendAt < 1500) {
			r[1]++;
		}
		coalPendAt = 0;
		coalDirty = true;
	}

	/** 이 광물을 캘 때 요리용 석탄이 함께 나온 비율("3.2%"). 10번 넘게 캐기 전이나 요리용 석탄 자신, 보석은 null. */
	public static String coalRate(String name) {
		coalLoad();
		long[] r = COAL.get(statName(name));
		if (r == null || r[0] < 10) {
			return null;
		}
		double p = r[1] * 100.0 / r[0];
		return (p < 10 ? String.format("%.1f", p) : String.format("%.0f", p)) + "%";
	}

	// ==================== 49-783차: 여태 얻은 광물(누적) ====================
	// 사용자 사진(광물 창고 목록): "광창에 있는 거 말고 그냥 여태 얻었던 건 전체로 띄워 주고, 너무너무 오래 안 뜨면 지금처럼 안 보이게,
	// 확률은 무조건 누적으로 하고 최대한". 광산 알림 줄을 볼 때마다 이름별로 {얻은 개수, 마지막 시각}("T|이름")과 줄 수("L|이름"),
	// 광물 줄(보석, 요리용 석탄이 아닌 줄 = 캔 블록) 수("B|")를 같은 파일(neogul-cookcoal.json)에 쌓는다. 지우지 않는다(확률 초기화 버튼은 확률만).
	private static final long TOTAL_HIDE_MS = 7L * 24 * 3600_000;

	private void totalCount(String id, String name, int n) {
		coalLoad();
		long now = System.currentTimeMillis();
		long[] t = COAL.computeIfAbsent("T|" + name, k -> new long[2]);
		t[0] += Math.max(0, n);
		t[1] = now;
		if (id.startsWith("ng")) {
			COAL.computeIfAbsent("L|" + name, k -> new long[2])[0]++;
		} else {
			COAL.computeIfAbsent("B|", k -> new long[2])[0]++;
		}
		coalDirty = true;
	}

	/** 여태 얻은 광물 {아이콘, 이름, 개수, -1} - 마지막으로 얻은 지 7일이 넘은 것은 뺀다. 하나도 없으면 빈 목록. */
	public static List<Object[]> totals() {
		NeogulMineModule m = instance;
		List<Object[]> out = new ArrayList<>();
		if (m == null) {
			return out;
		}
		coalLoad();
		long now = System.currentTimeMillis();
		// 49-818차(사용자 사진: "아쿠아마린" 줄이 둘 - "광물이 한번에 2개씩 뜨는 건 뭐야"): 서버가 알림 줄의 이름을 "아쿠아마린" → "[재료] 아쿠아마린"으로
		// 바꿔서 같은 광물이 두 이름으로 쌓였다. 머리표를 뺀 이름이 같으면 한 줄로 합치고(개수는 더함), 이름과 그림은 가장 최근에 본 쪽을 쓴다.
		java.util.Map<String, long[]> sum = new java.util.LinkedHashMap<>();
		java.util.Map<String, String> shown = new java.util.HashMap<>();
		for (var e : COAL.entrySet()) {
			if (!e.getKey().startsWith("T|") || e.getValue()[0] <= 0 || now - e.getValue()[1] > TOTAL_HIDE_MS) {
				continue;
			}
			String name = e.getKey().substring(2);
			String key = statName(name);
			long[] acc = sum.computeIfAbsent(key, k -> new long[]{0, Long.MIN_VALUE});
			acc[0] += e.getValue()[0];
			if (e.getValue()[1] > acc[1]) {
				acc[1] = e.getValue()[1];
				shown.put(key, name);
			}
		}
		for (var e : sum.entrySet()) {
			String name = shown.get(e.getKey());
			ItemStack ic = m.icon(name);
			out.add(new Object[]{ic == null ? new ItemStack(Items.STONE) : ic, name, (int) Math.min(Integer.MAX_VALUE, e.getValue()[0]), -1});
		}
		return out;
	}

	/**
	 * 누적 확률. 광물은 캘 때 요리용 석탄이 함께 나온 비율({@link #coalRate}), 요리용 석탄과 보석은 캔 블록 수 대비 나온 횟수.
	 * 아직 덜 셌으면 null.
	 */
	public static String totalRate(String name) {
		coalLoad();
		long[] l = COAL.get("L|" + name);
		if (l == null) {
			return coalRate(name);
		}
		long[] b = COAL.get("B|");
		if (b == null || b[0] < 50) {
			return null;
		}
		double p = l[0] * 100.0 / b[0];
		return (p < 1 ? String.format("%.2f", p) : p < 10 ? String.format("%.1f", p) : String.format("%.0f", p)) + "%";
	}

	/** 통계 초기화(설정 버튼). */
	public static void coalReset() {
		coalLoad();
		COAL.keySet().removeIf(k -> !(k.startsWith("T|") || k.startsWith("L|") || k.startsWith("B|")));   // 49-783차: 누적 개수는 남긴다
		coalDirty = true;
		coalSavedAt = 0;
	}

	// ==================== 얻음 ====================

	private String nameFor(String id) {
		String base = KO.getOrDefault(id, id);
		if (!opened) {
			return base;
		}
		// 49-631차(사진: "요리용 석탄"이 두 줄 - 174와 [재료] 요리용 석탄 180): 창고에 없는 이름(전에 KO 표 이름으로 만든 것)이 먼저 잡혀
		// 따로 쌓였다. 이제 창고에서 읽은 이름부터 찾고, 없을 때만 표 이름.
		for (String n : counts.keySet()) {
			if (isStore(n) && statName(n).equals(base)) {
				return n;
			}
		}
		String word = NG_WORD.get(id);
		for (String n : counts.keySet()) {
			if (!isStore(n)) {
				continue;
			}
			if (word != null) {
				if (n.contains(word)) {
					return n;
				}
				continue;
			}
			ItemStack st = icon(n);
			String rid = st == null ? null : LunaCompat.registryIdOf("ITEM", st.getItem());
			if (rid != null && id.equals(rid.replace("minecraft:", ""))) {
				boolean custom = false;
				for (String w : NG_WORD.values()) {
					custom |= n.contains(w);
				}
				if (!custom) {
					return n;
				}
			}
		}
		return base;
	}

	private ItemStack iconFor(String id, String name) {
		ItemStack st = icon(name);
		if (st != null && !st.isEmpty()) {
			return st;
		}
		String key = NG_KEY.get(id);
		if (key != null) {
			ItemStack ns = NeogulData.icon(NeogulData.get(key), 1);   // 49-612차: 서버 팩 모양(nexo 모델)
			if (ns != null && !ns.isEmpty()) {
				return ns;
			}
		}
		Item it = NG_ICON.get(id);
		if (it == null) {
			it = LunaCompat.itemById("minecraft:" + id);
		}
		return new ItemStack(it == null ? Items.STONE : it);
	}

	private void onGain(String id, int n) {
		try {
			if (!working()) {
				return;
			}
			ensureLoaded();
			String name = nameFor(id);
			coalCount(id, name);   // 49-727차
			if (!id.startsWith("ng") && !kr.lunaslight.mod.util.NeogulDungeonHud.onIsland()) {
				kr.lunaslight.mod.util.NeogulMineAnalysis.record(client, statName(name), n);   // 49-823차: 광물 분석
			}
			totalCount(id, name, n);   // 49-783차
			// 49-694차(사용자 사진: 섬에서 잠광, 사암 1개 + - "섬에서 잠광하는데 광창에 쌓임"): 섬(광물 생성기)에서 캔 것은
			// 섬 광물창고로 간다 - 내 광물창고 개수에 더하지 않고, 획득 줄만 보유 개수 없이 띄운다.
			if (kr.lunaslight.mod.util.NeogulDungeonHud.onIsland()) {
				boolean gem = GEMS.contains(id);
				ItemPickupToastModule.addExternal(iconFor(id, name), name, n, -1, gem);
				kr.lunaslight.mod.util.LunaStats.addOre(statName(name), n);
				if (gem) {
					gemNote(id, name, n);
				}
				return;
			}
			if (opened && !store.isEmpty() && !isStore(name)) {
				// 49-635차: 창고에 칸이 없는 것(사암 등) - 인벤토리로 들어가니 아이템 획득이 따로 띄운다(보석이면 몇 개 나왔다는 알림만)
				if (GEMS.contains(id)) {
					gemNote(id, name, n);
				}
				return;
			}
			if (full.contains(name)) {
				return;   // 창고가 꽉 차 인벤토리로 들어감 - 아이템 획득이 인벤토리로 따로 띄운다
			}
			int total = -1;
			if (opened) {
				int have = counts.getOrDefault(name, 0);
				Integer mx = maxes.get(name);
				if (mx != null && have + n > mx) {
					n = Math.max(0, mx - have);   // 한도까지만 창고로
					full.add(name);
					if (n == 0) {
						return;
					}
				}
				total = have + n;
				counts.put(name, total);
			}
			boolean gem = GEMS.contains(id);
			if (!ItemPickupToastModule.addExternal(iconFor(id, name), name, n, total, gem)) {
				if (opened) {
					counts.put(name, Math.max(0, counts.getOrDefault(name, 0) - n));   // 방금 인벤토리로 들어온 것 - 되돌림
				}
				full.add(name);
				return;
			}
			kr.lunaslight.mod.util.LunaStats.addOre(statName(name), n);   // 49-617차: 통계 광물 탭
			long now0 = System.currentTimeMillis();
			long[] rg = recent.get(name);
			if (rg != null && now0 - rg[1] < 2500) {
				rg[0] += n;
				rg[1] = now0;
			} else {
				recent.put(name, new long[]{n, now0});
			}
			markDirty();
			if (gem) {
				gemNote(id, name, n);
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("neogulMine:gain", t);
		}
	}

	/** 49-649차: 보석 한 개당 채광 경험치(11/08 패치 - NeogulLevels 표와 같음). */
	private static final Map<String, Integer> GEM_EXP = Map.of("ng118", 5, "ng119", 400, "ng120", 550, "ng121", 700, "ng122", 1500, "ng123", 1500);

	/** 보석이 나왔다 - 서브타이틀 자리 "N개 나왔다"(2.5초 안 같은 보석은 합침). */
	private void gemNote(String id, String name, int n) {
		long now = System.currentTimeMillis();
		if (!gemAlert.get()) {
			return;
		}
		double exp0 = (double) GEM_EXP.getOrDefault(id, 0) * n;
		for (Gem g : gems) {
			if (g.name.equals(name) && now - g.at[0] < 2500) {
				g.n[0] += n;
				g.at[0] = now;
				g.exp[0] += exp0;
				return;
			}
		}
		gems.add(new Gem(name, GEM_COLOR.getOrDefault(id, 0xFFFFD36A), new int[]{n}, new long[]{now}, new double[]{exp0}));
		while (gems.size() > 3) {
			gems.remove(0);
		}
	}

	@Override
	public void onTick() {
		Object conn = client.getConnection();
		if (conn != lastConn) {
			lastConn = conn;
			NeogulMineFeed.reset();
		}
		if (dirty && System.currentTimeMillis() - dirtyAt > 3000) {
			save();
		}
		if (!working()) {
			return;
		}
		ensureLoaded();
		NeogulMineFeed.tick(client, true);
		screenRead();
		withdrawTick();   // 49-629차
		chatTick();       // 49-727차
		coalSaveTick();
		kr.lunaslight.mod.util.NeogulMineAnalysis.trackAim(client);   // 49-823차
		kr.lunaslight.mod.util.NeogulMineAnalysis.flush();
	}

	/** 49-820차: 마지막으로 읽은 창(닫을 때 한 번 더 읽는다). */
	private AbstractContainerScreen<?> lastStore;

	/**
	 * 49-820차(사용자: "광창 닫을 때도 저장이 돼야 하는데 열 때만 저장돼"): 창이 열려 있는 동안 4틱마다 읽던 것을, 창이 닫히거나 다른 창으로 바뀌는 순간에도
	 * 마지막으로 한 번 더 읽고 바로 저장한다(마지막 클릭이 4틱 안이면 그 값이 빠졌고, 저장은 3초 뒤라 곧바로 게임을 끄면 안 남았다).
	 */
	private void screenRead() {
		Object sc = LunaCompat.screenOf(client);
		AbstractContainerScreen<?> cur = sc instanceof AbstractContainerScreen<?> hs && !(hs instanceof InventoryScreen) ? hs : null;
		if (cur != null) {
			if (lastStore != null && lastStore != cur) {
				readStorage(lastStore);   // 창고 창에서 이어진 다른 창으로 바뀜
			}
			lastStore = cur;
			if (++readTick % 4 == 0) {
				readStorage(cur);
			}
			return;
		}
		AbstractContainerScreen<?> last = lastStore;
		if (last != null) {
			lastStore = null;
			readStorage(last);
			if (dirty) {
				save();
			}
		}
	}

	/**
	 * 49-615차: 광물 창고 미리보기만 켜고 광물 획득은 꺼 둔 경우에도 창고를 열면 개수를 읽게(NeogulMinePeekModule.onTick이 부름).
	 * 광물 획득이 켜져 있으면 그쪽 onTick이 이미 읽으므로 아무것도 안 한다.
	 */
	public static void readForPeek() {
		NeogulMineModule m = instance;
		if (m == null || m.working() || m.client.player == null || !NeogulData.onNeogul(m.client)) {
			return;
		}
		m.ensureLoaded();
		if (m.dirty && System.currentTimeMillis() - m.dirtyAt > 3000) {
			m.save();
		}
		m.screenRead();
		m.withdrawTick();   // 49-629차
		m.chatTick();       // 49-727차
	}

	@Override
	protected void onDisable() {
		if (dirty) {
			save();
		}
	}

	// ==================== 그리기 ====================

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tick) {
		int sw = client.getWindow().getGuiScaledWidth(), sh = client.getWindow().getGuiScaledHeight();
		if (isPreview()) {
			drawGem(ctx, previewCenterX(), previewCenterY() - 4, "루비 수정", 2, 0xFFFF6B86, 1f);
			return;
		}
		if (client.player == null || !isEnabled() || !NeogulData.onNeogul(client)) {
			return;
		}
		ensureLoaded();
		if (!ItemPickupToastModule.on()) {
			if ("mine".equals(NeogulDungeonHud.location)) {
				drawHint(ctx, sw, "광물 획득은 아이템 획득을 켜야 보입니다");
			}
			return;
		}
		if (!opened) {
			drawHint(ctx, sw, "광물 창고(/광물창고)를 한 번 열어 주십시오");
		}
		long now = System.currentTimeMillis();
		gems.removeIf(g -> now - g.at[0] > 2800);
		int y = sh / 2 + 18;
		for (int i = gems.size() - 1; i >= 0; i--) {
			Gem g = gems.get(i);
			long age = now - g.at[0];
			float a = age < 150 ? age / 150f : age > 2400 ? Math.max(0f, (2800 - age) / 400f) : 1f;
			drawGem(ctx, sw / 2, y, g.name, g.n[0], g.color, a, g.exp[0]);
			y += 16;
		}
	}

	private void drawHint(GuiGraphicsExtractor ctx, int sw, String text) {
		var font = client.font;
		int w = LunaDraw.width(font, text) + 22, h = 16;
		int x = (sw - w) / 2, y = 34;
		LunaDraw.roundRectBordered(ctx, x, y, w, h, 4, 0xE0141A22, 0x66FFD36A);
		LunaDraw.roundRect(ctx, x + 6, y + 4, 3, 8, 1, 0xFFFFD36A);
		LunaDraw.text(ctx, font, text, x + 13, LunaDraw.textY(y, h), 0xFFFFFFFF);
	}

	/** 서브타이틀 자리(화면 가운데 아래)에 "루비 수정 2개 나왔어요!"(1.5배). */
	private void drawGem(GuiGraphicsExtractor ctx, int cx, int y, String name, int n, int color, float alpha) {
		drawGem(ctx, cx, y, name, n, color, alpha, 0);
	}

	private void drawGem(GuiGraphicsExtractor ctx, int cx, int y, String name, int n, int color, float alpha, double exp) {
		var font = client.font;
		String tail = " " + n + "개 나왔습니다!" + (exp > 0 ? "  채광 경험치 +" + String.format("%,d", Math.round(exp)) : "");
		int w = LunaDraw.width(font, name) + LunaDraw.width(font, tail);
		float base = LunaDraw.alpha();
		LunaDraw.setAlpha(base * alpha);
		try {
			LunaCompat.guiPush(ctx);
			LunaCompat.guiTranslate(ctx, cx, y);
			LunaCompat.guiScale(ctx, 1.5f, 1.5f);
			int x = -w / 2;
			LunaDraw.text(ctx, font, name, x + 1, 1, 0xFF000000 | ((color & 0xFCFCFC) >> 2));
			LunaDraw.text(ctx, font, name, x, 0, color);
			int tx = x + LunaDraw.width(font, name);
			LunaDraw.text(ctx, font, tail, tx + 1, 1, 0xFF3A3A3A);
			LunaDraw.text(ctx, font, tail, tx, 0, 0xFFFFFFFF);
			LunaCompat.guiPop(ctx);
		} finally {
			LunaDraw.setAlpha(base);
		}
	}

	@Override
	public boolean hasPreview() {
		return true;
	}

	@Override
	public boolean hasNewFeaturePreview() {
		return true;
	}

	@Override
	public String newFeatureScene() {
		return "stone";
	}

	/** 49-612차: 게임에서 보이는 그대로 - 진짜 아이템 획득 줄(오른쪽 아래)과 보석 알림(가운데 아래). */
	@Override
	public void drawNewFeaturePreview(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
		List<Object[]> rows = new ArrayList<>();
		rows.add(new Object[]{new ItemStack(Items.STONE), "돌", 1, 1284, false});
		rows.add(new Object[]{iconFor("ng121", "루비 수정"), "루비 수정", 2, 14, true});
		ItemPickupToastModule.drawSample(ctx, x + w, y + h - 40, rows);
		drawGem(ctx, x + w / 2, y + 22, "루비 수정", 2, 0xFFFF6B86, 1f, 1400);
	}
}
