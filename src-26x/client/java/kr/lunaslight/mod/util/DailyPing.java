package kr.lunaslight.mod.util;

import net.fabricmc.loader.api.FabricLoader;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.UUID;

/**
 * 49-835차(사용자: "클라이언트를 왜 배포해야 해, 모드를 업데이트한 건데" - 일평균 사용자 집계).
 * 모드는 런처가 자동으로 받아 가므로, 집계 신호를 런처가 아니라 모드가 보낸다: 게임을 켜고 30초 뒤, 하루에 한 번.
 * 보내는 것은 무작위 설치 번호, 종류(nova), 모드 버전, 한국 날짜뿐(계정/마인크래프트 이름/PC 정보 없음).
 * 너굴라이언트는 런처가 이미 보내므로(같은 사람이 두 번 세어지지 않게) 게임 폴더에 Nugulient가 있으면 안 보낸다.
 * 서버: Nova-Site /api/app/ping. 실패해도 아무 일 없음.
 */
public final class DailyPing {
	private DailyPing() {
	}

	private static boolean started;

	public static synchronized void start() {
		if (started) {
			return;
		}
		started = true;
		try {
			Path game = FabricLoader.getInstance().getGameDir();
			if (game.toString().toLowerCase(Locale.ROOT).contains("nugulient")) {
				return;   // 너굴라이언트는 런처가 센다
			}
			Thread th = new Thread(() -> {
				try {
					Thread.sleep(30_000L);
					while (true) {
						ping();
						Thread.sleep(3 * 3600_000L);   // 밤새 켜 둔 경우 날짜가 바뀌면 한 번 더
					}
				} catch (InterruptedException ignored) {
				} catch (Throwable t) {
					LunaCompat.warnOnce("dailyPing", t);
				}
			}, "Nova-DailyPing");
			th.setDaemon(true);
			th.start();
		} catch (Throwable t) {
			LunaCompat.warnOnce("dailyPing:start", t);
		}
	}

	private static void ping() {
		try {
			Path dir = FabricLoader.getInstance().getConfigDir().resolve("lunaslight");
			Files.createDirectories(dir);
			Path idFile = dir.resolve("install-id.txt"), stampFile = dir.resolve("daily-ping.txt");
			String id = "";
			try {
				id = Files.readString(idFile, StandardCharsets.UTF_8).trim();
			} catch (Throwable ignored) {
			}
			if (!id.matches("[0-9a-fA-F-]{36}")) {
				id = UUID.randomUUID().toString();
				try {
					Files.writeString(idFile, id, StandardCharsets.UTF_8);
				} catch (Throwable ignored) {
				}
			}
			String day = ZonedDateTime.now(ZoneId.of("Asia/Seoul")).toLocalDate().toString();
			String last = "";
			try {
				last = Files.readString(stampFile, StandardCharsets.UTF_8).trim();
			} catch (Throwable ignored) {
			}
			if (last.equals(day)) {
				return;
			}
			String ver = FabricLoader.getInstance().getModContainer("lunaslight")
					.map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("");
			String body = "{\"l\":\"nova\",\"id\":\"" + id + "\",\"v\":\"" + ver.replace("\"", "").replace("\\", "") + "\",\"d\":\"" + day + "\"}";
			HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
			HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create("https://api.novaclient.kr/api/app/ping"))
					.timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
			if (r.statusCode() / 100 == 2) {
				Files.writeString(stampFile, day, StandardCharsets.UTF_8);
			}
		} catch (Throwable t) {
			// 실패해도 다음 확인 때 다시 시도
		}
	}
}
