package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 49-823차: 광산 미니맵 연동 - 동서남북 글자 숨기기(Xaero's Minimap 이 있을 때만 붙는다). */
@Mixin(targets = "xaero.hud.minimap.compass.render.CompassRenderer", remap = false)
public abstract class XaeroCompassMixin {

	@Inject(method = "drawCompass", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void lunaslight$noCompass(CallbackInfo ci) {
		if (XaeroMineMap.noCompass) {
			ci.cancel();
		}
	}
}
