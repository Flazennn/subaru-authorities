package com.subaru.authorities.network;

import com.subaru.authorities.SubaruAuthorities;
import com.subaru.authorities.power.ProvidenceAction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sent by the client when the player presses one of the hand keys.
 */
public record ProvidenceActionPayload(ProvidenceAction action) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<ProvidenceActionPayload> TYPE =
			new CustomPacketPayload.Type<>(SubaruAuthorities.id("providence_action"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ProvidenceActionPayload> CODEC = StreamCodec.of(
			(buf, payload) -> buf.writeByte(payload.action().ordinal()),
			buf -> new ProvidenceActionPayload(ProvidenceAction.fromOrdinal(buf.readUnsignedByte())));

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
