package kr.lunaslight.mod.util;

import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 49-833차(사용자: "너가 여태 만든 명령어 하나도 안 된 거 알지"): 노바가 만든 채팅 명령어(/석탄절약, /치장진단 …)를 서버로 보내지 않고 처리한다.
 * Fabric의 ClientSendMessageEvents.ALLOW_COMMAND는 26.1.2에서 이 명령에 안 걸려 서버로 나갔으므로, 채팅 화면에서 엔터를 누르는 순간
 * 입력칸 글자를 직접 보고(ChatScreen 키 입력 이벤트) 우리 명령이면 여기서 처리하고 키 입력을 삼킨다(명령은 서버로 안 나감).
 */
public final class LocalCommands {
	private LocalCommands() {
	}

	public interface Handler {
		void run(String args);
	}

	private static final Map<String, Handler> MAP = new LinkedHashMap<>();
	private static boolean hooked;

	public static synchronized void register(String name, Handler h) {
		MAP.put(name, h);
		hookDispatcher();
		if (hooked) {
			return;
		}
		hooked = true;
		try {
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, w, h2) -> {
				if (!(screen instanceof ChatScreen)) {
					return;
				}
				net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.allowKeyPress(screen)
						.register((s, e) -> !intercept(s, e.key()));
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("localCommands:hook", t);
		}
	}

	/** 49-834차(사용자: "글씨도 그라데이션에 노란색 말고 다른 색으로 예쁘게"): 하늘색 → 보라 그라데이션 한 줄을 내 채팅창에만 띄운다. */
	public static void say(String text) {
		say(text, 0x7DE8FF, 0xC58BFF);
	}

	public static void say(String text, int from, int to) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		try {
			String plain = text.replaceAll("§.", "");
			net.minecraft.network.chat.MutableComponent root = net.minecraft.network.chat.Component.empty();
			int n = plain.codePointCount(0, plain.length());
			int i = 0;
			for (int off = 0; off < plain.length(); ) {
				int cp = plain.codePointAt(off);
				off += Character.charCount(cp);
				float t = n <= 1 ? 0f : i / (float) (n - 1);
				int r = Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
				int g = Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
				int b = Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
				root.append(net.minecraft.network.chat.Component.literal(new String(Character.toChars(cp))).withColor((r << 16) | (g << 8) | b));
				i++;
			}
			Object hud = LunaCompat.inGameHud(mc);
			Object chat = LunaCompat.callNoArg(hud, "getChatHud");
			if (chat == null) {
				chat = LunaCompat.callNoArg(hud, "getChat");
			}
			if (chat == null) {
				return;
			}
			for (java.lang.reflect.Method m : chat.getClass().getMethods()) {
				if (m.getParameterCount() == 1 && "addClientSystemMessage".equals(m.getName()) && m.getParameterTypes()[0].isInstance(root)) {
					m.invoke(chat, root);
					return;
				}
			}
			for (java.lang.reflect.Method m : chat.getClass().getMethods()) {
				if (m.getParameterCount() == 1 && LunaCompat.nameMatches(chat.getClass(), "addMessage", m.getName()) && m.getParameterTypes()[0].isInstance(root)) {
					m.invoke(chat, root);
					return;
				}
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("localCommands:say", t);
			LunaCompat.printLocalMessage(mc, text);
		}
	}

	private static boolean dispatcherHooked;

	/**
	 * 49-834차(사용자: "빨간색으로 안 뜨게"): 마인크래프트는 자기가 모르는 명령을 입력하는 동안 빨간 오류 글을 띄운다.
	 * Fabric 클라이언트 명령(ClientCommandRegistrationCallback)에 같은 이름을 등록해 두면 "아는 명령"이 되어 빨간 글이 안 뜬다.
	 * 이름이 버전마다 달라질 수 있어 리플렉션으로 붙이고, 못 붙이면 조용히 넘어간다(엔터 가로채기는 그대로 동작).
	 */
	private static synchronized void hookDispatcher() {
		if (dispatcherHooked) {
			return;
		}
		dispatcherHooked = true;
		try {
			Class<?> cb = Class.forName("net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback");
			Object event = cb.getField("EVENT").get(null);
			Object proxy = java.lang.reflect.Proxy.newProxyInstance(cb.getClassLoader(), new Class<?>[]{cb}, (p, m, a) -> {
				switch (m.getName()) {
					case "hashCode":
						return System.identityHashCode(p);
					case "equals":
						return a != null && a.length == 1 && p == a[0];
					case "toString":
						return "LocalCommands";
					default:
						break;
				}
				if (m.getName().equals("register") && a != null && a.length >= 1 && a[0] instanceof com.mojang.brigadier.CommandDispatcher<?> d) {
					addNodes(d);
				}
				return null;
			});
			event.getClass().getMethod("register", Object.class).invoke(event, proxy);
		} catch (Throwable t) {
			LunaCompat.warnOnce("localCommands:dispatcher", t);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void addNodes(com.mojang.brigadier.CommandDispatcher d) {
		for (String name : MAP.keySet()) {
			try {
				com.mojang.brigadier.builder.LiteralArgumentBuilder lit = com.mojang.brigadier.builder.LiteralArgumentBuilder.literal(name);
				lit.executes(c -> {
					run(name, "");
					return 1;
				});
				lit.then(com.mojang.brigadier.builder.RequiredArgumentBuilder.argument("args", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
						.executes(c -> {
							run(name, com.mojang.brigadier.arguments.StringArgumentType.getString((com.mojang.brigadier.context.CommandContext) c, "args"));
							return 1;
						}));
				d.register(lit);
			} catch (Throwable t) {
				LunaCompat.warnOnce("localCommands:node", t);
			}
		}
	}

	private static void run(String name, String args) {
		Handler h = MAP.get(name);
		if (h != null) {
			h.run(args);
		}
	}

	private static boolean intercept(Object screen, int key) {
		try {
			if (key != 257 && key != 335) {   // Enter, 키패드 Enter
				return false;
			}
			java.lang.reflect.Field f = LunaCompat.findField(ChatScreen.class, "input");
			if (f == null) {
				return false;
			}
			f.setAccessible(true);
			if (!(f.get(screen) instanceof EditBox box)) {
				return false;
			}
			String text = box.getValue().trim();
			if (!text.startsWith("/")) {
				return false;
			}
			String body = text.substring(1).trim();
			int sp = body.indexOf(' ');
			String name = sp < 0 ? body : body.substring(0, sp);
			Handler h = MAP.get(name);
			if (h == null) {
				return false;
			}
			box.setValue("");
			LunaCompat.setScreen(null);
			h.run(sp < 0 ? "" : body.substring(sp + 1).trim());
			return true;
		} catch (Throwable t) {
			LunaCompat.warnOnce("localCommands:intercept", t);
			return false;
		}
	}
}
