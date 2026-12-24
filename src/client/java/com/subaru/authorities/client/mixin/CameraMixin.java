package com.subaru.authorities.client.mixin;

import com.subaru.authorities.client.ProvidenceCinematic;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Moves the camera for the Invisible Providence pull-out cutscene.
 * Runs after the normal camera setup, so the player's own look stays the same.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {
	@Shadow
	private Vec3 position;

	@Shadow
	@Final
	@Mutable
	private Quaternionf rotation;

	@Shadow
	@Final
	@Mutable
	private Vector3f forwards;

	@Shadow
	@Final
	@Mutable
	private Vector3f up;

	@Shadow
	@Final
	@Mutable
	private Vector3f left;

	@Shadow
	private boolean detached;

	@Inject(method = "setup", at = @At("RETURN"))
	private void subaru$providenceCamera(BlockGetter level, Entity entity, boolean detached, boolean thirdPerson,
			float partialTick, CallbackInfo ci) {
		ProvidenceCinematic.CameraPose pose = ProvidenceCinematic.cameraPose(this.position, this.rotation, entity,
				partialTick);
		if (pose == null) {
			return;
		}
		this.position = pose.position();
		this.rotation.set(pose.rotation());
		this.forwards.set(pose.forward());
		this.up.set(pose.up());
		this.left.set(pose.left());
		// Mark the camera as detached while it is in third person, so the game
		// renders the player model (the chest and the aura) for the owner.
		this.detached = ProvidenceCinematic.isThirdPerson(partialTick);
	}
}
