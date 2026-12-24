package com.subaru.authorities.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.subaru.authorities.SubaruAuthorities;
import com.subaru.authorities.client.ClientProvidenceState;
import com.subaru.authorities.client.ProvidenceCinematic;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Draws the 3D Invisible Providence hand for its owner only.
 *
 * The world render pass at this point uses coordinates relative to the camera:
 * the game applies the camera rotation itself. So every point here is built
 * from directions (right, up, look) without the camera world position. World
 * positions are only used for particles.
 *
 * When the hand is out but holds nothing, it floats at the lower right of the
 * user's view and follows their look. While it holds a mob, it wraps around
 * the mob and reaches back toward the user.
 */
public final class InvisibleHandRenderer {
	private static final ResourceLocation TEXTURE = SubaruAuthorities.id("textures/entity/invisible_hand.png");
	private static final ResourceLocation AURA_TEXTURE = SubaruAuthorities.id("textures/entity/providence_aura.png");
	private static final ResourceLocation FLASH_TEXTURE = SubaruAuthorities.id("textures/entity/impact_flash.png");
	/** Arm length behind the hand origin, in model pixels. */
	private static final float ARM_BACK_PX = 11.0F;
	/** Palm center in front of the hand origin, in model pixels. */
	private static final float PALM_Z_PX = 5.0F;
	/** One model pixel in blocks. */
	private static final float PIXEL = 1.0F / 16.0F;
	/** Nearest distance from the camera to the back of the hand, in blocks. */
	private static final double NEAR_MARGIN = 0.55;
	/** Hand scale while it is out and holds nothing. */
	private static final float IDLE_SCALE = 0.52F;
	/** Aura size around the chest, in blocks. */
	private static final float AURA_SIZE = 0.62F;

	private static InvisibleHandModel model;
	private static RenderType renderType;
	private static RenderType auraType;
	private static RenderType flashType;
	private static long lastParticleTick = -1L;

	private InvisibleHandRenderer() {
	}

	public static void render(WorldRenderContext context) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		ClientLevel level = mc.level;
		if (player == null || level == null || !ClientProvidenceState.out) {
			return;
		}
		PoseStack pose = context.matrixStack();
		if (pose == null) {
			return;
		}
		// Build the hand model fresh each frame. This keeps it correct after an
		// in-place mod update, where an old cached model would have old fields.
		model = new InvisibleHandModel();
		if (renderType == null) {
			renderType = RenderType.entityTranslucentEmissive(TEXTURE);
		}
		if (auraType == null) {
			auraType = RenderType.entityTranslucentEmissive(AURA_TEXTURE);
		}
		if (flashType == null) {
			flashType = RenderType.entityTranslucentEmissive(FLASH_TEXTURE);
		}

		MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
		VertexConsumer consumer = buffers.getBuffer(renderType);
		float partial = context.tickCounter().getGameTimeDeltaPartialTick(false);
		Vec3 cameraPos = context.camera().getPosition();
		Vec3 look = cameraForward(context);

