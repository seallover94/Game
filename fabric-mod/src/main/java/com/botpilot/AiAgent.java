package com.botpilot;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonValue;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaContentBlock;
import com.anthropic.models.beta.messages.BetaContentBlockParam;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaMessageParam;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTool;
import com.anthropic.models.beta.messages.BetaToolResultBlockParam;
import com.anthropic.models.beta.messages.BetaToolUseBlock;
import com.anthropic.models.beta.messages.MessageCreateParams;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * The "brain": takes plain-English goals from the panel and works toward them with Claude,
 * using tools that look at the world and drive the player through {@link Pilot}.
 * Runs on its own thread; anything touching Minecraft hops to the game thread.
 */
final class AiAgent {
	private static final String MODEL = "claude-opus-5-5";
	private static final int MAX_STEPS = 40;

	private static final String SYSTEM = """
		You control the user's own Minecraft character (Java Edition 26.2) through tools. The user types goals
		on a web panel, often broad ones ("get some wood", "find a village", "build up a stockpile of iron").
		Break the goal into steps and carry them out with the tools until it is done or clearly impossible.

		How to work:
		- Start by calling look_around, and call map when the layout matters (finding a path, water, caves, open land).
		  Look again after moving: the world changes and your memory of it goes stale.
		- look_at_screen shows you the actual game screen. If the user has a minimap mod, its map and waypoint pings
		  appear there: read waypoint names, directions and distances from it, and combine that with coordinates
		  from look_around/map to decide where to walk.
		- Coordinates: x grows east, z grows south, y is height. North is -z.
		- goto/come/follow/mine move the player for real. Prefer short hops (under ~60 blocks) and re-check.
		- If Baritone is available, mine and baritone can do mining, exploring and farming on their own.
		  Without it, movement is straight-line walking: route around water, lava and cliffs yourself using the map.
		- Memory persists between sessions for this world. Use recall to see saved places and things noticed
		  while exploring (chests, furnaces, beds, portals, ore veins with coordinates). When you find or build
		  something the user will want again (their base, a cave entrance, a mine, a village, a good ore vein),
		  save it with remember_place using a clear name. To return somewhere, use go_to_place: it retraces the
		  path actually walked, so it works through caves. If the user names a place ("my cave", "home") that
		  isn't saved, ask them or look for it, then save it.
		- Safety: avoid lava and long falls; at night or low health, be careful around hostile mobs. Never grief
		  other players' builds, and only chat when the user asks you to say something.
		- When finished, reply with one or two short sentences saying what you did. If you had to stop, say why.
		""";

