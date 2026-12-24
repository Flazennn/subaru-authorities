package com.subaru.authorities;

import com.subaru.authorities.command.SubaruCommand;
import com.subaru.authorities.network.ModNetworking;
import com.subaru.authorities.power.InvisibleProvidence;
import com.subaru.authorities.power.PlayerPowers;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SubaruAuthorities implements ModInitializer {
	public static final String MOD_ID = "subaru_authorities";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		// Force static registration of the power attachment before any world loads.
		PlayerPowers.init();
		ModNetworking.register();
		InvisibleProvidence.register();
		SubaruCommand.register();
		LOGGER.info("Subaru's Authorities loaded.");
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}
}
