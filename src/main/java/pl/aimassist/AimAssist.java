package pl.aimassist;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Aim assist (Minecraft 1.21.11, Fabric).
 *
 * Korekta jest liczona w KAŻDEJ KLATCE (nie raz na tick), z uwzględnieniem czasu klatki,
 * dzięki czemu ruch celownika jest płynny i nie drga.
 */
public class AimAssist implements ClientModInitializer {

	// ===== Ustawienia =====
	/** Domyślny klawisz włączania/wyłączania (zmienisz w Opcje > Sterowanie). */
	private static final int TOGGLE_KEY = GLFW.GLFW_KEY_N;
	/** Czy mod ma być włączony od razu po wejściu do gry. */
	private static final boolean ENABLED_BY_DEFAULT = false;
	/** true = działa tylko w singleplayerze, false = także na serwerach (używaj tylko na własnym serwerze). */
	private static final boolean SINGLEPLAYER_ONLY = false;
	/** true = naprowadza tylko, gdy trzymasz przycisk ataku; false = cały czas, gdy wróg jest blisko celownika. */
	private static final boolean ONLY_WHILE_ATTACKING = false;
	/** Naprowadzanie działa tylko, gdy w ręce trzymasz miecz. */
	private static final boolean ONLY_WITH_SWORD = true;
	/** Czy korygować też góra/dół. false = tylko poziomo (obrót w lewo/prawo). */
	private static final boolean PITCH_ASSIST = false;
	/** Maksymalny zasięg szukania celu (w blokach). */
	private static final double RANGE = 4.5;
	/** Połowa kąta stożka wokół celownika, w którym szukamy celu (w stopniach). */
	private static final float FOV_DEGREES = 30f;
	/** Siła naprowadzania: jaka część różnicy kąta jest korygowana na tick (0.0 - 1.0). Mniej = płynniej i słabiej. */
	private static final float STRENGTH = 0.08f;
	/** Maksymalna korekta kąta na tick (w stopniach). */
	private static final float MAX_STEP_DEGREES = 3f;
	/** Poniżej tej różnicy kąta (w stopniach) nie korygujemy. */
	private static final float DEAD_ZONE_DEGREES = 0.4f;
	/** Czy celować tylko w cele widoczne (bez ścian pomiędzy). */
	private static final boolean REQUIRE_LINE_OF_SIGHT = true;
	/** Wyświetla nad paskiem powód, dlaczego aim assist działa lub nie (do diagnozy). */
	private static final boolean DEBUG = false;

