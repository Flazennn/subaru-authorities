package com.subaru.authorities.power;

import com.mojang.serialization.Codec;
import com.subaru.authorities.SubaruAuthorities;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The set of Authorities owned by one player. Stored as a Fabric data attachment,
 * so it is saved to the player file and copied to the new player on death.
 */
public final class PlayerPowers {
	public static final PlayerPowers EMPTY = new PlayerPowers(Set.of());

	public static final Codec<PlayerPowers> CODEC = Codec.STRING.listOf().xmap(
			ids -> new PlayerPowers(Set.copyOf(ids)),
			powers -> List.copyOf(powers.ids));

	public static final AttachmentType<PlayerPowers> TYPE = AttachmentRegistry.<PlayerPowers>builder()
			.initializer(() -> EMPTY)
			.persistent(CODEC)
			.copyOnDeath()
			.buildAndRegister(SubaruAuthorities.id("powers"));

	private final Set<String> ids;

	private PlayerPowers(Set<String> ids) {
		this.ids = ids;
	}

	public static void init() {
		// Calling this method loads the class and registers TYPE.
	}

	public boolean has(PowerType type) {
		return ids.contains(type.id());
	}

	public boolean isEmpty() {
		return ids.isEmpty();
	}

	public Set<String> ids() {
		return ids;
	}

	public PlayerPowers with(PowerType type) {
		if (has(type)) {
			return this;
		}
		Set<String> next = new HashSet<>(ids);
		next.add(type.id());
		return new PlayerPowers(Set.copyOf(next));
	}

	public PlayerPowers without(PowerType type) {
		if (!has(type)) {
			return this;
		}
		Set<String> next = new HashSet<>(ids);
		next.remove(type.id());
		return new PlayerPowers(Set.copyOf(next));
	}

	public PlayerPowers cleared() {
		return isEmpty() ? this : EMPTY;
	}

	public static PlayerPowers get(ServerPlayer player) {
		return player.getAttachedOrElse(TYPE, EMPTY);
	}

	public static void set(ServerPlayer player, PlayerPowers powers) {
		player.setAttached(TYPE, powers);
	}
}
