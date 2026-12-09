package com.sbvision.mod;

import com.sbvision.SkyBlockMod;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Listens to incoming chat messages to detect SkyBlock game events:
 * skill XP gains, item pickups, coin rewards, level ups, etc.
 */
public class ChatListener {
    private static final Logger LOG = LoggerFactory.getLogger(ChatListener.class);

    private static final Pattern SKILL_XP = Pattern.compile("\\+([\\d,.]+) (.+?) \\(([\\d,.]+)/([\\d,.]+)\\)");
    private static final Pattern COINS_GAIN = Pattern.compile("\\+([\\d,.]+) coins?", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM_DROP = Pattern.compile("RARE DROP! (.+?) \\((.+?)\\)");
    private static final Pattern LEVEL_UP = Pattern.compile("SKILL LEVEL UP (.+?) (\\d+)");
    private static final Pattern COLLECTION = Pattern.compile("COLLECTION (.+?) (\\w+)");
    private static final Pattern COMMISSION = Pattern.compile("Commission Complete!");

    public static void register() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            String text = stripCodes(message.getString());
            processMessage(text);
        });
    }

    private static void processMessage(String text) {
        if (text.isBlank()) return;
        var mod = SkyBlockMod.getInstance();
        if (mod == null) return;

        // Skill XP
        Matcher m = SKILL_XP.matcher(text);
        if (m.find()) {
            String xpStr = m.group(1);
            String skill = m.group(2);
            LOG.debug("Skill XP: {} +{}", skill, xpStr);
        }

        // Coins gained
        m = COINS_GAIN.matcher(text);
        if (m.find()) {
            double coins = parseNumber(m.group(1));
            LOG.debug("Coins gained: {}", coins);
        }

        // Rare item drops
        m = ITEM_DROP.matcher(text);
        if (m.find()) {
            String item = m.group(1);
            String rarity = m.group(2);
            LOG.info("Rare drop: {} ({})", item, rarity);
        }

        // Level up
        m = LEVEL_UP.matcher(text);
        if (m.find()) {
            String skill = m.group(1);
            int level = Integer.parseInt(m.group(2));
            LOG.info("Level up: {} -> {}", skill, level);
        }

        // Commission complete
        if (text.contains("Commission Complete")) {
            LOG.info("Commission completed!");
        }
    }

    private static double parseNumber(String s) {
        try {
            return Double.parseDouble(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String stripCodes(String s) {
        return s.replaceAll("§[0-9a-fk-or]", "");
    }
}
