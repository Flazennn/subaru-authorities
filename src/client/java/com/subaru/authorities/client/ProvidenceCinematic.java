package com.subaru.authorities.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Client-side pull-out cutscene for Invisible Providence. It lasts 8 seconds
 * (160 ticks) and only the owner sees it.
 *
 * Timeline:
 * 1. The camera tilts down toward the player's chest (0-16 ticks).
 * 2. The camera pulls out of the player's eyes into third person, fast at
 *    first and then slowing down (16-52 ticks). A black glowing aura appears
 *    inside the chest (28-62 ticks).
 * 3. The aura strains, the camera shakes and the FOV narrows (52-72 ticks).
 * 4. Burst (72 ticks): the hand punches out of the chest with a fast start
 *    and a soft stop. Impact frames (white/black flashes), camera kick and
 *    particles play at the burst (72), at full reach (85) and at rest (112).
 *    The hand emerges along the player's own view (72-94 ticks). Then it
 *    moves to the player's right side (88-112 ticks).
 * 5. The camera eases back to the normal first-person view (132-148 ticks)
 *    while the hand stays fixed in the world. Then the hand glides to its
 *    idle spot (148-160 ticks).
 */
public final class ProvidenceCinematic {
	/** Length of the cutscene in client ticks (8 seconds). */
	public static final int DURATION = 160;
	/** Tick when the hand bursts out and the first impact plays. */
	public static final int BURST_TICK = 72;
	/** Tick when the hand reaches full reach and snaps back a little. */
	public static final int SNAP_TICK = 85;
	/** Tick when the hand settles at rest. */
	public static final int SETTLE_TICK = 112;

	/** Phase limits in ticks. */
	public static final float LOOK_END = 16.0F;
	public static final float PULL_END = 52.0F;
	public static final float AURA_START = 28.0F;
	public static final float AURA_FULL = 62.0F;
	public static final float EMERGE_START = 72.0F;
	public static final float EMERGE_END = 94.0F;
	public static final float RETURN_START = 132.0F;
	/** Tick when the camera is back at the player's eyes. */
	public static final float THIRD_PERSON_END = 148.0F;

	/** Camera tilt down toward the chest, in radians (about 57 degrees). */
	private static final float PITCH_DOWN = 1.00F;
	/** Small push-in while looking down, in blocks. */
	private static final float PUSH_MAX = 0.08F;
	/** Third-person camera offsets from the chest, in blocks. */
	private static final double FORWARD_DIST = 2.60;
	private static final double SIDE_DIST = 1.00;
	private static final double UP_DIST = 0.30;
	/** Chest center is this far below the eyes, in blocks. */
	public static final double CHEST_DROP = 0.32;
	/** Shake size in third person, in radians. */
	private static final float SHAKE_MAX = 0.014F;
	/** Extra camera kick at each impact, in radians. */
	private static final float KICK_SHAKE = 0.045F;
	/** FOV multipliers. */
	private static final float FOV_LOOK = 0.955F;
	private static final float FOV_STRAIN = 0.94F;
	private static final float FOV_BURST = 1.045F;

	/** Impact frames: tick, power, and flash alpha for frames 1 to 3. */
	private static final int[] IMPACT_TICKS = {BURST_TICK, SNAP_TICK, SETTLE_TICK};
	private static final float[] IMPACT_POWER = {1.0F, 0.62F, 0.40F};
	private static final float[] FLASH_ALPHA = {1.0F, 0.88F, 0.45F};
	/** Frames an impact flash stays on screen. */
	private static final int FLASH_FRAMES = 3;
	/** Ticks a camera kick lasts. */
	private static final float KICK_TICKS = 8.0F;

