package com.sbvision.world;

import com.sbvision.TestSupport;
import com.sbvision.config.AppConfig;
import com.sbvision.database.Database;
import com.sbvision.database.DatabaseTest;
import com.sbvision.database.RecognitionRepository;
import com.sbvision.recognition.Activity;
import com.sbvision.recognition.RecognitionEngine;
import com.sbvision.recognition.RecognitionResult;
import com.sbvision.recognition.VisionEvent;
import com.sbvision.capture.Frame;
import com.sbvision.vision.text.GlyphBank;
import com.sbvision.vision.text.PixelTextReader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opencv.core.Mat;
import org.opencv.core.Rect;
import org.opencv.core.Scalar;
import org.opencv.core.CvType;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Location reading. The text tests use a real SkyBlock scoreboard screenshot from the wiki
 * (font/labels) and the glyph bank learned from it (font/glyphs.json).
 */
class LocationTest {
    static final Path SCOREBOARD = Path.of("font/labels/april_fools_2023_scoreboard.png");
    static GlyphBank bank;
    static WorldCatalog catalog;

    @BeforeAll
    static void load() throws Exception {
        TestSupport.init();
        bank = GlyphBank.load(Path.of("font/glyphs.json"));
        catalog = WorldCatalog.load(Path.of("config/world/locations.json"));
    }

    static Mat scoreboard() {
        Mat m = Imgcodecs.imread(SCOREBOARD.toString());
        assertFalse(m.empty(), "scoreboard fixture missing");
        return m;
    }

    @Test
    void readsRealScoreboardLines() {
        Mat img = scoreboard();
        List<String> lines = new PixelTextReader(bank).read(img, new Rect(0, 0, img.cols(), img.rows()))
                .stream().map(PixelTextReader.Line::text).toList();
        assertTrue(lines.contains("03/31/23"), lines.toString());
        assertTrue(lines.contains("Winter 28th"), lines.toString());
        assertTrue(lines.contains("⏣ Village"), lines.toString());
        assertTrue(lines.contains("www.hypixel.net") && lines.contains("1"), lines.toString());
        img.release();
    }

    @Test
    void readsScoreboardInsideAFullFrameWithScenery() {
        Mat sb = scoreboard();
        Mat frame = sceneWithScoreboard(sb, 1280, 720);
        AppConfig.Location cfg = new AppConfig.Location();
        LocationReading r = new LocationReader(new PixelTextReader(bank), catalog, cfg).read(frame);
        assertNotNull(r.area(), "area not matched; lines: " + r.scoreboardLines().stream().map(PixelTextReader.Line::text).toList());
        assertEquals("Village", r.area().area().name);
        assertEquals("Hub Island", catalog.islandOf("Village"));
        frame.release();
        sb.release();
    }

    @Test
    void sameReaderWorksAtAnotherGuiScale() {
        Mat sb = scoreboard();
        Mat big = new Mat();
        Imgproc.resize(sb, big, new org.opencv.core.Size(sb.cols() * 2, sb.rows() * 2), 0, 0, Imgproc.INTER_NEAREST);
        var lines = new PixelTextReader(bank).read(big, new Rect(0, 0, big.cols(), big.rows()));
        assertTrue(lines.stream().anyMatch(l -> l.scale() == 4 && l.text().equals("Winter 28th")),
                lines.stream().map(l -> l.scale() + ":" + l.text()).toList().toString());
        sb.release();
        big.release();
    }

    @Test
    void emptyBankReadsNothingAsText() {
        Mat img = scoreboard();
        var lines = new PixelTextReader(GlyphBank.empty()).read(img, new Rect(0, 0, img.cols(), img.rows()));
        assertTrue(lines.stream().allMatch(l -> l.text().replace(" ", "").chars().allMatch(c -> c == '?')));
        img.release();
    }

    @Test
    void learningRejectsWrongLabels() {
        Mat img = scoreboard();
        GlyphBank b = GlyphBank.empty();
        var lines = new PixelTextReader(b).read(img, new Rect(0, 0, img.cols(), img.rows()));
        var winter = lines.stream().filter(l -> l.glyphs().size() == 10 && l.colorBgr()[0] > 240).findFirst().orElseThrow();
        assertEquals(-1, PixelTextReader.learn(b, winter, "Winter 28", "test"), "count mismatch must be refused");
        assertEquals(9, PixelTextReader.learn(b, winter, "Winter 28th", "test"), "t appears twice");
        assertTrue(new PixelTextReader(b).read(img, new Rect(0, 0, img.cols(), img.rows()))
                .stream().anyMatch(l -> l.text().equals("Winter 28th")));
        assertEquals(-1, PixelTextReader.learn(b, winter, "Wjnter 28th", "test"), "relabelling a known glyph is refused");
        img.release();
    }

    @Test
    void areaMatchingToleratesUnknownGlyphsButNotGuesses() {
        assertEquals("Village", catalog.matchArea("⏣ Vi?lage", 0.75).orElseThrow().area().name);
        assertEquals("Crimson Isle", catalog.matchArea("? Cri?son Is?e", 0.75).orElseThrow().area().name);
        assertTrue(catalog.matchArea("? ??????? ?", 0.75).isEmpty(), "all-unknown text must not match");
        assertTrue(catalog.matchArea("Purse: 550,108", 0.75).isEmpty());
        assertTrue(catalog.matchArea("www.hypixel.net", 0.75).isEmpty());
    }

    @Test
    void catalogKnowsWhatLivesWhere() {
        assertTrue(catalog.size() > 200);
        assertEquals("Crimson Isle", catalog.islandOf("Blazing Volcano"));
        assertTrue(catalog.seaCreaturesNear("Blazing Volcano").stream().anyMatch(s -> s.name.equals("Fire Eel") && "lava".equals(s.fluid)));
        assertTrue(catalog.mobsIn("Crimson Fields").contains("Magma Cube"));
    }

