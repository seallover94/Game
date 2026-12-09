package com.sbvision.mod;

import com.sbvision.brain.GameSituation;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.recognition.Activity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads game state directly from Minecraft client — no screen capture needed.
 * Extracts player location, activity, inventory, coins, and SkyBlock-specific
 * data from the scoreboard sidebar.
 */
public class GameStateReader {
    private static final Logger LOG = LoggerFactory.getLogger(GameStateReader.class);
    private static final Pattern COINS_PATTERN = Pattern.compile("([\\d,]+(?:\\.\\d+)?)(?: Coins)?");
    private static final Pattern LOCATION_PATTERN = Pattern.compile("\\u23e3 (.+)");

    private final KnowledgeBase knowledge;
    private GameSituation currentSituation = GameSituation.unknown();
    private String currentArea = "";
    private String currentIsland = "";
    private double purseCoins;
    private Activity detectedActivity = Activity.IDLE;

    public GameStateReader(KnowledgeBase knowledge) {
        this.knowledge = Objects.requireNonNull(knowledge);
    }

    public void update(Minecraft client) {
        if (client.player == null || client.world == null) {
            currentSituation = GameSituation.unknown();
            return;
        }

        LocalPlayer player = client.player;
        World world = client.world;

        readScoreboard(player);
        detectedActivity = detectActivity(player, world);
        int filledSlots = countFilledSlots(player);
        boolean invFull = filledSlots >= 36;

        currentSituation = new GameSituation(
                detectedActivity,
                0.95,
                currentArea,
                purseCoins,
                0,
                filledSlots,
                invFull,
                getEquipment(player)
        );
    }

    private void readScoreboard(LocalPlayer player) {
        Scoreboard scoreboard = player.getScoreboard();
        if (scoreboard == null) return;

        Objective sidebar = scoreboard.getObjectiveForSlot(
                net.minecraft.scoreboard.ScoreboardDisplaySlot.SIDEBAR);
        if (sidebar == null) return;

        List<String> lines = new ArrayList<>();
        for (var entry : scoreboard.getScoreboardEntries(sidebar)) {
            Team team = scoreboard.getScoreHolderTeam(entry.owner());
            String line = "";
            if (team != null) {
                line = team.getPrefix().getString() + team.getSuffix().getString();
            }
            line = stripColorCodes(line).trim();
            if (!line.isEmpty()) lines.add(line);
        }

        for (String line : lines) {
            Matcher locMatch = LOCATION_PATTERN.matcher(line);
            if (locMatch.find()) {
                currentArea = locMatch.group(1).trim();
            }
            if (line.contains("Purse:") || line.contains("Piggy:")) {
                Matcher m = COINS_PATTERN.matcher(line.substring(line.indexOf(':') + 1).trim());
                if (m.find()) {
                    purseCoins = parseCoins(m.group(1));
                }
            }
            if (line.contains("Island")) {
                currentIsland = line.trim();
            }
        }
    }

    private Activity detectActivity(LocalPlayer player, World world) {
        ItemStack mainHand = player.getMainHandStack();
        if (mainHand.isEmpty()) return Activity.IDLE;

        String itemId = Registries.ITEM.getId(mainHand.getItem()).toString();

        if (itemId.contains("pickaxe") || itemId.contains("drill")) {
            if (player.handSwinging) return Activity.MINING;
            return Activity.IDLE;
        }
        if (itemId.contains("fishing_rod") || itemId.contains("rod")) {
            if (player.fishHook != null) return Activity.FISHING;
            return Activity.IDLE;
        }
        if (itemId.contains("hoe")) {
            if (player.handSwinging) return Activity.FARMING;
            return Activity.IDLE;
        }
        if (itemId.contains("sword") || itemId.contains("bow") || itemId.contains("axe")) {
            List<Monster> nearby = world.getEntitiesByClass(
                    Monster.class,
                    player.getBoundingBox().expand(10),
                    e -> true);
            if (!nearby.isEmpty()) return Activity.COMBAT;
        }

        return Activity.IDLE;
    }

    private int countFilledSlots(LocalPlayer player) {
        int filled = 0;
        for (int i = 0; i < player.getInventory().size(); i++) {
            if (!player.getInventory().getStack(i).isEmpty()) filled++;
        }
        return filled;
    }

    private List<String> getEquipment(LocalPlayer player) {
        List<String> equipment = new ArrayList<>();
        for (var stack : player.getArmorItems()) {
            if (!stack.isEmpty()) {
                equipment.add(Registries.ITEM.getId(stack.getItem()).toString());
            }
        }
        ItemStack main = player.getMainHandStack();
        if (!main.isEmpty()) {
            equipment.add(Registries.ITEM.getId(main.getItem()).toString());
        }
        return equipment;
    }

    private static double parseCoins(String s) {
        try {
            return Double.parseDouble(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String stripColorCodes(String s) {
        return s.replaceAll("§[0-9a-fk-or]", "");
    }

    public GameSituation currentSituation() { return currentSituation; }
    public String currentArea() { return currentArea; }
    public String currentIsland() { return currentIsland; }
    public double purseCoins() { return purseCoins; }
    public Activity detectedActivity() { return detectedActivity; }
}
