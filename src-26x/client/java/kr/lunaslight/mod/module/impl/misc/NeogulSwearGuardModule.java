package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.gui.SwearConfirmScreen;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.util.ChatState;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulData;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.Locale;

/**
 * 49-827차(사용자: "전체채팅 욕설 방지 기능 - 초성이든 욕설이든 들어간 것 같으면 확인 메시지, 눌러야 보내지고 아니면 삭제"):
 * 전체채팅으로 나가는 글에 욕설(초성 포함)이 있으면 보내지 않고 확인 창을 먼저 띄운다. 섬/동네 채팅은 검사하지 않는다(설정으로 전부 검사 가능).
 * 지금 채널은 "채팅 채널을 ○○채팅(으)로 변경하였습니다." 줄과 /전체채팅 /섬채팅 /동네채팅 입력으로 안다(모르면 전체로 본다).
 */
public class NeogulSwearGuardModule extends Module {

	private final BooleanSetting everywhere = register(new BooleanSetting(
			"everywhere", "모든 채널 검사", "끄면 전체채팅으로 보내는 글만 검사합니다. 켜면 섬, 동네 채팅도 검사합니다.", false));

	// 49-828차(사용자: "채팅 테두리 - 전챗이면 노랑주황, 섬챗이면 초록, 지역채팅이면 주황"): 채팅 입력칸 테두리를 지금 채널 색으로
	private final BooleanSetting border = register(new BooleanSetting(
			"border", "채팅 테두리", "채팅 입력칸 테두리를 지금 채널 색으로 칠합니다(전체 노랑주황, 섬 초록, 동네 주황). 채널을 알 때만 보입니다.", false));

	private static volatile String channel = "";   // "전체", "섬", "동네", 모르면 빈 글
	private static volatile String bypass = "";

	/** 정규화 뒤 들어 있으면 욕설로 보는 말. */
	private static final String[] WORDS = {
			"시발", "씨발", "씨빨", "시빨", "싀발", "쉬발", "씨팔", "시팔", "씨바알", "시이발", "씨이발",
			"병신", "븅신", "빙신", "병쉰", "지랄", "지럴", "좆", "존나", "존내", "쫀나", "개새끼", "개새", "새끼야", "썅", "씹", "염병", "옘병",
			"미친놈", "미친년", "미친새끼", "또라이", "느금", "니애미", "니애비", "느그엄마", "니엄마", "애미", "걸레", "창녀", "창놈", "한남충", "김치녀",
			"ㅅㅂ", "ㅆㅂ", "ㅂㅅ", "ㅄ", "ㅈㄹ", "ㅁㅊ", "ㅈㄴ", "ㄲㅈ", "ㄷㅊ", "ㅅㅂㄹㅁ", "ㅂㅁㅅ",
			"fuck", "shit", "bitch", "asshole", "tlqkf", "qudtls", "wlfkf", "sibal", "ssibal"};

	public NeogulSwearGuardModule() {
		super("neogul_swear_guard", "전체채팅 욕설 방지", ModuleCategory.SERVER,
				"전체채팅에 욕설(초성 포함)이 든 글을 보내기 전에 확인 창을 띄우고, 채팅 입력칸 테두리를 채널 색으로 칠합니다");
		serverGroup("너굴마을");
		newFeature("49-827");
		defaultEnabled(true);
		try {
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
				if (screen instanceof ChatScreen) {
					net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(screen).register((sc, g, mx, my, d) -> drawBorder(sc, g));
				}
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("swearGuard:border", t);
		}
		try {
			ChatState.addLoggedListener(line -> {
				try {
					int i = line == null ? -1 : line.indexOf("채팅 채널을");
					if (i >= 0) {
						String t = line.substring(i + 6);
						if (t.contains("전체채팅")) {
							channel = "전체";
						} else if (t.contains("섬채팅")) {
							channel = "섬";
						} else if (t.contains("동네채팅")) {
							channel = "동네";
						}
					}
				} catch (Throwable ignored) {
				}
			});
			ClientSendMessageEvents.ALLOW_COMMAND.register(command -> {
				if (command != null) {
					String c = command.trim();
					if (c.equals("전체채팅")) {
						channel = "전체";
					} else if (c.equals("섬채팅")) {
						channel = "섬";
					} else if (c.equals("동네채팅")) {
						channel = "동네";
					}
				}
				return true;
			});
			ClientSendMessageEvents.ALLOW_CHAT.register(message -> {
				try {
					return allow(message);
				} catch (Throwable t) {
					LunaCompat.warnOnce("swearGuard", t);
					return true;
				}
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("swearGuard:init", t);
		}
	}

	private void drawBorder(net.minecraft.client.gui.screens.Screen sc, GuiGraphicsExtractor g) {
		try {
			if (!isEnabled() || !border.get() || client == null || client.player == null || !NeogulData.onNeogul(client)) {
				return;
			}
			int col = switch (channel) {
				case "전체" -> 0xFFFFB52E;   // 노랑주황
				case "섬" -> 0xFF4CD964;     // 초록
				case "동네" -> 0xFFFF7A1A;   // 주황
				default -> 0;
			};
			if (col == 0) {
				return;
			}
			int x1 = 2, y1 = sc.height - 14, x2 = sc.width - 2, y2 = sc.height - 2;
			g.fill(x1, y1, x2, y1 + 1, col);
			g.fill(x1, y2 - 1, x2, y2, col);
			g.fill(x1, y1 + 1, x1 + 1, y2 - 1, col);
			g.fill(x2 - 1, y1 + 1, x2, y2 - 1, col);
		} catch (Throwable t) {
			LunaCompat.warnOnce("swearGuard:drawBorder", t);
		}
	}

	private boolean allow(String message) {
		if (!isEnabled() || message == null || client == null || client.player == null || !NeogulData.onNeogul(client)) {
			return true;
		}
		if (message.equals(bypass)) {
			bypass = "";
			return true;
		}
		if (!everywhere.get() && !(channel.isEmpty() || channel.equals("전체"))) {
			return true;
		}
		if (!hasSwear(message)) {
			return true;
		}
		client.execute(() -> LunaCompat.showScreen(client, new SwearConfirmScreen(message, () -> {
			bypass = message;
			LunaCompat.sendChatOrCommand(client, message);
		})));
		return false;
	}

	/** 띄어쓰기, 숫자, 기호를 빼고 소문자로 맞춘 뒤 욕설이 있는지 본다. */
	static boolean hasSwear(String s) {
		StringBuilder sb = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); i++) {
			char c = Character.toLowerCase(s.charAt(i));
			if ((c >= '가' && c <= '힣') || (c >= 'ㄱ' && c <= 'ㅣ') || (c >= 'a' && c <= 'z')) {
				sb.append(c);
			}
		}
		String n = sb.toString().toLowerCase(Locale.ROOT);
		for (String w : WORDS) {
			if (n.contains(w)) {
				return true;
			}
		}
		return false;
	}
}
