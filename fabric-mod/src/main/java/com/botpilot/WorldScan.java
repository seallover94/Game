package com.botpilot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Turns the world around the player into compact text the AI can reason about. Game thread only. */
final class WorldScan {
	private WorldScan() {}

	private static String id(BlockState s) {
		return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
	}

	private static boolean notable(String id) {
		return id.endsWith("_ore") || id.endsWith("_log") || id.equals("water") || id.equals("lava")
			|| id.contains("chest") || id.equals("crafting_table") || id.contains("furnace") || id.endsWith("_bed")
			|| id.endsWith("_door") || id.equals("spawner") || id.equals("ancient_debris") || id.endsWith("_portal")
			|| id.equals("obsidian") || id.equals("barrel") || id.equals("anvil") || id.equals("enchanting_table")
			|| id.equals("sugar_cane") || id.equals("wheat") || id.equals("carrots") || id.equals("potatoes")
			|| id.equals("pumpkin") || id.equals("melon") || id.equals("hay_block") || id.equals("bell");
	}

	/** Player state, inventory, notable blocks and creatures nearby. */
	static String lookAround(Minecraft mc, int radius) {
		LocalPlayer me = mc.player;
		ClientLevel level = mc.level;
		radius = Math.max(4, Math.min(radius, 48));
		StringBuilder sb = new StringBuilder();
		BlockPos at = me.blockPosition();

		sb.append("You: x=").append(at.getX()).append(" y=").append(at.getY()).append(" z=").append(at.getZ())
			.append(", facing ").append(me.getDirection().getName())
			.append(", health ").append(Math.round(me.getHealth())).append("/20")
			.append(", food ").append(me.getFoodData().getFoodLevel()).append("/20\n");
		sb.append("Dimension: ").append(level.dimension().identifier().getPath())
			.append(", biome: ").append(level.getBiome(at).unwrapKey().map(k -> k.identifier().getPath()).orElse("?"))
			.append(", time: ").append(timeOfDay(level.getOverworldClockTime() % 24000))
			.append(level.isRaining() ? ", raining" : "")
			.append(level.canSeeSky(at) ? ", outdoors" : ", underground/indoors").append('\n');
		sb.append("Holding: ").append(stackName(me.getMainHandItem())).append('\n');

		// Inventory, merged by item.
		Map<String, Integer> inv = new TreeMap<>();
		for (int i = 0; i < me.getInventory().getContainerSize(); i++) {
			ItemStack s = me.getInventory().getItem(i);
			if (!s.isEmpty()) inv.merge(BuiltInRegistries.ITEM.getKey(s.getItem()).getPath(), s.getCount(), Integer::sum);
		}
		sb.append("Inventory: ").append(inv.isEmpty() ? "empty" : inv.toString()).append('\n');

		// Notable blocks: count + nearest position per type.
		Map<String, int[]> nearest = new HashMap<>(); // id -> {x,y,z,dist2,count}
		int ry = Math.min(radius, 16);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -radius; dx <= radius; dx++)
			for (int dz = -radius; dz <= radius; dz++)
				for (int dy = -ry; dy <= ry; dy++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					String id = id(level.getBlockState(p));
					if (!notable(id)) continue;
					int d2 = dx * dx + dy * dy + dz * dz;
					int[] cur = nearest.get(id);
					if (cur == null) nearest.put(id, new int[] {p.getX(), p.getY(), p.getZ(), d2, 1});
					else {
						cur[4]++;
						if (d2 < cur[3]) { cur[0] = p.getX(); cur[1] = p.getY(); cur[2] = p.getZ(); cur[3] = d2; }
					}
				}
		List<Map.Entry<String, int[]>> blocks = new ArrayList<>(nearest.entrySet());
		blocks.sort(Comparator.comparingInt(e -> e.getValue()[3]));
		sb.append("Notable blocks within ").append(radius).append(" (type: count, nearest x y z, distance):\n");
		if (blocks.isEmpty()) sb.append("  none\n");
		for (int i = 0; i < Math.min(30, blocks.size()); i++) {
			int[] v = blocks.get(i).getValue();
			sb.append("  ").append(blocks.get(i).getKey()).append(": ").append(v[4]).append(", nearest ")
				.append(v[0]).append(' ').append(v[1]).append(' ').append(v[2])
				.append(" (").append(Math.round(Math.sqrt(v[3]))).append(" away)\n");
		}

