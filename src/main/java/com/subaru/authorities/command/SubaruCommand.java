package com.subaru.authorities.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.subaru.authorities.power.PlayerPowers;
import com.subaru.authorities.power.PowerType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * /subaru grant <targets> <power>
 * /subaru revoke <targets> <power|all>
 * /subaru list [targets]
 */
public final class SubaruCommand {
	private SubaruCommand() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("subaru")
				.requires(source -> source.hasPermission(2))
				.then(Commands.literal("grant")
						.then(Commands.argument("targets", EntityArgument.players())
								.then(Commands.argument("power", StringArgumentType.word())
										.suggests((context, builder) ->
												SharedSuggestionProvider.suggest(PowerType.ids(), builder))
										.executes(SubaruCommand::grant))))
				.then(Commands.literal("revoke")
						.then(Commands.argument("targets", EntityArgument.players())
								.then(Commands.argument("power", StringArgumentType.word())
										.suggests((context, builder) ->
												SharedSuggestionProvider.suggest(revokeSuggestions(), builder))
										.executes(SubaruCommand::revoke))))
				.then(Commands.literal("list")
						.executes(context -> list(context, List.of(context.getSource().getPlayerOrException())))
						.then(Commands.argument("targets", EntityArgument.players())
								.executes(context -> list(context, EntityArgument.getPlayers(context, "targets"))))));
	}

	private static List<String> revokeSuggestions() {
		List<String> suggestions = new ArrayList<>();
		suggestions.add("all");
		suggestions.addAll(PowerType.ids());
		return suggestions;
	}

	private static PowerType parsePower(CommandContext<CommandSourceStack> context, String raw) {
		PowerType type = PowerType.byId(raw);
		if (type == null) {
			context.getSource().sendFailure(Component.translatable("command.subaru_authorities.unknown_power",
					raw, String.join(", ", PowerType.ids())));
		}
		return type;
	}

	private static int grant(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Collection<ServerPlayer> targets = EntityArgument.getPlayers(context, "targets");
		String raw = StringArgumentType.getString(context, "power");
		PowerType type = parsePower(context, raw);
		if (type == null) {
			return 0;
		}

		for (ServerPlayer target : targets) {
			PlayerPowers.set(target, PlayerPowers.get(target).with(type));
		}

		context.getSource().sendSuccess(() -> Component.translatable("command.subaru_authorities.granted",
				type.displayName(), targets.size()), true);
		return targets.size();
	}

	private static int revoke(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Collection<ServerPlayer> targets = EntityArgument.getPlayers(context, "targets");
		String raw = StringArgumentType.getString(context, "power");

		if (raw.equalsIgnoreCase("all")) {
			for (ServerPlayer target : targets) {
				PlayerPowers.set(target, PlayerPowers.get(target).cleared());
			}
			context.getSource().sendSuccess(() -> Component.translatable("command.subaru_authorities.revoked_all",
					targets.size()), true);
			return targets.size();
		}

		PowerType type = parsePower(context, raw);
		if (type == null) {
			return 0;
		}

		for (ServerPlayer target : targets) {
			PlayerPowers.set(target, PlayerPowers.get(target).without(type));
		}

		context.getSource().sendSuccess(() -> Component.translatable("command.subaru_authorities.revoked",
				type.displayName(), targets.size()), true);
		return targets.size();
	}

	private static int list(CommandContext<CommandSourceStack> context, Collection<ServerPlayer> targets) {
		for (ServerPlayer target : targets) {
			PlayerPowers powers = PlayerPowers.get(target);
			Component owned = powers.isEmpty()
					? Component.translatable("command.subaru_authorities.none")
					: Component.literal(String.join(", ", powers.ids()));
			context.getSource().sendSuccess(() -> Component.translatable("command.subaru_authorities.list",
					target.getDisplayName(), owned), false);
		}
		return targets.size();
	}
}
