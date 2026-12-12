package pl.shieldbreaker;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Aim assist do treningu PvP w SINGLEPLAYERZE (Minecraft 1.21.11, Fabric).
 *
 * Gdy jest włączony i trzymasz przycisk ataku, delikatnie naprowadza celownik
 * na najbliższą istotę, która jest już blisko Twojego celownika (w małym stożku).
 */
final class AimAssist {

	// ===== Ustawienia =====
	/** Domyślny klawisz włączania/wyłączania (zmienisz w Opcje > Sterowanie). */
	private static final int TOGGLE_KEY = GLFW.GLFW_KEY_N;
	/** Czy mod ma być włączony od razu po wejściu do gry. */
	private static final boolean ENABLED_BY_DEFAULT = false;
	/** true = działa tylko w singleplayerze, false = także na serwerach (używaj tylko na własnym serwerze). */
	private static final boolean SINGLEPLAYER_ONLY = false;
	/** true = naprowadza tylko, gdy trzymasz przycisk ataku; false = cały czas, gdy wróg jest blisko celownika. */
	private static final boolean ONLY_WHILE_ATTACKING = false;
	/** Czy korygować też góra/dół. false = tylko poziomo (obrót w lewo/prawo). */
	private static final boolean PITCH_ASSIST = false;
	/** Poniżej tej różnicy kąta (w stopniach) nie korygujemy, żeby celownik nie drgał. */
	private static final float DEAD_ZONE_DEGREES = 0.4f;
	/** Naprowadzanie działa tylko, gdy w ręce trzymasz miecz. */
	private static final boolean ONLY_WITH_SWORD = true;
	/** Maksymalny zasięg szukania celu (w blokach). */
	private static final double RANGE = 4.5;
	/** Połowa kąta stożka wokół celownika, w którym szukamy celu (w stopniach). */
	private static final float FOV_DEGREES = 30f;
	/** Siła naprowadzania: jaka część różnicy kąta jest korygowana w jednym ticku (0.0 - 1.0). */
	private static final float STRENGTH = 0.08f;
	/** Maksymalna korekta kąta w jednym ticku (w stopniach). */
	private static final float MAX_STEP_DEGREES = 3f;
	/** Czy celować tylko w cele widoczne (bez ścian pomiędzy). */
	private static final boolean REQUIRE_LINE_OF_SIGHT = true;

	/** Wyświetla nad paskiem powód, dlaczego aim assist działa lub nie (do diagnozy). */
	private static final boolean DEBUG = false;

	private static KeyMapping toggleKey;
	private static int debugCooldown = 0;
	private static int lastCandidates = 0;
	private static boolean enabled = ENABLED_BY_DEFAULT;

	private AimAssist() {}

	static void init(KeyMapping.Category category) {
		toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.shieldbreaker.aim_toggle",
				InputConstants.Type.KEYSYM,
				TOGGLE_KEY,
				category));

		ClientTickEvents.START_CLIENT_TICK.register(AimAssist::onTick);
	}

	private static void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) return;

		while (toggleKey.consumeClick()) {
			enabled = !enabled;
			player.displayClientMessage(
					Component.translatable(enabled ? "shieldbreaker.aim_on" : "shieldbreaker.aim_off"), true);
		}

		if (debugCooldown > 0) debugCooldown--;
		if (!enabled || mc.screen != null || player.isSpectator() || !player.isAlive()) return;
		if (SINGLEPLAYER_ONLY && !mc.hasSingleplayerServer()) {
			debug(player, "tylko singleplayer");
			return;
		}
		if (ONLY_WHILE_ATTACKING && !mc.options.keyAttack.isDown()) return;
		if (ONLY_WITH_SWORD && !player.getMainHandItem().is(ItemTags.SWORDS)) {
			debug(player, "to nie miecz: " + BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()));
			return;
		}

		LivingEntity target = findTarget(mc, player);
		if (target == null) {
			debug(player, "brak celu (istot w poblizu: " + lastCandidates + ", zasieg " + RANGE + ", stozek " + FOV_DEGREES + ")");
			return;
		}

		Vec3 eye = player.getEyePosition();
		Vec3 aim = new Vec3(target.getX(), target.getY(0.65), target.getZ());
		double dx = aim.x - eye.x;
		double dy = aim.y - eye.y;
		double dz = aim.z - eye.z;
		double horizontal = Math.sqrt(dx * dx + dz * dz);

		float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
		float targetPitch = (float) -Math.toDegrees(Math.atan2(dy, horizontal));

		float deltaYaw = Mth.wrapDegrees(targetYaw - player.getYRot());
		float deltaPitch = targetPitch - player.getXRot();

		float stepYaw = Math.abs(deltaYaw) < DEAD_ZONE_DEGREES ? 0f
				: Mth.clamp(deltaYaw * STRENGTH, -MAX_STEP_DEGREES, MAX_STEP_DEGREES);
		float stepPitch = !PITCH_ASSIST || Math.abs(deltaPitch) < DEAD_ZONE_DEGREES ? 0f
				: Mth.clamp(deltaPitch * STRENGTH, -MAX_STEP_DEGREES, MAX_STEP_DEGREES);

		debug(player, "naprowadzam na " + target.getName().getString()
				+ " dYaw=" + Math.round(deltaYaw) + " dPitch=" + Math.round(deltaPitch));
		player.setYRot(player.getYRot() + stepYaw);
		player.setXRot(Mth.clamp(player.getXRot() + stepPitch, -90f, 90f));
	}

	private static void debug(LocalPlayer player, String msg) {
		if (!DEBUG || debugCooldown > 0) return;
		debugCooldown = 10;
		player.displayClientMessage(Component.literal("[aim] " + msg), true);
	}

	/** Zwraca cel najbliższy celownikowi (najmniejszy kąt) w stożku FOV_DEGREES. */
	private static LivingEntity findTarget(Minecraft mc, LocalPlayer player) {
		List<LivingEntity> candidates = mc.level.getEntitiesOfClass(
				LivingEntity.class,
				player.getBoundingBox().inflate(RANGE),
				e -> e != player && e.isAlive() && !e.isSpectator() && e.isAttackable());

		lastCandidates = candidates.size();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);

		LivingEntity best = null;
		double bestAngle = FOV_DEGREES;

		for (LivingEntity e : candidates) {
			Vec3 aim = new Vec3(e.getX(), e.getY(0.65), e.getZ());
			Vec3 toTarget = aim.subtract(eye);
			double dist = toTarget.length();
			if (dist > RANGE || dist < 0.001) continue;
			if (REQUIRE_LINE_OF_SIGHT && !player.hasLineOfSight(e)) continue;

			double dot = Mth.clamp(look.dot(toTarget.scale(1.0 / dist)), -1.0, 1.0);
			double angle = Math.toDegrees(Math.acos(dot));
			if (angle < bestAngle) {
				bestAngle = angle;
				best = e;
			}
		}
		return best;
	}
}
