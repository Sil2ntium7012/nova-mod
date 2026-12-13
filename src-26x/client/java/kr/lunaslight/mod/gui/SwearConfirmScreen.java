package kr.lunaslight.mod.gui;

import kr.lunaslight.mod.util.LunaCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * 49-827차(사용자: "전체채팅 욕설 방지 - 욕설이 감지되었습니다 확인 메시지, 눌러야 보내지고 아니면 삭제"):
 * 전체채팅에 욕설이 든 글을 보내기 전에 뜨는 확인 창. 보내기 = 그대로 전송, 삭제/ESC = 글을 버린다.
 */
public class SwearConfirmScreen extends LunaScreenBase {

	private final LunaConfirm confirm = new LunaConfirm();

	public SwearConfirmScreen(String label, String message, Runnable send) {
		super(Component.literal("욕설 확인"));
		Minecraft mc = Minecraft.getInstance();
		String shown = message.length() > 60 ? message.substring(0, 60) + "…" : message;
		confirm.showInfo(null, label + "에 욕설이 감지되었습니다", shown, "그래도 보내시겠습니까?", "보내기", "삭제", () -> {
			mc.execute(send);
		});
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor ctx, int mouseX, int mouseY, float delta) {
		LunaClientScreen.applyScreenTheme();
		try {
			confirm.render(ctx, Minecraft.getInstance().font, width, height, mouseX, mouseY);
		} finally {
			LunaClientScreen.restoreScreenTheme();
		}
	}

	private boolean after(boolean r) {
		if (!confirm.isOpen()) {
			LunaCompat.showScreen(Minecraft.getInstance(), null);
		}
		return r;
	}

	@Override
	protected boolean lunaMouseClicked(double mouseX, double mouseY, int button) {
		return after(confirm.mouseClicked(mouseX, mouseY, button));
	}

	@Override
	protected boolean lunaKeyPressed(int keyCode, int scanCode, int modifiers) {
		return after(confirm.keyPressed(keyCode));
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;   // ESC는 LunaConfirm 이 취소로 처리
	}
}
