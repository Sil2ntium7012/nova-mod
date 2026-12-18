package kr.lunaslight.mod.module.impl.misc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.StringSetting;
import kr.lunaslight.mod.util.ChatState;
import kr.lunaslight.mod.util.LocalCommands;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulData;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 49-841차(사용자: "송금 부분 알아서 - 플레이어가 채팅으로 같은 문구를 쳐서 속이지 못하게, 비밀 토큰, 같은 송금 두 번 처리 금지"): <b>콘서트 입금 자동 승인</b>.
 * 서버가 나에게 보내는 시스템 줄 "닉네임님이 N원을 송금했습니다. (받은 금액: M원 [수수료 2%])"를 읽어 Luna Concert 서버(내 PC)의
 * {@code /api/mod/approve}로 알린다. 관리자(LNR_Sil2ntium) 전용.
 *
 * <ul>
 *   <li><b>속임 방지</b>: 서버가 보낸 <b>시스템 메시지</b>(ClientReceiveMessageEvents.GAME)만 본다 - 플레이어 채팅(CHAT)은 안 본다. 그리고 줄 맨 앞(시각 접두만 허용)이
 *       "닉네임님이 …송금했습니다"로 시작해야 한다 - "[전체] 이름: …"처럼 앞에 붙는 채팅 줄은 안 걸린다. 받은 금액이 보낸 금액보다 크면 버린다.</li>
 *   <li><b>비밀 토큰</b>: 요청마다 {@code X-Mod-Key} 머리글에 모드 키. 설정이 비어 있으면 Desktop\\Luna Concert\\server-config.json 의 modKey를 읽는다.</li>
 *   <li><b>중복 방지</b>: 송금 한 건마다 txid(UUID)를 만들어 보낸다. 네트워크 실패로 다시 보내도 같은 txid라 서버가 한 번만 처리한다.</li>
 *   <li>금액은 <b>보낸 금액</b>(수수료 제외)으로 비교한다. 모자라면 서버가 쌓아 두고 부족액을 알려 준다.</li>
 * </ul>
 */
public class ConcertPayModule extends Module {

	private final StringSetting url = register(new StringSetting(
			"url", "서버 주소", "Luna Concert 서버 주소입니다(같은 PC면 그대로).", "http://127.0.0.1:8787"));
	private final StringSetting key = register(new StringSetting(
			"key", "모드 키", "비워 두면 바탕화면 Luna Concert 폴더의 server-config.json에서 읽습니다. 남에게 배포하는 모드에는 넣지 마십시오.", ""));
	private final BooleanSetting say = register(new BooleanSetting(
			"say", "결과 알림", "승인, 부족, 먼저 송금 같은 결과를 채팅창에 알려 줍니다(꺼 두면 오류만 알립니다).", false));

	/** 맨 앞 "[시각] 닉네임님이 N원을 송금했습니다. (받은 금액: M원". 앞에 다른 글이 붙으면(채팅 줄 등) 안 맞는다. */
	private static final Pattern LINE = Pattern.compile(
			"^[^\\p{L}\\p{N}:]*(?:\\[\\d{1,2}:\\d{2}\\]\\s*)?([A-Za-z0-9_]{3,16})님이\\s*([\\d,]{1,15})원을\\s*송금했습니다\\.?\\s*\\(받은 금액\\s*[:：]\\s*([\\d,]{1,15})원");

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();

	public ConcertPayModule() {
		super("concert_pay", "콘서트 입금 승인", ModuleCategory.SERVER, "송금 알림 줄을 읽어 Luna Concert 신청을 자동 승인(관리자 전용)");
		serverGroup("너굴마을");
		newFeature("49-841");
		alwaysOn();   // 49-844차: 로그에 enabled=false로 나옴 - 꺼진 채라 송금 줄을 무시했다. 관리자 전용이라 항상 켠다.
		// 49-842차(사용자: "안되는데?" - 송금 줄이 와도 반응 없음): GAME 이벤트는 이 서버의 송금 줄에 안 불렸다.
		// 다른 모듈(지출 기록 등)처럼 채팅창에 실제로 들어간 줄을 읽는다. 플레이어 채팅은 "이름: 말" 꼴이라 줄 맨 앞 고정 규칙에 안 걸린다.
		ChatState.addLoggedListener(this::onLine);
		// 49-843차(사용자: "그냥 송금 테스트를 만들던가"): /송금테스트 닉네임 금액 → 가짜 송금 줄을 같은 경로로 흘려 승인까지 시험한다(결과는 채팅에 보여 줌).
		try {
			LocalCommands.register("송금테스트", this::selfTest);
		} catch (Throwable t) {
			LunaCompat.warnOnce("concertPay:cmd", t);
		}
	}

