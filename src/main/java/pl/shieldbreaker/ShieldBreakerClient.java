package pl.shieldbreaker;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.EntityHitResult;
import org.lwjgl.glfw.GLFW;

/**
 * Automatyczne zbijanie tarczy (Minecraft 1.21.11, Fabric, mapowania Mojanga).
 *
 * Gdy mod jest włączony i celownik wskazuje istotę, która trzyma uniesioną tarczę:
 *   1. przełącza na siekierę z paska szybkiego wyboru,
 *   2. uderza (siekiera wyłącza tarczę na 5 s),
 *   3. po chwili wraca do slotu, który był wcześniej wybrany (np. miecz).
 */
public class ShieldBreakerClient implements ClientModInitializer {

	// ===== Ustawienia =====
	/** Czy mod ma być włączony od razu po wejściu do gry. */
	private static final boolean ENABLED_BY_DEFAULT = false;
	/** Domyślny klawisz włączania/wyłączania (zmienisz go w Opcje > Sterowanie). */
	private static final int TOGGLE_KEY = GLFW.GLFW_KEY_B;
	/** Po ilu tickach wrócić do poprzedniego slotu (1 tick = 50 ms). */
	private static final int RESTORE_DELAY_TICKS = 2;
	/** Minimalna przerwa między próbami zbicia tarczy (w tickach). */
	private static final int ATTEMPT_COOLDOWN_TICKS = 10;
	/** Czy wracać do poprzedniego slotu po uderzeniu. */
	private static final boolean SWITCH_BACK = true;
	/** true = tylko gracze, false = każda istota z tarczą. */
	private static final boolean ONLY_PLAYERS = false;

	// ===== Stan =====
	private static KeyMapping toggleKey;
	private static boolean enabled = ENABLED_BY_DEFAULT;
	private static int previousSlot = -1;
	private static int restoreTicks = 0;
	private static int cooldown = 0;
	private static int noAxeMessageCooldown = 0;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath("shieldbreaker", "main"));

		toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.shieldbreaker.toggle",
				InputConstants.Type.KEYSYM,
				TOGGLE_KEY,
				category));

		ClientTickEvents.END_CLIENT_TICK.register(ShieldBreakerClient::onTick);

		AimAssist.init(category);
	}

	private static void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || mc.gameMode == null) {
			previousSlot = -1;
			restoreTicks = 0;
			return;
		}

		while (toggleKey.consumeClick()) {
			enabled = !enabled;
			player.displayClientMessage(
					Component.translatable(enabled ? "shieldbreaker.on" : "shieldbreaker.off"), true);
		}

		if (cooldown > 0) cooldown--;
		if (noAxeMessageCooldown > 0) noAxeMessageCooldown--;

		// Powrót do poprzedniego slotu po uderzeniu
		if (restoreTicks > 0 && --restoreTicks == 0 && previousSlot >= 0) {
			player.getInventory().setSelectedSlot(previousSlot);
			previousSlot = -1;
		}

		if (!enabled || cooldown > 0 || previousSlot >= 0) return;
		if (mc.screen != null || player.isSpectator() || !player.isAlive()) return;

		// Cel pod celownikiem (zasięg sprawdza sama gra)
		if (!(mc.hitResult instanceof EntityHitResult hit)) return;
		Entity entity = hit.getEntity();
		if (!(entity instanceof LivingEntity target) || !target.isAlive()) return;
		if (ONLY_PLAYERS && !(target instanceof net.minecraft.world.entity.player.Player)) return;
		if (!target.isBlocking()) return;

		Inventory inv = player.getInventory();
		int axeSlot = findAxeSlot(inv);
		if (axeSlot < 0) {
			if (noAxeMessageCooldown == 0) {
				player.displayClientMessage(Component.translatable("shieldbreaker.no_axe"), true);
				noAxeMessageCooldown = 60;
			}
			return;
		}

		int current = inv.getSelectedSlot();
		if (axeSlot != current) {
			inv.setSelectedSlot(axeSlot);
			if (SWITCH_BACK) previousSlot = current;
		}

		// attack() sam wysyła serwerowi informację o zmianie slotu przed pakietem ataku
		mc.gameMode.attack(player, target);
		player.swing(InteractionHand.MAIN_HAND);

		restoreTicks = previousSlot >= 0 ? RESTORE_DELAY_TICKS : 0;
		cooldown = ATTEMPT_COOLDOWN_TICKS;
	}

	/** Zwraca slot (0-8) z przedmiotem, który wyłącza tarcze; najpierw sprawdza aktualny slot. */
	private static int findAxeSlot(Inventory inv) {
		int current = inv.getSelectedSlot();
		if (disablesShields(inv.getItem(current))) return current;
		for (int i = 0; i < 9; i++) {
			if (disablesShields(inv.getItem(i))) return i;
		}
		return -1;
	}

	private static boolean disablesShields(ItemStack stack) {
		if (stack.isEmpty()) return false;
		Weapon weapon = stack.get(DataComponents.WEAPON);
		if (weapon != null && weapon.disableBlockingForSeconds() > 0) return true;
		return stack.is(ItemTags.AXES);
	}
}
