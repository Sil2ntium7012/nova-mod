package kr.lunaslight.mod.module.impl.render;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.util.WeaponPose;

/**
 * 무기 손동작(사용자: "너굴마을 무기 검·활·마법 지팡이 직업별로 손동작을 멋있게 바꿔 줘 - 좌클릭 모션도, 3인칭(어깨 시점) 켰을 때만, 기본 비활성화").
 * 어깨 시점으로 3인칭을 보는 동안 내 캐릭터가 든 무기 종류에 따라 팔 자세와 휘두르는 동작이 달라진다.
 */
public class WeaponPoseModule extends Module {

	private final BooleanSetting sword = register(new BooleanSetting("sword", "검(전사)", "검은 비스듬히 치켜들고 크게 베기.", true));
	private final BooleanSetting bow = register(new BooleanSetting("bow", "활(궁수)", "활은 앞으로 뻗고 시위를 당겼다 놓기.", true));
	private final BooleanSetting staff = register(new BooleanSetting("staff", "지팡이(마법사)", "지팡이는 위로 세워 들고 앞으로 내밀어 시전.", true));
	private final IntSetting strength = register(new IntSetting("strength", "세기", "원래 동작과 섞는 정도입니다(100이면 완전히 새 동작).", 100, 20, 100, 10).unit("%"));

	private final BooleanSetting shoulderOnly = register(new BooleanSetting("shoulder_only", "어깨 시점에서만", "켜면 어깨 시점일 때만, 끄면 F5 3인칭 어디서든 동작이 바뀝니다(1인칭은 내 몸이 안 보여서 해당 없음).", false));

	private final BooleanSetting bowSide = register(new BooleanSetting("bow_side", "활: 대각선으로 서기", "활을 들면 몸을 왼쪽으로 45도 돌려 서서 오른쪽 앞에 활이 오게 합니다. 끄면 정면을 보고 듭니다.", true));

	public WeaponPoseModule() {
		super("weapon_pose", "무기 손동작", ModuleCategory.VIEW, "3인칭에서 검·활·지팡이마다 다른 손동작");
		defaultEnabled(false);
	}

	@Override
	protected void onDisable() {
		WeaponPose.on = false;
	}

	@Override
	public void onTick() {
		WeaponPose.on = true;
		WeaponPose.bowSide = bowSide.get();
		WeaponPose.shoulderOnly = shoulderOnly.get();
		WeaponPose.swordOn = sword.get();
		WeaponPose.bowOn = bow.get();
		WeaponPose.staffOn = staff.get();
		WeaponPose.strength = strength.get() / 100f;
	}
}
