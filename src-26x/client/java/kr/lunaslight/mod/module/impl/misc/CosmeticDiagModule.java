package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.RiderCosmetics;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 49-833차(사용자: "다른 클라는 내 치장이 내 시야에 안 보이는데 왜 우리만 보이냐 - 원인을 찾아라").
 * 채팅창에 {@code /치장진단} 을 치면(서버로 안 보냄) 내 둘레 4칸 안의 디스플레이/투명 거치대를 한 줄씩 알려 준다:
 * 종류, 거리, 나한테 타 있는지, 우리 모드가 1인칭에서 숨기는지. 1인칭으로 치장이 보이는 자리에서 쳐서 결과를 보내 주면 원인을 좁힐 수 있다.
 */
public class CosmeticDiagModule extends Module {

	public CosmeticDiagModule() {
		super("cosmetic_diag", "치장 진단", ModuleCategory.FEATURE, "/치장진단 으로 둘레 치장 엔티티를 알려 줌");
		alwaysOn();
		kr.lunaslight.mod.util.LocalCommands.register("치장진단", a -> run());
		try {
			ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
				try {
					if (command == null || !command.trim().equals("치장진단")) {
						return true;
					}
					run();
					return false;
				} catch (Throwable t) {
					LunaCompat.warnOnce("cosDiag", t);
					return true;
				}
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("cosDiag:event", t);
		}
	}

	@Override
	public boolean hiddenInList() {
		return true;
	}

	private void run() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || mc.level == null) {
			return;
		}
		List<String> lines = new ArrayList<>();
		for (Entity e : mc.level.entitiesForRendering()) {
			boolean disp = e instanceof Display;
			boolean stand = e instanceof ArmorStand a && (a.isInvisible() || a.isMarker());
			if (!disp && !stand) {
				continue;
			}
			double dx = e.getX() - mc.player.getX(), dy = e.getY() - mc.player.getY(), dz = e.getZ() - mc.player.getZ();
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d > 4.0) {
				continue;
			}
			Entity root = e.getRootVehicle();
			String ride = root == e ? "안 탐" : root == mc.player ? "§a나한테 탐" : "남한테 탐";
			boolean hide = RiderCosmetics.hideInFirstPerson(e);
			lines.add(String.format(Locale.ROOT, "%s 거리 %.1f(y %+.1f) %s %s", e.getType().toString().replace("entity.minecraft.", ""),
					d, dy, ride, hide ? "§c[1인칭 숨김]" : "§7[그대로 그림]"));
		}
		lines.sort(String::compareTo);
		kr.lunaslight.mod.util.LocalCommands.say("§e[Nova] 치장 진단 - 둘레 4칸 안 " + lines.size() + "개 (" + (mc.options.getCameraType().isFirstPerson() ? "1인칭" : "3인칭") + ")");
		for (int i = 0; i < Math.min(14, lines.size()); i++) {
			kr.lunaslight.mod.util.LocalCommands.say("§7- §f" + lines.get(i));
		}
		if (lines.size() > 14) {
			kr.lunaslight.mod.util.LocalCommands.say("§7… 외 " + (lines.size() - 14) + "개");
		}
	}
}