	private static KeyMapping toggleKey;
	private static boolean enabled = ENABLED_BY_DEFAULT;
	private static long lastFrameNanos = 0L;
	private static long lastDebugNanos = 0L;
	private static int lastCandidates = 0;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath("aimassist", "main"));
		init(category);
	}

	private static void init(KeyMapping.Category category) {
		toggleKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.aimassist.toggle",
				InputConstants.Type.KEYSYM,
				TOGGLE_KEY,
				category));

		// Przełącznik sprawdzamy raz na tick...
		ClientTickEvents.START_CLIENT_TICK.register(AimAssist::onTick);
		// ...a samo naprowadzanie liczymy w każdej klatce, żeby było płynne.
		WorldRenderEvents.START_MAIN.register(context -> onFrame(Minecraft.getInstance()));
	}

	private static void onTick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) return;
		while (toggleKey.consumeClick()) {
			enabled = !enabled;
			player.displayClientMessage(
					Component.translatable(enabled ? "aimassist.on" : "aimassist.off"), true);
		}
	}

	private static void onFrame(Minecraft mc) {
		long now = System.nanoTime();
		// Czas od poprzedniej klatki wyrażony w tickach (1 tick = 50 ms), ograniczony, żeby nie było skoków po lagu.
		float dt = lastFrameNanos == 0L ? 0f : Mth.clamp((now - lastFrameNanos) / 50_000_000f, 0f, 2f);
		lastFrameNanos = now;
		if (dt <= 0f) return;

		LocalPlayer player = mc.player;
		if (player == null || mc.level == null) return;
		if (!enabled || mc.screen != null || mc.isPaused() || player.isSpectator() || !player.isAlive()) return;
		if (SINGLEPLAYER_ONLY && !mc.hasSingleplayerServer()) {
			debug(player, "tylko singleplayer");
			return;
		}
		if (ONLY_WHILE_ATTACKING && !mc.options.keyAttack.isDown()) return;
		if (ONLY_WITH_SWORD && !player.getMainHandItem().is(ItemTags.SWORDS)) {
			debug(player, "to nie miecz: " + BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()));
			return;
		}

		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);

		LivingEntity target = findTarget(mc, player, partial);
		if (target == null) {
			debug(player, "brak celu (istot w poblizu: " + lastCandidates + ", zasieg " + RANGE + ", stozek " + FOV_DEGREES + ")");
			return;
		}

		Vec3 eye = player.getEyePosition(partial);
		Vec3 aim = aimPoint(target, partial);
		double dx = aim.x - eye.x;
		double dy = aim.y - eye.y;
		double dz = aim.z - eye.z;
		double horizontal = Math.sqrt(dx * dx + dz * dz);

		float targetYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
		float targetPitch = (float) -Math.toDegrees(Math.atan2(dy, horizontal));

		float deltaYaw = Mth.wrapDegrees(targetYaw - player.getYRot());
		float deltaPitch = targetPitch - player.getXRot();

		// Wygładzanie niezależne od liczby FPS: ta sama siła na tick niezależnie od długości klatki.
		float factor = 1f - (float) Math.pow(1.0 - STRENGTH, dt);
		float maxStep = MAX_STEP_DEGREES * dt;

		float stepYaw = Math.abs(deltaYaw) < DEAD_ZONE_DEGREES ? 0f
				: Mth.clamp(deltaYaw * factor, -maxStep, maxStep);
		float stepPitch = !PITCH_ASSIST || Math.abs(deltaPitch) < DEAD_ZONE_DEGREES ? 0f
				: Mth.clamp(deltaPitch * factor, -maxStep, maxStep);

		if (stepYaw == 0f && stepPitch == 0f) return;

		debug(player, "naprowadzam na " + target.getName().getString()
				+ " dYaw=" + Math.round(deltaYaw) + " dPitch=" + Math.round(deltaPitch));

		// Tak samo jak robi to ruch myszką: przesuwamy i aktualny, i poprzedni kąt,
		// żeby gra nie interpolowała tego skoku i obraz się nie szarpał.
		player.setYRot(player.getYRot() + stepYaw);
		player.yRotO += stepYaw;
		if (stepPitch != 0f) {
			float newPitch = Mth.clamp(player.getXRot() + stepPitch, -90f, 90f);
			float applied = newPitch - player.getXRot();
			player.setXRot(newPitch);
			player.xRotO += applied;
		}
	}

	private static Vec3 aimPoint(Entity e, float partial) {
		double x = Mth.lerp(partial, e.xo, e.getX());
		double y = Mth.lerp(partial, e.yo, e.getY());
		double z = Mth.lerp(partial, e.zo, e.getZ());
		return new Vec3(x, y + e.getBbHeight() * 0.65, z);
	}

	private static void debug(LocalPlayer player, String msg) {
		if (!DEBUG) return;
		long now = System.nanoTime();
		if (now - lastDebugNanos < 500_000_000L) return;
		lastDebugNanos = now;
		player.displayClientMessage(Component.literal("[aim] " + msg), true);
	}

	/** Zwraca cel najbliższy celownikowi (najmniejszy kąt) w stożku FOV_DEGREES. */
	private static LivingEntity findTarget(Minecraft mc, LocalPlayer player, float partial) {
		List<LivingEntity> candidates = mc.level.getEntitiesOfClass(
				LivingEntity.class,
				player.getBoundingBox().inflate(RANGE),
				e -> e != player && e.isAlive() && !e.isSpectator() && e.isAttackable());

		lastCandidates = candidates.size();
		Vec3 eye = player.getEyePosition(partial);
		Vec3 look = player.getViewVector(partial);

		LivingEntity best = null;
		double bestAngle = FOV_DEGREES;

		for (LivingEntity e : candidates) {
			Vec3 toTarget = aimPoint(e, partial).subtract(eye);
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
