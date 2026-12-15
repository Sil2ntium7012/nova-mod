package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.util.ChatState;
import kr.lunaslight.mod.util.LocalCommands;
import kr.lunaslight.mod.util.LunaCompat;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

/**
 * 49-840차(사용자: "프로필 공개 키가 만료되어 대화 기능이 꺼졌습니다. 다시 접속해 보세요 - 고치는 기능 없나"): <b>채팅 키 복구</b>.
 * 마크는 채팅 서명 키가 만료되면 채팅을 꺼 버리고 "다시 접속해 보세요"라고만 한다. 그 줄이 뜨면 몇 초 뒤 같은 서버에 자동으로 다시 접속한다
 * (접속할 때 키를 새로 받는다). 자동 재접속을 끄면 안내만 하고, 채팅창에 /재접속 을 치면 바로 다시 접속한다.
 */
public class ChatKeyFixModule extends Module {

	private final BooleanSetting auto = register(new BooleanSetting(
			"auto", "자동 재접속", "채팅 키가 만료되면 몇 초 뒤 같은 서버에 자동으로 다시 접속합니다. 끄면 안내만 합니다(/재접속 으로 직접).", true));
	private final IntSetting delay = register(new IntSetting(
			"delay", "기다리는 시간", "안내를 띄우고 몇 초 뒤에 다시 접속할지입니다.", 5, 1, 30, 1).unit("초"));

	private int countdown = -1;      // 틱, -1 = 안 세는 중
	private int phase;               // 0 = 대기, 1 = 접속 끊고 다시 들어가기 기다리는 중
	private int phaseTicks;
	private String address;
	private long lastAt;

	public ChatKeyFixModule() {
		super("chat_key_fix", "채팅 키 복구", ModuleCategory.FEATURE, "채팅 키가 만료돼 채팅이 꺼지면 자동으로 다시 접속");
		try {
			ChatState.addLoggedListener(this::onChat);
			LocalCommands.register("재접속", a -> start(0));
			ClientTickEvents.END_CLIENT_TICK.register(mc -> tick());
		} catch (Throwable t) {
			LunaCompat.warnOnce("chatKeyFix:init", t);
		}
	}

	private void onChat(String line) {
		if (!isEnabled() || line == null || countdown >= 0 || phase != 0) {
			return;
		}
		if (!(line.contains("프로필 공개 키") && line.contains("만료")) && !line.contains("expiredProfileKey")) {
			return;
		}
		if (System.currentTimeMillis() - lastAt < 60_000L) {
			return;   // 다시 접속했는데도 또 뜨면 반복하지 않는다
		}
		if (auto.get()) {
			start(delay.get() * 20);
		} else {
			LocalCommands.say("채팅 키가 만료됐습니다. /재접속 을 치면 다시 접속합니다.");
		}
	}

	private void start(int ticks) {
		if (client == null || client.player == null) {
			return;
		}
		String a = AutoReconnectModule.lastServerAddress();
		if (a == null || a.isEmpty()) {
			a = LunaCompat.currentServerAddress(client);
		}
		if (a == null || a.isEmpty()) {
			LocalCommands.say("다시 접속할 서버 주소를 알 수 없습니다. 직접 다시 접속해 주십시오.");
			return;
		}
		address = a;
		countdown = Math.max(1, ticks);
		lastAt = System.currentTimeMillis();
		if (ticks > 0) {
			LocalCommands.say("채팅 키가 만료됐습니다. " + (ticks / 20) + "초 뒤 같은 서버에 다시 접속합니다. (기능 설정에서 끌 수 있습니다)");
		}
	}

	private void tick() {
		try {
			if (countdown > 0 && --countdown == 0) {
				countdown = -1;
				phase = 1;
				phaseTicks = 0;
				LunaCompat.quitToTitle(client);
				return;
			}
			if (phase == 1 && ++phaseTicks >= 30) {   // 끊긴 뒤 타이틀로 돌아올 시간을 준다
				phase = 0;
				if (client.level == null && address != null) {
					AutoReconnectModule.reconnectTo(address);
				}
			}
		} catch (Throwable t) {
			phase = 0;
			countdown = -1;
			LunaCompat.warnOnce("chatKeyFix:tick", t);
		}
	}
}
