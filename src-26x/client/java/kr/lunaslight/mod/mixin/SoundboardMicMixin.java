package kr.lunaslight.mod.mixin;

import kr.lunaslight.mod.util.Soundboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 사운드보드: Simple Voice Chat의 마이크 스레드가 한 프레임을 처리한 직후, 우리 소리를 더한다({@link Soundboard}).
 * SVC가 없거나 이름이 달라 대상을 못 찾으면(require = 0) 아무 일도 안 일어난다.
 */
@Mixin(targets = "de.maxhenkel.voicechat.voice.client.MicThread")
public abstract class SoundboardMicMixin {

	@Inject(method = "pollProcessedAudio(Z)[S", at = @At("RETURN"), require = 0)
	private void lunaslight$soundboardMix(boolean flush, CallbackInfoReturnable<short[]> cir) {
		short[] frame = cir.getReturnValue();
		if (frame != null && Soundboard.active()) {
			cir.setReturnValue(Soundboard.mix(frame));
		}
	}
}
