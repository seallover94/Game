package com.sbvision.mod;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Controls the player through direct Minecraft client actions —
 * replaces the old AWT Robot approach with real game inputs.
 */
public class PlayerController {
    private static final Logger LOG = LoggerFactory.getLogger(PlayerController.class);

    private boolean autoMining;
    private boolean autoFishing;
    private boolean autoFarming;
    private BlockPos miningTarget;

    public void startMining() {
        autoMining = true;
        LOG.info("Auto-mining started");
    }

    public void stopMining() {
        autoMining = false;
        LOG.info("Auto-mining stopped");
    }

    public void startFishing() {
        autoFishing = true;
        LOG.info("Auto-fishing started");
    }

    public void stopFishing() {
        autoFishing = false;
        LOG.info("Auto-fishing stopped");
    }

    public void startFarming() {
        autoFarming = true;
        LOG.info("Auto-farming started");
    }

    public void stopFarming() {
        autoFarming = false;
        LOG.info("Auto-farming stopped");
    }

    public void stopAll() {
        autoMining = false;
        autoFishing = false;
        autoFarming = false;
    }

    public void tick(MinecraftClient client) {
        if (client.player == null) return;

        if (autoMining) tickMining(client);
        if (autoFishing) tickFishing(client);
        if (autoFarming) tickFarming(client);
    }

    private void tickMining(MinecraftClient client) {
        GameOptions options = client.options;
        if (client.crosshairTarget instanceof BlockHitResult blockHit) {
            BlockPos pos = blockHit.getBlockPos();
            if (!client.world.getBlockState(pos).isAir()) {
                options.attackKey.setPressed(true);
            } else {
                options.attackKey.setPressed(false);
            }
        }
    }

    private void tickFishing(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (player.fishHook != null) {
            // Check if bobber has caught something (velocity spike)
            Vec3d vel = player.fishHook.getVelocity();
            if (vel.y < -0.05) {
                // Fish on the line — reel in
                client.interactionManager.interactItem(player, Hand.MAIN_HAND);
            }
        } else {
            // No line out — cast
            client.interactionManager.interactItem(player, Hand.MAIN_HAND);
        }
    }

    private void tickFarming(MinecraftClient client) {
        GameOptions options = client.options;
        // Hold forward and attack to break crops ahead
        options.forwardKey.setPressed(true);
        if (client.crosshairTarget instanceof BlockHitResult blockHit) {
            BlockPos pos = blockHit.getBlockPos();
            var state = client.world.getBlockState(pos);
            String blockName = state.getBlock().getTranslationKey();
            if (isCrop(blockName)) {
                options.attackKey.setPressed(true);
            } else {
                options.attackKey.setPressed(false);
            }
        }
    }

    private boolean isCrop(String blockName) {
        return blockName.contains("wheat") || blockName.contains("carrot")
                || blockName.contains("potato") || blockName.contains("nether_wart")
                || blockName.contains("cocoa") || blockName.contains("melon")
                || blockName.contains("pumpkin") || blockName.contains("sugar_cane")
                || blockName.contains("cactus") || blockName.contains("mushroom");
    }

    public void walkTo(MinecraftClient client, Vec3d target) {
        if (client.player == null) return;
        Vec3d pos = client.player.getPos();
        Vec3d dir = target.subtract(pos).normalize();

        float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        client.player.setYaw(yaw);

        client.options.forwardKey.setPressed(true);

        if (pos.squaredDistanceTo(target) < 4) {
            client.options.forwardKey.setPressed(false);
        }
    }

    public void sendCommand(String command) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.networkHandler.sendChatCommand(command);
        }
    }

    public boolean isAutoMining() { return autoMining; }
    public boolean isAutoFishing() { return autoFishing; }
    public boolean isAutoFarming() { return autoFarming; }
}
