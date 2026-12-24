package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.WeaponPose;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 어깨 시점의 직업별 손동작: 플레이어 모델이 자세를 다 잡은 직후에 팔 각도를 덮어쓴다({@link WeaponPose}).
 * 대상 메서드를 못 찾으면(require = 0) 아무 일도 안 일어난다.
 */
@Mixin(targets = "net.minecraft.client.model.player.PlayerModel")
public abstract class WeaponPoseMixin {

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"), require = 0)
	private void lunaslight$weaponPose(AvatarRenderState state, CallbackInfo ci) {
		WeaponPose.apply(this, state);
	}
}
