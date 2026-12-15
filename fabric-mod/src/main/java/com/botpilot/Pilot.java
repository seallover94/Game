package com.botpilot;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Drives the local player. Uses Baritone when present; otherwise a simple built-in walker
 * (straight line, sprint, jump over 1-block steps) with smooth, eased head turning.
 * Physically pressing a movement key (W/A/S/D/space) cancels whatever it is doing.
 */
final class Pilot {
	private enum Mode { IDLE, GOTO, FOLLOW }

	private final Random random = new Random();
	private Mode mode = Mode.IDLE;
	private Vec3 target;
	private String followName;
	private boolean baritoneBusy;
	private int baritoneStartTick;
	private boolean keysHeld;

	// ---------- commands from the panel ----------

	/** Runs a panel line. Returns a reply for the log, or null. Game thread only. */
	String handle(Minecraft mc, String text) {
		LocalPlayer me = mc.player;
		if (me == null) return "Not in a world yet.";
		String[] a = text.trim().split("\\s+");
		String cmd = a[0].toLowerCase();

		switch (cmd) {
			case "stop":
				stop(mc);
				return "Stopped.";
			case "pos": {
				Vec3 p = me.position();
				return "I'm at " + (int) Math.floor(p.x) + " " + (int) Math.floor(p.y) + " " + (int) Math.floor(p.z);
			}
			case "goto": {
				if (a.length != 3 && a.length != 4) return "Usage: goto x y z  (or goto x z)";
				try {
					double x = Double.parseDouble(a[1]);
					double z = Double.parseDouble(a[a.length - 1]);
					Double y = a.length == 4 ? Double.parseDouble(a[2]) : null;
					stop(mc);
					if (Baritone.execute(y != null ? "goto " + a[1] + " " + a[2] + " " + a[3] : "goto " + a[1] + " " + a[2])) {
						startBaritone(mc);
						return "Going to " + String.join(" ", List.of(a).subList(1, a.length)) + " (Baritone).";
					}
					target = new Vec3(x + 0.5, y == null ? me.getY() : y, z + 0.5);
					mode = Mode.GOTO;
					return "Walking to " + String.join(" ", List.of(a).subList(1, a.length)) + ".";
				} catch (NumberFormatException e) {
					return "Usage: goto x y z";
				}
			}
			case "come":
			case "follow": {
				AbstractClientPlayer who = findPlayer(mc, a.length > 1 ? a[1] : null);
				if (who == null) return "I can't see " + (a.length > 1 ? a[1] : "any other player") + ".";
				stop(mc);
				String name = who.getName().getString();
				if (cmd.equals("follow")) {
					if (Baritone.execute("follow player " + name)) { startBaritone(mc); return "Following " + name + " (Baritone)."; }
					followName = name;
					mode = Mode.FOLLOW;
					return "Following " + name + ".";
				}
				Vec3 p = who.position();
				if (Baritone.execute("goto " + (int) Math.floor(p.x) + " " + (int) Math.floor(p.y) + " " + (int) Math.floor(p.z))) {
					startBaritone(mc);
					return "Coming to " + name + " (Baritone).";
				}
				target = p;
				mode = Mode.GOTO;
				return "Coming to " + name + ".";
			}
			case "mine": {
				if (a.length < 2) return "Usage: mine <block>, e.g. mine oak_log";
				stop(mc);
				if (Baritone.execute("mine " + a[1])) { startBaritone(mc); return "Mining " + a[1] + " (Baritone)."; }
				return "Mining needs Baritone installed.";
			}
			default:
				// Not a command: say it in chat (or run it, if it starts with /).
				if (text.startsWith("/")) me.connection.sendCommand(text.substring(1));
				else me.connection.sendChat(text);
				return null;
		}
	}

	private void startBaritone(Minecraft mc) {
		baritoneBusy = true;
		baritoneStartTick = mc.player.tickCount;
	}

	private AbstractClientPlayer findPlayer(Minecraft mc, String name) {
		AbstractClientPlayer best = null;
		double bestDist = Double.MAX_VALUE;
		for (AbstractClientPlayer p : mc.level.players()) {
			if (p == mc.player) continue;
			String n = p.getName().getString();
			if (name != null && !name.isBlank()) {
				if (n.equalsIgnoreCase(name)) return p;
				continue;
			}
			double d = p.distanceToSqr(mc.player);
			if (d < bestDist) { bestDist = d; best = p; }
		}
		return best;
	}

	/** True while walking/following or while Baritone is working. */
	boolean isBusy() {
		return mode != Mode.IDLE || baritoneBusy;
	}

