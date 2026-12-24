package com.subaru.authorities.client;

import com.subaru.authorities.client.render.InvisibleHandRenderer;
import com.subaru.authorities.network.ProvidenceActionPayload;
import com.subaru.authorities.network.ProvidenceStatePayload;
import com.subaru.authorities.power.ProvidenceAction;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import org.lwjgl.glfw.GLFW;

public class SubaruAuthoritiesClient implements ClientModInitializer {
	public static KeyMapping invisibleProvidenceKey;
	public static KeyMapping grabKey;
	public static KeyMapping smashKey;
	public static KeyMapping throwKey;
	private static LocalPlayer lastPlayer;
	private static boolean handHidden;

	@Override
	public void onInitializeClient() {
		invisibleProvidenceKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.subaru_authorities.invisible_providence",
				GLFW.GLFW_KEY_V,
				"key.categories.subaru_authorities"));
		grabKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.subaru_authorities.grab",
				GLFW.GLFW_KEY_G,
				"key.categories.subaru_authorities"));
		smashKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.subaru_authorities.smash",
				GLFW.GLFW_KEY_C,
				"key.categories.subaru_authorities"));
		throwKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.subaru_authorities.throw",
				GLFW.GLFW_KEY_B,
				"key.categories.subaru_authorities"));

		ClientPlayNetworking.registerGlobalReceiver(ProvidenceStatePayload.TYPE, (payload, context) ->
				context.client().execute(() -> {
					boolean wasOut = ClientProvidenceState.out;
					ClientProvidenceState.accept(payload);
					if (!wasOut && ClientProvidenceState.out) {
						ProvidenceCinematic.start();
					} else if (!ClientProvidenceState.out) {
						ProvidenceCinematic.stop();
					}
				}));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			// A new player object means a new world or server. Drop the old hand state.
			if (client.player != lastPlayer) {
				lastPlayer = client.player;
				ClientProvidenceState.reset();
				ProvidenceCinematic.stop();
			}
			if (client.player != null) {
				while (invisibleProvidenceKey.consumeClick()) {
					// The hand cannot go back in during the pull-out cutscene.
					if (!ProvidenceCinematic.isActive()) {
						ClientPlayNetworking.send(new ProvidenceActionPayload(ProvidenceAction.TOGGLE));
					}
				}
				while (grabKey.consumeClick()) {
					ClientPlayNetworking.send(new ProvidenceActionPayload(ProvidenceAction.GRAB));
				}
				while (smashKey.consumeClick()) {
					ClientPlayNetworking.send(new ProvidenceActionPayload(ProvidenceAction.SMASH));
				}
				while (throwKey.consumeClick()) {
					ClientPlayNetworking.send(new ProvidenceActionPayload(ProvidenceAction.THROW));
				}
			}
			ClientProvidenceState.tick();
			ProvidenceCinematic.tick(client);
			// Hide the normal first-person hand while the cutscene runs.
			boolean hide = ProvidenceCinematic.isActive();
			if (hide != handHidden) {
				handHidden = hide;
				client.gameRenderer.setRenderHand(!hide);
			}
		});

		WorldRenderEvents.AFTER_TRANSLUCENT.register(InvisibleHandRenderer::render);
	}
}
