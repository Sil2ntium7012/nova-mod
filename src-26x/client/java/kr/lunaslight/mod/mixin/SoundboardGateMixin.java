package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.Soundboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 사운드보드: 누르고 말하기(PTT)나 음성 감지 상태가 아니어도, 소리가 재생되는 동안은 마이크 소리를 내보내게 한다.
 * 보이스챗에서 마이크를 끈(음소거) 상태면 건드리지 않는다.
 */
@Mixin(targets = "de.maxhenkel.voicechat.voice.client.MicrophoneProcessor")
public abstract class SoundboardGateMixin {

	@Shadow
	public abstract boolean isMuted();

	@Inject(method = "shouldTransmitAudio()Z", at = @At("RETURN"), cancellable = true, require = 0)
	private void lunaslight$soundboardGate(CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ() && Soundboard.active() && !isMuted()) {
			cir.setReturnValue(true);
		}
	}
}
