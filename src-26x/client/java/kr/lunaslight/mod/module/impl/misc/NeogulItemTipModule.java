package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;

/**
 * 49-823차(사용자: "서버에서도 세부적으로 기능 좀 나눠 줘" - 아이템 설명에 붙는 무역 포인트, 유저상점 시세 줄과 사용처 고침이 끌 수 없었음):
 * 너굴마을 아이템 설명에 노바가 덧붙이거나 고치는 것을 따로 끌 수 있게 한 기능. 기본은 모두 켜짐(전과 같음).
 */
public class NeogulItemTipModule extends Module {

	private static NeogulItemTipModule instance;

	private final BooleanSetting tradePoint = register(new BooleanSetting(
			"trade_point", "무역 포인트 줄", "요리 아이템 설명 맨 아래에 오늘 무역 포인트와 어제 대비 증감을 붙입니다.", true));
	private final BooleanSetting market = register(new BooleanSetting(
			"market", "유저상점 시세 줄", "시세표에 있는 아이템 설명에 유저상점 시세 범위를 붙입니다.", true));
	private final BooleanSetting uses = register(new BooleanSetting(
			"uses", "사용처 줄 숨김", "아이템 설명의 \"사용처\" 줄을 뺍니다(쓰임새는 너굴 아이템 화면에서 봅니다).", true));

	public NeogulItemTipModule() {
		super("neogul_item_tip", "너굴 아이템 설명 보강", ModuleCategory.SERVER, "아이템 설명에 붙는 무역 포인트, 유저상점 시세 줄과 사용처 고침을 따로 켜고 끕니다");
		serverGroup("너굴마을");
		newFeature("49-823");
		defaultEnabled(true);
		instance = this;
	}

	private static boolean on(java.util.function.Function<NeogulItemTipModule, BooleanSetting> f) {
		NeogulItemTipModule m = instance;
		return m == null || (m.isEnabled() && f.apply(m).get());
	}

	public static boolean tradePoint() {
		return on(m -> m.tradePoint);
	}

	public static boolean market() {
		return on(m -> m.market);
	}

	public static boolean uses() {
		return on(m -> m.uses);
	}
}
