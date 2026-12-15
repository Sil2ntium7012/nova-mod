package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.gui.SwearConfirmScreen;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.util.ChatState;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulData;
import kr.lunaslight.mod.util.SwearFilter;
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

	// 49-836차(사용자: "욕설방지 지역채팅도 기본 세팅으로 하고 설정에서는 섬채팅도 확인하기로"): 채널마다 켜고 끈다. 전체·동네(지역)는 기본 켬, 섬은 기본 끔.
	private final BooleanSetting checkAll = register(new BooleanSetting(
			"check_all", "전체채팅 검사", "전체채팅으로 보내는 글에 욕설이 있는지 검사합니다. 지금 채널을 모를 때도 전체로 봅니다.", true));
	private final BooleanSetting checkLocal = register(new BooleanSetting(
			"check_local", "지역(동네)채팅 검사", "지역(동네)채팅으로 보내는 글에 욕설이 있는지 검사합니다.", true));
	private final BooleanSetting checkIsland = register(new BooleanSetting(
			"check_island", "섬채팅 검사", "섬채팅으로 보내는 글에 욕설이 있는지 검사합니다.", false));

	// 49-828차(사용자: "채팅 테두리 - 전챗이면 노랑주황, 섬챗이면 초록, 지역채팅이면 주황"): 채팅 입력칸 테두리를 지금 채널 색으로
	private final BooleanSetting border = register(new BooleanSetting(
			"border", "채팅 테두리", "채팅 입력칸 테두리를 지금 채널 색으로 칠합니다(전체 노랑주황, 섬 초록, 동네 주황). 채널을 알 때만 보입니다.", false));

	private static volatile String channel = "";   // "전체", "섬", "동네", 모르면 빈 글
	private static volatile String bypass = "";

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

	/** 49-838차(사용자: "MingHa_가 욕하면 절대 안 나가게, 나만 보이고, 경고 메시지"): 이 닉네임은 욕이 든 채팅을 서버로 보내지 않는다(설정과 상관없이). */
	private static final String NO_SWEAR_NAME = "MingHa_";

	private boolean allow(String message) {
		try {
			if (message != null && client != null && client.player != null && !message.startsWith("/")
					&& NO_SWEAR_NAME.equalsIgnoreCase(LunaCompat.sessionName(client)) && hasSwear(message)) {
				final String shown = message;
				client.execute(() -> {
					LunaCompat.printLocalMessage(client, "§7" + NO_SWEAR_NAME + ": " + shown);   // 나만 보이는 척(서버로는 안 보냄)
					kr.lunaslight.mod.util.LocalCommands.say("요조숙녀는 욕할 수 없습니다.");
				});
				return false;
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("swearGuard:forced", t);
		}
		if (!isEnabled() || message == null || client == null || client.player == null || !NeogulData.onNeogul(client)) {
			return true;
		}
		if (message.equals(bypass)) {
			bypass = "";
			return true;
		}
		String ch = channel;
		boolean checked = switch (ch) {
			case "섬" -> checkIsland.get();
			case "동네" -> checkLocal.get();
			default -> checkAll.get();   // 전체, 또는 채널을 모를 때
		};
		if (!checked || !hasSwear(message)) {
			return true;
		}
		final String label = switch (ch) {
			case "전체" -> "전체채팅";
			case "섬" -> "섬채팅";
			case "동네" -> "지역채팅";
			default -> "채팅";
		};
		client.execute(() -> LunaCompat.showScreen(client, new SwearConfirmScreen(label, message, () -> {
			bypass = message;
			LunaCompat.sendChatOrCommand(client, message);
		})));
		return false;
	}

	/** 욕설(초성, 변형, 영타 포함)이 들었는지 - 자세한 규칙은 {@link SwearFilter}. */
	static boolean hasSwear(String s) {
		return SwearFilter.has(s);
	}
}
