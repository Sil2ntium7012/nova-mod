package kr.lunaslight.mod.util;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;

/**
 * 사운드보드(사용자: "너굴 보이스모드 꼈을 때 이 사운드보드 쓸 수 있게, 오른쪽 Alt로 메뉴 열어서 실행").
 *
 * <p>Simple Voice Chat(너굴 보이스모드가 그 위에서 돈다)의 마이크 한 프레임(20ms, 48kHz 모노)마다 우리 소리를 더해 보낸다.
 * SVC 쪽 연결은 mixin({@code SoundboardMicMixin}, {@code SoundboardGateMixin})이 하고, 여기는 소리 파일 읽기·재생 위치·섞기만 한다.
 * SVC 클래스는 컴파일에 쓰지 않고 리플렉션으로만 만진다(SVC가 없으면 이 기능은 그냥 아무 일도 안 한다).
 *
 * <p>소리 파일은 게임 폴더의 {@code nova-soundboard} 안에 둔다. {@code .ogg}(Opus - 디스코드 사운드보드 파일), {@code .wav}를 읽는다.
 */
public final class Soundboard {
	private Soundboard() {
	}

	public static volatile boolean enabled;
	/** 0~2.0 */
	public static volatile float volume = 1f;

	private static final int FRAME = 960;
	private static final Map<String, short[]> CACHE = new ConcurrentHashMap<>();
	private static final Map<String, Boolean> LOADING = new ConcurrentHashMap<>();

	private static volatile short[] current;
	private static volatile int pos;
	private static volatile String playingName = "";
	public static volatile String lastError = "";
	/** 마이크 스레드가 소리를 섞은 프레임 수(화면에서 "보이스챗으로 나가는 중인지" 확인용). */
	public static volatile long mixedFrames;
	/** 내 귀에도 들리게 할지(모듈 설정). */
	public static volatile boolean hearSelf = true;
	private static volatile long startNanos;
	private static volatile Thread selfThread;

	public static File folder() {
		File dir = new File(Minecraft.getInstance().gameDirectory, "nova-soundboard");
		if (!dir.isDirectory()) {
			dir.mkdirs();
		}
		return dir;
	}

