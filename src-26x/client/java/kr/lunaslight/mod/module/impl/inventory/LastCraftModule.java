package kr.lunaslight.mod.module.impl.inventory;

import kr.lunaslight.mod.gui.LunaDraw;
import kr.lunaslight.mod.mixin.ContainerScreenAccessorMixin;
import kr.lunaslight.mod.module.Module;
import kr.lunaslight.mod.module.ModuleCategory;
import kr.lunaslight.mod.module.setting.BooleanSetting;
import kr.lunaslight.mod.module.setting.KeybindSetting;
import kr.lunaslight.mod.util.LunaCompat;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import com.mojang.blaze3d.platform.InputConstants;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 49-838차(사용자: "내가 마지막으로 조합한 거 조합대에 올려주기 기능, 제작 도우미는 영향 X"): <b>지난 조합 올리기</b>.
 * 작업대에서 결과 칸을 눌러 꺼낼 때(클릭, Shift+클릭) 그 순간의 3×3 격자 배치를 기억해 두었다가, 작업대 창 오른쪽 위 [지난 조합] 버튼(또는 설정한 키)을
 * 누르면 같은 자리에 같은 재료를 인벤토리에서 꺼내 다시 올린다. Shift를 누른 채 누르면 가진 만큼(한 칸 최대 64개) 올린다.
 * 제작 도우미(CraftingHelperModule)와는 따로 동작한다 - 그쪽 코드는 건드리지 않고, 그쪽 자동 제작은 기억에 넣지 않는다.
 */
public class LastCraftModule extends Module {

	private final KeybindSetting key = register(new KeybindSetting(
			"key", "올리기 키", "작업대 창에서 누르면 마지막으로 만든 조합을 격자에 올립니다. 비워 두면 [지난 조합] 버튼만 씁니다.", -1));
	private final BooleanSetting button = register(new BooleanSetting(
			"button", "버튼 표시", "작업대 창 오른쪽 위에 [지난 조합] 버튼을 띄웁니다.", true));

	/** 마지막으로 꺼낸 조합: 격자 1~9번 칸의 재료(빈 칸은 빈 스택). */
	private static final ItemStack[] last = new ItemStack[9];
	private static boolean has;

	private static final int BW = 50, BH = 13;

