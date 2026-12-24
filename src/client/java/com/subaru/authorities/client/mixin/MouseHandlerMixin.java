package com.subaru.authorities.client.mixin;

import com.subaru.authorities.client.ProvidenceCinematic;
import net.minecraft.client.MouseHandler;
import net.minecraft.util.SmoothDouble;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Locks the mouse look while the pull-out cutscene runs. */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	@Shadow
	private double accumulatedDX;

	@Shadow
	private double accumulatedDY;

	@Shadow
	@Final
	private SmoothDouble smoothTurnX;

	@Shadow
	@Final
	private SmoothDouble smoothTurnY;

	@Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
	private void subaru$lockCameraDuringCutscene(double deltaTime, CallbackInfo ci) {
		if (!ProvidenceCinematic.isActive()) {
			return;
		}
		// Drop the mouse movement, so the view does not jump after the cutscene.
		this.accumulatedDX = 0.0;
		this.accumulatedDY = 0.0;
		this.smoothTurnX.reset();
		this.smoothTurnY.reset();
		ci.cancel();
	}
}
