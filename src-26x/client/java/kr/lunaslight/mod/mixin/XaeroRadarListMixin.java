package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.XaeroMineMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 49-823차: 광산 미니맵 연동 - 바닥에 떨어진 아이템을 레이더(미니맵 점)에서 뺀다(Xaero's Minimap 이 있을 때만 붙는다). */
@Mixin(targets = "xaero.hud.minimap.radar.state.RadarList", remap = false)
public abstract class XaeroRadarListMixin {

	@Inject(method = "add", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
	private void lunaslight$noItems(Entity e, CallbackInfoReturnable<Boolean> cir) {
		if (XaeroMineMap.noItems && e instanceof ItemEntity) {
			cir.setReturnValue(false);
		}
	}
}
