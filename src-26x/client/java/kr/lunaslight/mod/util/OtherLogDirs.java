package kr.lunaslight.mod.util;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 49-821차(사용자: "루나리스에 로그 너굴라이언트랑 노바클 말고도 그냥 모든 클라이언트 다 포함되게, 26.1.2인 것들"):
 * 지금 실행 중인 폴더 말고 PC에 있는 다른 마인크래프트 런처, 클라이언트의 logs 폴더를 모두 찾는다.
 *
 * <ul>
 *   <li>예전부터 읽던 곳(%APPDATA%\Nugulient\minecraft\logs, %APPDATA%\NovaClient\profiles\*\logs)은 {@link #known}이 true - 버전을 따지지 않는다.</li>
 *   <li>그 밖에 찾은 폴더는 파일 맨 앞 줄에 26.1.2가 보이는 기록만 쓴다({@link #is26}).</li>
 *   <li>찾는 곳: %APPDATA%, %LOCALAPPDATA%, 사용자 폴더(깊이 6까지, 캐시 같은 큰 폴더는 건너뜀)에서 latest.log가 든 logs 폴더.</li>
 * </ul>
 */
public final class OtherLogDirs {
	private OtherLogDirs() {
	}

	public static final String VERSION = "26.1.2";
	private static final Set<String> SKIP = Set.of("cache", "caches", "code cache", "gpucache", "node_modules", "crashpad", "temp", "tmp",
			"packages", "microsoft", "google", "mozilla", "discord", "slack", "spotify", "teams", "adobe", "nvidia", "intel", "amd",
			"assets", "libraries", "versions", "saves", "resourcepacks", "shaderpacks", "screenshots", "mods", "config", "runtime", "natives",
			"downloads", "pictures", "music", "videos", "documents", "onedrive", "windowsapps", "steam", "steamapps",
			".gradle", ".m2", ".cache", ".vscode", ".git", "jdk", "jre", "java");
	private static final int MAX_DEPTH = 6;
	private static final int MAX_VISIT = 12000;
	private static final Set<String> HEAD_OK = ConcurrentHashMap.newKeySet();
	private static final Set<String> HEAD_NO = ConcurrentHashMap.newKeySet();

	public static boolean known(Path dir) {
		String s = dir.toString().replace('/', '\\').toLowerCase(Locale.ROOT);
		return s.contains("\\nugulient\\minecraft\\logs") || s.contains("\\novaclient\\profiles\\");
	}

	/** here(지금 실행 중인 logs 폴더)와 같은 곳은 뺀, 다른 logs 폴더 모음. */
	public static List<Path> find(Path here) {
		List<Path> out = new ArrayList<>();
		Set<Path> seen = new HashSet<>();
		Path hereReal = null;
		try {
			hereReal = Files.isDirectory(here) ? here.toRealPath() : here;
		} catch (Throwable ignored) {
		}
		List<Path> roots = new ArrayList<>();
		for (String env : new String[] { "APPDATA", "LOCALAPPDATA", "USERPROFILE" }) {
			String v = System.getenv(env);
			if (v != null && !v.isEmpty()) {
				roots.add(Path.of(v));
			}
		}
		// 사용자 폴더 안에서는 런처가 흔히 두는 곳만(바탕화면 전체는 훑지 않는다)
		String up = System.getenv("USERPROFILE");
		if (up != null && !up.isEmpty()) {
			for (String sub : new String[] { "curseforge", "Desktop", "Documents\\Games", "Games" }) {
				Path p = Path.of(up, sub);
				if (Files.isDirectory(p)) {
					roots.add(p);
				}
			}
		}
		final int[] visits = new int[1];
		for (Path root : roots) {
			if (!Files.isDirectory(root)) {
				continue;
			}
			boolean userRoot = root.equals(Path.of(System.getenv().getOrDefault("USERPROFILE", "\u0000")));
			try {
				Files.walkFileTree(root, java.util.EnumSet.noneOf(java.nio.file.FileVisitOption.class), MAX_DEPTH, new SimpleFileVisitor<>() {
					@Override
					public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
						if (++visits[0] > MAX_VISIT) {
							return FileVisitResult.TERMINATE;
						}
						if (d.equals(root)) {
							// 사용자 폴더 바로 아래는 내려가지 않는다(위에서 고른 곳만)
							return userRoot ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
						}
						String n = d.getFileName() == null ? "" : d.getFileName().toString().toLowerCase(Locale.ROOT);
						if (n.equals("logs")) {
							try {
								if (Files.exists(d.resolve("latest.log")) || hasGz(d)) {
									Path real = d.toRealPath();
									if (seen.add(real)) {
										out.add(d);
									}
								}
							} catch (Throwable ignored) {
							}
							return FileVisitResult.SKIP_SUBTREE;
						}
						if (SKIP.contains(n)) {
							return FileVisitResult.SKIP_SUBTREE;
						}
						return FileVisitResult.CONTINUE;
					}

					@Override
					public FileVisitResult visitFileFailed(Path f, java.io.IOException e) {
						return FileVisitResult.CONTINUE;
					}
				});
			} catch (Throwable ignored) {
			}
		}
		// 예전부터 읽던 곳은 위 훑기가 놓쳐도 넣는다
		try {
			String ad = System.getenv("APPDATA");
			if (ad != null && !ad.isEmpty()) {
				add(out, seen, Path.of(ad, "Nugulient", "minecraft", "logs"));
				Path profs = Path.of(ad, "NovaClient", "profiles");
				if (Files.isDirectory(profs)) {
					try (var ps = Files.list(profs)) {
						ps.filter(Files::isDirectory).forEach(x -> add(out, seen, x.resolve("logs")));
					}
				}
			}
		} catch (Throwable ignored) {
		}
		List<Path> res = new ArrayList<>();
		for (Path d : out) {
			try {
				if (!Files.isDirectory(d)) {
					continue;
				}
				if (hereReal != null && (d.toRealPath().equals(hereReal) || Files.isSameFile(d, here))) {
					continue;
				}
				res.add(d);
			} catch (Throwable ignored) {
			}
		}
		return res;
	}

	private static void add(List<Path> out, Set<Path> seen, Path d) {
		try {
			if (Files.isDirectory(d) && seen.add(d.toRealPath())) {
				out.add(d);
			}
		} catch (Throwable ignored) {
		}
	}

	private static boolean hasGz(Path d) {
		try (var ls = Files.list(d)) {
			return ls.anyMatch(f -> f.getFileName().toString().endsWith(".log.gz"));
		} catch (Throwable t) {
			return false;
		}
	}

	/** 기록 파일 맨 앞 80줄에 26.1.2가 보이는지(런처가 쓰는 버전 줄: "Loading Minecraft 26.1.2", "Minecraft Version: 26.1.2" 등). */
	public static boolean is26(Path f) {
		String key = f + "|" + sizeOf(f);
		if (HEAD_OK.contains(key)) {
			return true;
		}
		if (HEAD_NO.contains(key)) {
			return false;
		}
		boolean ok = false;
		try (InputStream in0 = Files.newInputStream(f);
				InputStream in = f.getFileName().toString().endsWith(".gz") ? new java.util.zip.GZIPInputStream(in0) : in0;
				BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
			String line;
			for (int i = 0; i < 80 && (line = r.readLine()) != null; i++) {
				if (line.contains(VERSION)) {
					ok = true;
					break;
				}
			}
		} catch (Throwable ignored) {
		}
		(ok ? HEAD_OK : HEAD_NO).add(key);
		return ok;
	}

	private static long sizeOf(Path f) {
		try {
			return Files.size(f);
		} catch (Throwable t) {
			return -1;
		}
	}
}
