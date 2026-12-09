package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 49-826차(사용자: "뛰어다닐 때 따라오는 발자국은 없애"): Xaero's World Map 이 그리는 발자국(걸어온 길)을 끈다. 월드맵 모드가 있을 때만 붙는다. */
@Pseudo
@Mixin(targets = "xaero.map.MapProcessor", remap = false)
public abstract class XaeroFootstepsMixin {
	@Inject(method = "isFootstepsConfig()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void lunaslight$noSteps(CallbackInfoReturnable<Boolean> cir) {
		if (XaeroMineMap.noTrail) {
			cir.setReturnValue(Boolean.FALSE);
		}
	}
}
