package com.sbvision.mod;

import com.sbvision.SkyBlockMod;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ChatListener {
    private static final Logger LOG = LoggerFactory.getLogger(ChatListener.class);

    public static void register() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            var mod = SkyBlockMod.getInstance();
            if (mod == null || mod.chatParser() == null) return;

            String text = message.getString();
            var events = mod.chatParser().parse(text);

            for (var event : events) {
                LOG.debug("Chat event: {} {}", event.type(), event.data());
            }
        });
    }
}
