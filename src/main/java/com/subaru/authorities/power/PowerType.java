package com.subaru.authorities.power;

import com.subaru.authorities.SubaruAuthorities;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.List;

/**
 * The Authorities Subaru can own. Only the implemented ones are listed here.
 */
public enum PowerType {
	/** Authority of Sloth: Invisible Providence. */
	SLOTH("sloth", "invisible_providence");

	private final String id;
	private final String alias;

	PowerType(String id, String alias) {
		this.id = id;
		this.alias = alias;
	}

	public String id() {
		return id;
	}

	public Component displayName() {
		return Component.translatable("power." + SubaruAuthorities.MOD_ID + "." + id);
	}

	public static PowerType byId(String raw) {
		for (PowerType type : values()) {
			if (type.id.equalsIgnoreCase(raw) || type.alias.equalsIgnoreCase(raw)) {
				return type;
			}
		}
		return null;
	}

	public static List<String> ids() {
		return Arrays.stream(values()).map(PowerType::id).toList();
	}
}