	public LastCraftModule() {
		super("last_craft", "지난 조합 올리기", ModuleCategory.INVENTORY, "마지막으로 만든 조합을 작업대 격자에 다시 올립니다");
		newFeature("49-838");
		try {
			net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
				if (!(screen instanceof CraftingScreen)) {
					return;
				}
				net.fabricmc.fabric.api.client.screen.v1.ScreenEvents.afterExtract(screen).register((s, g, mx, my, d) -> draw(s, g, mx, my));
				net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents.allowMouseClick(screen)
						.register((s, e) -> !onClick(s, e.x(), e.y(), e.button()));
				net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents.allowKeyPress(screen)
						.register((s, e) -> !onKey(s, e.key()));
			});
		} catch (Throwable t) {
			LunaCompat.warnOnce("lastCraft:init", t);
		}
	}

	private boolean usable(Object screen) {
		return isEnabled() && screen instanceof CraftingScreen cs && cs.getMenu() instanceof CraftingMenu
				&& client != null && client.player != null && client.gameMode != null;
	}

	private int[] buttonBox(Object screen) {
		if (!(screen instanceof ContainerScreenAccessorMixin acc)) {
			return null;
		}
		return new int[]{acc.lunaslight$leftPos() + acc.lunaslight$imageWidth() - BW - 4, acc.lunaslight$topPos() + 3, BW, BH};
	}

	private void draw(Object screen, net.minecraft.client.gui.GuiGraphicsExtractor g, int mx, int my) {
		try {
			if (!usable(screen) || !button.get()) {
				return;
			}
			int[] b = buttonBox(screen);
			if (b == null) {
				return;
			}
			boolean hov = has && LunaDraw.in(mx, my, b[0], b[1], b[2], b[3]);
			LunaDraw.pillButton(g, client.font, b[0], b[1], b[2], b[3], "지난 조합", hov, has);
		} catch (Throwable t) {
			LunaCompat.warnOnce("lastCraft:draw", t);
		}
	}

	/** 클릭: 결과 칸이면 배치를 기억(클릭은 그대로 통과), 버튼이면 올리고 true(클릭을 먹는다). */
	private boolean onClick(Object screen, double x, double y, int btn) {
		try {
			if (!usable(screen)) {
				return false;
			}
			if (btn == 0 && button.get() && has) {
				int[] b = buttonBox(screen);
				if (b != null && LunaDraw.in((int) x, (int) y, b[0], b[1], b[2], b[3])) {
					place(((CraftingScreen) screen).getMenu(), shiftDown());
					return true;
				}
			}
			if (screen instanceof ContainerScreenAccessorMixin acc) {
				Slot hs = acc.lunaslight$hoveredSlot();
				AbstractContainerMenu menu = ((CraftingScreen) screen).getMenu();
				if (hs != null && hs.index == 0 && hs.hasItem() && menu.getCarried().isEmpty()) {
					remember(menu);
				}
			}
		} catch (Throwable t) {
			LunaCompat.warnOnce("lastCraft:click", t);
		}
		return false;
	}

	private boolean onKey(Object screen, int k) {
		try {
			if (!usable(screen) || !has || !key.isBound() || k != key.getBaseKey()) {
				return false;
			}
			int mods = LunaCompat.keyModifiers(key.getKeyCode());
			int held = LunaCompat.heldModifiersAny(client);
			if ((held & mods) != mods) {
				return false;
			}
			place(((CraftingScreen) screen).getMenu(), shiftDown());
			return true;
		} catch (Throwable t) {
			LunaCompat.warnOnce("lastCraft:key", t);
			return false;
		}
	}

	private boolean shiftDown() {
		return LunaCompat.isKeyPressed(client, InputConstants.KEY_LSHIFT) || LunaCompat.isKeyPressed(client, InputConstants.KEY_RSHIFT);
	}

	private static void remember(AbstractContainerMenu menu) {
		boolean any = false;
		for (int i = 0; i < 9; i++) {
			ItemStack st = menu.getSlot(1 + i).getItem();
			last[i] = st == null ? ItemStack.EMPTY : st.copy();
			any |= !last[i].isEmpty();
		}
		has = any;
	}

	private void click(AbstractContainerMenu menu, int slot, int button, ContainerInput type) {
		client.gameMode.handleContainerInput(menu.containerId, slot, button, type, client.player);
	}

	private static boolean isStorage(AbstractContainerMenu menu, int i) {
		return i >= 10 && i < menu.slots.size() && menu.getSlot(i).container instanceof net.minecraft.world.entity.player.Inventory;
	}

	/** menu 보관 칸에서 stack과 같은 아이템(구성요소까지 같은)이 든 칸 중 가장 많이 든 것. 없으면 -1. */
	private static int findSource(AbstractContainerMenu menu, ItemStack like) {
		int best = -1, bestN = 0;
		for (int i = 10; i < menu.slots.size(); i++) {
			if (!isStorage(menu, i)) {
				continue;
			}
			ItemStack st = menu.getSlot(i).getItem();
			if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, like) && st.getCount() > bestN) {
				best = i;
				bestN = st.getCount();
			}
		}
		return best;
	}

	private static int totalOf(AbstractContainerMenu menu, ItemStack like) {
		int n = 0;
		for (int i = 10; i < menu.slots.size(); i++) {
			if (!isStorage(menu, i)) {
				continue;
			}
			ItemStack st = menu.getSlot(i).getItem();
			if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, like)) {
				n += st.getCount();
			}
		}
		return n;
	}

	private void place(AbstractContainerMenu menu, boolean max) {
		if (!menu.getCarried().isEmpty()) {
			LunaCompat.printLocalMessage(client, "§e손에 든 것을 먼저 내려놓으십시오.");
			return;
		}
		// 격자에 남은 것은 인벤토리로
		for (int g = 1; g <= 9; g++) {
			if (!menu.getSlot(g).getItem().isEmpty()) {
				click(menu, g, 0, ContainerInput.QUICK_MOVE);
			}
		}
		for (int g = 1; g <= 9; g++) {
			if (!menu.getSlot(g).getItem().isEmpty()) {
				LunaCompat.printLocalMessage(client, "§e인벤토리가 가득 차서 격자를 비우지 못했습니다.");
				return;
			}
		}
		// 같은 재료끼리 묶기: 대표 스택 → 격자 칸 번호들
		List<ItemStack> kinds = new ArrayList<>();
		Map<Integer, List<Integer>> targets = new LinkedHashMap<>();
		int snapN = 1;
		for (int i = 0; i < 9; i++) {
			if (last[i].isEmpty()) {
				continue;
			}
			snapN = Math.max(snapN, last[i].getCount());
			int k = -1;
			for (int j = 0; j < kinds.size(); j++) {
				if (ItemStack.isSameItemSameComponents(kinds.get(j), last[i])) {
					k = j;
					break;
				}
			}
			if (k < 0) {
				kinds.add(last[i]);
				k = kinds.size() - 1;
			}
			targets.computeIfAbsent(k, z -> new ArrayList<>()).add(1 + i);
		}
		if (kinds.isEmpty()) {
			return;
		}
		int n = max ? 64 : snapN;
		for (int k = 0; k < kinds.size(); k++) {
			ItemStack like = kinds.get(k);
			n = Math.min(n, Math.min(like.getMaxStackSize(), totalOf(menu, like) / targets.get(k).size()));
		}
		if (n <= 0) {
			LunaCompat.printLocalMessage(client, "§e지난 조합의 재료가 모자랍니다.");
			return;
		}
		for (int k = 0; k < kinds.size(); k++) {
			ItemStack like = kinds.get(k);
			List<Integer> tg = targets.get(k);
			int[] need = new int[tg.size()];
			java.util.Arrays.fill(need, n);
			for (int guard = 0; guard < 40; guard++) {
				int remaining = 0;
				for (int v : need) {
					remaining += v;
				}
				if (remaining == 0) {
					break;
				}
				int src = findSource(menu, like);
				if (src < 0) {
					break;
				}
				click(menu, src, 0, ContainerInput.PICKUP);   // 들기
				if (menu.getCarried().isEmpty()) {
					break;
				}
				if (n * tg.size() < 64) {
					for (int i = 0; i < tg.size(); i++) {
						while (need[i] > 0 && !menu.getCarried().isEmpty()) {
							click(menu, tg.get(i), 1, ContainerInput.PICKUP);   // 우클릭 = 1개
							need[i]--;
						}
					}
				} else {
					// 많이 올릴 때: 끌어 나누기, 남은 칸은 우클릭으로 채움(제작 도우미와 같은 방식, 코드는 따로)
					click(menu, -999, 0, ContainerInput.QUICK_CRAFT);
					for (int i = 0; i < tg.size(); i++) {
						if (need[i] > 0) {
							click(menu, tg.get(i), 1, ContainerInput.QUICK_CRAFT);
						}
					}
					click(menu, -999, 2, ContainerInput.QUICK_CRAFT);
					for (int i = 0; i < tg.size() && !menu.getCarried().isEmpty(); i++) {
						ItemStack in0 = menu.getSlot(tg.get(i)).getItem();
						int c0 = in0.isEmpty() ? 0 : in0.getCount();
						if (c0 < n && c0 < like.getMaxStackSize()) {
							click(menu, tg.get(i), 1, ContainerInput.PICKUP);
						}
					}
					for (int i = 0; i < tg.size(); i++) {
						ItemStack in = menu.getSlot(tg.get(i)).getItem();
						need[i] = Math.max(0, n - (in.isEmpty() ? 0 : in.getCount()));
					}
				}
				if (!menu.getCarried().isEmpty()) {
					click(menu, src, 0, ContainerInput.PICKUP);   // 남은 것은 제자리로
				}
				if (!menu.getCarried().isEmpty()) {
					for (int i = 10; i < menu.slots.size() && !menu.getCarried().isEmpty(); i++) {
						if (isStorage(menu, i) && menu.getSlot(i).getItem().isEmpty()) {
							click(menu, i, 0, ContainerInput.PICKUP);
						}
					}
				}
				if (!menu.getCarried().isEmpty()) {
					break;
				}
			}
		}
		LunaCompat.playUiSound(client, "UI_BUTTON_CLICK", 1.4f);
	}
}