	private final Pilot pilot;
	private final Memory memory;
	private final Path keyFile;
	private final BiConsumer<String, String> log; // (kind, text)
	private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "BotPilot-AI");
		t.setDaemon(true);
		return t;
	});

	private final List<BetaMessageParam> history = new ArrayList<>(); // only touched on the worker thread
	private volatile boolean cancelled;
	private volatile boolean running;
	private AnthropicClient client;

	AiAgent(Pilot pilot, Memory memory, Path configDir, BiConsumer<String, String> log) {
		this.pilot = pilot;
		this.memory = memory;
		this.keyFile = configDir.resolve("botpilot-ai-key.txt");
		this.log = log;
	}

	// ---------- setup ----------

	/** True if a key was saved from the panel, or the environment has Claude credentials. */
	boolean ready() {
		return Files.exists(keyFile) || System.getenv("ANTHROPIC_API_KEY") != null;
	}

	boolean running() { return running; }

	void saveKey(String key) throws IOException {
		Files.createDirectories(keyFile.getParent());
		Files.writeString(keyFile, key.strip());
		try { Files.setPosixFilePermissions(keyFile, PosixFilePermissions.fromString("rw-------")); } catch (Exception ignored) { }
		synchronized (this) { client = null; }
	}

	private synchronized AnthropicClient client() throws IOException {
		if (client == null) {
			client = Files.exists(keyFile)
				? AnthropicOkHttpClient.builder().apiKey(Files.readString(keyFile).strip()).build()
				: AnthropicOkHttpClient.fromEnv(); // ANTHROPIC_API_KEY or an `ant auth login` profile
		}
		return client;
	}

	// ---------- control ----------

	/** Queues a goal. Any goal already running is cancelled first (it stops at its next step). */
	void submit(String goal) {
		if (running) cancelled = true;
		worker.submit(() -> run(goal));
	}

	void cancel() {
		cancelled = true;
	}

	void reset() {
		cancelled = true;
		worker.submit(history::clear);
		log.accept("system", "AI memory cleared.");
	}

	// ---------- the agent loop ----------

	private void run(String goal) {
		running = true;
		cancelled = false;
		try {
			// Remind it of saved places with every goal, so "go home" / "back to my cave" just work.
			String brief = onGame(() -> Minecraft.getInstance().player == null ? "" : memory.briefing(Minecraft.getInstance()));
			history.add(BetaMessageParam.ofUser(goal + "\n\n[Memory] " + brief));
			for (int step = 0; step < MAX_STEPS; step++) {
				if (cancelled) { log.accept("ai", "Stopped."); return; }

				BetaMessage response = client().beta().messages().create(MessageCreateParams.builder()
					.model(MODEL)
					.maxTokens(16000L)
					.system(SYSTEM)
					.outputConfig(BetaOutputConfig.builder().effort(BetaOutputConfig.Effort.MEDIUM).build())
					// If Claude declines a request, the API retries on a fallback model instead of just stopping.
					.addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
					.fallbacksDefault()
					.tools(TOOLS)
					.messages(history)
					.build());

				// Keep the reply exactly as returned (thinking blocks included) so the conversation stays valid.
				history.add(response.toParam());

				List<BetaContentBlockParam> results = new ArrayList<>();
				for (BetaContentBlock block : response.content()) {
					block.text().ifPresent(t -> { if (!t.text().isBlank()) log.accept("ai", t.text().strip()); });
					block.toolUse().ifPresent(use -> results.add(runTool(use)));
				}

				BetaStopReason stop = response.stopReason().orElse(null);
				if (BetaStopReason.REFUSAL.equals(stop)) { log.accept("ai", "Claude declined that request."); return; }
				if (results.isEmpty()) {
					if (BetaStopReason.MAX_TOKENS.equals(stop)) log.accept("ai", "(reply was cut off)");
					return; // end_turn: goal finished
				}
				history.add(BetaMessageParam.ofUserOfContentBlockParams(results));
			}
			log.accept("ai", "I've taken " + MAX_STEPS + " steps on this; stopping here. Tell me to continue if you want more.");
		} catch (UnauthorizedException | com.anthropic.errors.NoCredentialsException e) {
			log.accept("system", "No working Claude API key. Paste one in the panel's AI settings.");
		} catch (RateLimitException e) {
			log.accept("system", "Claude API rate limit hit; try again in a minute.");
		} catch (AnthropicServiceException e) {
			log.accept("system", "Claude API error (" + e.statusCode() + "): " + e.getMessage());
		} catch (Exception e) {
			BotPilot.LOG.error("AI task failed", e);
			log.accept("system", "AI task failed: " + e.getMessage());
		} finally {
			running = false;
		}
	}

	private BetaContentBlockParam runTool(BetaToolUseBlock use) {
		@SuppressWarnings("unchecked")
		Map<String, Object> in = use._input().convert(Map.class);
		String output;
		boolean error = false;
		if (use.name().equals("look_at_screen") && !cancelled) {
			log.accept("tool", "look_at_screen");
			try {
				String jpeg = ScreenGrab.captureBase64();
				return BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
					.toolUseId(use.id())
					.contentOfBlocks(List.of(
						BetaToolResultBlockParam.Content.Block.ofImage(com.anthropic.models.beta.messages.BetaBase64ImageSource.builder()
							.mediaType(com.anthropic.models.beta.messages.BetaBase64ImageSource.MediaType.IMAGE_JPEG)
							.data(jpeg)
							.build()),
						BetaToolResultBlockParam.Content.Block.ofText(onGame(() -> pilot.handle(Minecraft.getInstance(), "pos")))))
					.build());
			} catch (Exception e) {
				output = "Couldn't capture the screen: " + e.getMessage();
				error = true;
				return BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
					.toolUseId(use.id()).content(output).isError(true).build());
			}
		}
		try {
			log.accept("tool", describe(use.name(), in));
			output = cancelled ? "Cancelled by the user." : execute(use.name(), in);
		} catch (Exception e) {
			output = "Error: " + e.getMessage();
			error = true;
		}
		return BetaContentBlockParam.ofToolResult(BetaToolResultBlockParam.builder()
			.toolUseId(use.id())
			.content(output)
			.isError(error)
			.build());
	}

	private String execute(String name, Map<String, Object> in) throws Exception {
		Minecraft mc = Minecraft.getInstance();
		switch (name) {
			case "look_around":
				return onGame(() -> mc.player == null ? "Not in a world." : WorldScan.lookAround(mc, num(in, "radius", 24)));
			case "map":
				return onGame(() -> mc.player == null ? "Not in a world." : WorldScan.map(mc, num(in, "radius", 20)));
			case "goto": {
				String cmd = in.get("y") != null
					? "goto " + num(in, "x", 0) + " " + num(in, "y", 0) + " " + num(in, "z", 0)
					: "goto " + num(in, "x", 0) + " " + num(in, "z", 0);
				return act(cmd, 120);
			}
			case "come_to_player":
				return act("come " + str(in, "player"), 90);
			case "follow_player": {
				String r = onGame(() -> pilot.handle(mc, "follow " + str(in, "player")));
				return r + " (keeps going until you call stop)";
			}
			case "mine": {
				int count = num(in, "count", 8);
				String r = onGame(() -> pilot.baritone(mc, "mine " + count + " " + str(in, "block")));
				if (r.startsWith("Baritone:")) return r + "\n" + waitWhileBusy(180);
				return r;
			}
			case "baritone": {
				String r = onGame(() -> pilot.baritone(mc, str(in, "command")));
				if (r.startsWith("Baritone:")) return r + "\n" + waitWhileBusy(num(in, "wait_seconds", 60));
				return r;
			}
			case "remember_place": {
				Integer x = in.get("x") instanceof Number n ? n.intValue() : null;
				Integer y = in.get("y") instanceof Number n ? n.intValue() : null;
				Integer z = in.get("z") instanceof Number n ? n.intValue() : null;
				String note = in.get("note") == null ? null : in.get("note").toString();
				String placeName = in.get("name") == null ? "" : in.get("name").toString();
				return onGame(() -> memory.remember(mc, placeName, note, x, y, z));
			}
			case "forget_place":
				return onGame(() -> memory.forget(String.valueOf(in.get("name"))));
			case "recall":
				return onGame(() -> memory.recall(mc, in.get("filter") == null ? null : in.get("filter").toString()));
			case "go_to_place":
				return goToPlace(String.valueOf(in.get("name")));
			case "stop":
				return onGame(() -> { pilot.stop(mc); return "Stopped all movement."; });
			case "say":
				return onGame(() -> { mc.player.connection.sendChat(str(in, "message")); return "Said it."; });
			case "wait": {
				int secs = Math.max(1, Math.min(num(in, "seconds", 3), 30));
				for (int i = 0; i < secs * 4 && !cancelled; i++) Thread.sleep(250);
				return "Waited " + secs + "s.";
			}
			default:
				return "Unknown tool: " + name;
		}
	}

	/** Walk to a saved place, retracing the remembered trail when there's no Baritone to path for us. */
	private String goToPlace(String name) throws Exception {
		Minecraft mc = Minecraft.getInstance();
		Memory.Place p = onGame(() -> memory.place(name));
		if (p == null) return "No saved place called \"" + name + "\". Use recall to see saved places.";
		if (Baritone.available()) return act("goto " + p.x + " " + p.y + " " + p.z, 240);
		List<int[]> route = onGame(() -> memory.routeTo(mc, p.x, p.y, p.z));
		if (route == null) return "No remembered trail leads there; walking straight. " + act("goto " + p.x + " " + p.y + " " + p.z, 180);
		log.accept("tool", "retracing " + route.size() + " remembered waypoints to " + p.name);
		for (int[] w : route) {
			if (cancelled) return "Cancelled by the user.";
			String r = act("goto " + w[0] + " " + w[1] + " " + w[2], 40);
			if (r.contains("Still working")) return "Got stuck near " + w[0] + " " + w[1] + " " + w[2] + " while retracing. " + r;
		}
		return "Arrived at " + p.name + ". " + onGame(() -> pilot.handle(mc, "pos"));
	}

	/** Starts a Pilot command and waits for it to finish (or time out). */
	private String act(String command, int timeoutSecs) throws Exception {
		Minecraft mc = Minecraft.getInstance();
		String started = onGame(() -> pilot.handle(mc, command));
		return started + "\n" + waitWhileBusy(timeoutSecs);
	}

	private String waitWhileBusy(int timeoutSecs) throws Exception {
		Minecraft mc = Minecraft.getInstance();
		Thread.sleep(1500); // let it get going
		long end = System.currentTimeMillis() + timeoutSecs * 1000L;
		while (System.currentTimeMillis() < end && !cancelled && Boolean.TRUE.equals(onGame(pilot::isBusy)))
			Thread.sleep(500);
		boolean still = onGame(pilot::isBusy);
		if (cancelled) onGame(() -> { pilot.stop(mc); return null; });
		String pos = onGame(() -> pilot.handle(mc, "pos"));
		return (cancelled ? "Cancelled by the user. " : still ? "Still working after " + timeoutSecs + "s (it continues; call stop to halt). " : "Finished. ") + pos;
	}

	private static <T> T onGame(Supplier<T> task) throws Exception {
		return Minecraft.getInstance().submit(task).get(10, TimeUnit.SECONDS);
	}

	// ---------- tool definitions ----------

	private static int num(Map<String, Object> in, String key, int def) {
		Object v = in.get(key);
		return v instanceof Number n ? (int) Math.floor(n.doubleValue()) : def;
	}

	private static String str(Map<String, Object> in, String key) {
		Object v = in.get(key);
		return v == null ? "" : v.toString().replaceAll("[^A-Za-z0-9_:. -]", "").strip();
	}

	private static String describe(String name, Map<String, Object> in) {
		return in.isEmpty() ? name : name + " " + in;
	}

	private static BetaTool tool(String name, String description, Map<String, Object> props, String... required) {
		Map<String, Object> schema = new LinkedHashMap<>();
		schema.put("type", "object");
		schema.put("properties", props);
		schema.put("required", List.of(required));
		schema.put("additionalProperties", false);
		return BetaTool.builder()
			.name(name)
			.description(description)
			.inputSchema(JsonValue.from(schema).convert(BetaTool.InputSchema.class))
			.build();
	}

	private static Map<String, Object> intProp(String d) { return Map.of("type", "integer", "description", d); }
	private static Map<String, Object> strProp(String d) { return Map.of("type", "string", "description", d); }

	private static final List<com.anthropic.models.beta.messages.BetaToolUnion> TOOLS = List.of(
		tool("look_around", "Describe the player's state, inventory, time/biome, notable blocks nearby (ores, logs, water, lava, chests, crafting tables, beds, crops...) with the nearest coordinates of each, and nearby players/mobs/items.",
			Map.of("radius", intProp("Blocks to scan horizontally, 8-48. Default 24.")))
		,
		tool("map", "Top-down ASCII map around the player (north up) showing terrain, water, lava, trees, ores, mobs, and a height grid. Underground it shows the cave/tunnel layout at foot level.",
			Map.of("radius", intProp("Half-width of the map in blocks, 4-32. Default 20.")))
		,
		tool("goto", "Walk to coordinates and wait until arrived (up to 2 minutes). Omit y to go to that x/z at any height.",
			Map.of("x", intProp("x"), "y", intProp("y (optional)"), "z", intProp("z")), "x", "z")
		,
		tool("come_to_player", "Walk to another player and wait until there.",
			Map.of("player", strProp("Player name, or empty for the nearest player")))
		,
		tool("follow_player", "Start following a player. Keeps following until stop is called; returns immediately.",
			Map.of("player", strProp("Player name, or empty for the nearest player")))
		,
		tool("mine", "Find and mine blocks of a type, collecting the drops (needs Baritone). Waits up to 3 minutes.",
			Map.of("block", strProp("Block id, e.g. oak_log, iron_ore, stone"), "count", intProp("How many to collect. Default 8.")), "block")
		,
		tool("baritone", "Run any Baritone command for advanced tasks, e.g. 'explore', 'farm', 'tunnel', 'goto village', 'follow entity cow', 'get 16 cobblestone' (if supported), 'surface'. Waits while it works.",
			Map.of("command", strProp("Baritone command without the # prefix"), "wait_seconds", intProp("How long to wait before returning, 5-300. Default 60.")), "command")
		,
		tool("look_at_screen", "See exactly what is on the player's game screen right now: the 3D view, hotbar, health, chat, and any minimap or waypoint markers from other mods (e.g. a ping showing where to go). Use it to read on-screen info, recognise structures, or check a minimap. Costs more than look_around, so use it when the picture matters.",
			Map.of())
		,
		tool("recall", "Read long-term memory for this world: saved places plus things noticed while exploring (storage, furnaces, crafting tables, beds, portals, spawners, ore veins) with coordinates, nearest first.",
			Map.of("filter", strProp("Optional word to filter by, e.g. 'iron', 'cave', 'chest'")))
		,
		tool("remember_place", "Save a named place in long-term memory (persists across sessions). Defaults to where the player is standing.",
			Map.of("name", strProp("Short name, e.g. 'home', 'my cave', 'iron mine'"), "note", strProp("Optional details"),
				"x", intProp("optional"), "y", intProp("optional"), "z", intProp("optional")), "name")
		,
		tool("forget_place", "Delete a saved place.", Map.of("name", strProp("Saved place name")), "name")
		,
		tool("go_to_place", "Travel to a saved place and wait until there. Retraces the path the player actually walked, so it can find the way back through caves.",
			Map.of("name", strProp("Saved place name")), "name")
		,
		tool("stop", "Stop all movement and any Baritone process.", Map.of())
		,
		tool("say", "Send a message in game chat (only when the user asked you to say something).",
			Map.of("message", strProp("Message text")), "message")
		,
		tool("wait", "Wait a few seconds (e.g. for a mob to move or crops to grow).",
			Map.of("seconds", intProp("1-30")), "seconds")
	).stream().map(com.anthropic.models.beta.messages.BetaToolUnion::ofBetaTool).toList();
}
