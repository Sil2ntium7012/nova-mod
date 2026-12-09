package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 49-824차: Xaero 설정값 덮어쓰기 - 북쪽 고정(설정 화면에도 켜진 것으로 보이게). */
@Pseudo
@Mixin(targets = "xaero.lib.client.config.ClientConfigManager", remap = false)
public abstract class XaeroNorthConfigMixin {
	@Inject(method = "getEffective(Lxaero/lib/common/config/option/ConfigOption;)Ljava/lang/Object;", at = @At("HEAD"), cancellable = true, require = 0)
	private void lunaslight$northOption(@Coerce Object option, CallbackInfoReturnable<Object> cir) {
		if (XaeroMineMap.northLock && XaeroMineMap.isNorthOption(option)) {
			cir.setReturnValue(Boolean.TRUE);
		}
	}

	@Inject(method = "getEffective(Lxaero/lib/common/config/profile/ConfigProfile;Lxaero/lib/common/config/option/ConfigOption;)Ljava/lang/Object;", at = @At("HEAD"), cancellable = true, require = 0)
	private void lunaslight$northOptionProfile(@Coerce Object profile, @Coerce Object option, CallbackInfoReturnable<Object> cir) {
		if (XaeroMineMap.northLock && XaeroMineMap.isNorthOption(option)) {
			cir.setReturnValue(Boolean.TRUE);
		}
	}
}
