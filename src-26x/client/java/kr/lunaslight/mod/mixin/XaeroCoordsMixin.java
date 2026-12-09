package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.LunaCompat;
import kr.lunaslight.mod.util.XaeroMineMap;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 49-824차(사용자: "좌표도 적혀 있고 Y좌표도 위치가 안 맞고"): Xaero 미니맵 아래 좌표 줄("-332, 51, -24")을 "Y 51" 한 줄로 바꾼다.
 * Xaero가 직접 놓는 줄이라 위치가 틀어지지 않는다. 대상 = BuiltInInfoDisplays 좌표 표시 람다(26.6.x 기준 lambda$static$0). 이름이 다르면 조용히 빠진다.
 */
@Pseudo
@Mixin(targets = "xaero.hud.minimap.info.BuiltInInfoDisplays", remap = false)
public abstract class XaeroCoordsMixin {
	private static Method lunaslight$addLine;

	@Inject(method = "lambda$static$0", at = @At("HEAD"), cancellable = true, require = 0)
	private static void lunaslight$coords(@Coerce Object display, @Coerce Object compiler, @Coerce Object session, int width,
			BlockPos pos, CallbackInfo ci) {
		if (!XaeroMineMap.showY || compiler == null || pos == null) {
			return;
		}
		try {
			if (lunaslight$addLine == null) {
				lunaslight$addLine = compiler.getClass().getMethod("addLine", String.class);
			}
			lunaslight$addLine.invoke(compiler, "Y " + pos.getY());
			ci.cancel();
		} catch (Throwable t) {
			LunaCompat.warnOnce("xaero:coords", t);
		}
	}
}
