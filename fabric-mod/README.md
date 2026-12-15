# BotPilot (Fabric mod, Minecraft 26.2)

Drives **your own character** from a private web panel: go to coordinates, come to / follow a player, mine blocks, and chat. Head turning is smooth and eased, like a real player.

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
| anything else | Sent as chat (`/commands` work too) |

**Press S, A or D (or W/space while idle) to take back control instantly.**

## Privacy
The panel server listens on `127.0.0.1` only (nothing else on your network can reach it), only accepts the GitHub Pages site or itself as origin, and every request needs your secret token stored in `.minecraft/config/botpilot-token.txt`. Delete that file and restart Minecraft to get a new token. If the GitHub Pages site isn't set up, use the `http://127.0.0.1:3100/#...` link instead.

Use it in single-player or on servers that allow automation; many servers ban bots/macros.
