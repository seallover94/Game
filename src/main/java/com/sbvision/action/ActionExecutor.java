package com.sbvision.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.concurrent.*;

/**
 * Executes gameplay actions via AWT Robot (mouse/keyboard).
 * Only operates in an authorized test environment.
 */
public final class ActionExecutor implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(ActionExecutor.class);

    private final Robot robot;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            r -> { Thread t = new Thread(r, "action-exec"); t.setDaemon(true); return t; });
    private volatile boolean enabled = false;

    public ActionExecutor() throws AWTException {
        this.robot = new Robot();
        robot.setAutoDelay(50);
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        LOG.info("Action executor {}", enabled ? "enabled" : "disabled");
    }

    public boolean isEnabled() { return enabled; }

    public CompletableFuture<Void> click(int x, int y) {
        return submit(() -> {
            robot.mouseMove(x, y);
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        });
    }

    public CompletableFuture<Void> rightClick(int x, int y) {
        return submit(() -> {
            robot.mouseMove(x, y);
            robot.mousePress(InputEvent.BUTTON3_DOWN_MASK);
            robot.mouseRelease(InputEvent.BUTTON3_DOWN_MASK);
        });
    }

    public CompletableFuture<Void> pressKey(int keyCode) {
        return submit(() -> {
            robot.keyPress(keyCode);
            robot.keyRelease(keyCode);
        });
    }

    public CompletableFuture<Void> holdKey(int keyCode, long millis) {
        return submit(() -> {
            robot.keyPress(keyCode);
            Thread.sleep(millis);
            robot.keyRelease(keyCode);
        });
    }

    public CompletableFuture<Void> moveMouse(int x, int y) {
        return submit(() -> robot.mouseMove(x, y));
    }

    public CompletableFuture<Void> holdLeftClick(long millis) {
        return submit(() -> {
            robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
            Thread.sleep(millis);
            robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
        });
    }

    public CompletableFuture<Void> typeText(String text) {
        return submit(() -> {
            pressKey(KeyEvent.VK_T);
            Thread.sleep(100);
            for (char ch : text.toCharArray()) {
                int code = KeyEvent.getExtendedKeyCodeForChar(ch);
                if (code != KeyEvent.VK_UNDEFINED) {
                    if (Character.isUpperCase(ch)) robot.keyPress(KeyEvent.VK_SHIFT);
                    robot.keyPress(code);
                    robot.keyRelease(code);
                    if (Character.isUpperCase(ch)) robot.keyRelease(KeyEvent.VK_SHIFT);
                }
            }
            pressKey(KeyEvent.VK_ENTER);
        });
    }

    public CompletableFuture<Void> walk(Direction dir, long millis) {
        int key = switch (dir) {
            case FORWARD -> KeyEvent.VK_W;
            case BACKWARD -> KeyEvent.VK_S;
            case LEFT -> KeyEvent.VK_A;
            case RIGHT -> KeyEvent.VK_D;
        };
        return holdKey(key, millis);
    }

    public CompletableFuture<Void> jump() {
        return pressKey(KeyEvent.VK_SPACE);
    }

    public CompletableFuture<Void> openInventory() {
        return pressKey(KeyEvent.VK_E);
    }

    public CompletableFuture<Void> selectHotbar(int slot) {
        if (slot < 1 || slot > 9) throw new IllegalArgumentException("Hotbar slot must be 1-9");
        return pressKey(KeyEvent.VK_1 + (slot - 1));
    }

    public CompletableFuture<Void> scroll(int amount) {
        return submit(() -> robot.mouseWheel(amount));
    }

    private CompletableFuture<Void> submit(ActionTask task) {
        if (!enabled) {
            LOG.debug("Action executor disabled, ignoring action");
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(() -> {
            try {
                task.run();
            } catch (Exception e) {
                LOG.error("Action failed: {}", e.getMessage());
                throw new CompletionException(e);
            }
        }, executor);
    }

    @FunctionalInterface
    private interface ActionTask { void run() throws Exception; }

    public enum Direction { FORWARD, BACKWARD, LEFT, RIGHT }

    @Override
    public void close() {
        enabled = false;
        executor.shutdownNow();
    }
}
