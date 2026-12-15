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
	private static AiAgent ai;
	static Memory memory;
	private boolean announced;

	@Override
	public void onInitializeClient() {
		pilot = new Pilot();
		try {
			memory = new Memory(FabricLoader.getInstance().getConfigDir());
			ai = new AiAgent(pilot, memory, FabricLoader.getInstance().getConfigDir(), (kind, text) -> panel.log(kind, text));
			panel = new WebPanel(PORT, FabricLoader.getInstance().getConfigDir(), BotPilot::onPanelMessage, key -> {
				try { ai.saveKey(key); panel.log("system", "Claude API key saved on this PC. AI is ready."); }
				catch (Exception e) { panel.log("system", "Couldn't save the key: " + e.getMessage()); }
			});
			panel.start();
		} catch (Exception e) {
			LOG.error("Could not start the BotPilot web panel on port {}", PORT, e);
			return;
		}

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			pilot.tick(client);
			memory.tick(client);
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
			if (client.player.tickCount % 10 == 0) {
				var status = pilot.status(client);
				status.put("aiReady", ai.ready());
				status.put("aiRunning", ai.running());
				panel.broadcastStatus(status);
			}
		});

		ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) ->
			panel.log("chat", message.getString()));
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) panel.log("server", message.getString());
		});
	}

	/** Called on a web-server thread. mode: "ai" (plain-English goal), "cmd" (direct command), "chat". */
	private static void onPanelMessage(String mode, String text) {
		Minecraft mc = Minecraft.getInstance();
		String first = text.trim().split("\\s+")[0].toLowerCase();
		if (first.equals("stop")) ai.cancel();          // stop always wins
		if (mode.equals("ai") && !first.equals("stop")) {
			if (!ai.ready()) { panel.log("system", "AI needs a Claude API key first: open AI settings in the panel."); return; }
			if (text.equalsIgnoreCase("reset") || text.equalsIgnoreCase("forget")) { ai.reset(); return; }
			if (ai.running()) { ai.cancel(); panel.log("system", "Switching to the new goal."); }
			ai.submit(text);
			return;
		}
		mc.execute(() -> {
			String reply = mode.equals("chat") ? chat(mc, text) : pilot.handle(mc, text);
			if (reply != null) panel.log("bot", reply);
		});
	}

	private static String chat(Minecraft mc, String text) {
		if (mc.player == null) return "Not in a world yet.";
		if (text.startsWith("/")) mc.player.connection.sendCommand(text.substring(1));
		else mc.player.connection.sendChat(text);
		return null;
	}
}