		// Creatures, players and dropped items.
		List<Entity> ents = new ArrayList<>();
		for (Entity e : level.entitiesForRendering())
			if (e != me && e.distanceTo(me) <= radius * 1.5) ents.add(e);
		ents.sort(Comparator.comparingDouble(e -> e.distanceTo(me)));
		sb.append("Entities nearby:\n");
		if (ents.isEmpty()) sb.append("  none\n");
		for (int i = 0; i < Math.min(25, ents.size()); i++) {
			Entity e = ents.get(i);
			String kind = e instanceof Player ? "player " + e.getName().getString()
				: e instanceof ItemEntity item ? "dropped " + stackName(item.getItem())
				: BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath() + (e instanceof Enemy ? " (HOSTILE)" : "");
			BlockPos b = e.blockPosition();
			sb.append("  ").append(kind).append(" at ").append(b.getX()).append(' ').append(b.getY()).append(' ').append(b.getZ())
				.append(" (").append(Math.round(e.distanceTo(me))).append(" away)\n");
		}
		return sb.toString();
	}

	/**
	 * Top-down map centred on the player (north is up). Outdoors it shows the surface and height;
	 * underground it shows a slice at foot level so tunnels and caves are visible.
	 */
	static String map(Minecraft mc, int radius) {
		LocalPlayer me = mc.player;
		ClientLevel level = mc.level;
		radius = Math.max(4, Math.min(radius, 32));
		BlockPos at = me.blockPosition();
		boolean surface = level.canSeeSky(at.above());
		Map<BlockPos, Character> marks = new HashMap<>();
		for (Entity e : level.entitiesForRendering()) {
			if (e == me) continue;
			BlockPos b = e.blockPosition();
			if (Math.abs(b.getX() - at.getX()) <= radius && Math.abs(b.getZ() - at.getZ()) <= radius)
				marks.put(new BlockPos(b.getX(), 0, b.getZ()), e instanceof Player ? 'P' : e instanceof Enemy ? 'M' : 'a');
		}

		StringBuilder sb = new StringBuilder();
		sb.append(surface ? "Surface map" : "Underground slice at your feet (y=" + at.getY() + ")")
			.append(", ").append(radius * 2 + 1).append("x").append(radius * 2 + 1)
			.append(", north=up (-z), east=right (+x). Top-left corner is x=").append(at.getX() - radius)
			.append(" z=").append(at.getZ() - radius).append(". One character = one block.\n");
		int[][] heights = new int[radius * 2 + 1][radius * 2 + 1];
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dz = -radius; dz <= radius; dz++) {
			for (int dx = -radius; dx <= radius; dx++) {
				int x = at.getX() + dx, z = at.getZ() + dz;
				char c;
				if (dx == 0 && dz == 0) c = '@';
				else if (marks.containsKey(new BlockPos(x, 0, z))) c = marks.get(new BlockPos(x, 0, z));
				else if (surface) {
					int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
					heights[dz + radius][dx + radius] = top;
					c = symbol(id(level.getBlockState(p.set(x, top, z))), true);
				} else {
					String feet = id(level.getBlockState(p.set(x, at.getY(), z)));
					String head = id(level.getBlockState(p.set(x, at.getY() + 1, z)));
					boolean feetAir = feet.endsWith("air"), headAir = head.endsWith("air");
					if (feetAir && headAir) c = ' ';
					else if (!feetAir && !headAir) c = symbol(feet, false);
					else c = symbol(feetAir ? head : feet, false);
				}
				sb.append(c);
			}
			sb.append('\n');
		}
		sb.append(surface
			? "Legend: @ you, P player, M hostile mob, a animal, ~ water, ! lava, T tree/leaves, . grass/dirt, : sand/gravel, # stone, * snow/ice, ^ built/other, o ore\n"
			: "Legend: @ you, space = walkable air, # stone/solid, ~ water, ! lava, o ore, T wood, ^ other, P player, M hostile mob\n");

		if (surface) {
			// Coarse height grid (every 4 blocks), relative to your feet: + is higher, - is lower.
			sb.append("Height relative to you, every 4 blocks (same orientation):\n");
			for (int dz = -radius; dz <= radius; dz += 4) {
				for (int dx = -radius; dx <= radius; dx += 4) {
					int h = heights[dz + radius][dx + radius] + 1 - at.getY();
					sb.append(String.format("%4d", h));
				}
				sb.append('\n');
			}
		}
		return sb.toString();
	}

	private static char symbol(String id, boolean surface) {
		if (id.equals("water") || id.contains("kelp") || id.contains("seagrass")) return '~';
		if (id.equals("lava")) return '!';
		if (id.endsWith("_ore") || id.equals("ancient_debris")) return 'o';
		if (id.endsWith("_log") || id.endsWith("_leaves") || id.endsWith("_wood")) return 'T';
		if (id.contains("grass") || id.contains("dirt") || id.equals("podzol") || id.equals("mycelium") || id.contains("farmland") || id.contains("moss")) return '.';
		if (id.contains("sand") || id.equals("gravel") || id.equals("clay")) return ':';
		if (id.contains("snow") || id.contains("ice")) return '*';
		if (id.contains("stone") || id.contains("deepslate") || id.equals("andesite") || id.equals("diorite")
			|| id.equals("granite") || id.equals("tuff") || id.equals("netherrack") || id.equals("calcite")) return '#';
		return surface ? '^' : (id.endsWith("air") ? ' ' : '#');
	}

	private static String stackName(ItemStack s) {
		return s.isEmpty() ? "nothing" : s.getCount() + "x " + BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
	}

	private static String timeOfDay(long t) {
		if (t < 1000) return "sunrise";
		if (t < 12000) return "day";
		if (t < 13000) return "sunset";
		return "night (hostile mobs spawn)";
	}

	static Map<String, Object> summaryFor(Minecraft mc) {
		Map<String, Object> m = new LinkedHashMap<>();
		Vec3 p = mc.player.position();
		m.put("x", p.x);
		m.put("z", p.z);
		return m;
	}
}
