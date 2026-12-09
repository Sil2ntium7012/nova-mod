package kr.lunaslight.mod.module.impl.misc;

import kr.lunaslight.mod.gui.LunaGfx;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.HudPosition;
import kr.lunaslight.mod.module.setting.IntSetting;
import kr.lunaslight.mod.module.setting.PositionSetting;
import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.NeogulData;
import kr.lunaslight.mod.util.NeogulDungeonHud;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 49-823차(사용자: "이 맵모드 광산 전용 기능 하나 만들어주고 …"): <b>광산 미니맵</b> - 광산에서만 보이는 북쪽 고정 미니맵.
 * 다른 맵 모드와 상관없이 우리가 직접 그린다(주변 블록을 읽어 지금 높이의 동굴 모양을 흐릿하게).
 * <ul>
 *   <li>지금 서 있는 높이에서 걸어 다닐 수 있는 곳을 동굴로, 막힌 곳을 바위로 칠하고 가장자리를 번지게(3x3 평균) 그린다.</li>
 *   <li>지나온 길은 설정한 시간 동안 점으로 남고 서서히 옅어진다.</li>
 *   <li>동굴을 8칸 구역으로 나눠 구역 안 광석 수를 센다: 광석이 거의 없는 구역은 "거의 다 턴 동굴"로 초록빛, 다 안 턴 구역은 노란빛.</li>
 *   <li>걸어서 갈 수 있는 구역 중 (광석 수 + 동굴 넓이) / 걷는 거리가 가장 큰 곳으로 길을 점선으로 그린다.</li>
 *   <li>바닥 아이템 표시 없음. 다른 플레이어는 얼굴, 나는 얼굴 + 바라보는 방향 선. 동서남북 글자 없음, 왼쪽 위에 Y만.</li>
 * </ul>
 */
public class NeogulMineMapModule extends Module {

	private final PositionSetting position = register(new PositionSetting(
			"position", "위치", "미니맵 위치입니다.", HudPosition.of(HudPosition.Anchor.TOP_RIGHT, 5, 40)));
	private final BooleanSetting onlyMine = register(new BooleanSetting(
			"only_mine", "광산에서만", "광산에 있을 때만 보여 줍니다.", true));
	private final IntSetting radius = register(new IntSetting(
			"radius", "보이는 범위", "나를 중심으로 몇 칸까지 보일지입니다.", 24, 12, 40, 2));
	private final IntSetting opacity = register(new IntSetting(
			"opacity", "진하기", "지도의 진하기(%)입니다.", 80, 30, 100, 5));
	private final IntSetting trailMin = register(new IntSetting(
			"trail_minutes", "지나온 길 유지 시간", "지나온 길을 몇 분 동안 남길지입니다. 시간이 갈수록 옅어집니다.", 10, 1, 60, 1));
	private final BooleanSetting showCleared = register(new BooleanSetting(
			"cleared", "다 턴 동굴 표시", "광석이 거의 남지 않은 동굴 구역을 초록빛으로, 아직 남은 구역을 노란빛으로 칠합니다.", true));
	private final BooleanSetting showRoute = register(new BooleanSetting(
			"route", "추천 길", "다음으로 갈 만한 동굴까지 걸어갈 길을 점선으로 그립니다(광석이 많고 넓고 가까운 곳).", true));
	private final BooleanSetting showFaces = register(new BooleanSetting(
			"faces", "다른 플레이어 얼굴", "범위 안 다른 플레이어를 얼굴로 보여 줍니다.", true));

	public NeogulMineMapModule() {
		super("neogul_mine_map", "광산 미니맵", ModuleCategory.SERVER, "광산에서만 보이는 북쪽 고정 미니맵 (동굴 모양, 지나온 길, 추천 길)");
		serverGroup("너굴마을");
		newFeature("49-823");
	}

	private static final int CELL = 3;
	/** 구역 한 변(칸). */
	private static final int REG = 8;

	// ---- 상태
	private final Map<Long, Long> trail = new HashMap<>();
	private Object levelKey;
	private int lastCx = Integer.MIN_VALUE, lastCz = Integer.MIN_VALUE;
	private int ticks;
	private final Map<Block, Boolean> oreCache = new HashMap<>();

	// ---- 마지막 훑기 결과(칸 (2R+1)x(2R+1))
	private int scanR = -1, scanCx, scanCz, scanY;
	private byte[] kind;          // 0 모름, 1 바위, 2 동굴
	private float[] soft;         // 번진 동굴 정도 0~1
	private byte[] oreAt;         // 칸의 광석 수(0~)
	private int[] regOre = new int[0], regOpen = new int[0];
	private int regW;
	private List<int[]> route = new ArrayList<>();
	private int routeRegion = -1;

