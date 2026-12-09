package com.sbvision.world;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Known SkyBlock locations, their islands, mobs and sea creatures, loaded from
 * {@code config/world/locations.json} (built from the Hypixel SkyBlock wiki by
 * {@code scripts/collect_wiki_locations.py}). Also matches imperfect OCR text to an area name.
 */
public final class WorldCatalog {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class Area {
        public String name;
        public String island;
        public List<String> mobs = new ArrayList<>();
        public List<String> sublocations = new ArrayList<>();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class SeaCreature {
        public String name;
        public List<String> locations = new ArrayList<>();
        public String fluid;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class FileFormat {
        public String source;
        public String license;
        public String retrieved;
        public List<Area> locations = new ArrayList<>();
        public List<SeaCreature> seaCreatures = new ArrayList<>();
    }

    /** A matched area, with how closely the text matched (0..1). */
    public record Match(Area area, double similarity) {}

    private final Map<String, Area> byName = new LinkedHashMap<>();
    private final List<SeaCreature> seaCreatures;
    private final String source;

    private WorldCatalog(FileFormat f) {
        for (Area a : f.locations) if (a.name != null) byName.putIfAbsent(a.name, a);
        // A sub-location listed on its parent's page but missing its own parent: fill it in.
        for (Area a : f.locations) {
            for (String sub : a.sublocations) {
                Area s = byName.get(sub);
                if (s != null && s.island == null) s.island = a.name;
            }
        }
        this.seaCreatures = List.copyOf(f.seaCreatures);
        this.source = f.source;
    }

    public static WorldCatalog load(Path p) throws IOException {
        if (!Files.exists(p)) return empty();
        return new WorldCatalog(new ObjectMapper().readValue(p.toFile(), FileFormat.class));
    }

    public static WorldCatalog empty() { return new WorldCatalog(new FileFormat()); }

    public static WorldCatalog of(List<Area> areas, List<SeaCreature> sea) {
        FileFormat f = new FileFormat();
        f.locations.addAll(areas);
        f.seaCreatures.addAll(sea);
        return new WorldCatalog(f);
    }

    public int size() { return byName.size(); }
    public String source() { return source; }
    public Collection<Area> areas() { return byName.values(); }
    public Optional<Area> area(String name) { return Optional.ofNullable(byName.get(name)); }

    /** Top-level island of an area: follows parent links until an area without a parent. */
    public String islandOf(String areaName) {
        String cur = areaName;
        Set<String> seen = new HashSet<>();
        while (cur != null && seen.add(cur)) {
            Area a = byName.get(cur);
            if (a == null || a.island == null || a.island.isBlank()) return cur;
            cur = a.island;
        }
        return cur;
    }

    /** Sea creatures the wiki lists for this area or the island it belongs to. */
    public List<SeaCreature> seaCreaturesNear(String areaName) {
        if (areaName == null) return List.of();
        Set<String> chain = new HashSet<>();
        String cur = areaName;
        while (cur != null && chain.add(cur)) cur = byName.containsKey(cur) ? byName.get(cur).island : null;
        return seaCreatures.stream().filter(s -> s.locations.stream().anyMatch(chain::contains)).toList();
    }

    /** Mobs listed for this area and its sub-locations. */
    public List<String> mobsIn(String areaName) {
        Area a = byName.get(areaName);
        if (a == null) return List.of();
        List<String> out = new ArrayList<>(a.mobs);
        for (String sub : a.sublocations) area(sub).ifPresent(s -> s.mobs.stream().filter(m -> !out.contains(m)).forEach(out::add));
        return out;
    }

    /**
     * Best area for a scoreboard line read by OCR. {@code '?'} marks a glyph the reader did not know
     * and matches any character at a reduced cost. Returns empty when nothing is close enough, when
     * too little of the text was actually read, or when two areas match about equally well.
     */
    public Optional<Match> matchArea(String text, double minSimilarity) {
        String t = normalise(text);
        if (t.length() < 3) return Optional.empty();
        long known = t.chars().filter(c -> c != '?' && c != ' ').count();
        if (known < Math.max(2, 0.4 * t.replace(" ", "").length())) return Optional.empty();
        Match best = null;
        double second = 0;
        for (Area a : byName.values()) {
            String n = normalise(a.name);
            if (Math.abs(n.length() - t.length()) > 2) continue;
            double sim = similarity(t, n);
            if (best == null || sim > best.similarity()) {
                if (best != null) second = Math.max(second, best.similarity());
                best = new Match(a, sim);
            } else {
                second = Math.max(second, sim);
            }
        }
        if (best == null || best.similarity() < minSimilarity || best.similarity() - second < 0.04) return Optional.empty();
        return Optional.of(best);
    }

    /** Lowercase, keep letters/digits/spaces/'?', drop the scoreboard icon and decorations. */
    static String normalise(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == '?' || c == ' ' || c == '\'') sb.append(c);
        }
        String out = sb.toString().trim().replaceAll("\\s+", " ");
        // OCR leaves the leading icon as "?" (or the learned icon is stripped above).
        if (out.startsWith("? ")) out = out.substring(2);
        return out;
    }

    /** 1 - weighted edit distance / length. Substituting an unknown '?' costs 0.35. */
    static double similarity(String ocr, String name) {
        int n = ocr.length(), m = name.length();
        double[] prev = new double[m + 1], cur = new double[m + 1];
        for (int j = 0; j <= m; j++) prev[j] = j;
        for (int i = 1; i <= n; i++) {
            cur[0] = i;
            char a = ocr.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                char b = name.charAt(j - 1);
                double sub = a == b ? 0 : (a == '?' ? 0.35 : 1);
                cur[j] = Math.min(prev[j - 1] + sub, Math.min(prev[j] + 1, cur[j - 1] + 1));
            }
            double[] tmp = prev; prev = cur; cur = tmp;
        }
        return 1.0 - prev[m] / Math.max(n, m);
    }
}
