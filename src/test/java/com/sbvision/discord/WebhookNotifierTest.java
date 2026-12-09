package com.sbvision.discord;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.Deque;

import static org.junit.jupiter.api.Assertions.*;

public class WebhookNotifierTest {

    private WebhookNotifier notifier;

    @AfterEach
    void tearDown() {
        if (notifier != null) notifier.close();
    }

    @Test
    void rateLimitAllowsUpToLimit() throws Exception {
        notifier = new WebhookNotifier("", 5);
        Method checkRateLimit = WebhookNotifier.class.getDeclaredMethod("checkRateLimit");
        checkRateLimit.setAccessible(true);

        // Should allow up to 5 calls
        for (int i = 0; i < 5; i++) {
            assertTrue((boolean) checkRateLimit.invoke(notifier),
                    "Call " + (i + 1) + " should be allowed");
        }
        // 6th call should be rate limited
        assertFalse((boolean) checkRateLimit.invoke(notifier),
                "Call beyond limit should be rejected");
    }

    @Test
    void rateLimitOfOneBlocksSecondCall() throws Exception {
        notifier = new WebhookNotifier("", 1);
        Method checkRateLimit = WebhookNotifier.class.getDeclaredMethod("checkRateLimit");
        checkRateLimit.setAccessible(true);

        assertTrue((boolean) checkRateLimit.invoke(notifier));
        assertFalse((boolean) checkRateLimit.invoke(notifier));
    }

    @Test
    void sendWithBlankUrlDoesNotThrow() {
        notifier = new WebhookNotifier("", 10);
        // Blank URL causes doSend to return early; should not throw
        assertDoesNotThrow(() -> {
            notifier.send("Test", "Description", 0x3498DB);
            notifier.sendInfo("Info", "text");
            notifier.sendSuccess("Success", "text");
            notifier.sendWarning("Warning", "text");
            notifier.sendError("Error", "text");
        });
    }

    @Test
    void sendWithNullUrlDoesNotThrow() {
        notifier = new WebhookNotifier(null, 10);
        assertDoesNotThrow(() -> notifier.send("Test", "Description", 0));
    }

    @Test
    void rateLimitExpiresSendsAfterWindow() throws Exception {
        notifier = new WebhookNotifier("", 1);
        Method checkRateLimit = WebhookNotifier.class.getDeclaredMethod("checkRateLimit");
        checkRateLimit.setAccessible(true);

        // Use up the limit
        assertTrue((boolean) checkRateLimit.invoke(notifier));
        assertFalse((boolean) checkRateLimit.invoke(notifier));

        // Manipulate the internal deque to simulate time passing (entries older than 60s)
        @SuppressWarnings("unchecked")
        Deque<Instant> recentSends = (Deque<Instant>) getField(notifier, "recentSends");
        recentSends.clear();
        recentSends.addFirst(Instant.now().minusSeconds(120));

        // Now rate limit check should pass because old entries get pruned
        assertTrue((boolean) checkRateLimit.invoke(notifier),
                "Should allow send after old entries expire");
    }

    @Test
    void closeDoesNotThrow() {
        notifier = new WebhookNotifier("", 5);
        assertDoesNotThrow(() -> notifier.close());
    }

    private static Object getField(Object obj, String fieldName) throws Exception {
        var field = obj.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        return field.get(obj);
    }
}
