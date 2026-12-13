package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.HudPosition;
import kr.lunaslight.mod.module.setting.PositionSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulCoalSaved;
import kr.lunaslight.mod.util.NeogulData;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.List;
import java.util.Locale;

/**
 * 49-826차(사용자: "그 메시지로 아낀 요리용 석탄 개수 알 수 있는 명령어, 우리 모드 말야"): <b>절약한 요리용 석탄</b>.
 * 채팅창에 <code>/석탄절약</code> 을 치면 서버로 보내지 않고 내 채팅창에 합계를 알려 준다(<code>/석탄절약 다시</code> = 지난 기록부터 다시 세기).
 * 지난 합계는 게임 기록에서 한 번 세고, 이후는 채팅 줄로 쌓는다({@link NeogulCoalSaved}). 설정에서 HUD 한 줄로도 볼 수 있다.
 */
public class NeogulCoalSavedModule extends Module {

	private final BooleanSetting hud = register(new BooleanSetting(
			"show_hud", "화면에 표시", "절약한 요리용 석탄 합계를 화면에 한 줄로 보여 줍니다. 꺼도 /석탄절약 명령어는 됩니다.", false));
	private final PositionSetting position = register(new PositionSetting(
			"position", "위치", "표시 위치입니다.", HudPosition.of(HudPosition.Anchor.TOP_LEFT, 1, 170)));

	private boolean scanStarted;

	public NeogulCoalSavedModule() {
		super("neogul_coal_saved", "절약한 요리용 석탄", ModuleCategory.SERVER,
				"돋보기 효과로 절약했다는 메시지의 요리용 석탄 개수를 지난 기록까지 합산, 채팅창에 /석탄절약 입력 시 합계 표시");
		serverGroup("너굴마을");
		newFeature("49-826");
		defaultEnabled(true);
		enableHudStyle();
		kr.lunaslight.mod.util.ChatState.addLoggedListener(line -> {
			try {
				NeogulCoalSaved.onChat(line);
			} catch (Throwable t) {
				LunaCompat.warnOnce("coalSaved:chat", t);
			}
		});
		kr.lunaslight.mod.util.LocalCommands.register("석탄절약", a -> {
			try {
				NeogulCoalSaved.scanOnce();
				if (a.endsWith("다시")) {
					NeogulCoalSaved.reset();
					NeogulCoalSaved.scanOnce();
					kr.lunaslight.mod.util.LocalCommands.say("§e[Nova] 지난 기록부터 다시 세는 중입니다. 잠시 뒤에 /석탄절약 으로 확인해 주십시오.");
				} else {
					kr.lunaslight.mod.util.LocalCommands.say(message());
				}
			} catch (Throwable t) {
				LunaCompat.warnOnce("coalSaved:cmd2", t);
			}
		});
		try {
			ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
				try {
					if (command == null) {
						return true;
					}
					String c = command.trim();
					if (!c.equals("석탄절약") && !c.startsWith("석탄절약 ")) {
						return true;
					}
					NeogulCoalSaved.scanOnce();
					if (c.endsWith("다시")) {
						NeogulCoalSaved.reset();
						NeogulCoalSaved.scanOnce();
						kr.lunaslight.mod.util.LocalCommands.say("§e[Nova] 지난 기록부터 다시 세는 중입니다. 잠시 뒤에 /석탄절약 으로 확인해 주십시오.");
					} else {
						kr.lunaslight.mod.util.LocalCommands.say(message());
					}
					return false;   // 서버로 보내지 않는다
				} catch (Throwable t) {
					LunaCompat.warnOnce("coalSaved:cmd", t);
					return true;
				}
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("coalSaved:event", t);
		}
	}

	private static String message() {
		String tail = NeogulCoalSaved.scanning() ? " §7(지난 기록 세는 중 - 잠시 뒤 다시 확인)" : "";
		return "§e[Nova] 절약한 요리용 석탄 §f" + String.format(Locale.ROOT, "%,d", NeogulCoalSaved.total())
				+ "§e개 §7(절약 메시지 " + String.format(Locale.ROOT, "%,d", NeogulCoalSaved.times()) + "번)" + tail;
	}

	@Override
	public void onTick() {
		if (!scanStarted && client != null && client.player != null && NeogulData.onNeogul(client)) {
			scanStarted = true;
			NeogulCoalSaved.scanOnce();
		}
	}

	private List<String> lines(boolean sample) {
		long total = sample ? 1234 : NeogulCoalSaved.total();
		return List.of("§b절약한 요리용 석탄 §f" + String.format(Locale.ROOT, "%,d", total) + "§b개"
				+ (!sample && NeogulCoalSaved.scanning() ? " §7(세는 중)" : ""));
	}

	@Override
	public boolean hasPreview() {
		return true;
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tick) {
		boolean sample = isPreview();
		if (!sample && (!hud.get() || client.player == null || !NeogulData.onNeogul(client))) {
			return;
		}
		List<String> ls = lines(sample);
		int w = hudLinesWidth(ls), h = hudLinesHeight(ls);
		int x = position.get().resolveX(client.getWindow().getGuiScaledWidth(), w);
		int y = position.get().resolveY(client.getWindow().getGuiScaledHeight(), h);
		drawHudLines(ctx, ls, x, y, 0xFFFFFFFF);
	}

	@Override
	public boolean hasNewFeaturePreview() {
		return true;
	}

	@Override
	public void drawNewFeaturePreview(GuiGraphicsExtractor ctx, int x, int y, int w, int h) {
		List<String> ls = lines(true);
		int lw = hudLinesWidth(ls), lh = hudLinesHeight(ls);
		drawHudLines(ctx, ls, x + (w - lw) / 2, y + (h - lh) / 2, 0xFFFFFFFF);
	}
}