		Entity grabbed = ClientProvidenceState.grabbedEntityId == -1
				? null : level.getEntity(ClientProvidenceState.grabbedEntityId);
		if (grabbed != null && grabbed.isAlive()) {
			renderGrab(context, cameraPos, look, grabbed, level, pose, consumer, partial);
		} else if (ProvidenceCinematic.isActive()) {
			renderPullOut(context, cameraPos, level, player, buffers, pose, consumer, partial);
		} else if (context.camera().isDetached()) {
			// Third-person view (F5): the hand floats next to the player's body.
			renderIdleBesideBody(context, cameraPos, level, player, pose, consumer, partial);
		} else {
			renderIdle(context, cameraPos, look, level, pose, consumer, partial);
		}
		buffers.endBatch(renderType);
		// Impact frames: full-screen flash on top of the world for a few frames.
		if (ProvidenceCinematic.isActive()) {
			renderImpactFlash(context, pose, buffers, partial);
		}
	}

	/**
	 * The pull-out cutscene hand. The camera first looks down at the chest,
	 * then pulls out to third person and shows a black glowing aura inside the
	 * chest (see {@link ProvidenceCinematic}). The hand emerges from that aura
	 * along the player's own view, then moves to its idle spot at the lower
	 * right of the view while the camera eases back.
	 */
	private static void renderPullOut(WorldRenderContext context, Vec3 cameraPos, ClientLevel level,
			LocalPlayer player, MultiBufferSource.BufferSource buffers, PoseStack pose, VertexConsumer consumer,
			float partial) {
		float t = ProvidenceCinematic.time(partial);
		float time = ClientProvidenceState.outTicks(partial) + partial;

		// Camera axes in world space. Used in the camera-relative world pass.
		Vec3 cf = cameraForward(context);
		Vec3 cr = rightFromForward(cf, context);
		Vec3 cu = cr.cross(cf).normalize();

		// Player axes: the hand comes out of the chest along the player's own view.
		Vec3 pf = playerLook(player, partial);
		Vec3 fh = new Vec3(pf.x, 0.0, pf.z);
		fh = fh.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : fh.normalize();
		Vec3 pr = fh.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 pu = pr.cross(pf).normalize();

		Vec3 chestWorld = player.getEyePosition(partial).add(0.0, -ProvidenceCinematic.CHEST_DROP, 0.0);
		Vec3 chestRel = chestWorld.subtract(cameraPos);

		// Black glowing aura inside the chest.
		float auraIn = smooth(clamp((t - ProvidenceCinematic.AURA_START)
				/ (ProvidenceCinematic.AURA_FULL - ProvidenceCinematic.AURA_START), 0.0F, 1.0F));
		float auraOut = 1.0F - smooth(clamp((t - ProvidenceCinematic.RETURN_START)
				/ (ProvidenceCinematic.THIRD_PERSON_END - ProvidenceCinematic.RETURN_START), 0.0F, 1.0F));
		float auraAlpha = auraIn * auraOut;
		float kick = ProvidenceCinematic.kickAmount(t);
		if (auraAlpha > 0.001F) {
			float pulse = smooth(clamp((t - (ProvidenceCinematic.BURST_TICK - 12.0F)) / 12.0F, 0.0F, 1.0F));
			float size = AURA_SIZE + 0.04F * (float) Math.sin(time * 0.8F) + 0.10F * pulse + 0.22F * kick;
			auraAlpha = Math.min(1.0F, auraAlpha * (1.0F + 0.6F * kick));
			VertexConsumer auraConsumer = buffers.getBuffer(auraType);
			renderAura(pose, auraConsumer, chestRel, cr, cu, size, auraAlpha, time);
			// Finish the aura first. Entity render types share one buffer, so the
			// hand consumer from render() must be taken again after this.
			buffers.endBatch(auraType);
			spawnChestAura(level, chestWorld);
		}

		// The hand stays hidden until the camera is in third person.
		if (t < ProvidenceCinematic.EMERGE_START) {
			return;
		}
		// Fresh consumer for the hand (see the note above).
		consumer = buffers.getBuffer(renderType);

		// Emerge from the aura: the wrist starts inside the chest and moves out
		// along the player's view, up to about one block in front of the chest.
		// Punch out: the hand starts fast and then slows down with a small
		// overshoot at full reach, so it reads as a hit rather than a slide.
		float x = clamp((t - ProvidenceCinematic.EMERGE_START)
				/ (ProvidenceCinematic.EMERGE_END - ProvidenceCinematic.EMERGE_START), 0.0F, 1.0F);
		float e = easeOutBack(x, 1.4F);
		float scaleW = IDLE_SCALE * (0.5F + 0.5F * Math.min(e, 1.1F));
		float tremble = (float) Math.sin(time * 2.6F) * 0.014F * (1.0F - Math.min(x * 4.0F, 1.0F));
		// Jitter from the impact kicks.
		float jitter = kick * 0.05F;
		Vec3 originW = chestRel.add(pf.scale(-0.12 + 0.95 * e))
				.add(pr.scale(tremble + (float) Math.sin(t * 6.1F) * jitter))
				.add(cu.scale(tremble * 0.6F + (float) Math.sin(t * 7.3F + 0.7F) * jitter));
		float curlW = Math.max(0.0F, 1.05F * (1.0F - e));
		float spreadW = 0.02F + 0.12F * Math.min(e, 1.0F);

		// The pull-out ends between the camera and the chest. Move the hand
		// aside to the player's right side after the snap, so it does not sit
		// in the middle of the view and the camera does not fly through it.
		float bob = (float) Math.sin(time * 0.11F) * 0.03F;
		float sway = (float) Math.sin(time * 0.085F) * 0.075F;
		Quaternionf qPull = handRotation(pr, pu, pf);
		Vec3 body = player.getEyePosition(partial).add(0.0, -0.35, 0.0);
		Vec3 parkWorld = body.add(pr.scale(0.72)).add(fh.scale(0.25)).add(0.0, 0.12 + bob, 0.0);
		Vec3 parkOrigin = parkWorld.subtract(cameraPos);
		Quaternionf qPark = new Quaternionf(qPull).mul(
				new Quaternionf().rotateY(-0.10F).rotateX(-0.10F).rotateZ(-sway));
		float s = smooth(clamp((t - 88.0F) / (112.0F - 88.0F), 0.0F, 1.0F));
		Vec3 originP = originW.lerp(parkOrigin, s);
		Quaternionf rotP = new Quaternionf(qPull).slerp(qPark, s);
		float scaleP = scaleW;
		float curlP = lerp(curlW, 0.0F, s);
		float spreadP = lerp(spreadW, 0.10F, s);

		// Idle pose. It matches renderIdle exactly when the blend is done.
		Vec3 anchorI = cf.scale(1.70F).add(cr.scale(0.95F)).add(cu.scale(-0.55F + bob));
		Quaternionf qBasis = handRotation(cr, cu, cf);
		Quaternionf qIdle = new Quaternionf(qBasis).mul(
				new Quaternionf().rotateY(-0.10F).rotateX(-0.10F).rotateZ(-sway));

		// The hand stays fixed in the world while the camera flies back to the
		// eyes. Once the camera is home, the hand glides to its idle spot.
		float h = smooth(clamp((t - ProvidenceCinematic.THIRD_PERSON_END)
				/ (ProvidenceCinematic.DURATION - ProvidenceCinematic.THIRD_PERSON_END), 0.0F, 1.0F));
		Vec3 origin = originP.lerp(anchorI, h);
		Quaternionf rot = new Quaternionf(rotP).slerp(qIdle, h);
		float scale = lerp(scaleP, IDLE_SCALE, h);
		float curl = lerp(curlP, 0.0F, h);
		float spread = lerp(spreadP, 0.10F, h);

		pose.pushPose();
		pose.translate(origin.x, origin.y, origin.z);
		pose.mulPose(rot);
		// Mirror on X and apply the model scale.
		pose.scale(-scale, scale, scale);
		model.pose(curl, time, spread);
		model.root.render(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
		pose.popPose();

		Vec3 handWorld = chestWorld.add(pf.scale(-0.12 + 0.95 * e)).lerp(parkWorld, s);
		spawnAura(level, handWorld, 0.30 + 0.25 * e);
	}

	/** Player view direction in world space, from the player's yaw and pitch. */
	private static Vec3 playerLook(LocalPlayer player, float partial) {
		double yaw = Math.toRadians(player.getViewYRot(partial));
		double pitch = Math.toRadians(player.getViewXRot(partial));
		double cosPitch = Math.cos(pitch);
		return new Vec3(-Math.sin(yaw) * cosPitch, -Math.sin(pitch), Math.cos(yaw) * cosPitch);
	}

	/**
	 * Proper rotation for the hand model axes. Model +Z points along the view,
	 * +Y up, and +X left. The pose stack mirrors X, so the model's left becomes
	 * the player's right and the result matches the idle basis (right, up, forward).
	 */
	private static Quaternionf handRotation(Vec3 right, Vec3 up, Vec3 forward) {
		Matrix4f m = new Matrix4f(
				(float) -right.x, (float) -right.y, (float) -right.z, 0.0F,
				(float) up.x, (float) up.y, (float) up.z, 0.0F,
				(float) forward.x, (float) forward.y, (float) forward.z, 0.0F,
				0.0F, 0.0F, 0.0F, 1.0F);
		return m.getNormalizedRotation(new Quaternionf());
	}

	/** Draws the black glowing chest aura as two billboards that face the camera. */
	private static void renderAura(PoseStack pose, VertexConsumer vc, Vec3 center, Vec3 right, Vec3 up,
			float size, float alpha, float time) {
		// Soft outer layer, turning slowly.
		float spin = time * 0.10F;
		Vec3 sr = right.scale((float) Math.cos(spin)).add(up.scale((float) Math.sin(spin)));
		Vec3 su = right.scale((float) -Math.sin(spin)).add(up.scale((float) Math.cos(spin)));
		drawAuraQuad(pose, vc, center, sr, su, size, alpha * 0.8F);
		// Dense dark core.
		drawAuraQuad(pose, vc, center, right, up, size * 0.72F, alpha);
		// A second layer at an angle gives the glow some depth.
		float tilt = 1.15F;
		Vec3 tr = right.scale((float) Math.cos(tilt)).add(up.scale((float) Math.sin(tilt)));
		Vec3 tu = right.scale((float) -Math.sin(tilt)).add(up.scale((float) Math.cos(tilt)));
		drawAuraQuad(pose, vc, center, tr, tu, size * 0.9F, alpha * 0.65F);
	}

	private static void drawAuraQuad(PoseStack pose, VertexConsumer vc, Vec3 center, Vec3 r, Vec3 u,
			float size, float alpha) {
		PoseStack.Pose last = pose.last();
		Vec3 rv = r.scale(size);
		Vec3 uv = u.scale(size);
		auraVertex(vc, last, center.subtract(rv).subtract(uv), 0.0F, 1.0F, alpha);
		auraVertex(vc, last, center.add(rv).subtract(uv), 1.0F, 1.0F, alpha);
		auraVertex(vc, last, center.add(rv).add(uv), 1.0F, 0.0F, alpha);
		auraVertex(vc, last, center.subtract(rv).add(uv), 0.0F, 0.0F, alpha);
	}

	private static void auraVertex(VertexConsumer vc, PoseStack.Pose last, Vec3 p, float u, float v, float alpha) {
		vc.addVertex(last, (float) p.x, (float) p.y, (float) p.z)
				.setColor(1.0F, 1.0F, 1.0F, alpha)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(LightTexture.FULL_BRIGHT)
				.setNormal(last, 0.0F, 0.0F, 1.0F);
	}

	/** Hand that floats at the lower right of the view and holds nothing. */
	private static void renderIdle(WorldRenderContext context, Vec3 cameraPos, Vec3 forward, ClientLevel level,
			PoseStack pose, VertexConsumer consumer, float partial) {
		Vec3 right = rightFromForward(forward, context);
		Vec3 up = right.cross(forward).normalize();

		float outT = ClientProvidenceState.outTicks(partial);
		float grow = clamp(outT / 7.0F, 0.0F, 1.0F);
		float ease = 1.0F - (1.0F - grow) * (1.0F - grow) * (1.0F - grow);
		float time = outT + partial;
		float bob = (float) Math.sin(time * 0.11F) * 0.03F;
		float sway = (float) Math.sin(time * 0.085F) * 0.075F;

		// Camera-relative anchor: lower right of the view, clear of the near plane.
		// The back end of the arm sits at least 1 block in front of the camera.
		Vec3 anchor = forward.scale(1.35 + 0.35 * ease)
				.add(right.scale(0.95))
				.add(up.scale(-0.55 + bob));
		float scale = IDLE_SCALE * (0.15F + 0.85F * ease);

		pose.pushPose();
		pose.mulPose(basis(right, up, forward, anchor));
		pose.mulPose(new Quaternionf().rotateY(0.10F).rotateX(-0.10F).rotateZ(sway));
		pose.scale(scale, scale, scale);
		// The hand slides forward while it appears.
		pose.translate(0.0F, 0.0F, (1.0F - ease) * 0.9F);
		model.pose(0.0F, time, 0.10F);
		model.root.render(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
		pose.popPose();

		spawnAura(level, cameraPos.add(anchor).add(forward.scale(0.35)), 0.4);
	}

	/**
	 * Idle hand in third-person view. It floats beside the player's body, on the
	 * right side, instead of sitting in front of the camera. Its position comes
	 * from the player, so it stays with the body when the camera moves.
	 */
	private static void renderIdleBesideBody(WorldRenderContext context, Vec3 cameraPos, ClientLevel level,
			LocalPlayer player, PoseStack pose, VertexConsumer consumer, float partial) {
		float outT = ClientProvidenceState.outTicks(partial);
		float grow = clamp(outT / 7.0F, 0.0F, 1.0F);
		float ease = 1.0F - (1.0F - grow) * (1.0F - grow) * (1.0F - grow);
		float time = outT + partial;
		float bob = (float) Math.sin(time * 0.11F) * 0.03F;
		float sway = (float) Math.sin(time * 0.085F) * 0.075F;

		// Player axes: the hand faces the way the player looks.
		Vec3 pf = playerLook(player, partial);
		Vec3 fh = new Vec3(pf.x, 0.0, pf.z);
		fh = fh.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : fh.normalize();
		Vec3 pr = fh.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 pu = pr.cross(pf).normalize();

		// Beside the chest, on the right side, a little forward.
		Vec3 body = player.getEyePosition(partial).add(0.0, -0.35, 0.0);
		Vec3 handWorld = body.add(pr.scale(0.72))
				.add(fh.scale(0.25))
				.add(0.0, 0.12 + bob, 0.0);
		Vec3 origin = handWorld.subtract(cameraPos);
		float scale = IDLE_SCALE * (0.15F + 0.85F * ease);

		Quaternionf rot = handRotation(pr, pu, pf);
		rot.mul(new Quaternionf().rotateY(-0.10F).rotateX(-0.10F).rotateZ(-sway));
		pose.pushPose();
		pose.translate(origin.x, origin.y, origin.z);
		pose.mulPose(rot);
		// Mirror on X and apply the model scale, like in renderPullOut.
		pose.scale(-scale, scale, scale);
		model.pose(0.0F, time, 0.10F);
		model.root.render(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
		pose.popPose();

		spawnAura(level, handWorld.add(pf.scale(0.35)), 0.4);
	}

	/** Draws the impact frame flash as a full-screen quad in front of the camera. */
	private static void renderImpactFlash(WorldRenderContext context, PoseStack pose,
			MultiBufferSource.BufferSource buffers, float partial) {
		float t = ProvidenceCinematic.time(partial);
		float alpha = clamp(ProvidenceCinematic.flashAlpha(t), 0.0F, 1.0F);
		if (alpha <= 0.001F) {
			return;
		}
		Vec3 cf = cameraForward(context);
		Vec3 cr = rightFromForward(cf, context);
		Vec3 cu = cr.cross(cf).normalize();
		// Frame color: white, then near black, then violet white.
		float r = 1.0F;
		float g = 1.0F;
		float b = 1.0F;
		if (ProvidenceCinematic.flashBlack(t)) {
			r = 0.02F;
			g = 0.0F;
			b = 0.04F;
		} else if (alpha < 0.8F) {
			r = 0.78F;
			g = 0.66F;
			b = 1.0F;
		}
		VertexConsumer vc = buffers.getBuffer(flashType);
		PoseStack.Pose last = pose.last();
		Vec3 center = cf.scale(0.06);
		Vec3 rv = cr.scale(0.25);
		Vec3 uv = cu.scale(0.25);
		flashVertex(vc, last, center.subtract(rv).subtract(uv), 0.0F, 1.0F, r, g, b, alpha);
		flashVertex(vc, last, center.add(rv).subtract(uv), 1.0F, 1.0F, r, g, b, alpha);
		flashVertex(vc, last, center.add(rv).add(uv), 1.0F, 0.0F, r, g, b, alpha);
		flashVertex(vc, last, center.subtract(rv).add(uv), 0.0F, 0.0F, r, g, b, alpha);
		buffers.endBatch(flashType);
	}

	private static void flashVertex(VertexConsumer vc, PoseStack.Pose last, Vec3 p, float u, float v,
			float r, float g, float b, float alpha) {
		vc.addVertex(last, (float) p.x, (float) p.y, (float) p.z)
				.setColor(r, g, b, alpha)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(LightTexture.FULL_BRIGHT)
				.setNormal(last, 0.0F, 0.0F, 1.0F);
	}

	private static float easeOutBack(float x, float c1) {
		float v = clamp(x, 0.0F, 1.0F);
		float c3 = c1 + 1.0F;
		float inv = v - 1.0F;
		return 1.0F + c3 * inv * inv * inv + c1 * inv * inv;
	}

	/** Hand wrapped around a latched mob. */
	private static void renderGrab(WorldRenderContext context, Vec3 cameraPos, Vec3 look, Entity target,
			ClientLevel level, PoseStack pose, VertexConsumer consumer, float partial) {
		AABB box = target.getBoundingBox();
		Vec3 center = box.getCenter();
		// Camera-relative position of the mob.
		Vec3 rel = center.subtract(cameraPos);
		Vec3 forward = rel.lengthSqr() < 1.0E-4 ? look : rel.normalize();
		Vec3 right = rightFromForward(forward, context);
		Vec3 up = right.cross(forward).normalize();

		float width = (float) Math.max(box.getXsize(), box.getZsize());
		float targetScale = clamp(width * 1.35F + 0.25F, 0.9F, 3.2F);
		float appear = clamp(ClientProvidenceState.grabTicks(partial) / 5.0F, 0.0F, 1.0F);
		float ease = 1.0F - (1.0F - appear) * (1.0F - appear);
		float scale = targetScale * (0.35F + 0.65F * ease);

		int anim = ClientProvidenceState.anim;
		float time = ClientProvidenceState.outTicks(partial) + partial;
		float tremble = 0.0F;
		float curl = 1.05F;
		if (anim == 1) {
			// Wind-up: the hand shakes while it lifts the mob.
			scale *= 1.05F;
			tremble = (float) Math.sin(time * 1.7F) * 0.035F;
		} else if (anim == 2) {
			// Slam: the hand closes tight and shakes hard.
			scale *= 1.12F;
			tremble = (float) Math.sin(time * 3.1F) * 0.06F;
			curl = 1.3F;
		}

		// Put the palm on the mob center, so the wrist points back at the user.
		float palmZ = PALM_Z_PX * PIXEL * scale;
		float armBack = ARM_BACK_PX * PIXEL * scale;
		Vec3 anchor = rel.subtract(forward.scale(palmZ))
				.add(right.scale(tremble))
				.add(up.scale(tremble * 0.5F - 0.06));

		// Keep the back of the arm away from the camera, so a mob held close
		// to the user's face cannot fill the screen.
		double along = anchor.dot(forward);
		double minAlong = armBack + NEAR_MARGIN;
		if (along < minAlong) {
			anchor = anchor.add(forward.scale(minAlong - along));
		}

		pose.pushPose();
		pose.mulPose(basis(right, up, forward, anchor));
		pose.scale(scale, scale, scale);
		model.pose(curl, time, 0.02F);
		model.root.render(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
		pose.popPose();

		spawnAura(level, center, 0.55);
	}

	/** View direction of the active camera. */
	private static Vec3 cameraForward(WorldRenderContext context) {
		Vector3f look = context.camera().getLookVector();
		Vec3 forward = new Vec3(look.x(), look.y(), look.z());
		return forward.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : forward.normalize();
	}

	/** Right vector for a view direction. Falls back to the camera when looking straight up or down. */
	private static Vec3 rightFromForward(Vec3 forward, WorldRenderContext context) {
		Vec3 cross = forward.cross(new Vec3(0.0, 1.0, 0.0));
		if (cross.lengthSqr() < 1.0E-4) {
			Vector3f left = context.camera().getLeftVector();
			Vec3 cameraLeft = new Vec3(left.x(), left.y(), left.z());
			if (cameraLeft.lengthSqr() < 1.0E-4) {
				return new Vec3(1.0, 0.0, 0.0);
			}
			return cameraLeft.scale(-1.0).normalize();
		}
		return cross.normalize();
	}

	/**
	 * Matrix that maps model axes (X right, Y up, Z forward) into camera-relative
	 * space. JOML takes the values in column-major order, so each group of four
	 * values is one column: the local X, Y and Z axes, then the origin.
	 */
	private static Matrix4f basis(Vec3 right, Vec3 up, Vec3 forward, Vec3 origin) {
		return new Matrix4f(
				(float) right.x, (float) right.y, (float) right.z, 0.0F,
				(float) up.x, (float) up.y, (float) up.z, 0.0F,
				(float) forward.x, (float) forward.y, (float) forward.z, 0.0F,
				(float) origin.x, (float) origin.y, (float) origin.z, 1.0F);
	}

	/** Dark smoke around the hand. Only the owner renders the hand, so only they see it. */
	private static void spawnAura(ClientLevel level, Vec3 center, double spread) {
		long now = level.getGameTime();
		if ((now & 1L) != 0L || now == lastParticleTick) {
			return;
		}
		lastParticleTick = now;
		double dx = (Math.random() - 0.5) * spread;
		double dy = (Math.random() - 0.5) * spread * 0.7;
		double dz = (Math.random() - 0.5) * spread;
		level.addParticle(ParticleTypes.SCULK_SOUL, center.x + dx, center.y + dy, center.z + dz, 0.0, 0.015, 0.0);
		if (Math.random() < 0.6) {
			level.addParticle(ParticleTypes.SMOKE, center.x - dx, center.y - dy, center.z - dz, 0.0, 0.02, 0.0);
		}
	}

	/** Dark particles that swirl in the chest aura. */
	private static void spawnChestAura(ClientLevel level, Vec3 center) {
		long now = level.getGameTime();
		if ((now & 1L) != 0L || now == lastParticleTick) {
			return;
		}
		lastParticleTick = now;
		for (int i = 0; i < 2; i++) {
			double dx = (Math.random() - 0.5) * 0.30;
			double dy = (Math.random() - 0.5) * 0.34;
			double dz = (Math.random() - 0.5) * 0.30;
			level.addParticle(ParticleTypes.SQUID_INK, center.x + dx, center.y + dy, center.z + dz, 0.0, 0.01, 0.0);
			level.addParticle(ParticleTypes.SCULK_SOUL, center.x + dx, center.y + dy, center.z + dz, 0.0, 0.02, 0.0);
		}
		if (Math.random() < 0.5) {
			level.addParticle(ParticleTypes.SMOKE, center.x, center.y + 0.1, center.z, 0.0, 0.02, 0.0);
		}
	}

	private static float clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}

	private static float smooth(float value) {
		return value * value * (3.0F - 2.0F * value);
	}

	private static float easeInOut(float value) {
		return value < 0.5F ? 2.0F * value * value : 1.0F - 2.0F * (1.0F - value) * (1.0F - value);
	}

	private static float lerp(float a, float b, float k) {
		return a + (b - a) * k;
	}
}
