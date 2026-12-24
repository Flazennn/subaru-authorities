package com.subaru.authorities.network;

import com.subaru.authorities.SubaruAuthorities;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Sent by the server to the hand owner. It drives the 3D hand model and its animation.
 *
 * @param out            true while the hand is out of the chest
 * @param grabbedEntityId id of the latched entity, or -1
 * @param anim           0 = idle, 1 = lifting a smash, 2 = slamming down
 */
public record ProvidenceStatePayload(boolean out, int grabbedEntityId, int anim) implements CustomPacketPayload {
	public static final CustomPacketPayload.Type<ProvidenceStatePayload> TYPE =
			new CustomPacketPayload.Type<>(SubaruAuthorities.id("providence_state"));

	public static final StreamCodec<RegistryFriendlyByteBuf, ProvidenceStatePayload> CODEC = StreamCodec.of(
			(buf, payload) -> {
				buf.writeBoolean(payload.out());
				buf.writeVarInt(payload.grabbedEntityId());
				buf.writeByte(payload.anim());
			},
			buf -> new ProvidenceStatePayload(buf.readBoolean(), buf.readVarInt(), buf.readUnsignedByte()));

	@Override
	public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