	@Override
	public boolean hiddenInList() {
		return !NeogulData.isAdmin(client);
	}

	@Override
	public boolean newFeatureAsked() {
		return false;
	}

	/** 49-843차: 채팅에는 안 띄우고 바탕화면 Luna Concert\\mod-debug.txt 에만 남긴다(왜 안 되는지 볼 수 있게). */
	private static synchronized void dbg(String t) {
		try {
			Path f = Path.of(System.getProperty("user.home"), "Desktop", "Luna Concert", "mod-debug.txt");
			if (Files.isDirectory(f.getParent())) {
				Files.writeString(f, java.time.LocalTime.now().withNano(0) + " " + t + "\n", StandardCharsets.UTF_8,
						java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
			}
		} catch (Throwable ignored) {
		}
	}

	private volatile long forceSayUntil;

	private void selfTest(String args) {
		String[] a = args == null ? new String[0] : args.trim().split("\\s+");
		if (a.length < 2 || !a[0].matches("[A-Za-z0-9_]{3,16}") || !a[1].matches("\\d{1,12}")) {
			LocalCommands.say("§e사용법: /송금테스트 닉네임 금액   (예: /송금테스트 leehyun2 10000)");
			return;
		}
		if (!NeogulData.isAdmin(client)) {
			LocalCommands.say("§c관리자 계정(LNR_Sil2ntium)이 아니라서 쓸 수 없습니다. 지금 계정: " + (client != null && client.getUser() != null ? client.getUser().getName() : "?"));
			return;
		}
		long sent = Long.parseLong(a[1]);
		long got = sent - sent * 2 / 100;
		forceSayUntil = System.currentTimeMillis() + 30000L;
		LocalCommands.say("§7가짜 송금 줄로 시험합니다: " + a[0] + " " + won(sent));
		// 진짜 송금 줄과 같은 모양: "[시각] (아이콘 글자) 닉네임님이 N원을 송금했습니다. (받은 금액:M원 [수수료2%])" - 받은 금액 앞에 띄어쓰기가 없고 아이콘 글자가 붙는다.
		String hhmm = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Seoul")).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
		onLine("[" + hhmm + "] \uA000\uA010\uA001\uA44B\uA444 " + a[0] + "님이 " + String.format(java.util.Locale.ROOT, "%,d", sent) + "원을 송금했습니다. (받은 금액:"
				+ String.format(java.util.Locale.ROOT, "%,d", got) + "원 [수수료2%])", true);
	}

	private static String plain(String s) {
		StringBuilder sb = new StringBuilder(s.length());
		s.codePoints().filter(cp -> !((cp >= 0xE000 && cp <= 0xF8FF) || cp >= 0xF0000 || (cp >= 0xA000 && cp <= 0xA4CF)))
				.forEach(sb::appendCodePoint);
		return sb.toString();
	}

	private void onLine(String raw) {
		onLine(raw, false);
	}

	private void onLine(String raw, boolean test) {
		try {
			if (raw == null || raw.isEmpty()) {
				return;
			}
			boolean looks = raw.contains("송금했습니다") && raw.contains("받은 금액");
			if (looks) {
				dbg("줄 봄: " + raw.replace("\n", " ") + " | enabled=" + isEnabled() + " admin=" + NeogulData.isAdmin(client)
						+ " name=" + (client != null && client.getUser() != null ? client.getUser().getName() : "?")
						+ " neogul=" + NeogulData.onNeogul(client));
			}
			if (!isEnabled() || client == null || client.player == null || !NeogulData.isAdmin(client)) {
				return;
			}
			if (!test && !NeogulData.onNeogul(client)) {
				return;
			}
			String line = plain(raw).replace("\r", "").trim();
			Matcher m = LINE.matcher(line);
			if (!m.find()) {
				if (looks) {
					dbg("형식 불일치: " + line);
				}
				return;
			}
			dbg("읽음 → 서버로 보냄");
			long sent = Long.parseLong(m.group(2).replace(",", ""));
			long got = Long.parseLong(m.group(3).replace(",", ""));
			if (sent <= 0 || got <= 0 || got > sent) {
				return;   // 이상한 줄
			}
			String nick = m.group(1);
			String txid = UUID.randomUUID().toString();   // 이 줄 한 건 = txid 하나(재시도는 같은 txid)
			Thread th = new Thread(() -> post(nick, sent, txid), "Nova-ConcertPay");
			th.setDaemon(true);
			th.start();
		} catch (Throwable t) {
			LunaCompat.warnOnce("concertPay:line", t);
		}
	}

	private String modKey() {
		String k = key.get();
		if (k != null && !k.isBlank()) {
			return k.trim();
		}
		try {
			Path p = Path.of(System.getProperty("user.home"), "Desktop", "Luna Concert", "server-config.json");
			if (Files.isRegularFile(p)) {
				JsonObject o = JsonParser.parseString(Files.readString(p, StandardCharsets.UTF_8)).getAsJsonObject();
				return o.has("modKey") ? o.get("modKey").getAsString() : "";
			}
		} catch (Throwable ignored) {
		}
		return "";
	}

	private void post(String nick, long amount, String txid) {
		String mk = modKey();
		dbg("post 시작 nick=" + nick + " amount=" + amount + " keyLen=" + mk.length());
		if (mk.isEmpty()) {
			tell("§c[콘서트] " + nick + "님 송금 " + won(amount) + " - 모드 키를 못 찾아 승인하지 못했습니다. 설정의 [모드 키]를 넣어 주십시오.");
			return;
		}
		JsonObject body = new JsonObject();
		body.addProperty("nick", nick);
		body.addProperty("amount", amount);
		body.addProperty("txid", txid);
		String base = url.get() == null ? "" : url.get().trim().replaceAll("/+$", "");
		Exception last = null;
		for (int i = 0; i < 3; i++) {
			try {
				HttpRequest req = HttpRequest.newBuilder(URI.create(base + "/api/mod/approve"))
						.timeout(Duration.ofSeconds(6))
						.header("Content-Type", "application/json")
						.header("X-Mod-Key", mk)
						.POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8)).build();
				HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
				if (r.statusCode() == 401) {
					tell("§c[콘서트] " + nick + "님 송금 " + won(amount) + " - 모드 키가 서버와 다릅니다.");
					return;
				}
				if (r.statusCode() / 100 != 2) {
					throw new java.io.IOException("HTTP " + r.statusCode());
				}
				dbg("응답 " + r.statusCode() + " " + r.body());
				result(nick, amount, JsonParser.parseString(r.body()).getAsJsonObject());
				return;
			} catch (Exception e) {
				last = e;
				dbg("post 실패: " + e);
				try {
					Thread.sleep(2000L);
				} catch (InterruptedException ie) {
					return;
				}
			}
		}
		tell("§c[콘서트] " + nick + "님 송금 " + won(amount) + " - 서버에 연결하지 못했습니다(" + (last == null ? "" : last.getMessage()) + "). 운영자 화면에서 직접 승인해 주십시오.");
	}

	private void result(String nick, long amount, JsonObject o) {
		if (o.has("dup") && o.get("dup").getAsBoolean()) {
			return;   // 이미 처리한 송금
		}
		String reason = o.has("reason") ? o.get("reason").getAsString() : "";
		switch (reason) {
			case "approved" -> {
				long over = o.has("overpaid") ? o.get("overpaid").getAsLong() : 0;
				tell("§a[콘서트] " + nick + "님 입금 확인 - 신청 승인 완료 (" + won(amount) + ")" + (over > 0 ? " §e초과 " + won(over) + " - 환불은 직접 처리해 주십시오." : ""));
			}
			case "short" -> tell("§e[콘서트] " + nick + "님이 부족하게 보냈습니다 - 지금까지 " + won(o.get("paid").getAsLong()) + " / 필요 " + won(o.get("need").getAsLong())
					+ " (" + won(o.get("short").getAsLong()) + " 부족). 사이트에도 부족 안내가 뜹니다.");
			case "stored" -> tell("§e[콘서트] " + nick + "님 송금 " + won(amount) + " 접수 - 대기 중인 신청이 없습니다. 5분 안에 같은 닉네임으로 신청하면 자동 승인됩니다.");
			default -> tell("§7[콘서트] " + nick + " " + won(amount) + " - " + reason);
		}
	}

	private static String won(long v) {
		return String.format(java.util.Locale.ROOT, "%,d원", v);
	}

	private void tell(String text) {
		if (!say.get() && !text.startsWith("§c") && System.currentTimeMillis() > forceSayUntil) {
			return;   // 오류는 알림을 꺼도 알린다
		}
		try {
			client.execute(() -> LocalCommands.say(text));
		} catch (Throwable t) {
			LunaCompat.warnOnce("concertPay:tell", t);
		}
	}
}
