package com.botpilot;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Tiny local web server for the control panel.
 * - Listens on 127.0.0.1 only: nothing else on your network can reach it.
 * - Every API call needs the secret token from config/botpilot-token.txt.
 * - Browsers may only call it from the GitHub Pages site or from itself.
 * GET  /            the panel page (so it also works without GitHub Pages)
 * GET  /events      server-sent events: log lines and status (token in ?token=)
 * POST /send        {text} -> command or chat (token in Authorization: Bearer)
 */
final class WebPanel {
	static final String PAGES_ORIGIN = "https://seallover94.github.io";
	static final String PAGES_URL = PAGES_ORIGIN + "/Game/";

	private final int port;
	private final String token;
	private final Set<String> allowedOrigins;
	private final BiConsumer<String, String> onMessage; // (mode, text)
	private final Consumer<String> onApiKey;
	private final List<BlockingQueue<String>> clients = new CopyOnWriteArrayList<>();
	private HttpServer server;

	WebPanel(int port, Path configDir, BiConsumer<String, String> onMessage, Consumer<String> onApiKey) throws IOException {
		this.port = port;
		this.onMessage = onMessage;
		this.onApiKey = onApiKey;
		this.allowedOrigins = Set.of(PAGES_ORIGIN, "http://127.0.0.1:" + port, "http://localhost:" + port);
		this.token = loadOrCreateToken(configDir.resolve("botpilot-token.txt"));
	}

	private static String loadOrCreateToken(Path file) throws IOException {
		if (Files.exists(file)) {
			String t = Files.readString(file).trim();
			if (t.length() >= 24) return t;
		}
		byte[] b = new byte[24];
		new SecureRandom().nextBytes(b);
		String t = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
		Files.createDirectories(file.getParent());
		Files.writeString(file, t);
		try { Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------")); } catch (Exception ignored) { }
		return t;
	}

	/** Private link to the panel served by the mod itself (no website setup needed). */
	String localLink() {
		return "http://127.0.0.1:" + port + "/#port=" + port + "&token=" + token;
	}

	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
		server.setExecutor(Executors.newCachedThreadPool(r -> {
			Thread t = new Thread(r, "BotPilot-web");
			t.setDaemon(true);
			return t;
		}));
		server.createContext("/", this::handle);
		server.start();
		String link = "#port=" + port + "&token=" + token;
		BotPilot.LOG.info("\n\n[BotPilot] Control panel (keep this link private, it contains your token):\n  {}{}\n  or locally: http://127.0.0.1:{}/{}\n",
			PAGES_URL, link, port, link);
	}

	// ---------- outgoing ----------

	void log(String kind, String text) {
		push("log", "{\"kind\":" + json(kind) + ",\"text\":" + json(text) + ",\"time\":" + System.currentTimeMillis() + "}");
	}

	void broadcastStatus(Map<String, Object> status) {
		if (!clients.isEmpty()) push("status", toJson(status));
	}

	private void push(String event, String data) {
		String msg = "event: " + event + "\ndata: " + data + "\n\n";
		for (BlockingQueue<String> q : clients) if (q.size() < 500) q.offer(msg);
	}

	// ---------- incoming ----------

	private void handle(HttpExchange ex) throws IOException {
		try (ex) {
			String origin = ex.getRequestHeaders().getFirst("Origin");
			if (origin != null) {
				if (!allowedOrigins.contains(origin)) { send(ex, 403, "origin not allowed"); return; }
				ex.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
				ex.getResponseHeaders().set("Vary", "Origin");
			}
			String path = ex.getRequestURI().getPath();
			String method = ex.getRequestMethod();

			if (method.equals("OPTIONS")) {
				ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST");
				ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Authorization, Content-Type");
				ex.getResponseHeaders().set("Access-Control-Allow-Private-Network", "true");
				ex.sendResponseHeaders(204, -1);
				return;
			}
			if (method.equals("GET") && (path.equals("/") || path.equals("/index.html"))) { servePage(ex); return; }
			if (method.equals("GET") && path.equals("/events")) {
				if (!tokenOk(queryParam(ex, "token"))) { send(ex, 401, "bad token"); return; }
				streamEvents(ex);
				return;
			}
			if (method.equals("GET") && path.equals("/map")) {
				if (!tokenOk(queryParam(ex, "token"))) { send(ex, 401, "bad token"); return; }
				String map;
				try {
					var mc = net.minecraft.client.Minecraft.getInstance();
					boolean mem = "memory".equals(queryParam(ex, "view"));
					map = mc.submit(() -> mc.player == null ? "Not in a world yet."
						: mem ? BotPilot.memory.recall(mc, null) : WorldScan.map(mc, 24)).get(5, TimeUnit.SECONDS);
				} catch (Exception e) { map = "Map unavailable: " + e.getMessage(); }
				ex.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
				byte[] b = map.getBytes(StandardCharsets.UTF_8);
				ex.sendResponseHeaders(200, b.length);
				ex.getResponseBody().write(b);
				return;
			}
			if (method.equals("POST") && path.equals("/send")) {
				String auth = ex.getRequestHeaders().getFirst("Authorization");
				if (auth == null || !auth.startsWith("Bearer ") || !tokenOk(auth.substring(7))) { send(ex, 401, "bad token"); return; }
				String body = new String(ex.getRequestBody().readNBytes(4096), StandardCharsets.UTF_8);
				String text = extractField(body, "text");
				String mode = extractField(body, "mode");
				if (text != null && !text.isBlank()) {
					text = text.strip();
					if (text.length() > 1000) text = text.substring(0, 1000);
					log("web", "> " + text);
					onMessage.accept(mode == null ? "cmd" : mode, text);
				}
				send(ex, 204, null);
				return;
			}
			if (method.equals("POST") && path.equals("/apikey")) {
				String auth = ex.getRequestHeaders().getFirst("Authorization");
				if (auth == null || !auth.startsWith("Bearer ") || !tokenOk(auth.substring(7))) { send(ex, 401, "bad token"); return; }
				String key = extractField(new String(ex.getRequestBody().readNBytes(1024), StandardCharsets.UTF_8), "apiKey");
				if (key == null || key.isBlank()) { send(ex, 400, "missing key"); return; }
				onApiKey.accept(key.strip());
				send(ex, 204, null);
				return;
			}
			send(ex, 404, "not found");
		}
	}

