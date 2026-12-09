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
			"place3", "표시 위치", "옆은 광물 줄 오른쪽에, 아래는 광물 줄 바로 아래에 작은 글씨로 보여 줍니다.", Place.SIDE, Place.class));
	private final BooleanSetting showCoal = register(new BooleanSetting(
			"coal", "요리용 석탄 확률", "그 광물을 캘 때 요리용 석탄이 함께 나온 비율입니다. 10번 넘게 캔 광물부터 나옵니다.", true));
	private final BooleanSetting showY = register(new BooleanSetting(
			"y", "나오는 높이(Y)", "그 광물이 나온 높이 범위입니다. 8번 넘게 캐서 쌓이면 나오고, 많이 쌓일수록 정확해집니다.", true));
	private final BooleanSetting showAvg = register(new BooleanSetting(
			"avg2", "추가: 한 번에 나오는 개수", "한 번 캘 때 보통 몇 개 나오는지(평균)입니다. 5번 넘게 캐면 나옵니다. 기본은 꺼져 있습니다.", false));

	private final BooleanSetting showStored = register(new BooleanSetting(
			"stored2", "추가: 판매 금액", "광물 창고에 쌓인 이 광물을 전부 팔면 받는 금액입니다(판매가를 아는 광물만). 기본은 꺼져 있습니다.", false));

	// 낱개 판매가(원). 위키 2026-12-08 밸런스 패치(채광 전리품 판매가 인하) 기준. 목록에 없는 광물은 금액을 모른다.
	private static final Map<String, Integer> PRICE = Map.ofEntries(
			Map.entry("석탄", 67), Map.entry("구리 원석", 76), Map.entry("구리 주괴", 84), Map.entry("철 원석", 156), Map.entry("철 주괴", 172),
			Map.entry("금 원석", 270), Map.entry("금 주괴", 296), Map.entry("에메랄드", 936), Map.entry("다이아몬드", 675));
	// 개당 채광 경험치(위키 광산 표)
	private static final Map<String, Integer> EXP = Map.ofEntries(
			Map.entry("돌", 1), Map.entry("석탄", 8), Map.entry("구리 원석", 12), Map.entry("구리 주괴", 12), Map.entry("철 원석", 15), Map.entry("철 주괴", 15),
			Map.entry("금 원석", 30), Map.entry("금 주괴", 30), Map.entry("청금석", 30), Map.entry("다이아몬드", 50), Map.entry("에메랄드", 60),
			Map.entry("요리용 석탄", 5), Map.entry("오팔 조각", 400), Map.entry("아쿠아마린", 550), Map.entry("루비 수정", 700), Map.entry("사파이어", 1500), Map.entry("페리도트", 1500));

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
				"광물 창고 미리보기 목록에 광물마다 요리용 석탄 확률(이름 옆), 나오는 높이, 한 번에 나오는 개수, 판매 금액을 덧붙입니다 (광물 창고 미리보기가 켜져 있어야 합니다)");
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

	/** 요리용 석탄 확률(광물 이름 옆에 붙임). 모르거나 꺼져 있으면 null. */
	public static String coal(String name) {
		NeogulMineAnalysisModule m = instance;
		if (m == null || !m.isEnabled() || name == null || !m.showCoal.get()) {
			return null;
		}
		if ("돌".equals(NeogulMineModule.statNameOf(name))) {
			return null;   // 49-824차: 돌은 분석 정보를 안 보여 줌
		}
		return NeogulMineModule.coalRate(name);
	}

	/**
	 * 이 광물 줄 아래에 덧붙일 글(없으면 null). 항목마다 이름표와 색을 붙인다: 높이(하늘색), 평균(연두), 판매(금색).
	 * 49-824차(사용자: "Y좌표, 평균 몇 개, 판매 금액만 - 각각 뭔지 잘 보이게"): 횟수, 다이아 광산, 경험치, 금액 비중은 뺐다.
	 */
	public static String line(String name, int stored) {
		NeogulMineAnalysisModule m = instance;
		if (m == null || !m.isEnabled() || name == null) {
			return null;
		}
		String sn = NeogulMineModule.statNameOf(name);
		if ("돌".equals(sn)) {
			return null;
		}
		List<String> p = new ArrayList<>();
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
		if (m.showStored.get()) {
			Integer price = PRICE.get(sn);
			if (price != null && stored > 0) {
				p.add("판매 " + won((long) stored * price));
			}
		}
		return p.isEmpty() ? null : String.join("   ", p);
	}

	/** 이름표를 값마다 붙이므로 따로 안내 줄은 없다. */
	public static String legend() {
		return null;
	}

	/** 미리보기용 예시 글. */
	public static String sampleLine() {
		return "Y -12~34   평균 2.3개   판매 123.4만원";
	}
}
