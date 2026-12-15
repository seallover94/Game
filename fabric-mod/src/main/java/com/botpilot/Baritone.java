package com.botpilot;

import java.lang.reflect.Method;

/**
 * Optional bridge to Baritone. Uses reflection so the mod works (with simple walking)
 * when Baritone is not installed, and needs no Baritone jar to build.
 */
final class Baritone {
	private static Boolean available;
	private static boolean configured;

	private Baritone() {}

	static boolean available() {
		if (available == null) {
			try {
				Class.forName("baritone.api.BaritoneAPI");
				available = true;
			} catch (Throwable t) {
				available = false;
			}
		}
		return available;
	}

	/** Runs a Baritone command, e.g. "goto 10 64 20". Returns false if Baritone is missing or rejected it. */
	static boolean execute(String command) {
		if (!available()) return false;
		try {
			if (!configured) {
				configured = true;
				// Human-like look: these settings exist in recent Baritone builds; ignored if not.
				for (String s : new String[] {"smoothLook true", "smoothLookTicks 8", "freeLook false", "chatControl false"}) {
					try { run("set " + s); } catch (Throwable ignored) { }
				}
			}
			return run(command);
		} catch (Throwable t) {
			BotPilot.LOG.warn("Baritone command failed: {}", command, t);
			return false;
		}
	}

	/** True while a Baritone process (goto, follow, mine...) is in control. */
	static boolean isActive() {
		if (!available()) return false;
		try {
			Class<?> api = Class.forName("baritone.api.BaritoneAPI");
			Object provider = api.getMethod("getProvider").invoke(null);
			Object baritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
			Object pcm = baritone.getClass().getMethod("getPathingControlManager").invoke(baritone);
			Object current = pcm.getClass().getMethod("mostRecentInControl").invoke(pcm);
			return current instanceof java.util.Optional<?> o && o.isPresent();
		} catch (Throwable t) {
			return true; // can't tell: assume busy until told to stop
		}
	}

	private static boolean run(String command) throws Exception {
		Class<?> api = Class.forName("baritone.api.BaritoneAPI");
		Object provider = api.getMethod("getProvider").invoke(null);
		Object baritone = provider.getClass().getMethod("getPrimaryBaritone").invoke(provider);
		Object manager = baritone.getClass().getMethod("getCommandManager").invoke(baritone);
		Method exec = manager.getClass().getMethod("execute", String.class);
		Object ok = exec.invoke(manager, command);
		return !(ok instanceof Boolean b) || b;
	}
}
