package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.util.NeogulData;
import kr.lunaslight.mod.util.NeogulDungeonHud;
import kr.lunaslight.mod.util.XaeroMineMap;

/**
 * 49-823차(사용자: "미니맵을 직접 만드는 게 아니라 Xaero's Minimap 모드가 있어야 사용 가능하고 이걸 이용한 모드, 다른 사람들도 깔면 쓸 수 있게"):
 * <b>광산 미니맵 연동</b> - 직접 그리지 않고 Xaero's Minimap 을 광산에 맞게 조절한다. Xaero's Minimap 이 없으면 아무 일도 하지 않는다.
 * 광산에서만 미니맵 보이기, 바닥 아이템 점 빼기, 동서남북 글자 빼기, 북쪽 고정, 미니맵 왼쪽 위에 Y 좌표만.
 * 믹스인(XaeroMinimapMixin 등)은 {@link XaeroMineMap} 깃발만 본다. 끄면 Xaero 설정 그대로.
 */
public class NeogulMineMapModule extends Module {

	private final BooleanSetting onlyMine = register(new BooleanSetting(
			"only_mine", "광산에서만 보이기", "광산 밖에서는 미니맵을 숨깁니다.", true));
	private final BooleanSetting noItems = register(new BooleanSetting(
			"no_items", "바닥 아이템 점 빼기", "바닥에 떨어진 아이템을 미니맵에 표시하지 않습니다(플레이어와 몹은 Xaero 설정대로).", true));
	private final BooleanSetting noCompass = register(new BooleanSetting(
			"no_compass", "동서남북 글자 빼기", "미니맵 가장자리의 N, E, S, W 글자를 숨깁니다.", true));
	private final BooleanSetting north = register(new BooleanSetting(
			"north_lock", "북쪽 고정", "미니맵이 돌지 않고 북쪽이 항상 위입니다(광산에 있는 동안).", true));
	private final BooleanSetting showY = register(new BooleanSetting(
			"show_y", "Y 좌표", "미니맵 아래 좌표 줄을 지우고 지금 높이(Y)만 표시합니다.", true));

	private final BooleanSetting face = register(new BooleanSetting(
			"face", "내 위치를 얼굴로", "미니맵 가운데 내 위치를 화살표 대신 작은 내 얼굴(초록 테두리)과 바라보는 방향 표시로 보여 줍니다.", true));
	private final kr.lunaslight.mod.module.setting.IntSetting faceDx = register(new kr.lunaslight.mod.module.setting.IntSetting(
			"face_dx", "얼굴 가로 보정", "얼굴이 지도 가운데에서 어긋나 보이면 좌우로 맞춥니다.", 0, -40, 40, 1));
	private final kr.lunaslight.mod.module.setting.IntSetting faceDy = register(new kr.lunaslight.mod.module.setting.IntSetting(
			"face_dy", "얼굴 세로 보정", "얼굴이 지도 가운데에서 어긋나 보이면 위아래로 맞춥니다.", 0, -40, 40, 1));

	private final BooleanSetting noTrail = register(new BooleanSetting(
			"no_trail", "걸어온 길 점 끄기", "미니맵에 붉은 점선으로 남는 지나온 길(발자취)을 숨깁니다(Xaero's WorldMap 설정).", true));

	private final BooleanSetting caves = register(new BooleanSetting(
			"caves", "동굴 테두리", "지도에 실제로 그려진 내가 있는 동굴(어두운 배경이 아닌 이어진 부분)의 테두리를 미니맵과 전체맵에 초록색으로 따라 그립니다.", true));
	public NeogulMineMapModule() {
		super("neogul_mine_map", "광산 미니맵 연동", ModuleCategory.SERVER,
				"Xaero's Minimap 을 광산에 맞게 조절 (광산에서만, 아이템 점과 방위 글자 빼기, 북쪽 고정, Y 좌표) | Xaero's Minimap 이 필요합니다");
		serverGroup("너굴마을");
		newFeature("49-823");
	}

	@Override
	public void onTick() {
		boolean mine = client != null && client.player != null && NeogulData.onNeogul(client) && "mine".equals(NeogulDungeonHud.location);
		boolean on = isEnabled() && XaeroMineMap.installed();
		XaeroMineMap.hideMap = on && onlyMine.get() && !mine;
		boolean act = on && mine;
		XaeroMineMap.noItems = act && noItems.get();
		XaeroMineMap.noCompass = act && noCompass.get();
		XaeroMineMap.northLock = act && north.get();
		XaeroMineMap.showY = act && showY.get();
		XaeroMineMap.face = act && face.get();
		XaeroMineMap.noTrail = act && noTrail.get();
		XaeroMineMap.caves = act && caves.get();
		if (XaeroMineMap.caves) {
			kr.lunaslight.mod.util.CaveTrace.tick(client);
		}
		XaeroMineMap.faceDx = faceDx.get();
		XaeroMineMap.faceDy = faceDy.get();
	}
}
