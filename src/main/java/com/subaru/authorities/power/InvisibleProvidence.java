package com.subaru.authorities.power;

import com.subaru.authorities.network.ProvidenceStatePayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Authority of Sloth: Invisible Providence.
 *
 * One invisible hand reaches out of the user's chest. The user pulls it out and
 * puts it back with a key. While it is out, it floats at the user's side and
 * follows their view. The user can latch it onto a mob, then smash the mob into
 * the ground or throw it far away. Every move burns the user from the inside.
 * Only the user sees the hand: its model, particles and sounds.
 *
 * The hand passes through solid blocks. A held mob is moved by the hand, not by
 * gravity or its own AI, so smash and throw also work in the air.
 */
public final class InvisibleProvidence {
	/** How far the hand can reach to latch onto a mob. */
	public static final double GRAB_RANGE = 10.0;
	/** The hand lets go if the mob gets farther away than this. */
	public static final double RELEASE_RANGE = 24.0;
	/** How far in front of the user's eyes a held mob floats. */
	public static final double HOLD_DISTANCE = 2.6;
	public static final float SMASH_COST = 4.0F;
	public static final float THROW_COST = 4.0F;
	public static final float SMASH_DAMAGE = 10.0F;
	public static final float THROW_DAMAGE = 5.0F;
	public static final int LIFT_TICKS = 8;
	public static final int SLAM_TIMEOUT_TICKS = 60;
	private static final double THROW_SPEED = 2.4;
	private static final double THROW_LIFT = 0.65;
	/** Ticks the hand pushes a thrown mob along the throw path. */
	private static final int THROW_PUSH_TICKS = 8;
	/** Blocks per tick a held mob moves toward the hold point. */
	private static final double HOLD_SPEED = 1.5;
	/** Blocks per tick a mob moves during the smash wind-up. */
	private static final double LIFT_SPEED = 1.8;
	/** Blocks per tick a mob moves during the slam. */
	private static final double SLAM_SPEED = 1.8;
	/** The hand cannot be put back while it pulls out (5 seconds). */
	public static final int PULL_OUT_TICKS = 100;
	/** Hold point height offset from the eyes. */
	private static final double HOLD_HEIGHT = -0.35;
	/** Extra height of the mob during the smash wind-up. */
	private static final double HOLD_LIFT = 2.2;

	private enum Move {
		NONE, LIFT, SLAM
	}

	private static final class Hand {
		boolean out;
		long outStartTick;
		int grabbedId = -1;
		Move move = Move.NONE;
		long moveStartTick;
	}

	/** A mob that was just thrown. The hand keeps pushing it for a few ticks. */
	private static final class Launch {
		final ServerLevel level;
		final UUID uuid;
		final Vec3 velocity;
		int ticksLeft;

		Launch(ServerLevel level, UUID uuid, Vec3 velocity, int ticks) {
			this.level = level;
			this.uuid = uuid;
			this.velocity = velocity;
			this.ticksLeft = ticks;
		}
	}

	/** One hand state per player. Only kept while the hand is out. */
	private static final Map<UUID, Hand> hands = new HashMap<>();
	/** Thrown mobs that the hand still pushes, keyed by entity id. */
	private static final Map<Integer, Launch> launches = new HashMap<>();