	private static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);

	private static boolean active;
	private static int ticks;
	private static int prevTicks;
	private static boolean auraSoundPlayed;
	private static boolean burstPlayed;
	private static boolean snapPlayed;
	private static boolean settlePlayed;

	/** Camera pose for one frame. Vectors are built from the rotation. */
	public record CameraPose(Vec3 position, Quaternionf rotation, Vector3f forward, Vector3f up, Vector3f left) {
	}

	private ProvidenceCinematic() {
	}

	/** Starts the cutscene. Called when the hand comes out. */
	public static void start() {
		active = true;
		ticks = 0;
		prevTicks = 0;
		auraSoundPlayed = false;
		burstPlayed = false;
		snapPlayed = false;
		settlePlayed = false;
	}

	/** Stops the cutscene at once, for example when the hand goes back in. */
	public static void stop() {
		active = false;
		ticks = 0;
		prevTicks = 0;
		auraSoundPlayed = false;
		burstPlayed = false;
		snapPlayed = false;
		settlePlayed = false;
	}

	public static boolean isActive() {
		return active;
	}

	/** True while the camera is pulled out of the eyes to a third-person view. */
	public static boolean isThirdPerson(float partialTick) {
		if (!active) {
			return false;
		}
		float t = time(partialTick);
		return t > LOOK_END && t < THIRD_PERSON_END;
	}

	/** Advances the cutscene by one client tick. */
	public static void tick(Minecraft mc) {
		if (!active) {
			return;
		}
		prevTicks = ticks;
		ticks++;
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || !ClientProvidenceState.out) {
			stop();
			return;
		}
		Vec3 eye = player.getEyePosition(1.0F);
		Vec3 chest = eye.add(0.0, -CHEST_DROP, 0.0);
		Vec3 look = playerLook(player, 1.0F);
		Vec3 front = chest.add(look.scale(1.0));
		if (!auraSoundPlayed && ticks >= AURA_START) {
			auraSoundPlayed = true;
			mc.level.playLocalSound(chest.x, chest.y, chest.z, SoundEvents.EVOKER_PREPARE_ATTACK,
					SoundSource.PLAYERS, 0.55F, 0.8F, false);
		}
		if (!burstPlayed && ticks >= BURST_TICK) {
			burstPlayed = true;
			mc.level.playLocalSound(front.x, front.y, front.z, SoundEvents.EVOKER_CAST_SPELL,
					SoundSource.PLAYERS, 0.95F, 0.7F, false);
			mc.level.playLocalSound(front.x, front.y, front.z, SoundEvents.GENERIC_EXPLODE.value(),
					SoundSource.PLAYERS, 0.35F, 1.7F, false);
			spawnImpactBurst(mc, front, look, 30, 1.0F);
		}
		if (!snapPlayed && ticks >= SNAP_TICK) {
			snapPlayed = true;
			mc.level.playLocalSound(front.x, front.y, front.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK,
					SoundSource.PLAYERS, 0.8F, 0.85F, false);
			spawnImpactBurst(mc, front, look, 16, 0.65F);
		}
		if (!settlePlayed && ticks >= SETTLE_TICK) {
			settlePlayed = true;
			mc.level.playLocalSound(front.x, front.y, front.z, SoundEvents.ILLUSIONER_CAST_SPELL,
					SoundSource.PLAYERS, 0.45F, 1.3F, false);
			spawnImpactBurst(mc, front, look, 10, 0.45F);
		}
		if (ticks >= DURATION) {
			active = false;
			ticks = DURATION;
			prevTicks = DURATION;
		}
	}

	/** Dark and bright particles that fly out in a ring at an impact. */
	private static void spawnImpactBurst(Minecraft mc, Vec3 center, Vec3 look, int count, float power) {
		Vec3 f = look.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : look.normalize();
		Vec3 r = f.cross(UP);
		if (r.lengthSqr() < 1.0E-6) {
			r = new Vec3(1.0, 0.0, 0.0);
		}
		r = r.normalize();
		Vec3 u = r.cross(f).normalize();
		// Bright core flash.
		mc.level.addParticle(ParticleTypes.FLASH, center.x, center.y, center.z, 0.0, 0.0, 0.0);
		for (int i = 0; i < count; i++) {
			double a = Math.PI * 2.0 * i / count;
			Vec3 dir = r.scale(Math.cos(a)).add(u.scale(Math.sin(a)));
			double speed = (0.22 + 0.28 * power) * (0.7 + Math.random() * 0.5);
			double jitter = (Math.random() - 0.5) * 0.18;
			double x = center.x + dir.x * 0.25 * power + f.x * jitter;
			double y = center.y + dir.y * 0.25 * power + f.y * jitter;
			double z = center.z + dir.z * 0.25 * power + f.z * jitter;
			mc.level.addParticle(ParticleTypes.SCULK_SOUL, x, y, z, dir.x * speed, dir.y * speed, dir.z * speed);
			if ((i & 1) == 0) {
				mc.level.addParticle(ParticleTypes.SQUID_INK, x, y, z, dir.x * speed, dir.y * speed, dir.z * speed);
			} else {
				mc.level.addParticle(ParticleTypes.END_ROD, x, y, z, dir.x * speed * 0.8, dir.y * speed * 0.8,
						dir.z * speed * 0.8);
			}
		}
	}

	/** Interpolated cutscene time in ticks. */
	public static float time(float partialTick) {
		float t = prevTicks + (ticks - prevTicks) * partialTick;
		return clamp(t, 0.0F, DURATION);
	}

	/**
	 * FOV multiplier for the current frame. The game multiplies its normal FOV
	 * by this value. It is 1.0 when no cutscene is active.
	 */
	public static double fovMultiplier(float partialTick) {
		if (!active) {
			return 1.0;
		}
		float t = time(partialTick);
		if (t <= 0.0F || t >= DURATION) {
			return 1.0;
		}
		return fovAt(t);
	}

	/** FOV multiplier for a given cutscene time. It is 1.0 at the ends. */
	private static float fovAt(float t) {
		float base;
		if (t <= LOOK_END) {
			base = lerp(1.0F, FOV_LOOK, smooth(t / LOOK_END));
		} else if (t <= PULL_END) {
			base = lerp(FOV_LOOK, FOV_STRAIN, smooth((t - LOOK_END) / (PULL_END - LOOK_END)));
		} else if (t <= BURST_TICK) {
			base = lerp(FOV_STRAIN, FOV_BURST, smooth((t - PULL_END) / (BURST_TICK - PULL_END)));
		} else if (t <= EMERGE_END) {
			base = lerp(FOV_BURST, 1.0F, smooth((t - BURST_TICK) / (EMERGE_END - BURST_TICK)));
		} else {
			base = 1.0F;
		}
		// Short FOV punch at each impact.
		return base + 0.12F * kickAmount(t);
	}

	/**
	 * White or dark flash strength for the impact frames at this cutscene time.
	 * Zero when no impact flash is on screen.
	 */
	public static float flashAlpha(float t) {
		int frame = (int) Math.floor(t);
		for (int i = 0; i < IMPACT_TICKS.length; i++) {
			int f = frame - IMPACT_TICKS[i];
			if (f >= 0 && f < FLASH_FRAMES) {
				return IMPACT_POWER[i] * FLASH_ALPHA[f];
			}
		}
		return 0.0F;
	}

	/** True when the current impact frame is the dark (inverted) frame. */
	public static boolean flashBlack(float t) {
		int frame = (int) Math.floor(t);
		for (int i = 0; i < IMPACT_TICKS.length; i++) {
			int f = frame - IMPACT_TICKS[i];
			if (f >= 0 && f < FLASH_FRAMES) {
				return (f & 1) == 1;
			}
		}
		return false;
	}

	/** Impact strength at this time: 0 at rest, 1 right at the main burst, then it fades. */
	public static float kickAmount(float t) {
		float sum = 0.0F;
		for (int i = 0; i < IMPACT_TICKS.length; i++) {
			float dt = t - IMPACT_TICKS[i];
			if (dt >= 0.0F && dt < KICK_TICKS) {
				float k = 1.0F - dt / KICK_TICKS;
				sum += IMPACT_POWER[i] * k * k;
			}
		}
		return sum;
	}

	/**
	 * Camera pose for the cutscene. Returns null when the cutscene must not
	 * touch the camera this frame.
	 */
	public static CameraPose cameraPose(Vec3 realPos, Quaternionf realRot, Entity entity, float partialTick) {
		if (!active || entity == null) {
			return null;
		}
		float t = time(partialTick);
		if (t <= 0.0F || t >= DURATION) {
			return null;
		}

		// Phase 1: look down at the chest from the normal first-person view.
		Quaternionf lookDown = new Quaternionf(realRot)
				.mul(new Quaternionf().rotationX(-PITCH_DOWN * smooth(t / LOOK_END)));
		Vec3 normalLook = rotate(realRot, 0.0F, 0.0F, -1.0F);
		Vec3 fpPos = realPos.add(normalLook.scale(PUSH_MAX * smooth(t / LOOK_END)));
		if (t <= LOOK_END) {
			return pose(fpPos, lookDown);
		}

		// Third-person view: in front of the player, slightly to the side,
		// looking back at the chest. Built from the player's own view.
		Vec3 eye = entity.getEyePosition(partialTick);
		Vec3 pf = playerLook(entity, partialTick);
		Vec3 fh = new Vec3(pf.x, 0.0, pf.z);
		fh = fh.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : fh.normalize();
		Vec3 pr = fh.cross(UP).normalize();
		Vec3 chest = eye.add(0.0, -CHEST_DROP, 0.0);
		Vec3 tpPos = chest.add(fh.scale(FORWARD_DIST)).add(pr.scale(SIDE_DIST)).add(0.0, UP_DIST, 0.0);
		Quaternionf qTp = lookAt(tpPos, chest.add(0.0, 0.02, 0.0));

		// Small shake while the hand strains in the chest, plus a sharp kick at impacts.
		float shake = strainAmount(t) * SHAKE_MAX;
		float kick = kickAmount(t) * KICK_SHAKE;
		if (shake > 0.0F || kick > 0.0F) {
			qTp.mul(new Quaternionf()
					.rotationZ((float) Math.sin(t * 2.3F) * 0.6F * shake + (float) Math.sin(t * 5.3F) * kick)
					.rotateX((float) Math.sin(t * 3.1F + 1.0F) * shake + (float) Math.sin(t * 6.7F + 1.3F) * kick)
					.rotateY((float) Math.sin(t * 2.7F + 2.0F) * 0.5F * shake
							+ (float) Math.sin(t * 4.9F + 2.1F) * 0.6F * kick));
		}

		// Phase 2: pull out of the eyes into third person, fast at first.
		if (t < PULL_END) {
			float w = easeOutCubic((t - LOOK_END) / (PULL_END - LOOK_END));
			Vec3 pos = fpPos.lerp(tpPos, w);
			Quaternionf rot = new Quaternionf(lookDown).slerp(qTp, w);
			return pose(pos, rot);
		}
		// Phase 3: hold the third-person view while the hand comes out.
		if (t <= RETURN_START) {
			return pose(tpPos, qTp);
		}
		// Phase 4: ease back to the normal first-person view.
		if (t >= THIRD_PERSON_END) {
			return null;
		}
		float r = easeInOut((t - RETURN_START) / (THIRD_PERSON_END - RETURN_START));
		Vec3 pos = tpPos.lerp(realPos, r);
		Quaternionf rot = new Quaternionf(qTp).slerp(realRot, r);
		return pose(pos, rot);
	}

	/** 0 before the strain, 1 at the burst, back to 0 after the hand is out. */
	private static float strainAmount(float t) {
		if (t <= AURA_START || t >= EMERGE_START + 12.0F) {
			return 0.0F;
		}
		if (t < BURST_TICK) {
			return smooth((t - AURA_START) / (BURST_TICK - AURA_START));
		}
		return 1.0F - smooth((t - BURST_TICK) / 12.0F);
	}

	private static CameraPose pose(Vec3 position, Quaternionf rotation) {
		Vector3f forward = rotation.transform(new Vector3f(0.0F, 0.0F, -1.0F));
		Vector3f up = rotation.transform(new Vector3f(0.0F, 1.0F, 0.0F));
		Vector3f left = rotation.transform(new Vector3f(-1.0F, 0.0F, 0.0F));
		return new CameraPose(position, rotation, forward, up, left);
	}

	private static Vec3 rotate(Quaternionf q, float x, float y, float z) {
		Vector3f v = q.transform(new Vector3f(x, y, z));
		return new Vec3(v.x(), v.y(), v.z());
	}

	/** View direction of an entity, in world space. */
	private static Vec3 playerLook(Entity entity, float partialTick) {
		double yaw = Math.toRadians(entity.getViewYRot(partialTick));
		double pitch = Math.toRadians(entity.getViewXRot(partialTick));
		double cosPitch = Math.cos(pitch);
		return new Vec3(-Math.sin(yaw) * cosPitch, -Math.sin(pitch), Math.cos(yaw) * cosPitch);
	}

	/** Rotation that looks from one point to another. */
	private static Quaternionf lookAt(Vec3 from, Vec3 target) {
		Vec3 d = target.subtract(from).normalize();
		Vec3 right = d.cross(UP);
		if (right.lengthSqr() < 1.0E-6) {
			right = new Vec3(1.0, 0.0, 0.0);
		}
		right = right.normalize();
		Vec3 up = right.cross(d).normalize();
		// Columns: right, up, -look. The camera view maps (0,0,-1) to the look direction.
		Matrix4f m = new Matrix4f(
				(float) right.x, (float) right.y, (float) right.z, 0.0F,
				(float) up.x, (float) up.y, (float) up.z, 0.0F,
				(float) -d.x, (float) -d.y, (float) -d.z, 0.0F,
				0.0F, 0.0F, 0.0F, 1.0F);
		return m.getNormalizedRotation(new Quaternionf());
	}

	private static float smooth(float x) {
		float v = clamp01(x);
		return v * v * (3.0F - 2.0F * v);
	}

	private static float easeInOut(float x) {
		float v = clamp01(x);
		return v < 0.5F ? 2.0F * v * v : 1.0F - 2.0F * (1.0F - v) * (1.0F - v);
	}

	private static float easeOutCubic(float x) {
		float v = clamp01(x);
		float inv = 1.0F - v;
		return 1.0F - inv * inv * inv;
	}

	private static float clamp01(float x) {
		return Math.max(0.0F, Math.min(1.0F, x));
	}

	private static float clamp(float v, float min, float max) {
		return Math.max(min, Math.min(max, v));
	}

	private static float lerp(float a, float b, float k) {
		return a + (b - a) * k;
	}
}
