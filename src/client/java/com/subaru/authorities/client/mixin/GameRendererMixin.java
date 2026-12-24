package com.subaru.authorities.client.mixin;

import com.subaru.authorities.client.ProvidenceCinematic;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Changes the FOV and hides the first-person hand during the pull-out cutscene. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
	private void subaru$providenceFov(Camera camera, float partialTick, boolean useFovSetting,
			CallbackInfoReturnable<Double> cir) {
		if (!useFovSetting) {
			return;
		}
		double multiplier = ProvidenceCinematic.fovMultiplier(partialTick);
		if (multiplier != 1.0) {
			cir.setReturnValue(cir.getReturnValueD() * multiplier);
		}
	}

	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void subaru$hideHandDuringCutscene(Camera camera, float partialTick, Matrix4f projection,
			CallbackInfo ci) {
		if (ProvidenceCinematic.isActive()) {
			ci.cancel();
		}
	}
}
