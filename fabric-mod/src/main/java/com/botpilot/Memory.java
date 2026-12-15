package com.botpilot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Long-term memory, saved per world/server in config/botpilot-memory/.
 * - places: named spots (home, "my cave", "iron vein") the AI or you saved
 * - seen:   useful blocks noticed automatically while playing (chests, furnaces, beds, portals, ores)
 * - trail:  breadcrumbs of everywhere the player has walked, so the AI can find its way back
 *           through caves the same way it came, even without Baritone.
 * All methods run on the game thread.
 */
final class Memory {
	static final class Place {
		String name, dim, note;
		int x, y, z;
		long time;
	}

	static final class Data {
		Map<String, Place> places = new LinkedHashMap<>();
		Map<String, Place> seen = new LinkedHashMap<>();   // key "type@x,y,z"
		List<int[]> trail = new ArrayList<>();             // {x,y,z,dimHash}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int TRAIL_STEP = 6, TRAIL_MAX = 4000, SEEN_MAX = 600;

	private final Path dir;
	private Data data = new Data();
	private String worldKey;
	private boolean dirty;
	private long lastSave, lastScan;

	Memory(Path configDir) {
		this.dir = configDir.resolve("botpilot-memory");
	}

	// ---------- lifecycle ----------

	/** Call every tick: loads the right world's memory, drops breadcrumbs, notices things, saves now and then. */
	void tick(Minecraft mc) {
		if (mc.player == null || mc.level == null) { save(); worldKey = null; return; }
		String key = worldKey(mc);
		if (!key.equals(worldKey)) { save(); load(key); }

		LocalPlayer me = mc.player;
		BlockPos at = me.blockPosition();
		int dim = dim(mc.level).hashCode();
		int[] last = data.trail.isEmpty() ? null : data.trail.get(data.trail.size() - 1);
		if (last == null || last[3] != dim || dist2(last, at) >= TRAIL_STEP * TRAIL_STEP) {
			data.trail.add(new int[] {at.getX(), at.getY(), at.getZ(), dim});
			if (data.trail.size() > TRAIL_MAX) data.trail.subList(0, data.trail.size() - TRAIL_MAX).clear();
			dirty = true;
		}

		long now = System.currentTimeMillis();
		if (now - lastScan > 8000) { lastScan = now; notice(mc); }
		if (dirty && now - lastSave > 30000) save();
	}

	private static String worldKey(Minecraft mc) {
		if (mc.getSingleplayerServer() != null) return "sp-" + mc.getSingleplayerServer().getWorldData().getLevelName();
		ServerData s = mc.getCurrentServer();
		return "mp-" + (s == null ? "unknown" : s.ip);
	}

	private static String dim(ClientLevel level) {
		return level.dimension().identifier().getPath();
	}

	private void load(String key) {
		worldKey = key;
		data = new Data();
		try {
			Path f = file(key);
			if (Files.exists(f)) {
				Data d = GSON.fromJson(Files.readString(f), Data.class);
				if (d != null) data = d;
				if (data.places == null) data.places = new LinkedHashMap<>();
				if (data.seen == null) data.seen = new LinkedHashMap<>();
				if (data.trail == null) data.trail = new ArrayList<>();
			}
		} catch (Exception e) {
			BotPilot.LOG.warn("Could not read BotPilot memory for {}", key, e);
		}
	}

	void save() {
		lastSave = System.currentTimeMillis();
		if (!dirty || worldKey == null) return;
		try {
			Files.createDirectories(dir);
			Files.writeString(file(worldKey), GSON.toJson(data));
			dirty = false;
		} catch (Exception e) {
			BotPilot.LOG.warn("Could not save BotPilot memory", e);
		}
	}

	private Path file(String key) {
		return dir.resolve(key.replaceAll("[^A-Za-z0-9._-]", "_") + ".json");
	}

	// ---------- automatic noticing ----------

	private static String usefulType(String id) {
		if (id.contains("chest") || id.equals("barrel") || id.contains("shulker_box")) return "storage";
		if (id.equals("crafting_table") || id.contains("furnace") || id.equals("smoker") || id.equals("anvil")
			|| id.equals("enchanting_table") || id.equals("brewing_stand") || id.equals("smithing_table")) return id;
		if (id.endsWith("_bed")) return "bed";
		if (id.endsWith("_portal") || id.equals("end_portal_frame")) return id;
		if (id.equals("spawner")) return "spawner";
		if (id.endsWith("_ore") || id.equals("ancient_debris")) return id.replace("deepslate_", "");
		return null;
	}

