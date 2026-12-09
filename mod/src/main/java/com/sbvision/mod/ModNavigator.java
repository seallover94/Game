package com.sbvision.mod;

import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.knowledge.SkyBlockLocation;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Navigation using direct player control and SkyBlock warp commands.
 * Uses /warp for known locations, direct walking for short distances.
 */
public class ModNavigator {
    private static final Logger LOG = LoggerFactory.getLogger(ModNavigator.class);

    private static final Map<String, String> WARP_COMMANDS = Map.ofEntries(
            Map.entry("hub", "warp hub"),
            Map.entry("village", "warp hub"),
            Map.entry("mine", "warp gold"),
            Map.entry("gold mine", "warp gold"),
            Map.entry("deep caverns", "warp deep"),
            Map.entry("dwarven mines", "warp mines"),
            Map.entry("crystal hollows", "warp ch"),
            Map.entry("garden", "warp garden"),
            Map.entry("farming islands", "warp barn"),
            Map.entry("barn", "warp barn"),
            Map.entry("mushroom desert", "warp desert"),
            Map.entry("spider's den", "warp spider"),
            Map.entry("blazing fortress", "warp blazing"),
            Map.entry("the end", "warp end"),
            Map.entry("park", "warp park"),
            Map.entry("jerry's workshop", "warp jerry"),
            Map.entry("dungeon hub", "warp dhub")
    );

    private final KnowledgeBase knowledge;
    private String targetLocation;
    private Vec3d targetPos;
    private State state = State.IDLE;

    public enum State { IDLE, WARPING, WALKING, ARRIVED, FAILED }

    public ModNavigator(KnowledgeBase knowledge) {
        this.knowledge = Objects.requireNonNull(knowledge);
    }

    public void navigateTo(String locationName) {
        this.targetLocation = locationName.toLowerCase();
        String warpCmd = WARP_COMMANDS.get(targetLocation);
        if (warpCmd != null) {
            state = State.WARPING;
            var client = net.minecraft.client.MinecraftClient.getInstance();
            if (client.player != null) {
                client.player.networkHandler.sendChatCommand(warpCmd);
                LOG.info("Warping to {} via /{}", locationName, warpCmd);
            }
        } else {
            state = State.FAILED;
            LOG.warn("Unknown warp location: {}", locationName);
        }
    }

    public void navigateToPos(Vec3d pos) {
        this.targetPos = pos;
        state = State.WALKING;
        LOG.info("Walking to {}", pos);
    }

    public void tick(ClientPlayerEntity player) {
        if (state == State.WARPING) {
            // After warp command, check if we arrived (area changed)
            state = State.ARRIVED;
        }

        if (state == State.WALKING && targetPos != null) {
            Vec3d current = player.getPos();
            double dist = current.squaredDistanceTo(targetPos);
            if (dist < 9) {
                state = State.ARRIVED;
                LOG.info("Arrived at target position");
            } else {
                Vec3d dir = targetPos.subtract(current).normalize();
                float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
                player.setYaw(yaw);
                // Movement handled by PlayerController
            }
        }
    }

    public void cancel() {
        state = State.IDLE;
        targetLocation = null;
        targetPos = null;
    }

    public boolean isNavigating() {
        return state == State.WARPING || state == State.WALKING;
    }

    public State state() { return state; }
    public Optional<String> currentTarget() { return Optional.ofNullable(targetLocation); }
}