    @Test
    void parsesF3CoordinatesInBothVersions() {
        assertArrayEquals(new double[]{12.5, 64.0, -45.25},
                LocationReader.parseCoordinates(List.of("Minecraft 1.21", "XYZ: 12.5 / 64.0 / -45.25")), 1e-9);
        assertArrayEquals(new double[]{-3.5, 70.0, 101.0},
                LocationReader.parseCoordinates(List.of("x: -3.5 (-4) // c: -1 (12)", "y: 70.0 (feet pos)", "z: 101.0 (101) // c: 6 (5)")), 1e-9);
        assertArrayEquals(new double[]{-120.5, 72.0, 33.25},
                LocationReader.parseCoordinates(List.of("???: ?120.500 / 72.00000 / 33.250")), 1e-9, "XYZ and '-' not learned yet");
        assertNull(LocationReader.parseCoordinates(List.of("? ???", "Purse: 5", "03/31/23")));
    }

    @Test
    void trackerNeedsConfirmationAndExpiresCoordinates() {
        LocationTracker t = new LocationTracker(catalog, 2);
        var village = new LocationReading(List.of(), List.of(), new WorldCatalog.Match(catalog.area("Village").orElseThrow(), 0.95),
                "Village", new double[]{1, 70, 2});
        var crimson = new LocationReading(List.of(), List.of(), new WorldCatalog.Match(catalog.area("Crimson Isle").orElseThrow(), 0.9),
                "Crimson Isle", null);
        Instant t0 = Instant.parse("2026-01-01T00:00:00Z");
        assertNull(t.update(village, t0).area(), "one reading is not enough");
        PlayerLocation l = t.update(village, t0.plusMillis(300));
        assertEquals("Village", l.area());
        assertEquals("Hub Island", l.island());
        assertTrue(l.hasCoordinates());
        assertEquals("Village", t.update(crimson, t0.plusMillis(600)).area(), "single misread does not move you");
        assertFalse(t.update(LocationReading.NONE, t0.plusSeconds(10)).hasCoordinates(), "coordinates expire");
        assertEquals("Crimson Isle", t.update(crimson, t0.plusSeconds(11)).area(), "second consecutive reading moves you");
    }

    @Test
    void engineAttachesLocationAndEventsAreStoredWithIt() {
        AppConfig cfg = TestSupport.config();
        cfg.location.everyNFrames = 1;
        cfg.location.confirmReadings = 1;
        RecognitionEngine engine = TestSupport.engine(cfg);
        engine.setLocationReader(new LocationReader(new PixelTextReader(bank), catalog, cfg.location));
        Mat sb = scoreboard();
        Mat img = sceneWithScoreboard(sb, 1280, 720);
        RecognitionResult r;
        try (Frame f = new Frame(1, Instant.now(), img, "test")) {
            r = engine.process(f);
        }
        engine.close();
        assertNotNull(r);
        assertNotNull(r.locationReading(), "location was not read");
        assertEquals("Village", r.location().area(), () -> r.locationReading().scoreboardLines().stream().map(PixelTextReader.Line::text).toList().toString());

        try (Database db = Database.inMemory()) {
            RecognitionRepository repo = new RecognitionRepository(db);
            PlayerLocation at = new PlayerLocation("Blazing Volcano", "Crimson Isle", 0.9, 10.0, 80.0, -20.0);
            VisionEvent ev = new VisionEvent("SEA_CREATURE_SPAWNED", Activity.FISHING, 0.8, "", Instant.now());
            repo.insertLocatedEvents(List.of(new RecognitionRepository.LocatedEvent(ev, at),
                    new RecognitionRepository.LocatedEvent(ev, PlayerLocation.UNKNOWN)));
            var base = DatabaseTest.result(1, Activity.FISHING, 0.8, Instant.now(), List.of());
            repo.insertBatch(List.of(new RecognitionResult(base.sequence(), base.timestamp(), base.source(), base.state(), base.evidence(),
                    base.objects(), base.events(), base.motion(), base.hud(), base.processingMillis(), false, null, at, null)));
            var areas = repo.areaSummaries();
            assertEquals(1, areas.size());
            assertEquals("Blazing Volcano", areas.get(0).area());
            assertEquals(1, areas.get(0).frames());
            assertEquals(Map.of("SEA_CREATURE_SPAWNED", 1L), areas.get(0).eventCounts());
            var pts = repo.eventPoints(null, 10);
            assertEquals(1, pts.size());
            assertEquals(-20.0, pts.get(0).z(), 1e-9);
        }
    }

    /**
     * A game-like frame: blocky bright scenery (Minecraft textures are 16x16 texels, shown large)
     * with a sky band, and the scoreboard on its dark sidebar box at the right edge.
     */
    static Mat sceneWithScoreboard(Mat sb, int w, int h) {
        Mat small = new Mat(h / 6, w / 6, CvType.CV_8UC3);
        org.opencv.core.Core.setRNGSeed(7);
        org.opencv.core.Core.randu(small, 40, 240);
        Mat m = new Mat();
        Imgproc.resize(small, m, new org.opencv.core.Size(w, h), 0, 0, Imgproc.INTER_NEAREST);
        m.submat(new Rect(0, 0, w, h / 4)).setTo(new Scalar(235, 200, 150));
        int x = w - sb.cols() - 6, y = 180;
        m.submat(new Rect(x - 4, y - 4, sb.cols() + 8, sb.rows() + 8)).setTo(new Scalar(20, 20, 24));
        sb.copyTo(m.submat(new Rect(x, y, sb.cols(), sb.rows())));
        small.release();
        return m;
    }
}