	private void notice(Minecraft mc) {
		ClientLevel level = mc.level;
		BlockPos at = mc.player.blockPosition();
		String dim = dim(level);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -16; dx <= 16; dx++)
			for (int dz = -16; dz <= 16; dz++)
				for (int dy = -10; dy <= 10; dy++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					String id = BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).getPath();
					String type = usefulType(id);
					if (type == null) continue;
					// Ores: one entry per vein (anything within 6 blocks counts as the same vein).
					if (type.endsWith("_ore") || type.equals("ancient_debris")) {
						boolean known = false;
						for (Place s : data.seen.values())
							if (s.name.equals(type) && s.dim.equals(dim) && Math.abs(s.x - p.getX()) + Math.abs(s.y - p.getY()) + Math.abs(s.z - p.getZ()) < 6) { known = true; break; }
						if (known) continue;
					}
					String key = type + "@" + p.getX() + "," + p.getY() + "," + p.getZ();
					if (data.seen.containsKey(key)) continue;
					Place s = new Place();
					s.name = type; s.dim = dim; s.x = p.getX(); s.y = p.getY(); s.z = p.getZ(); s.time = System.currentTimeMillis();
					data.seen.put(key, s);
					dirty = true;
				}
		// Forget things that were mined/removed, and cap the list (oldest first).
		data.seen.values().removeIf(s -> s.dim.equals(dim) && Math.abs(s.x - at.getX()) <= 16 && Math.abs(s.z - at.getZ()) <= 16
			&& Math.abs(s.y - at.getY()) <= 10 && usefulType(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p.set(s.x, s.y, s.z)).getBlock()).getPath()) == null);
		while (data.seen.size() > SEEN_MAX) data.seen.remove(data.seen.keySet().iterator().next());
	}

	// ---------- used by the AI ----------

	String remember(Minecraft mc, String name, String note, Integer x, Integer y, Integer z) {
		BlockPos at = mc.player.blockPosition();
		Place p = new Place();
		p.name = name.strip(); p.note = note; p.dim = dim(mc.level); p.time = System.currentTimeMillis();
		p.x = x != null ? x : at.getX(); p.y = y != null ? y : at.getY(); p.z = z != null ? z : at.getZ();
		data.places.put(p.name.toLowerCase(), p);
		dirty = true;
		save();
		return "Remembered \"" + p.name + "\" at " + p.x + " " + p.y + " " + p.z + " (" + p.dim + ").";
	}

	String forget(String name) {
		Place removed = data.places.remove(name.strip().toLowerCase());
		dirty = true;
		return removed == null ? "No saved place called \"" + name + "\"." : "Forgot \"" + removed.name + "\".";
	}

	Place place(String name) {
		return data.places.get(name.strip().toLowerCase());
	}

	/** Everything worth knowing, nearest first, for the AI or the panel. */
	String recall(Minecraft mc, String filter) {
		BlockPos at = mc.player.blockPosition();
		String dim = dim(mc.level);
		String f = filter == null ? "" : filter.toLowerCase().strip();
		StringBuilder sb = new StringBuilder("You are at " + at.getX() + " " + at.getY() + " " + at.getZ() + " in the " + dim + ".\n");

		sb.append("Saved places:\n");
		List<Place> places = new ArrayList<>(data.places.values());
		places.removeIf(p -> !f.isEmpty() && !(p.name.toLowerCase().contains(f) || (p.note != null && p.note.toLowerCase().contains(f))));
		places.sort(Comparator.comparingDouble(p -> distance(p, at, dim)));
		if (places.isEmpty()) sb.append("  none\n");
		for (Place p : places) sb.append("  ").append(line(p, at, dim)).append(p.note == null || p.note.isBlank() ? "" : " — " + p.note).append('\n');

		Map<String, List<Place>> byType = new HashMap<>();
		for (Place s : data.seen.values())
			if (f.isEmpty() || s.name.contains(f)) byType.computeIfAbsent(s.name, k -> new ArrayList<>()).add(s);
		sb.append("Things noticed while exploring (nearest 3 of each):\n");
		if (byType.isEmpty()) sb.append("  none yet\n");
		byType.keySet().stream().sorted().forEach(type -> {
			List<Place> list = byType.get(type);
			list.sort(Comparator.comparingDouble(p -> distance(p, at, dim)));
			sb.append("  ").append(type).append(" (").append(list.size()).append(" known): ");
			for (int i = 0; i < Math.min(3, list.size()); i++)
				sb.append(i > 0 ? "; " : "").append(list.get(i).x).append(' ').append(list.get(i).y).append(' ').append(list.get(i).z)
					.append(list.get(i).dim.equals(dim) ? " (" + Math.round(distance(list.get(i), at, dim)) + " away)" : " (" + list.get(i).dim + ")");
			sb.append('\n');
		});
		sb.append("Breadcrumb trail: ").append(data.trail.size()).append(" points walked (use go_to_place to retrace them).\n");
		return sb.toString();
	}

	/** Short list of saved places to give the AI at the start of each goal. */
	String briefing(Minecraft mc) {
		if (data.places.isEmpty()) return "No saved places yet.";
		BlockPos at = mc.player.blockPosition();
		String dim = dim(mc.level);
		StringBuilder sb = new StringBuilder("Saved places: ");
		boolean first = true;
		for (Place p : data.places.values()) {
			sb.append(first ? "" : "; ").append(line(p, at, dim));
			first = false;
		}
		return sb.toString();
	}

	private static String line(Place p, BlockPos at, String dim) {
		return p.name + " at " + p.x + " " + p.y + " " + p.z
			+ (p.dim.equals(dim) ? " (" + Math.round(distance(p, at, dim)) + " away)" : " (in the " + p.dim + ")");
	}

	private static double distance(Place p, BlockPos at, String dim) {
		if (!p.dim.equals(dim)) return 1e9;
		double dx = p.x - at.getX(), dy = p.y - at.getY(), dz = p.z - at.getZ();
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	private static int dist2(int[] a, BlockPos b) {
		int dx = a[0] - b.getX(), dy = a[1] - b.getY(), dz = a[2] - b.getZ();
		return dx * dx + dy * dy + dz * dz;
	}

	/**
	 * A walkable route from here to the target along places the player has actually been:
	 * breadcrumbs are linked to the next one walked and to any other crumb within 8 blocks,
	 * then the shortest chain is found. Returns waypoints (excluding the start), or null if the
	 * trail never got near the target.
	 */
	List<int[]> routeTo(Minecraft mc, int tx, int ty, int tz) {
		int dim = dim(mc.level).hashCode();
		List<int[]> pts = new ArrayList<>();
		for (int[] t : data.trail) if (t[3] == dim) pts.add(t);
		if (pts.size() < 2) return null;
		BlockPos at = mc.player.blockPosition();
		int start = nearest(pts, at.getX(), at.getY(), at.getZ());
		int goal = nearest(pts, tx, ty, tz);
		if (d(pts.get(goal), tx, ty, tz) > 24 * 24) return null;

		// Neighbours: walked consecutively, or close together.
		int n = pts.size();
		List<List<Integer>> adj = new ArrayList<>(n);
		for (int i = 0; i < n; i++) adj.add(new ArrayList<>());
		for (int i = 0; i + 1 < n; i++) { adj.get(i).add(i + 1); adj.get(i + 1).add(i); }
		Map<Long, List<Integer>> grid = new HashMap<>();
		for (int i = 0; i < n; i++) grid.computeIfAbsent(cell(pts.get(i)), k -> new ArrayList<>()).add(i);
		for (int i = 0; i < n; i++) {
			int[] p = pts.get(i);
			for (int gx = -1; gx <= 1; gx++) for (int gy = -1; gy <= 1; gy++) for (int gz = -1; gz <= 1; gz++) {
				List<Integer> c = grid.get(cellKey((p[0] >> 3) + gx, (p[1] >> 3) + gy, (p[2] >> 3) + gz));
				if (c != null) for (int j : c) if (j != i && d(pts.get(j), p[0], p[1], p[2]) <= 64) adj.get(i).add(j);
			}
		}

		// Dijkstra.
		double[] dist = new double[n];
		int[] prev = new int[n];
		java.util.Arrays.fill(dist, Double.MAX_VALUE);
		java.util.Arrays.fill(prev, -1);
		dist[start] = 0;
		PriorityQueue<double[]> pq = new PriorityQueue<>(Comparator.comparingDouble(a -> a[0]));
		pq.add(new double[] {0, start});
		while (!pq.isEmpty()) {
			double[] cur = pq.poll();
			int u = (int) cur[1];
			if (cur[0] > dist[u]) continue;
			if (u == goal) break;
			for (int v : adj.get(u)) {
				int[] a = pts.get(u), b = pts.get(v);
				double nd = dist[u] + Math.sqrt(d(b, a[0], a[1], a[2]));
				if (nd < dist[v]) { dist[v] = nd; prev[v] = u; pq.add(new double[] {nd, v}); }
			}
		}
		if (dist[goal] == Double.MAX_VALUE) return null;
		ArrayDeque<int[]> route = new ArrayDeque<>();
		for (int v = goal; v != -1 && v != start; v = prev[v]) route.addFirst(pts.get(v));
		route.addLast(new int[] {tx, ty, tz, dim});
		return new ArrayList<>(route);
	}

	private static int nearest(List<int[]> pts, int x, int y, int z) {
		int best = 0;
		long bd = Long.MAX_VALUE;
		for (int i = 0; i < pts.size(); i++) { long dd = d(pts.get(i), x, y, z); if (dd < bd) { bd = dd; best = i; } }
		return best;
	}

	private static long d(int[] p, int x, int y, int z) {
		long dx = p[0] - x, dy = p[1] - y, dz = p[2] - z;
		return dx * dx + dy * dy + dz * dz;
	}

	private static long cell(int[] p) { return cellKey(p[0] >> 3, p[1] >> 3, p[2] >> 3); }
	private static long cellKey(int x, int y, int z) { return ((long) x & 0x1FFFFF) << 42 | ((long) y & 0x1FFFFF) << 21 | ((long) z & 0x1FFFFF); }
}
