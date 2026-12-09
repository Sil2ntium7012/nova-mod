package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 49-825차: Xaero's World Map 전체 지도에도 내가 있는 동굴의 초록 테두리(Xaero World Map 이 있을 때만 붙는다). */
@Pseudo
@Mixin(targets = "xaero.map.gui.GuiMap", remap = false)
public abstract class XaeroWorldMapMixin {

	@Shadow(remap = false)
	private double cameraX;
	@Shadow(remap = false)
	private double cameraZ;
	@Shadow(remap = false)
	private double scale;

	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V", at = @At("RETURN"), require = 0, remap = false)
	private void lunaslight$caves(GuiGraphicsExtractor g, int mx, int my, float pt, CallbackInfo ci) {
		if (!XaeroMineMap.caves) {
			return;
		}
		try {
			kr.lunaslight.mod.util.CaveTrace.drawWorld(g, Minecraft.getInstance());
		} catch (Throwable ignored) {
		}
	}
}
