package com.sbvision.activities;

import com.sbvision.AppContext;
import com.sbvision.TestSupport;
import com.sbvision.activities.combat.CombatRecognizer;
import com.sbvision.activities.fishing.FishingRecognizer;
import com.sbvision.capture.Frame;
import com.sbvision.config.AppConfig;
import com.sbvision.models.LabelTaxonomy;
import com.sbvision.models.ObjectDetector;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionEngine;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.tools.SyntheticSceneGenerator;
import com.sbvision.vision.ColorProfiles;
import com.sbvision.vision.ImagePreprocessor;
import com.sbvision.vision.TextLineDetector;
import com.sbvision.vision.TemplateMatcher;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opencv.core.Mat;
import org.opencv.core.Rect;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CombatAndFishingTest {
    @BeforeAll static void init() { TestSupport.init(); }

    private static RecognitionEngine engine() {
        return new RecognitionEngine(TestSupport.config(), () -> ObjectDetector.NONE, new TemplateMatcher(0.8),
                AppContext.allRecognizers(new ColorProfiles()));
    }

    @Test
    void textLineDetectorFindsHealthNametags() {
        SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 1);
        Mat m = g.render(Activity.COMBAT, 0);
        Mat small = new ImagePreprocessor(640).resize(m);
        Mat hsv = ImagePreprocessor.toHsv(small);
        List<TextLineDetector.TextLine> lines = TextLineDetector.detect(hsv, new Rect(0, 0, 480, 300));
        long health = lines.stream().filter(TextLineDetector.TextLine::healthColoured).count();
        assertTrue(health >= 2, "health nametags: " + lines);
        m.release(); small.release(); hsv.release();
    }

    @Test
    void recognisesCombatWithDamageAndBossEvents() {
        try (RecognitionEngine e = engine()) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 2);
            Set<String> events = new HashSet<>();
            RecognitionResult r = null;
            for (int i = 0; i < 12; i++) {
                try (Frame f = new Frame(i, Instant.now(), g.render(Activity.COMBAT, i / 20.0 + (i >= 8 ? 0.5 : 0)), "s")) {
                    r = e.process(f);
                    r.events().forEach(ev -> events.add(ev.type()));
                }
            }
            assertEquals(Activity.COMBAT, r.state().activity(), r.state().reason() + " " + r.evidence().get(Activity.COMBAT).summary());
            assertTrue(events.contains(CombatRecognizer.EVT_DAMAGE), events.toString());
            assertTrue(events.contains(CombatRecognizer.EVT_BOSS), events.toString());
            assertTrue(r.objects().stream().anyMatch(o -> o.label().equals("mob_nametag")));
            assertTrue(r.objects().stream().anyMatch(o -> o.label().equals("boss_bar")));
        }
    }

    @Test
    void nonCombatScenesHaveLowCombatScore() {
        try (RecognitionEngine e = engine()) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 3);
            for (Activity a : new Activity[]{Activity.FISHING, Activity.MINING, Activity.FARMING, Activity.IDLE}) {
                e.reset();
                for (int i = 0; i < 4; i++) {
                    try (Frame f = new Frame(i, Instant.now(), g.render(a), "s")) {
                        RecognitionResult r = e.process(f);
                        assertTrue(r.frameScore(Activity.COMBAT) < 0.3, a + " combat=" + r.frameScore(Activity.COMBAT));
                    }
                }
            }
        }
    }

    @Test
    void lavaFishingIsFishing() {
        try (RecognitionEngine e = engine()) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 4);
            RecognitionResult r = null;
            for (int i = 0; i < 8; i++) {
                try (Frame f = new Frame(i, Instant.now(), g.renderFishing(true, false, 0), "s")) { r = e.process(f); }
            }
            assertEquals(Activity.FISHING, r.state().activity(), r.evidence().get(Activity.FISHING).summary());
            assertTrue(r.evidence().get(Activity.FISHING).features().get("lava") > 0.5);
            assertTrue(r.objects().stream().anyMatch(o -> o.label().equals("bobber")));
        }
    }

    @Test
    void seaCreatureSpawnAfterBiteIsDetected() {
        try (RecognitionEngine e = engine()) {
            SyntheticSceneGenerator g = new SyntheticSceneGenerator(1280, 720, 5);
            Set<String> events = new HashSet<>();
            for (int i = 0; i < 10; i++) {
                Mat m = i < 5 ? g.renderFishing(false, false, 0) : i < 7 ? g.renderFishing(false, false, 0.6)
                        : g.renderFishing(false, true, 0);
                try (Frame f = new Frame(i, Instant.now(), m, "s")) { e.process(f).events().forEach(ev -> events.add(ev.type())); }
            }
            assertTrue(events.contains(FishingRecognizer.EVT_BITE), events.toString());
            assertTrue(events.contains(FishingRecognizer.EVT_SEA_CREATURE), events.toString());
        }
    }

    @Test
    void enabledActivitiesFilter() {
        AppConfig c = new AppConfig();
        c.enabledActivities = List.of("combat", "FISHING");
        assertTrue(AppContext.isEnabled(c, Activity.COMBAT));
        assertFalse(AppContext.isEnabled(c, Activity.MINING));
        c.enabledActivities = List.of();
        assertTrue(AppContext.isEnabled(c, Activity.MINING), "empty list = all enabled");
    }

    @Test
    void combatLabelsMapToCombat() {
        assertEquals(Activity.COMBAT, LabelTaxonomy.activityOf("zombie").orElseThrow());
        assertEquals(Activity.COMBAT, LabelTaxonomy.activityOf("mob_enderman").orElseThrow());
        assertEquals(Activity.FISHING, LabelTaxonomy.activityOf("sea_creature").orElseThrow());
    }
}