	private void servePage(HttpExchange ex) throws IOException {
		try (InputStream in = WebPanel.class.getResourceAsStream("/botpilot-web/index.html")) {
			if (in == null) { send(ex, 500, "panel missing"); return; }
			byte[] page = in.readAllBytes();
			ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
			ex.sendResponseHeaders(200, page.length);
			ex.getResponseBody().write(page);
		}
	}

	private void streamEvents(HttpExchange ex) throws IOException {
		ex.getResponseHeaders().set("Content-Type", "text/event-stream");
		ex.getResponseHeaders().set("Cache-Control", "no-cache");
		ex.sendResponseHeaders(200, 0);
		BlockingQueue<String> q = new LinkedBlockingQueue<>();
		clients.add(q);
		OutputStream out = ex.getResponseBody();
		try {
			out.write(("event: log\ndata: {\"kind\":\"system\",\"text\":\"Connected to BotPilot.\",\"time\":"
				+ System.currentTimeMillis() + "}\n\n").getBytes(StandardCharsets.UTF_8));
			out.flush();
			while (true) {
				String msg = q.poll(15, TimeUnit.SECONDS);
				out.write((msg != null ? msg : ": keepalive\n\n").getBytes(StandardCharsets.UTF_8));
				out.flush();
			}
		} catch (IOException | InterruptedException closed) {
			// browser went away
		} finally {
			clients.remove(q);
		}
	}

	// ---------- helpers ----------

	private boolean tokenOk(String given) {
		return given != null && MessageDigest.isEqual(
			given.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
	}

	private static String queryParam(HttpExchange ex, String name) {
		String q = ex.getRequestURI().getRawQuery();
		if (q == null) return null;
		for (String part : q.split("&")) {
			int i = part.indexOf('=');
			if (i > 0 && part.substring(0, i).equals(name))
				return URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8);
		}
		return null;
	}

	private static void send(HttpExchange ex, int code, String text) throws IOException {
		if (text == null) { ex.sendResponseHeaders(code, -1); return; }
		byte[] b = text.getBytes(StandardCharsets.UTF_8);
		ex.sendResponseHeaders(code, b.length);
		ex.getResponseBody().write(b);
	}

	/** Pulls a string field out of a small JSON object without a JSON library. */
	static String extractField(String body, String name) {
		int k = body.indexOf("\"" + name + "\"");
		if (k < 0) return null;
		int i = body.indexOf('"', body.indexOf(':', k) + 1);
		if (i < 0) return null;
		StringBuilder sb = new StringBuilder();
		for (int j = i + 1; j < body.length(); j++) {
			char c = body.charAt(j);
			if (c == '"') return sb.toString();
			if (c == '\\' && j + 1 < body.length()) {
				char n = body.charAt(++j);
				switch (n) {
					case 'n' -> sb.append(' ');
					case 't' -> sb.append(' ');
					case 'u' -> {
						if (j + 4 < body.length()) { sb.append((char) Integer.parseInt(body.substring(j + 1, j + 5), 16)); j += 4; }
					}
					default -> sb.append(n);
				}
			} else sb.append(c);
		}
		return null;
	}

	static String json(String s) {
		StringBuilder sb = new StringBuilder("\"");
		for (char c : s.toCharArray()) {
			switch (c) {
				case '"' -> sb.append("\\\"");
				case '\\' -> sb.append("\\\\");
				case '\n' -> sb.append("\\n");
				case '\r' -> sb.append("\\r");
				case '\t' -> sb.append("\\t");
				default -> { if (c < 0x20) sb.append(String.format("\\u%04x", (int) c)); else sb.append(c); }
			}
		}
		return sb.append('"').toString();
	}

	static String toJson(Object o) {
		if (o == null) return "null";
		if (o instanceof String s) return json(s);
		if (o instanceof Number || o instanceof Boolean) return o.toString();
		if (o instanceof int[] arr) {
			StringBuilder sb = new StringBuilder("[");
			for (int i = 0; i < arr.length; i++) sb.append(i > 0 ? "," : "").append(arr[i]);
			return sb.append(']').toString();
		}
		if (o instanceof List<?> list) {
			StringBuilder sb = new StringBuilder("[");
			for (int i = 0; i < list.size(); i++) sb.append(i > 0 ? "," : "").append(toJson(list.get(i)));
			return sb.append(']').toString();
		}
		if (o instanceof Map<?, ?> map) {
			StringBuilder sb = new StringBuilder("{");
			boolean first = true;
			for (Map.Entry<?, ?> e : map.entrySet()) {
				if (!first) sb.append(',');
				first = false;
				sb.append(json(String.valueOf(e.getKey()))).append(':').append(toJson(e.getValue()));
			}
			return sb.append('}').toString();
		}
		return json(o.toString());
	}
}