	public static boolean voiceChatPresent() {
		try {
			Class.forName("de.maxhenkel.voicechat.voice.client.MicThread", false, Soundboard.class.getClassLoader());
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	/** 폴더 안의 소리 파일 이름(확장자 포함), 이름순. */
	public static List<String> list() {
		List<String> out = new ArrayList<>();
		File[] files = folder().listFiles();
		if (files != null) {
			Arrays.sort(files, Comparator.comparing(f -> f.getName().toLowerCase(Locale.ROOT)));
			for (File f : files) {
				String n = f.getName().toLowerCase(Locale.ROOT);
				if (f.isFile() && (n.endsWith(".ogg") || n.endsWith(".wav") || n.endsWith(".opus"))) {
					out.add(f.getName());
				}
			}
		}
		return out;
	}

	/** 마이크 스레드가 안 돌아도(보이스챗 미연결 등) 소리 길이가 지나면 "재생 중"이 풀리게, 시간으로도 끝을 본다. */
	private static void expireIfDone() {
		short[] cur = current;
		if (cur != null && System.nanoTime() - startNanos > (cur.length / 48000.0 + 0.6) * 1_000_000_000L) {
			current = null;
			playingName = "";
			pos = 0;
		}
	}

	public static String playing() {
		expireIfDone();
		return current == null ? "" : playingName;
	}

	public static boolean isPlaying() {
		expireIfDone();
		return current != null;
	}

	/** 마이크 스레드가 "지금 소리가 나가는 중인가"를 본다(전송 조건에 쓴다). */
	public static boolean active() {
		expireIfDone();
		return enabled && current != null;
	}

	public static void stop() {
		stopSelf();
		current = null;
		pos = 0;
		playingName = "";
	}

	/** 이미 읽어 둔 소리면 바로, 아니면 다른 스레드에서 읽은 뒤 재생. */
	public static void play(String fileName) {
		if (fileName == null) {
			return;
		}
		short[] data = CACHE.get(fileName);
		if (data != null) {
			start(fileName, data);
			return;
		}
		if (LOADING.putIfAbsent(fileName, Boolean.TRUE) != null) {
			return;
		}
		Thread th = new Thread(() -> {
			try {
				short[] d = load(new File(folder(), fileName));
				CACHE.put(fileName, d);
				lastError = "";
				start(fileName, d);
			} catch (Throwable t) {
				lastError = fileName + ": " + t.getMessage();
				LunaCompat.warnOnce("soundboard:load", t);
			} finally {
				LOADING.remove(fileName);
			}
		}, "Nova-Soundboard-Load");
		th.setDaemon(true);
		th.start();
	}

	private static void start(String name, short[] data) {
		stopSelf();
		pos = 0;
		playingName = name;
		startNanos = System.nanoTime();
		current = data;
		if (hearSelf) {
			playSelf(data);
		}
	}

	private static void stopSelf() {
		Thread t = selfThread;
		selfThread = null;
		if (t != null) {
			t.interrupt();
		}
	}

	/** 내 귀에도 들리게: 자바 사운드로 같은 소리를 바로 재생한다(마인크래프트 소리 설정과는 별개). */
	private static void playSelf(short[] data) {
		final float v = volume;
		Thread th = new Thread(() -> {
			javax.sound.sampled.SourceDataLine line = null;
			try {
				javax.sound.sampled.AudioFormat fmt = new javax.sound.sampled.AudioFormat(48000f, 16, 1, true, false);
				line = javax.sound.sampled.AudioSystem.getSourceDataLine(fmt);
				line.open(fmt, 48000 / 5 * 2);
				line.start();
				byte[] buf = new byte[1920];
				int p = 0;
				while (p < data.length && selfThread == Thread.currentThread()) {
					int n = Math.min(960, data.length - p);
					for (int i = 0; i < n; i++) {
						int sv = Math.max(-32768, Math.min(32767, Math.round(data[p + i] * v)));
						buf[i * 2] = (byte) sv;
						buf[i * 2 + 1] = (byte) (sv >> 8);
					}
					line.write(buf, 0, n * 2);
					p += n;
				}
				if (selfThread == Thread.currentThread()) {
					line.drain();
				}
			} catch (Throwable t) {
				LunaCompat.warnOnce("soundboard:self", t);
			} finally {
				if (line != null) {
					line.stop();
					line.close();
				}
			}
		}, "Nova-Soundboard-Self");
		th.setDaemon(true);
		selfThread = th;
		th.start();
	}

	/** 마이크 한 프레임에 우리 소리를 더한다(마이크 스레드). 프레임 길이는 보통 960. */
	public static short[] mix(short[] frame) {
		short[] cur = current;
		if (!enabled || cur == null || frame == null) {
			return frame;
		}
		mixedFrames++;
		int p = pos;
		float v = volume;
		for (int i = 0; i < frame.length; i++) {
			if (p >= cur.length) {
				current = null;
				playingName = "";
				pos = 0;
				return frame;
			}
			int s = frame[i] + Math.round(cur[p++] * v);
			frame[i] = (short) Math.max(-32768, Math.min(32767, s));
		}
		if (p >= cur.length) {
			current = null;
			playingName = "";
			pos = 0;
		} else {
			pos = p;
		}
		return frame;
	}

	// ==================== 파일 읽기 ====================

	private static short[] load(File f) throws Exception {
		byte[] bytes = Files.readAllBytes(f.toPath());
		String n = f.getName().toLowerCase(Locale.ROOT);
		if (n.endsWith(".wav")) {
			return loadWav(f);
		}
		return loadOpusOgg(bytes);
	}

	private static short[] loadWav(File f) throws Exception {
		try (javax.sound.sampled.AudioInputStream in = javax.sound.sampled.AudioSystem.getAudioInputStream(f)) {
			javax.sound.sampled.AudioFormat src = in.getFormat();
			javax.sound.sampled.AudioFormat pcm = new javax.sound.sampled.AudioFormat(
					javax.sound.sampled.AudioFormat.Encoding.PCM_SIGNED, src.getSampleRate(), 16, src.getChannels(), src.getChannels() * 2, src.getSampleRate(), false);
			try (javax.sound.sampled.AudioInputStream conv = javax.sound.sampled.AudioSystem.getAudioInputStream(pcm, in)) {
				byte[] raw = conv.readAllBytes();
				int ch = Math.max(1, pcm.getChannels());
				int frames = raw.length / (2 * ch);
				float[] mono = new float[frames];
				for (int i = 0; i < frames; i++) {
					float sum = 0;
					for (int c = 0; c < ch; c++) {
						int idx = (i * ch + c) * 2;
						sum += (short) ((raw[idx] & 0xFF) | (raw[idx + 1] << 8));
					}
					mono[i] = sum / ch;
				}
				double ratio = pcm.getSampleRate() / 48000.0;
				int outLen = (int) (frames / ratio);
				short[] out = new short[outLen];
				for (int i = 0; i < outLen; i++) {
					double sp = i * ratio;
					int i0 = (int) sp;
					int i1 = Math.min(frames - 1, i0 + 1);
					float fr = (float) (sp - i0);
					out[i] = (short) (mono[Math.min(i0, frames - 1)] * (1 - fr) + mono[i1] * fr);
				}
				return out;
			}
		}
	}

	/** Ogg 페이지를 읽어 Opus 패킷을 뽑고, SVC의 Opus 디코더(48kHz 모노)로 푼다. 스테레오 파일은 디코더가 모노로 섞어 준다. */
	private static short[] loadOpusOgg(byte[] d) throws Exception {
		List<byte[]> packets = oggPackets(d);
		if (packets.size() < 3 || !(packets.get(0).length >= 8 && new String(packets.get(0), 0, 8).equals("OpusHead"))) {
			throw new IOException("Opus가 아닌 ogg 파일입니다");
		}
		int preSkip = (packets.get(0)[10] & 0xFF) | ((packets.get(0)[11] & 0xFF) << 8);
		Class<?> om = Class.forName("de.maxhenkel.voicechat.natives.OpusManager");
		Object dec = om.getMethod("createDecoder").invoke(null);
		if (dec == null) {
			throw new IOException("보이스챗 Opus 디코더를 만들 수 없습니다");
		}
		java.lang.reflect.Method decode = dec.getClass().getMethod("decode", byte[].class);
		decode.setAccessible(true);
		List<short[]> chunks = new ArrayList<>();
		int total = 0;
		for (int i = 2; i < packets.size(); i++) {   // 0 = OpusHead, 1 = OpusTags
			short[] pcm = (short[]) decode.invoke(dec, (Object) packets.get(i));
			if (pcm != null && pcm.length > 0) {
				chunks.add(pcm);
				total += pcm.length;
			}
		}
		try {
			dec.getClass().getMethod("close").invoke(dec);
		} catch (Throwable ignored) {
		}
		short[] all = new short[total];
		int at = 0;
		for (short[] c : chunks) {
			System.arraycopy(c, 0, all, at, c.length);
			at += c.length;
		}
		int skip = Math.min(preSkip, all.length);
		return Arrays.copyOfRange(all, skip, all.length);
	}

	private static List<byte[]> oggPackets(byte[] d) throws IOException {
		List<byte[]> out = new ArrayList<>();
		ByteArrayOutputStream cur = new ByteArrayOutputStream();
		int p = 0;
		while (p + 27 <= d.length) {
			if (d[p] != 'O' || d[p + 1] != 'g' || d[p + 2] != 'g' || d[p + 3] != 'S') {
				throw new IOException("ogg 형식이 아닙니다");
			}
			int segs = d[p + 26] & 0xFF;
			int dataStart = p + 27 + segs;
			int off = dataStart;
			for (int s = 0; s < segs; s++) {
				int len = d[p + 27 + s] & 0xFF;
				cur.write(d, off, len);
				off += len;
				if (len < 255) {   // 255 미만이면 패킷 끝
					out.add(cur.toByteArray());
					cur.reset();
				}
			}
			p = off;
		}
		return out;
	}
}