	private boolean isOre(BlockState st) {
		Block b = st.getBlock();
		Boolean r = oreCache.get(b);
		if (r == null) {
			String p = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b).getPath();
			r = p.endsWith("_ore") || p.equals("ancient_debris") || p.contains("_ore_");
			oreCache.put(b, r);
		}
		return r;
	}

	private boolean active() {
		if (client.player == null || client.level == null || !NeogulData.onNeogul(client)) {
			return false;
		}
		return !onlyMine.get() || "mine".equals(NeogulDungeonHud.location);
	}

	@Override
	public void onTick() {
		try {
			tick0();
		} catch (Throwable t) {
			LunaCompat.warnOnce("mineMap", t);
		}
	}

	private void tick0() {
		Minecraft mc = client;
		if (mc.player == null || mc.level == null || !"mine".equals(NeogulDungeonHud.location)) {
			if (!trail.isEmpty() || scanR >= 0) {
				trail.clear();
				scanR = -1;
				route = new ArrayList<>();
				lastCx = Integer.MIN_VALUE;
			}
			return;
		}
		ClientLevel lv = mc.level;
		if (levelKey != lv) {
			levelKey = lv;
			trail.clear();
			scanR = -1;
		}
		int px = BlockPos.containing(mc.player.position()).getX();
		int pz = BlockPos.containing(mc.player.position()).getZ();
		if (px != lastCx || pz != lastCz) {
			lastCx = px;
			lastCz = pz;
			trail.put(key(px, pz), System.currentTimeMillis());
		}
		ticks++;
		if (ticks % 200 == 0) {
			long cut = System.currentTimeMillis() - trailMin.get() * 60_000L;
			for (Iterator<Long> it = trail.values().iterator(); it.hasNext(); ) {
				if (it.next() < cut) {
					it.remove();
				}
			}
			while (trail.size() > 30000) {
				Iterator<Long> it = trail.keySet().iterator();
				it.next();
				it.remove();
			}
		}
		if (ticks % 8 == 0 && active()) {
			scan(lv, px, mc.player.getBlockY(), pz);
		}
	}

	private static long key(int x, int z) {
		return (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
	}

	private void scan(ClientLevel lv, int cx, int cy, int cz) {
		int R = radius.get();
		int n = 2 * R + 1;
		byte[] k = new byte[n * n];
		byte[] ore = new byte[n * n];
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dz = -R; dz <= R; dz++) {
			for (int dx = -R; dx <= R; dx++) {
				int x = cx + dx, z = cz + dz;
				int i = (dz + R) * n + (dx + R);
				if (!lv.hasChunk(x >> 4, z >> 4)) {
					continue;
				}
				boolean open = false;
				int ores = 0;
				for (int y = cy - 2; y <= cy + 3; y++) {
					p.set(x, y, z);
					BlockState st = lv.getBlockState(p);
					if (isOre(st)) {
						ores++;
					}
				}
				for (int y = cy - 1; y <= cy + 1 && !open; y++) {
					p.set(x, y, z);
					BlockState a = lv.getBlockState(p);
					if (!a.getCollisionShape(lv, p).isEmpty()) {
						continue;
					}
					p.set(x, y + 1, z);
					BlockState b = lv.getBlockState(p);
					if (b.getCollisionShape(lv, p).isEmpty()) {
						open = true;
					}
				}
				k[i] = (byte) (open ? 2 : 1);
				ore[i] = (byte) Math.min(ores, 100);
			}
		}
		// 번지게(3x3 평균)
		float[] s = new float[n * n];
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				float sum = 0;
				int c = 0;
				for (int zz = z - 1; zz <= z + 1; zz++) {
					for (int xx = x - 1; xx <= x + 1; xx++) {
						if (xx < 0 || zz < 0 || xx >= n || zz >= n) {
							continue;
						}
						byte kk = k[zz * n + xx];
						if (kk == 0) {
							continue;
						}
						sum += kk == 2 ? 1f : 0f;
						c++;
					}
				}
				s[z * n + x] = c == 0 ? 0f : sum / c;
			}
		}
		// 구역별 광석 수, 동굴 칸 수
		int rw = (n + REG - 1) / REG;
		int[] ro = new int[rw * rw], rc = new int[rw * rw];
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				int ri = (z / REG) * rw + (x / REG);
				if (k[z * n + x] == 2) {
					rc[ri]++;
					ro[ri] += ore[z * n + x];
				} else if (k[z * n + x] == 1 && ore[z * n + x] > 0) {
					ro[ri] += ore[z * n + x];
				}
			}
		}
		scanR = R;
		scanCx = cx;
		scanCz = cz;
		scanY = cy;
		kind = k;
		soft = s;
		oreAt = ore;
		regOre = ro;
		regOpen = rc;
		regW = rw;
		planRoute(n, R);
	}

	/** 걸어갈 수 있는 구역 중 (광석 + 넓이/30) / (걷는 거리 + 8)이 가장 큰 곳까지 길을 구한다. */
	private void planRoute(int n, int R) {
		route = new ArrayList<>();
		routeRegion = -1;
		if (!showRoute.get()) {
			return;
		}
		int[] dist = new int[n * n];
		java.util.Arrays.fill(dist, -1);
		int[] from = new int[n * n];
		ArrayDeque<Integer> q = new ArrayDeque<>();
		int start = R * n + R;
		if (kind[start] != 2) {
			return;
		}
		dist[start] = 0;
		q.add(start);
		int[] dxs = {1, -1, 0, 0}, dzs = {0, 0, 1, -1};
		while (!q.isEmpty()) {
			int c = q.poll();
			int cx = c % n, cz = c / n;
			for (int d = 0; d < 4; d++) {
				int nx = cx + dxs[d], nz = cz + dzs[d];
				if (nx < 0 || nz < 0 || nx >= n || nz >= n) {
					continue;
				}
				int ni = nz * n + nx;
				if (dist[ni] >= 0 || kind[ni] != 2) {
					continue;
				}
				dist[ni] = dist[c] + 1;
				from[ni] = c;
				q.add(ni);
			}
		}
		// 구역마다 가장 가까운 닿는 칸
		int best = -1;
		double bestScore = 0;
		int bestCell = -1;
		int rn = regOre.length;
		int[] near = new int[rn];
		java.util.Arrays.fill(near, -1);
		for (int i = 0; i < n * n; i++) {
			if (dist[i] < 0) {
				continue;
			}
			int ri = ((i / n) / REG) * regW + ((i % n) / REG);
			if (near[ri] < 0 || dist[i] < dist[near[ri]]) {
				near[ri] = i;
			}
		}
		for (int ri = 0; ri < rn; ri++) {
			if (near[ri] < 0 || regOre[ri] < 4 || regOpen[ri] < 6) {
				continue;
			}
			int d = dist[near[ri]];
			if (d < 6) {
				continue;
			}
			double score = (regOre[ri] + regOpen[ri] / 30.0) / (d + 8.0);
			if (score > bestScore) {
				bestScore = score;
				best = ri;
				bestCell = near[ri];
			}
		}
		if (best < 0) {
			return;
		}
		routeRegion = best;
		int c = bestCell;
		while (c != start && route.size() < 400) {
			route.add(new int[]{c % n, c / n});
			c = from[c];
		}
	}

	private static int mix(int a, int b, float t) {
		t = Math.max(0f, Math.min(1f, t));
		int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
		int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
		return ((int) (ar + (br - ar) * t) << 16) | ((int) (ag + (bg - ag) * t) << 8) | (int) (ab + (bb - ab) * t);
	}

	@Override
	public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tick) {
		int sw = client.getWindow().getGuiScaledWidth(), sh = client.getWindow().getGuiScaledHeight();
		if (isPreview()) {
			int w = 25 * CELL, h = 25 * CELL;
			int x = position.get().resolveX(sw, w), y = position.get().resolveY(sh, h);
			drawPreview(ctx, x, y, w);
			return;
		}
		if (!active() || scanR < 0 || kind == null) {
			return;
		}
		int R = scanR, n = 2 * R + 1;
		int w = n * CELL, h = n * CELL;
		int x = position.get().resolveX(sw, w), y = position.get().resolveY(sh, h);
		float alpha = opacity.get() / 100f;
		int a255 = Math.round(255 * alpha);
		// 바탕
		ctx.fill(x - 1, y - 1, x + w + 1, y + h + 1, ((int) (a255 * 0.55f) << 24) | 0x0B0D12);
		int rock = 0x14171E, cave = 0x8FA3B8, clearC = 0x4FBF7A, leftC = 0xE0B94A;
		double nowMs = System.currentTimeMillis();
		double keep = trailMin.get() * 60_000.0;
		int px = client.player.getBlockX(), pz = client.player.getBlockZ();
		for (int cz = 0; cz < n; cz++) {
			for (int cx = 0; cx < n; cx++) {
				int i = cz * n + cx;
				if (kind[i] == 0) {
					continue;
				}
				float s = soft[i];
				int col = mix(rock, cave, s * 0.75f);
				if (showCleared.get() && kind[i] == 2) {
					int ri = (cz / REG) * regW + (cx / REG);
					if (regOpen[ri] >= 10) {
						int ore = regOre[ri];
						col = mix(col, ore <= 3 ? clearC : leftC, ore <= 3 ? 0.35f : 0.18f);
					}
				}
				int al = Math.round(a255 * (0.25f + 0.65f * s));
				ctx.fill(x + cx * CELL, y + cz * CELL, x + cx * CELL + CELL, y + cz * CELL + CELL, (al << 24) | col);
			}
		}
		// 지나온 길
		int gx0 = scanCx - R, gz0 = scanCz - R;
		for (Map.Entry<Long, Long> e : trail.entrySet()) {
			long kk = e.getKey();
			int tx = (int) (kk >> 32), tz = (int) kk;
			int cx = tx - gx0, cz = tz - gz0;
			if (cx < 0 || cz < 0 || cx >= n || cz >= n) {
				continue;
			}
			double age = (nowMs - e.getValue()) / keep;
			if (age >= 1.0) {
				continue;
			}
			int al = (int) (a255 * (0.75 - 0.55 * age));
			ctx.fill(x + cx * CELL, y + cz * CELL + 1, x + cx * CELL + CELL, y + cz * CELL + 2, (al << 24) | 0x6FD6FF);
		}
		// 추천 길(점선)
		if (showRoute.get() && !route.isEmpty()) {
			for (int i = 0; i < route.size(); i += 2) {
				int[] c = route.get(i);
				ctx.fill(x + c[0] * CELL, y + c[1] * CELL + 1, x + c[0] * CELL + CELL, y + c[1] * CELL + 2, (a255 << 24) | 0xFFD54A);
			}
			int[] end = route.get(0);
			ctx.fill(x + end[0] * CELL - 1, y + end[1] * CELL - 1, x + end[0] * CELL + CELL + 1, y + end[1] * CELL + CELL + 1, (a255 << 24) | 0xFFD54A);
		}
		// 다른 플레이어 얼굴
		if (showFaces.get() && client.level != null) {
			for (Player pl : client.level.players()) {
				if (pl == client.player) {
					continue;
				}
				int cx = pl.getBlockX() - gx0, cz = pl.getBlockZ() - gz0;
				if (cx < 0 || cz < 0 || cx >= n || cz >= n) {
					continue;
				}
				try {
					Identifier skin = LunaCompat.playerSkinByName(client, pl.getName().getString());
					if (skin != null) {
						LunaGfx.drawPlayerFace(ctx, skin, x + cx * CELL - 3, y + cz * CELL - 3, 8, 0xFFFFFFFF);
					}
				} catch (Throwable ignored) {
				}
			}
		}
		// 나: 얼굴 + 바라보는 방향
		double yaw = Math.toRadians(client.player.getYRot());
		double dirX = -Math.sin(yaw), dirZ = Math.cos(yaw);   // 북쪽이 위
		int mx = x + R * CELL + CELL / 2, my = y + R * CELL + CELL / 2;
		for (int s = 5; s <= 12; s++) {
			int ax = mx + (int) Math.round(dirX * s), ay = my + (int) Math.round(dirZ * s);
			ctx.fill(ax, ay, ax + 1, ay + 1, 0xFFFFE066);
		}
		try {
			Identifier skin = LunaCompat.playerSkinTexture(client);
			if (skin != null) {
				LunaGfx.drawPlayerFace(ctx, skin, mx - 4, my - 4, 8, 0xFFFFFFFF);
			} else {
				ctx.fill(mx - 2, my - 2, mx + 2, my + 2, 0xFFFFFFFF);
			}
		} catch (Throwable ignored) {
			ctx.fill(mx - 2, my - 2, mx + 2, my + 2, 0xFFFFFFFF);
		}
		// 왼쪽 위 Y 좌표만
		LunaCompat.drawHudText(ctx, client.font, "Y " + client.player.getBlockY(), x + 2, y + 2, 0xFFFFFFFF);
	}

	private void drawPreview(GuiGraphicsExtractor ctx, int x, int y, int w) {
		ctx.fill(x - 1, y - 1, x + w + 1, y + w + 1, 0x8C0B0D12);
		int n = 25;
		for (int cz = 0; cz < n; cz++) {
			for (int cx = 0; cx < n; cx++) {
				double v = Math.sin(cx * 0.45) + Math.cos(cz * 0.5 + cx * 0.15);
				float s = (float) Math.max(0, Math.min(1, v * 0.5 + 0.3));
				ctx.fill(x + cx * CELL, y + cz * CELL, x + cx * CELL + CELL, y + cz * CELL + CELL, (Math.round(255 * (0.25f + 0.55f * s)) << 24) | mix(0x14171E, 0x8FA3B8, s * 0.75f));
			}
		}
		for (int i = 4; i < 12; i++) {
			ctx.fill(x + i * CELL, y + 12 * CELL + 1, x + i * CELL + CELL, y + 12 * CELL + 2, 0xCC6FD6FF);
		}
		ctx.fill(x + 12 * CELL - 2, y + 12 * CELL - 2, x + 12 * CELL + 4, y + 12 * CELL + 4, 0xFFFFFFFF);
		LunaCompat.drawHudText(ctx, client.font, "Y 12", x + 2, y + 2, 0xFFFFFFFF);
	}
}