	/** Runs any Baritone command (e.g. "mine 16 oak_log", "explore", "farm"). Game thread only. */
	String baritone(Minecraft mc, String command) {
		if (!Baritone.available()) return "Baritone is not installed, so that isn't available.";
		stop(mc);
		if (!Baritone.execute(command)) return "Baritone rejected: " + command;
		startBaritone(mc);
		return "Baritone: " + command;
	}

	void stop(Minecraft mc) {
		if (baritoneBusy) { Baritone.execute("stop"); baritoneBusy = false; }
		mode = Mode.IDLE;
		target = null;
		followName = null;
		releaseKeys(mc);
	}

	// ---------- per-tick driving ----------

	void tick(Minecraft mc) {
		LocalPlayer me = mc.player;
		if (me == null) { mode = Mode.IDLE; keysHeld = false; baritoneBusy = false; return; }

		// You take over the moment you touch a movement key.
		if ((mode != Mode.IDLE || baritoneBusy) && userPressedMovement(mc)) {
			stop(mc);
			me.sendSystemMessage(net.minecraft.network.chat.Component.literal("[BotPilot] You took control; stopped."));
			return;
		}
		// Notice when Baritone has finished (give it a second to start first).
		if (baritoneBusy && me.tickCount - baritoneStartTick > 20 && me.tickCount % 10 == 0 && !Baritone.isActive())
			baritoneBusy = false;
		if (mode == Mode.IDLE) return;
		if (mc.gui.screen() != null) { releaseKeys(mc); return; } // paused / inventory open

		double stopAt = 1.0;
		if (mode == Mode.FOLLOW) {
			AbstractClientPlayer who = findPlayer(mc, followName);
			if (who == null) { stop(mc); return; }
			target = who.position();
			stopAt = 3.0;
		}

		double dx = target.x - me.getX(), dz = target.z - me.getZ();
		double dist = Math.sqrt(dx * dx + dz * dz);
		if (dist < stopAt) {
			releaseKeys(mc);
			if (mode == Mode.GOTO) { mode = Mode.IDLE; target = null; }
			return;
		}

		// Smooth, eased turn toward the target, with a little hand wobble.
		float wantYaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
		float yawDiff = Mth.wrapDegrees(wantYaw - me.getYRot());
		float step = Mth.clamp(Math.abs(yawDiff) * 0.3f, Math.min(Math.abs(yawDiff), 2.5f), 25f);
		float wobble = (random.nextFloat() - 0.5f) * 0.6f;
		me.setYRot(me.getYRot() + Math.copySign(step, yawDiff) + wobble);
		float pitchDiff = 5f - me.getXRot(); // relax the head to look slightly down the path
		me.setXRot(me.getXRot() + pitchDiff * 0.15f);

		// Only walk once roughly facing the target, so turns don't look like strafing.
		boolean facing = Math.abs(yawDiff) < 35f;
		mc.options.keyUp.setDown(facing);
		mc.options.keySprint.setDown(facing && dist > 6 && Math.abs(yawDiff) < 15f);
		mc.options.keyJump.setDown(facing && me.horizontalCollision && me.onGround());
		keysHeld = true;
	}

	private boolean userPressedMovement(Minecraft mc) {
		KeyMapping[] keys = {mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight};
		for (KeyMapping k : keys) if (physicallyDown(mc, k)) return true;
		// W and space are ones we press too, so only count them while we aren't holding them.
		return !keysHeld && !baritoneBusy && (physicallyDown(mc, mc.options.keyUp) || physicallyDown(mc, mc.options.keyJump));
	}

	private static boolean physicallyDown(Minecraft mc, KeyMapping k) {
		InputConstants.Key key = InputConstants.getKey(k.saveString());
		if (key.getType() != InputConstants.Type.KEYSYM) return false;
		return InputConstants.isKeyDown(mc.getWindow(), key.getValue());
	}

	private void releaseKeys(Minecraft mc) {
		if (!keysHeld) return;
		mc.options.keyUp.setDown(false);
		mc.options.keySprint.setDown(false);
		mc.options.keyJump.setDown(false);
		keysHeld = false;
	}

	// ---------- status for the panel ----------

	Map<String, Object> status(Minecraft mc) {
		LocalPlayer me = mc.player;
		Map<String, Object> s = new LinkedHashMap<>();
		Vec3 p = me.position();
		s.put("pos", new int[] {(int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(p.z)});
		s.put("health", Math.round(me.getHealth()));
		s.put("food", me.getFoodData().getFoodLevel());
		s.put("moving", mode != Mode.IDLE || baritoneBusy);
		s.put("baritone", Baritone.available());
		List<String> players = new ArrayList<>();
		for (AbstractClientPlayer pl : mc.level.players()) if (pl != me) players.add(pl.getName().getString());
		s.put("players", players);
		return s;
	}
}
