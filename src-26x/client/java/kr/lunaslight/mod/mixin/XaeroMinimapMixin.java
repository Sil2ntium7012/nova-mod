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
	private void lunaslight$drawY(@Coerce Object session, @Coerce Object rc, GuiGraphicsExtractor g, float pt, CallbackInfo ci) {
		if (!XaeroMineMap.showY || XaeroMineMap.hideMap) {
			return;
		}
		try {
			Minecraft mc = Minecraft.getInstance();
			int[] p = XaeroMineMap.posOf(rc);
			if (p == null || mc.player == null) {
				return;
			}
			LunaCompat.drawHudText(g, mc.font, "Y " + mc.player.getBlockY(), p[0] + 3, p[1] + 3, 0xFFFFFFFF);
		} catch (Throwable ignored) {
		}
	}
}
