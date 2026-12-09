package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.ActionSetting;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.EnumSetting;
import kr.lunaslight.mod.util.NeogulMineAnalysis;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 49-823차(사용자: "광물 분석 - 켜면 광물창고 옆에 요리용 석탄 확률, 그 광물이 Y좌표 몇에서 나오는지, 한 번 캐면 보통 몇 개 나오는지, 누적 몇 번 캤는지.
 * 옆으로만이 아니라 광물마다 아래쪽에도 뜰 수 있게"): 광물 창고 미리보기({@link NeogulMinePeekModule}) 목록의 줄마다 분석 값을 덧붙인다.
 * 값은 {@link NeogulMineAnalysis}(Y, 횟수, 개수)와 {@link NeogulMineModule#coalRate}(요리용 석탄 확률)가 쌓은 것.
 * 이 기능 자신은 화면을 그리지 않는다 - 광물 창고 미리보기가 켜져 있어야 보인다.
 */
public class NeogulMineAnalysisModule extends Module {

	public enum Place {
		SIDE("옆"), BELOW("아래");

		private final String label;

		Place(String label) {
			this.label = label;
		}

		@Override
		public String toString() {
			return label;
		}
	}

	private static NeogulMineAnalysisModule instance;

	private final EnumSetting<Place> place = register(new EnumSetting<>(
			"place", "표시 위치", "옆은 광물 줄 오른쪽에, 아래는 광물 줄 바로 아래에 작은 글씨로 보여 줍니다.", Place.SIDE, Place.class));
	private final BooleanSetting showCoal = register(new BooleanSetting(
			"coal", "요리용 석탄 확률", "그 광물을 캘 때 요리용 석탄이 함께 나온 비율입니다. 10번 넘게 캔 광물부터 나옵니다.", true));
	private final BooleanSetting showY = register(new BooleanSetting(
			"y", "나오는 높이(Y)", "그 광물이 나온 높이 범위입니다. 8번 넘게 캐서 쌓이면 나오고, 많이 쌓일수록 정확해집니다.", true));
	private final BooleanSetting showAvg = register(new BooleanSetting(
			"avg", "한 번에 나오는 개수", "한 번 캘 때 보통 몇 개 나오는지(평균)입니다. 5번 넘게 캐면 나옵니다.", true));
	private final BooleanSetting showCount = register(new BooleanSetting(
			"count", "캔 횟수", "누적으로 몇 번 캤는지입니다.", true));

	private final BooleanSetting showMoney = register(new BooleanSetting(
			"money", "금액 비중", "여태 얻은 광물 전체 판매 금액 가운데 이 광물이 차지하는 비율입니다(가격을 아는 광물끼리만).", true));
	private final BooleanSetting showStored = register(new BooleanSetting(
			"stored", "창고 금액", "광물 창고에 쌓인 이 광물을 판매가로 쳤을 때의 금액입니다.", true));
	private final BooleanSetting showExp = register(new BooleanSetting(
			"exp", "경험치 비중", "요리용 석탄과 보석(개당 경험치를 아는 것)끼리 여태 얻은 채광 경험치 가운데 이 광물의 비율입니다.", true));

	// 낱개 판매가(원). 위키 2026-12-08 밸런스 패치(채광 전리품 판매가 인하) 기준. 목록에 없는 광물은 금액을 모른다.
	private static final Map<String, Integer> PRICE = Map.ofEntries(
			Map.entry("석탄", 67), Map.entry("구리 원석", 76), Map.entry("구리 주괴", 84), Map.entry("철 원석", 156), Map.entry("철 주괴", 172),
			Map.entry("금 원석", 270), Map.entry("금 주괴", 296), Map.entry("에메랄드", 936), Map.entry("다이아몬드", 675));
	// 개당 채광 경험치(위키 광산 표)
	private static final Map<String, Integer> EXP = Map.of("요리용 석탄", 5, "오팔 조각", 400, "아쿠아마린", 550, "루비 수정", 700, "사파이어", 1500, "페리도트", 1500);

	private static String won(long v) {
		if (v >= 100_000_000L) {
			return String.format("%.1f억원", v / 1e8);
		}
		if (v >= 10_000L) {
			return String.format("%,.1f만원", v / 1e4);
		}
		return String.format("%,d원", v);
	}

	private static String pct(double p) {
		return (p < 10 ? String.format("%.1f", p) : String.format("%.0f", p)) + "%";
	}

	public NeogulMineAnalysisModule() {
		super("neogul_mine_analysis", "광물 분석", ModuleCategory.SERVER,
				"광물 창고 미리보기 목록에 광물마다 요리용 석탄 확률, 나오는 높이, 한 번에 나오는 개수, 캔 횟수를 덧붙입니다 (광물 창고 미리보기가 켜져 있어야 합니다)");
		serverGroup("너굴마을");
		newFeature("49-823");
		instance = this;
		register(new ActionSetting("analysis_reset", "분석 초기화", "쌓인 높이, 개수, 횟수와 요리용 석탄 확률을 처음부터 다시 셉니다.", "초기화", () -> {
			NeogulMineAnalysis.reset();
			NeogulMineModule.coalReset();
		}));
	}

	public static boolean on() {
		return instance != null && instance.isEnabled();
	}

	public static boolean below() {
		return instance != null && instance.place.get() == Place.BELOW;
	}

	/** 이 광물 줄에 덧붙일 글(없으면 null). 이름은 창고 이름 그대로. */
	public static String line(String name, int stored) {
		NeogulMineAnalysisModule m = instance;
		if (m == null || !m.isEnabled() || name == null) {
			return null;
		}
		String sn = NeogulMineModule.statNameOf(name);
		List<String> p = new ArrayList<>();
		if (m.showCoal.get()) {
			String r = NeogulMineModule.coalRate(name);
			if (r != null) {
				p.add("석탄 " + r);
			}
		}
		if (m.showY.get()) {
			String y = NeogulMineAnalysis.yRange(sn);
			if (y != null) {
				p.add("Y " + y);
			}
		}
		if (m.showAvg.get()) {
			double a = NeogulMineAnalysis.avg(sn);
			if (a >= 0) {
				p.add("평균 " + (Math.abs(a - Math.rint(a)) < 0.05 ? String.valueOf((long) Math.rint(a)) : String.format("%.1f", a)) + "개");
			}
		}
		if (m.showCount.get()) {
			long n = NeogulMineAnalysis.events(sn);
			if (n > 0) {
				p.add(String.format("%,d", n) + "번");
			}
		}
		Map<String, Long> qty = null;
		if (m.showMoney.get() || m.showExp.get()) {
			qty = NeogulMineModule.totalQtyByStat();
		}
		Integer price = PRICE.get(sn);
		if (m.showMoney.get() && price != null && qty != null) {
			long mine = qty.getOrDefault(sn, 0L) * price, all = 0;
			for (var e : PRICE.entrySet()) {
				all += qty.getOrDefault(e.getKey(), 0L) * e.getValue();
			}
			if (all > 0 && mine > 0) {
				p.add("금액 " + pct(mine * 100.0 / all));
			}
		}
		if (m.showStored.get() && price != null && stored > 0) {
			p.add("창고 " + won((long) stored * price));
		}
		Integer xp = EXP.get(sn);
		if (m.showExp.get() && xp != null && qty != null) {
			long mine = qty.getOrDefault(sn, 0L) * xp, all = 0;
			for (var e : EXP.entrySet()) {
				all += qty.getOrDefault(e.getKey(), 0L) * e.getValue();
			}
			if (all > 0 && mine > 0) {
				p.add("경험치 " + pct(mine * 100.0 / all));
			}
		}
		return p.isEmpty() ? null : String.join("  ", p);
	}

	/** 미리보기용 예시 글. */
	public static String sampleLine() {
		return "석탄 3.2%  Y -12~34  평균 2.3개  480번  금액 12%  창고 123.4만원";
	}
}
