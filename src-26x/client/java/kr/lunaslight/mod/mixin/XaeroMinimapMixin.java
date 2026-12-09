package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.XaeroMineMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 49-823차: Xaero's Minimap 이 있을 때만 붙는다(대상 클래스를 문자열로 지정, mixins.json은 required=false라 없으면 조용히 빠진다).
 * 광산 밖에서 미니맵 숨기기, 미니맵 왼쪽 위에 Y 좌표만 그리기.
 */
@Mixin(targets = "xaero.hud.minimap.module.MinimapRenderer", remap = false)
public abstract class XaeroMinimapMixin {

	private static final String DESC = "render(Lxaero/hud/minimap/module/MinimapSession;Lxaero/hud/render/module/ModuleRenderContext;"
			+ "Lnet/minecraft/client/gui/GuiGraphicsExtractor;F)V";

	@Inject(method = DESC, at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void lunaslight$hideMap(@Coerce Object session, @Coerce Object rc, GuiGraphicsExtractor g, float pt, CallbackInfo ci) {
		if (XaeroMineMap.hideMap) {
			ci.cancel();
		}
	}

	@Inject(method = DESC, at = @At("RETURN"), require = 0, remap = false)
	private void lunaslight$drawFace(@Coerce Object session, @Coerce Object rc, GuiGraphicsExtractor g, float pt, CallbackInfo ci) {
		if (!XaeroMineMap.face || XaeroMineMap.hideMap) {
			return;
		}
		try {
			Minecraft mc = Minecraft.getInstance();
			int[] p = XaeroMineMap.sizeOf(rc);
			if (p == null || mc.player == null) {
				return;
			}
			var skin = LunaCompat.playerSkinTexture(mc);
			if (skin == null) {
				return;
			}
			// 지도 칸은 정사각형(Xaero가 PIP 상자 크기로 rc.w를 씀): 가운데 = (x + w/2, y + w/2)
			int size = 8;
			int cx = p[0] + p[2] / 2 + XaeroMineMap.faceDx, cy = p[1] + p[2] / 2 + XaeroMineMap.faceDy;
			// 바라보는 방향(북쪽 고정 지도: 위가 북쪽, 요 0 = 남쪽): 얼굴 바깥으로 작은 부채꼴 모양 표시
			double yaw = Math.toRadians(mc.player.getYRot());
			double dx = -Math.sin(yaw), dy = Math.cos(yaw);
			for (int t = 6; t <= 15; t++) {
				int half = Math.max(0, (15 - t) / 3);
				double nx = -dy, ny = dx;   // 수직 방향
				for (int k = -half; k <= half; k++) {
					int px = (int) Math.round(cx + dx * t + nx * k), py = (int) Math.round(cy + dy * t + ny * k);
					g.fill(px, py, px + 1, py + 1, 0xFFB8E8B0);
				}
			}
			g.fill(cx - size / 2 - 1, cy - size / 2 - 1, cx + size / 2 + 1, cy + size / 2 + 1, 0xFF8FD08F);
			kr.lunaslight.mod.gui.LunaGfx.drawPlayerFace(g, skin, cx - size / 2, cy - size / 2, size, 0xFFFFFFFF);
		} catch (Throwable ignored) {
		}
	}
}
