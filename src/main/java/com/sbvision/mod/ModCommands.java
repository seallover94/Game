package com.sbvision.mod;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.sbvision.SkyBlockMod;
import com.sbvision.brain.AiBrain;
import com.sbvision.market.MarketData;
import com.sbvision.strategy.Objective;
import com.sbvision.strategy.Strategy;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;

import java.util.List;

public class ModCommands {

    private static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
        return LiteralArgumentBuilder.literal(name);
    }

    private static <T> RequiredArgumentBuilder<FabricClientCommandSource, T> argument(
            String name, com.mojang.brigadier.arguments.ArgumentType<T> type) {
        return RequiredArgumentBuilder.argument(name, type);
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(literal("sbai")
                    .then(literal("status").executes(ctx -> {
                        showStatus(ctx.getSource()::sendFeedback);
                        return 1;
                    }))
                    .then(literal("start").executes(ctx -> {
                        SkyBlockMod.getInstance().brain().start();
                        ctx.getSource().sendFeedback(text("§aBrain started."));
                        return 1;
                    }))
                    .then(literal("stop").executes(ctx -> {
                        SkyBlockMod.getInstance().brain().stop();
                        SkyBlockMod.getInstance().playerController().stopAll();
                        ctx.getSource().sendFeedback(text("§cBrain stopped."));
                        return 1;
                    }))
                    .then(literal("pause").executes(ctx -> {
                        SkyBlockMod.getInstance().brain().pause();
                        ctx.getSource().sendFeedback(text("§eBrain paused."));
                        return 1;
                    }))
                    .then(literal("objective")
                            .then(argument("obj", StringArgumentType.word())
                                    .suggests((ctx, builder) -> {
                                        for (Objective o : Objective.values()) {
                                            builder.suggest(o.name().toLowerCase());
                                        }
                                        return builder.buildFuture();
                                    })
                                    .executes(ctx -> {
                                        String name = StringArgumentType.getString(ctx, "obj");
                                        try {
                                            Objective obj = Objective.valueOf(name.toUpperCase());
                                            SkyBlockMod.getInstance().brain().setObjective(obj);
                                            ctx.getSource().sendFeedback(
                                                    text("§bObjective set to: §f" + obj.name()));
                                        } catch (IllegalArgumentException e) {
                                            ctx.getSource().sendFeedback(
                                                    text("§cUnknown objective: " + name));
                                        }
                                        return 1;
                                    })))
                    .then(literal("market").executes(ctx -> {
                        showMarket(ctx.getSource()::sendFeedback);
                        return 1;
                    }))
                    .then(literal("warp")
                            .then(argument("location", StringArgumentType.greedyString())
                                    .executes(ctx -> {
                                        String loc = StringArgumentType.getString(ctx, "location");
                                        SkyBlockMod.getInstance().navigator().navigateTo(loc);
                                        ctx.getSource().sendFeedback(
                                                text("§bNavigating to: §f" + loc));
                                        return 1;
                                    })))
                    .then(literal("mine").executes(ctx -> {
                        var pc = SkyBlockMod.getInstance().playerController();
                        if (pc.isAutoMining()) {
                            pc.stopMining();
                            ctx.getSource().sendFeedback(text("§cAuto-mining stopped."));
                        } else {
                            pc.startMining();
                            ctx.getSource().sendFeedback(text("§aAuto-mining started."));
                        }
                        return 1;
                    }))
                    .then(literal("fish").executes(ctx -> {
                        var pc = SkyBlockMod.getInstance().playerController();
                        if (pc.isAutoFishing()) {
                            pc.stopFishing();
                            ctx.getSource().sendFeedback(text("§cAuto-fishing stopped."));
                        } else {
                            pc.startFishing();
                            ctx.getSource().sendFeedback(text("§aAuto-fishing started."));
                        }
                        return 1;
                    }))
                    .then(literal("farm").executes(ctx -> {
                        var pc = SkyBlockMod.getInstance().playerController();
                        if (pc.isAutoFarming()) {
                            pc.stopFarming();
                            ctx.getSource().sendFeedback(text("§cAuto-farming stopped."));
                        } else {
                            pc.startFarming();
                            ctx.getSource().sendFeedback(text("§aAuto-farming started."));
                        }
                        return 1;
                    }))
                    .then(literal("stats").executes(ctx -> {
                        showStats(ctx.getSource()::sendFeedback);
                        return 1;
                    }))
            );
        });
    }

    private static void showStatus(java.util.function.Consumer<Component> send) {
        var mod = SkyBlockMod.getInstance();
        AiBrain brain = mod.brain();
        GameStateReader gs = mod.gameState();

        send.accept(text("§b=== SkyBlock AI Status ==="));
        send.accept(text("Brain: " + colorState(brain.state())));
        send.accept(text("Objective: §f" + brain.objective().name()));

        Strategy strat = brain.currentStrategy();
        if (strat != null) {
            send.accept(text("Strategy: §f" + strat.name()));
            send.accept(text(String.format("Est. coins/hr: §6%,.0f", strat.estimatedCoinsPerHour())));
        }

        send.accept(text("Location: §a" + gs.currentArea()));
        send.accept(text(String.format("Purse: §6%,.0f", gs.purseCoins())));
        send.accept(text("Activity: §f" + gs.detectedActivity().name()));
    }

    private static void showMarket(java.util.function.Consumer<Component> send) {
        var market = SkyBlockMod.getInstance().market();
        send.accept(text("§b=== Market Prices ==="));

        List<String> items = List.of("diamond", "ruby", "mithril", "wheat", "carrot", "raw_fish");
        for (String item : items) {
            var buy = market.buyPrice(item);
            var sell = market.sellPrice(item);
            if (buy.isPresent()) {
                send.accept(text(String.format("§f%s: §aBuy %.1f §cSell %.1f",
                        item, buy.get(), sell.orElse(0.0))));
            }
        }
    }

    private static void showStats(java.util.function.Consumer<Component> send) {
        var mod = SkyBlockMod.getInstance();
        send.accept(text("§b=== Session Stats ==="));
        send.accept(text("Decisions: §f" + mod.memory().totalDecisions()));
        send.accept(text("Learning samples: §f" + mod.learning().totalSamples()));

        var miningStats = mod.mining().getStats();
        send.accept(text(String.format("Mining coins/hr: §6%s", miningStats.get("coinsPerHour"))));

        var fishingStats = mod.fishing().getStats();
        send.accept(text(String.format("Fishing coins/hr: §6%s", fishingStats.get("coinsPerHour"))));
    }

    private static String colorState(AiBrain.State state) {
        return switch (state) {
            case RUNNING -> "§aRUNNING";
            case PAUSED -> "§ePAUSED";
            case ERROR -> "§cERROR";
            default -> "§7IDLE";
        };
    }

    private static Component text(String s) {
        return Component.literal(s);
    }
}
