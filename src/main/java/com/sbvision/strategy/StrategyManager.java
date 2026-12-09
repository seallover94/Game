package com.sbvision.strategy;

import com.sbvision.brain.GameSituation;
import com.sbvision.knowledge.KnowledgeBase;
import com.sbvision.knowledge.SkyBlockItem;
import com.sbvision.market.MarketData;
import com.sbvision.market.MarketIntelligence;
import com.sbvision.memory.MemoryStore;
import com.sbvision.recognition.Activity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Evaluates and ranks strategies based on the current game situation, objective, market data,
 * and historical performance from memory.
 */
public final class StrategyManager {
    private static final Logger LOG = LoggerFactory.getLogger(StrategyManager.class);

    private final KnowledgeBase knowledge;
    private final MarketIntelligence market;
    private final MemoryStore memory;

    public StrategyManager(KnowledgeBase knowledge, MarketIntelligence market, MemoryStore memory) {
        this.knowledge = Objects.requireNonNull(knowledge);
        this.market = Objects.requireNonNull(market);
        this.memory = Objects.requireNonNull(memory);
    }

    public List<Strategy> evaluate(Objective objective, GameSituation situation) {
        List<Strategy> strategies = new ArrayList<>();
        strategies.addAll(miningStrategies(objective, situation));
        strategies.addAll(fishingStrategies(objective, situation));
        strategies.addAll(farmingStrategies(objective, situation));

        strategies.sort(Comparator.comparingDouble(this::score).reversed());
        return strategies;
    }

    private double score(Strategy s) {
        double memoryBonus = memory.averageOutcome(s.name()).map(avg -> avg > 0 ? 1.1 : 0.9).orElse(1.0);
        return s.estimatedCoinsPerHour() * s.confidence() * memoryBonus;
    }

    private List<Strategy> miningStrategies(Objective objective, GameSituation situation) {
        List<Strategy> result = new ArrayList<>();
        for (var entry : knowledge.miningResources().entrySet()) {
            SkyBlockItem item = entry.getValue();
            double price = market.buyPrice(item.id()).orElse(item.baseValue());
            double collectRate = item.averageCollectionRate();
            double cph = price * collectRate * 3600;
            double xph = item.xpPerUnit() * collectRate * 3600;

            double eff = switch (objective) {
                case MAX_COINS_PER_HOUR -> cph;
                case MAX_XP_PER_HOUR, MINING_PROGRESSION -> xph;
                default -> cph * 0.6 + xph * 0.4;
            };

            String reason = String.format("Mine %s at %s: ~%.0f coins/hr, ~%.0f xp/hr",
                    item.name(), item.location(), cph, xph);
            result.add(new Strategy("mine-" + item.id(), Activity.MINING, reason,
                    0.7, cph, xph, item.location(), "Best pickaxe"));
        }
        return result;
    }

    private List<Strategy> fishingStrategies(Objective objective, GameSituation situation) {
        List<Strategy> result = new ArrayList<>();
        for (var entry : knowledge.fishingLocations().entrySet()) {
            String loc = entry.getKey();
            var info = entry.getValue();
            double cph = info.estimatedCoinsPerHour();
            double xph = info.estimatedXpPerHour();

            double eff = switch (objective) {
                case MAX_COINS_PER_HOUR -> cph;
                case MAX_XP_PER_HOUR, FISHING_PROGRESSION -> xph;
                default -> cph * 0.6 + xph * 0.4;
            };

            String reason = String.format("Fish at %s: ~%.0f coins/hr, ~%.0f xp/hr", loc, cph, xph);
            result.add(new Strategy("fish-" + loc.toLowerCase().replace(" ", "-"), Activity.FISHING,
                    reason, 0.65, cph, xph, loc, "Best rod"));
        }
        return result;
    }

    private List<Strategy> farmingStrategies(Objective objective, GameSituation situation) {
        List<Strategy> result = new ArrayList<>();
        for (var entry : knowledge.farmingCrops().entrySet()) {
            SkyBlockItem crop = entry.getValue();
            double price = market.buyPrice(crop.id()).orElse(crop.baseValue());
            double collectRate = crop.averageCollectionRate();
            double cph = price * collectRate * 3600;
            double xph = crop.xpPerUnit() * collectRate * 3600;

            String reason = String.format("Farm %s: ~%.0f coins/hr, ~%.0f xp/hr",
                    crop.name(), cph, xph);
            result.add(new Strategy("farm-" + crop.id(), Activity.FARMING, reason,
                    0.7, cph, xph, "Garden", "Best hoe"));
        }
        return result;
    }

    public Strategy recommend(Objective objective, GameSituation situation) {
        List<Strategy> all = evaluate(objective, situation);
        return all.isEmpty() ? Strategy.idle("No data") : all.getFirst();
    }
}
