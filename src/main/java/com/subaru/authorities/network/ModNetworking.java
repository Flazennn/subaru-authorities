package com.subaru.authorities.network;

import com.subaru.authorities.power.InvisibleProvidence;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

public final class ModNetworking {
	private ModNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.playC2S().register(ProvidenceActionPayload.TYPE, ProvidenceActionPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(ProvidenceStatePayload.TYPE, ProvidenceStatePayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(ProvidenceActionPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			// Run on the server thread, never on the network thread.
			context.server().execute(() -> InvisibleProvidence.action(player, payload.action()));
		});
	}
}
