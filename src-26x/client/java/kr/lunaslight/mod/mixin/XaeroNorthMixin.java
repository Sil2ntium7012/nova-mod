package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 49-824차: Xaero 미니맵 북쪽 고정 1 - "북쪽 고정인가" 판정(광산 연동이 켜졌을 때만). */
@Pseudo
@Mixin(targets = "xaero.hud.minimap.config.util.MinimapConfigClientUtils", remap = false)
public abstract class XaeroNorthMixin {
	@Inject(method = "getEffectiveNorthLocked(II)Z", at = @At("HEAD"), cancellable = true, require = 0)
	private static void lunaslight$northLocked(int mapSize, int shape, CallbackInfoReturnable<Boolean> cir) {
		if (XaeroMineMap.northLock) {
			cir.setReturnValue(true);
		}
	}
}
