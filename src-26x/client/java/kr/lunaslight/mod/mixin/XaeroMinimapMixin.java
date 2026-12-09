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
		if (XaeroMineMap.hideMap) {
			return;
		}
		if (XaeroMineMap.caves) {
			try {
				kr.lunaslight.mod.util.CaveTrace.drawMini(g, Minecraft.getInstance(), XaeroMineMap.sizeOf(rc));
			} catch (Throwable ignored) {
			}
		}
		if (!XaeroMineMap.face) {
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
			kr.lunaslight.mod.gui.LunaGfx.drawPlayerFace(g, skin, cx - size / 2, cy - size / 2, size, 0xFFFFFFFF);
			// 바라보는 방향(요 0 = 남쪽): 얼굴 가장자리 바깥에 작은 흰 화살촉(검은 그림자로 잘 보이게)
			double yaw = Math.toRadians(mc.player.getYRot());
			double dx = -Math.sin(yaw), dy = Math.cos(yaw), nx = -dy, ny = dx;
			for (int pass = 0; pass < 2; pass++) {
				int off = pass == 0 ? 1 : 0, col = pass == 0 ? 0xCC000000 : 0xFFFFFFFF;
				for (int t = 0; t < 4; t++) {
					int half = (3 - t) / 2;
					for (int k = -half; k <= half; k++) {
						int px = (int) Math.round(cx + dx * (6 + t) + nx * k) + off, py = (int) Math.round(cy + dy * (6 + t) + ny * k) + off;
						g.fill(px, py, px + 1, py + 1, col);
					}
				}
			}
		} catch (Throwable ignored) {
		}
	}
}
