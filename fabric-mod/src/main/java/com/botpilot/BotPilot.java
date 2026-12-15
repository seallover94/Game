package com.botpilot;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entrypoint: wires the web panel, the pilot and Minecraft's events together. */
public final class BotPilot implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("BotPilot");
	public static final int PORT = Integer.getInteger("botpilot.port", 3100);

	private static WebPanel panel;
	private static Pilot pilot;
	private boolean announced;

	@Override
	public void onInitializeClient() {
		pilot = new Pilot();
		try {
			panel = new WebPanel(PORT, FabricLoader.getInstance().getConfigDir(), BotPilot::onPanelMessage);
			panel.start();
		} catch (Exception e) {
			LOG.error("Could not start the BotPilot web panel on port {}", PORT, e);
			return;
		}

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			pilot.tick(client);
			if (client.player == null) { announced = false; return; }
			if (!announced) {
				announced = true;
				// One click opens the private panel in your browser.
				client.player.sendSystemMessage(Component.literal("[BotPilot] ")
					.append(Component.literal("[Click to open your control panel]").withStyle(s -> s
						.withColor(ChatFormatting.GREEN).withUnderlined(true)
						.withClickEvent(new ClickEvent.OpenUrl(URI.create(panel.localLink())))))
					.append(Component.literal(Baritone.available() ? " (Baritone found)" : " (simple walking: install Baritone for full pathfinding)")
						.withStyle(ChatFormatting.GRAY)));
			}
			if (client.player.tickCount % 10 == 0) panel.broadcastStatus(pilot.status(client));
		});

		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) ->
			panel.log("chat", message.getString()));
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) panel.log("server", message.getString());
		});
	}

	/** Called on a web-server thread; hop onto the game thread before touching Minecraft. */
	private static void onPanelMessage(String text) {
		Minecraft mc = Minecraft.getInstance();
		mc.execute(() -> {
			String reply = pilot.handle(mc, text);
			if (reply != null) panel.log("bot", reply);
		});
	}
}