	private InvisibleProvidence() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
			tickLaunches();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> hands.remove(handler.getPlayer().getUUID()));
	}

	public static void action(ServerPlayer player, ProvidenceAction action) {
		switch (action) {
			case TOGGLE -> toggle(player);
			case GRAB -> grab(player);
			case SMASH -> smash(player);
			case THROW -> throwTarget(player);
		}
	}

	private static void toggle(ServerPlayer player) {
		if (player.isSpectator() || !hasPower(player)) {
			return;
		}
		UUID id = player.getUUID();
		Hand hand = hands.get(id);
		if (hand != null && hand.out) {
			// The pull-out cutscene cannot be cancelled.
			if (player.serverLevel().getGameTime() - hand.outStartTick < PULL_OUT_TICKS) {
				return;
			}
			// Putting the hand away drops anything it holds.
			hands.remove(id);
			sync(player, false, -1, 0);
			player.playNotifySound(SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.5F, 0.7F);
			return;
		}
		Hand next = new Hand();
		next.out = true;
		next.outStartTick = player.serverLevel().getGameTime();
		hands.put(id, next);
		sync(player, true, -1, 0);
		player.playNotifySound(SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.6F, 1.4F);
	}

	private static void grab(ServerPlayer player) {
		if (player.isSpectator() || !hasPower(player)) {
			return;
		}
		Hand hand = hands.get(player.getUUID());
		if (hand == null || !hand.out) {
			player.displayClientMessage(Component.translatable("message.subaru_authorities.hand_not_out"), true);
			return;
		}
		if (hand.grabbedId != -1) {
			hand.grabbedId = -1;
			hand.move = Move.NONE;
			sync(player, hand);
			player.playNotifySound(SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 0.4F, 1.2F);
			return;
		}
		if (hand.move != Move.NONE) {
			return;
		}

		EntityHitResult hit = findTarget(player);
		if (hit == null || !(hit.getEntity() instanceof LivingEntity target) || !isValidTarget(target, player)) {
			player.displayClientMessage(Component.translatable("message.subaru_authorities.miss"), true);
			player.playNotifySound(SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.3F, 1.8F);
			return;
		}

		hand.grabbedId = target.getId();
		sync(player, hand);
		player.playNotifySound(SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.55F, 0.8F);
		player.displayClientMessage(Component.translatable("message.subaru_authorities.latched"), true);
	}

	private static void smash(ServerPlayer player) {
		if (player.isSpectator() || !hasPower(player)) {
			return;
		}
		Hand hand = requireGrab(player);
		if (hand == null || hand.move != Move.NONE) {
			return;
		}
		LivingEntity target = grabbedTarget(player, hand);
		if (target == null) {
			releaseWithSync(player, hand);
			return;
		}
		if (!payCost(player, SMASH_COST)) {
			return;
		}

		ServerLevel level = player.serverLevel();
		// A thrown mob stops flying when the hand lifts it.
		launches.remove(target.getId());
		hand.move = Move.LIFT;
		hand.moveStartTick = level.getGameTime();
		sync(player, hand);
		level.playSound(null, target.getX(), target.getY(), target.getZ(),
				SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 0.7F, 0.6F);
	}

	private static void throwTarget(ServerPlayer player) {
		if (player.isSpectator() || !hasPower(player)) {
			return;
		}
		Hand hand = requireGrab(player);
		if (hand == null || hand.move != Move.NONE) {
			return;
		}
		LivingEntity target = grabbedTarget(player, hand);
		if (target == null) {
			releaseWithSync(player, hand);
			return;
		}
		if (!payCost(player, THROW_COST)) {
			return;
		}

		ServerLevel level = player.serverLevel();
		Vec3 look = player.getViewVector(1.0F);
		if (look.lengthSqr() < 1.0E-4) {
			look = player.getLookAngle();
		}
		Vec3 velocity = look.normalize().scale(THROW_SPEED).add(0.0, THROW_LIFT, 0.0);
		target.hurt(level.damageSources().indirectMagic(player, player), THROW_DAMAGE);
		target.resetFallDistance();
		if (target instanceof ServerPlayer) {
			// Another player moves on their own client, so send them a velocity.
			target.setDeltaMovement(velocity);
			target.hurtMarked = true;
		} else {
			// The hand pushes the mob itself, so AI and gravity cannot stop the throw.
			launches.put(target.getId(), new Launch(level, target.getUUID(), velocity, THROW_PUSH_TICKS));
			pushThrown(target, velocity);
		}

		hand.grabbedId = -1;
		hand.move = Move.NONE;
		sync(player, hand);
		level.playSound(null, target.getX(), target.getY(), target.getZ(),
				SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	private static Hand requireGrab(ServerPlayer player) {
		Hand hand = hands.get(player.getUUID());
		if (hand == null || !hand.out) {
			player.displayClientMessage(Component.translatable("message.subaru_authorities.hand_not_out"), true);
			return null;
		}
		if (hand.grabbedId == -1) {
			player.displayClientMessage(Component.translatable("message.subaru_authorities.not_holding"), true);
			return null;
		}
		return hand;
	}

	private static boolean hasPower(ServerPlayer player) {
		if (!PlayerPowers.get(player).has(PowerType.SLOTH)) {
			player.displayClientMessage(
					Component.translatable("message.subaru_authorities.no_power", PowerType.SLOTH.displayName()), true);
			return false;
		}
		return true;
	}

	/** The user pays health for a move. Creative users pay nothing. */
	private static boolean payCost(ServerPlayer player, float cost) {
		if (player.isCreative()) {
			return true;
		}
		if (player.getHealth() <= cost) {
			player.displayClientMessage(Component.translatable("message.subaru_authorities.too_weak"), true);
			return false;
		}
		// Recoil: the hand burns the user from the inside. Magic damage ignores armor.
		player.hurt(player.serverLevel().damageSources().magic(), cost);
		return true;
	}

	private static EntityHitResult findTarget(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(GRAB_RANGE));
		AABB searchBox = player.getBoundingBox().expandTowards(look.scale(GRAB_RANGE)).inflate(1.0);
		// The hand passes through solid blocks, so blocks do not stop the latch.
		return ProjectileUtil.getEntityHitResult(
				player, eye, end, searchBox,
				entity -> entity != player && isValidTarget(entity, player), GRAB_RANGE * GRAB_RANGE);
	}

	private static boolean isValidTarget(Entity entity, ServerPlayer user) {
		if (!(entity instanceof LivingEntity) || !entity.isAlive() || entity.isSpectator()) {
			return false;
		}
		// Do not grab creative players.
		return !(entity instanceof Player other && other.isCreative());
	}

	private static LivingEntity grabbedTarget(ServerPlayer player, Hand hand) {
		if (hand.grabbedId == -1) {
			return null;
		}
		Entity entity = player.serverLevel().getEntity(hand.grabbedId);
		if (entity instanceof LivingEntity living && living.isAlive() && !living.isRemoved()
				&& living.level() == player.level()) {
			return living;
		}
		return null;
	}

	private static void releaseWithSync(ServerPlayer player, Hand hand) {
		hand.grabbedId = -1;
		hand.move = Move.NONE;
		sync(player, hand);
	}

	private static void tick(ServerPlayer player) {
		Hand hand = hands.get(player.getUUID());
		if (hand == null || !hand.out) {
			return;
		}
		if (player.isSpectator() || player.isDeadOrDying() || !PlayerPowers.get(player).has(PowerType.SLOTH)) {
			hands.remove(player.getUUID());
			sync(player, false, -1, 0);
			return;
		}
		if (hand.grabbedId == -1) {
			return;
		}
		LivingEntity target = grabbedTarget(player, hand);
		if (target == null || target.distanceToSqr(player) > RELEASE_RANGE * RELEASE_RANGE
				|| (target instanceof Player other && other.isCreative())) {
			releaseWithSync(player, hand);
			return;
		}

		long now = player.serverLevel().getGameTime();
		switch (hand.move) {
			case NONE -> hold(player, hand, target, now);
			case LIFT -> lift(player, hand, target, now);
			case SLAM -> slam(player, hand, target, now);
		}
	}

	/** Keeps the latched mob floating in front of the user's eyes. */
	private static void hold(ServerPlayer player, Hand hand, LivingEntity target, long now) {
		Vec3 holdPoint = player.getEyePosition()
				.add(horizontalLook(player).scale(HOLD_DISTANCE))
				.add(0.0, HOLD_HEIGHT, 0.0);
		Vec3 center = target.getBoundingBox().getCenter();
		dragTo(target, target.position().add(holdPoint.subtract(center)), HOLD_SPEED);
		if ((now & 1L) == 0L) {
			drawHand(player.serverLevel(), player, chest(player), center);
		}
	}

	/** First part of the smash: lift the mob high in the air. */
	private static void lift(ServerPlayer player, Hand hand, LivingEntity target, long now) {
		Vec3 liftPoint = player.getEyePosition()
				.add(horizontalLook(player).scale(HOLD_DISTANCE))
				.add(0.0, HOLD_LIFT, 0.0);
		Vec3 center = target.getBoundingBox().getCenter();
		dragTo(target, target.position().add(liftPoint.subtract(center)), LIFT_SPEED);
		if ((now & 1L) == 0L) {
			drawHand(player.serverLevel(), player, chest(player), center);
		}
		if (now - hand.moveStartTick >= LIFT_TICKS) {
			hand.move = Move.SLAM;
			hand.moveStartTick = now;
			sync(player, hand);
		}
	}

	/**
	 * Second part of the smash: drive the mob into the ground, then let go.
	 * The hand moves the mob itself, so the smash works even when the mob is in
	 * the air, in water, or moving under its own AI.
	 */
	private static void slam(ServerPlayer player, Hand hand, LivingEntity target, long now) {
		ServerLevel level = player.serverLevel();
		long elapsed = now - hand.moveStartTick;
		if (elapsed > SLAM_TIMEOUT_TICKS) {
			impact(player, hand, target, level);
			return;
		}
		if (target instanceof ServerPlayer) {
			// Another player moves on their own client, so push them down with a velocity.
			if (target.onGround()) {
				impact(player, hand, target, level);
				return;
			}
			target.setDeltaMovement(0.0, -SLAM_SPEED, 0.0);
			target.hurtMarked = true;
			target.resetFallDistance();
			return;
		}
		double drop = dropDistance(level, target, SLAM_SPEED);
		Vec3 pos = target.position();
		target.setDeltaMovement(Vec3.ZERO);
		target.setPos(pos.x, pos.y - drop, pos.z);
		target.hurtMarked = true;
		target.resetFallDistance();
		if (drop < SLAM_SPEED - 0.01) {
			impact(player, hand, target, level);
		}
	}

	/** Hits the ground: deals smash damage, shows effects and lets the mob go. */
	private static void impact(ServerPlayer player, Hand hand, LivingEntity target, ServerLevel level) {
		Vec3 impact = target.position();
		if (target.isAlive()) {
			target.hurt(level.damageSources().indirectMagic(player, player), SMASH_DAMAGE);
		}
		level.sendParticles(ParticleTypes.EXPLOSION, impact.x, impact.y + 0.3, impact.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, impact.x, impact.y + 0.3, impact.z, 14, 0.45, 0.15, 0.45, 0.03);
		level.sendParticles(ParticleTypes.CRIT, impact.x, impact.y + 0.6, impact.z, 18, 0.5, 0.3, 0.5, 0.15);
		level.playSound(null, impact.x, impact.y, impact.z,
				SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 0.9F, 0.8F);
		releaseWithSync(player, hand);
	}

	/**
	 * Moves a held mob toward a point. The hand ignores gravity, AI and blocks.
	 * Other players are pushed with a velocity, because their own client moves them.
	 */
	private static void dragTo(LivingEntity target, Vec3 point, double maxStep) {
		if (target instanceof ServerPlayer) {
			Vec3 center = target.getBoundingBox().getCenter();
			Vec3 pull = point.subtract(center);
			double distance = pull.length();
			if (distance > maxStep) {
				pull = pull.scale(maxStep / distance);
			}
			target.setDeltaMovement(pull);
			target.hurtMarked = true;
			target.resetFallDistance();
			return;
		}
		Vec3 from = target.position();
		Vec3 delta = point.subtract(from);
		double distance = delta.length();
		if (distance > maxStep) {
			delta = delta.scale(maxStep / distance);
		}
		target.setDeltaMovement(Vec3.ZERO);
		target.setPos(from.x + delta.x, from.y + delta.y, from.z + delta.z);
		target.hurtMarked = true;
		target.resetFallDistance();
	}

	/** How far a mob can drop this tick before solid blocks stop it. */
	private static double dropDistance(ServerLevel level, LivingEntity target, double maxDrop) {
		AABB box = target.getBoundingBox();
		if (level.noCollision(target, box.move(0.0, -maxDrop, 0.0))) {
			return maxDrop;
		}
		double low = 0.0;
		double high = maxDrop;
		for (int i = 0; i < 10; i++) {
			double mid = (low + high) * 0.5;
			if (level.noCollision(target, box.move(0.0, -mid, 0.0))) {
				low = mid;
			} else {
				high = mid;
			}
		}
		return low;
	}

	/** Moves a thrown mob one step along its throw path. */
	private static void pushThrown(LivingEntity target, Vec3 velocity) {
		target.setDeltaMovement(Vec3.ZERO);
		target.move(MoverType.SELF, velocity);
		target.setDeltaMovement(Vec3.ZERO);
		target.hurtMarked = true;
		target.resetFallDistance();
	}

	/** Keeps pushing thrown mobs, so a throw works in the air and for flying mobs. */
	private static void tickLaunches() {
		if (launches.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<Integer, Launch>> iterator = launches.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<Integer, Launch> entry = iterator.next();
			Launch launch = entry.getValue();
			Entity entity = launch.level.getEntity(entry.getKey());
			if (!(entity instanceof LivingEntity living) || !living.isAlive() || living.isRemoved()
					|| !living.getUUID().equals(launch.uuid)) {
				iterator.remove();
				continue;
			}
			pushThrown(living, launch.velocity);
			if (--launch.ticksLeft <= 0) {
				iterator.remove();
			}
		}
	}

	private static Vec3 horizontalLook(ServerPlayer player) {
		Vec3 look = player.getViewVector(1.0F);
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return Vec3.ZERO;
		}
		return flat.normalize();
	}

	private static Vec3 chest(ServerPlayer player) {
		return player.getEyePosition().add(0.0, -0.35, 0.0);
	}

	private static void sync(ServerPlayer player, Hand hand) {
		int anim;
		if (hand.move == Move.NONE) {
			anim = 0;
		} else if (hand.move == Move.LIFT) {
			anim = 1;
		} else {
			anim = 2;
		}
		sync(player, hand.out, hand.grabbedId, anim);
	}

	private static void sync(ServerPlayer player, boolean out, int grabbedId, int anim) {
		if (ServerPlayNetworking.canSend(player, ProvidenceStatePayload.TYPE)) {
			ServerPlayNetworking.send(player, new ProvidenceStatePayload(out, grabbedId, anim));
		}
	}

	/** Draws the line of the hand for one player only. */
	private static void drawHand(ServerLevel level, ServerPlayer viewer, Vec3 from, Vec3 to) {
		int steps = (int) Math.max(4, from.distanceTo(to) * 5.0);
		for (int i = 0; i <= steps; i++) {
			double t = (double) i / steps;
			double x = from.x + (to.x - from.x) * t;
			double y = from.y + (to.y - from.y) * t;
			double z = from.z + (to.z - from.z) * t;
			level.sendParticles(viewer, ParticleTypes.SCULK_SOUL, true, x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}
}
