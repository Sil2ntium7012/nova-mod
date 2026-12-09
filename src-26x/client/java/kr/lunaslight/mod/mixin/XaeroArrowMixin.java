package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 49-824차: 내 위치 화살표를 안 그린다(내 위치는 얼굴로 - XaeroMinimapMixin). */
@Pseudo
@Mixin(targets = "xaero.common.minimap.render.MinimapRenderer", remap = false)
public abstract class XaeroArrowMixin {
	@Inject(method = "drawArrow", at = @At("HEAD"), cancellable = true, require = 0)
	private void lunaslight$noArrow(CallbackInfo ci) {
		if (XaeroMineMap.face) {
			ci.cancel();
		}
	}
}
