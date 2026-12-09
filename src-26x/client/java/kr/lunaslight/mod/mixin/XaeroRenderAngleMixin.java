package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 49-824차: Xaero 미니맵 북쪽 고정 2 - 미니맵을 돌리는 각도 자체를 90도로(지도 회전은 이 함수에서만 나온다). */
@Pseudo
@Mixin(targets = "xaero.common.minimap.render.MinimapRenderer", remap = false)
public abstract class XaeroRenderAngleMixin {
	@Inject(method = "getRenderAngle(Z)D", at = @At("HEAD"), cancellable = true, require = 0)
	private void lunaslight$northAngle(boolean lockedNorth, CallbackInfoReturnable<Double> cir) {
		if (XaeroMineMap.northLock) {
			cir.setReturnValue(90.0);
		}
	}
}
