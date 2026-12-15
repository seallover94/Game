# BotPilot (Fabric mod, Minecraft 26.2)

Drives **your own character** from a private web panel. Tell the AI broad goals in plain English ("get me 10 logs, then find flat land near water") and it scans the area, reads the map, and carries them out. Direct commands (goto, come, follow, mine) work too. Head turning is smooth and eased, like a real player.

## Install
1. Install [Fabric Loader](https://fabricmc.net/use/) for Minecraft **26.2** and put **Fabric API** in `.minecraft/mods`.
2. Put `botpilot-1.0.0.jar` in `.minecraft/mods`. (Build it with `./gradlew build` using Java 25, or download it from the "Build BotPilot mod" GitHub Action's artifacts.)
3. Optional but recommended: install **Baritone** for 26.2. With it, BotPilot gets real pathfinding (around walls, up hills, through caves) and `mine`. Without it, BotPilot walks in straight lines, sprints, and hops up 1-block steps.

## Use
1. Join a world. A green **[Click to open your control panel]** link appears in chat: click it (confirm "Yes"). Your browser opens the private panel. That's it.
2. Use the buttons or type:

| Command | What it does |
|---|---|
| `goto x y z` / `goto x z` | Walk there |
| `come [player]` | Walk to a player (nearest if no name) |
| `follow [player]` | Keep following a player |
| `mine <block>` | Mine that block type (needs Baritone) |
| `stop` | Stop |
| `pos` | Show your position |

### AI mode ("Tell the AI")
Click **AI settings** in the panel and paste a Claude API key (from platform.claude.com → Settings → API keys). The key is stored only on your PC in `.minecraft/config/botpilot-ai-key.txt`. Then type goals like:
- "chop 16 logs and bring them back here"
- "look around and tell me what's nearby"
- "find a cave entrance and mine any iron you see"
- "follow Steve" / "stop"

The AI looks around (blocks, ores, mobs, inventory), reads a top-down map of the terrain or caves, then walks, mines and runs Baritone commands step by step, reporting in the log. **Stop** cancels it; **New AI chat** makes it forget the conversation. Each goal uses your Claude account (Claude Opus 5.5). Click **Map** to see the same map the AI sees.

### It can see your screen
The AI can take a look at your game screen when it needs to (the 3D view, hotbar, chat, and any minimap
mod you run, such as Xaero's Minimap or JourneyMap). Put a waypoint ping on your minimap and tell it
"go to the ping" or "go to the waypoint called Cave": it reads the marker off the screen and heads there.
Each look costs a bit more than a normal step, so it only does it when the picture matters.

### Memory
BotPilot remembers each world (saved in `.minecraft/config/botpilot-memory/`), even after you quit:
- **Saved places**: say "save this spot as my cave" or "remember this as home". Then "go back to my cave" works later.
- **Things it notices**: while you play, it automatically records chests, furnaces, crafting tables, beds, portals, spawners and ore veins it sees, with coordinates. Ask "where's the nearest iron?".
- **Breadcrumbs**: it records the path you walk, so it can find its way back through caves the same way it came.

Click **Memory** in the panel to see everything it remembers.

**Press S, A or D (or W/space while idle) to take back control instantly.**

## Privacy
The panel server listens on `127.0.0.1` only (nothing else on your network can reach it), only accepts the GitHub Pages site or itself as origin, and every request needs your secret token stored in `.minecraft/config/botpilot-token.txt`. Delete that file and restart Minecraft to get a new token. If the GitHub Pages site isn't set up, use the `http://127.0.0.1:3100/#...` link instead.

Use it in single-player or on servers that allow automation; many servers ban bots/macros.
