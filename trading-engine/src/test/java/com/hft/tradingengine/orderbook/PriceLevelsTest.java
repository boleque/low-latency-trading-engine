package com.hft.tradingengine.orderbook;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.hft.tradingengine.orderbook.OrderBook.NULL_PRICE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

public class PriceLevelsTest {

    private static final int LINEAR_SEARCH_LEVELS = 8;

    private static final long[] SHUFFLED_PRICES = {
            70, 10, 200, 130, 40, 160, 100, 20, 190, 50, 150, 80, 30, 180, 120, 60, 170, 90, 140, 110
    };

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldHaveNoLevelsWhenEmpty(Side side) {
        PriceLevels priceLevels = new PriceLevels(side, 4, LINEAR_SEARCH_LEVELS);

        assertAll(
                () -> assertEquals(NULL_PRICE, priceLevels.bestPrice()),
                () -> assertNull(priceLevels.find(100)),
                () -> assertEquals(List.of(), pricesOf(priceLevels))
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldKeepLevelsOrderedFromBestToWorst(Side side) {
        PriceLevels priceLevels = filled(side, 4);

        assertAll(
                () -> assertEquals(bestFirst(side, 10, 200), pricesOf(priceLevels)),
                () -> assertEquals(side == Side.BID ? 200 : 10, priceLevels.bestPrice())
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldFindEveryInsertedLevel(Side side) {
        PriceLevels priceLevels = new PriceLevels(side, 4, LINEAR_SEARCH_LEVELS);
        List<PriceLevel> inserted = new ArrayList<>();
        for (long price : SHUFFLED_PRICES) {
            PriceLevel level = new PriceLevel().init(price);
            priceLevels.insert(level);
            inserted.add(level);
        }

        for (PriceLevel level : inserted) {
            assertSame(level, priceLevels.find(level.getPrice()));
        }
        assertAll(
                () -> assertNull(priceLevels.find(5)),
                () -> assertNull(priceLevels.find(15)),
                () -> assertNull(priceLevels.find(195)),
                () -> assertNull(priceLevels.find(205))
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldRemoveBestMiddleAndWorstLevels(Side side) {
        PriceLevels priceLevels = filled(side, 4);
        long best = side == Side.BID ? 200 : 10;
        long worst = side == Side.BID ? 10 : 200;

        priceLevels.remove(best);
        priceLevels.remove(100);
        priceLevels.remove(worst);

        List<Long> expected = bestFirst(side, 10, 200);
        expected.remove(Long.valueOf(best));
        expected.remove(Long.valueOf(100));
        expected.remove(Long.valueOf(worst));
        assertAll(
                () -> assertEquals(expected, pricesOf(priceLevels)),
                () -> assertEquals(side == Side.BID ? 190 : 20, priceLevels.bestPrice()),
                () -> assertNull(priceLevels.find(best)),
                () -> assertNull(priceLevels.find(100)),
                () -> assertNull(priceLevels.find(worst))
        );
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldGrowFromZeroCapacity(Side side) {
        PriceLevels priceLevels = filled(side, 0);

        assertEquals(bestFirst(side, 10, 200), pricesOf(priceLevels));
    }

    private static PriceLevels filled(Side side, int initialCapacity) {
        PriceLevels priceLevels = new PriceLevels(side, initialCapacity, LINEAR_SEARCH_LEVELS);
        for (long price : SHUFFLED_PRICES) {
            priceLevels.insert(new PriceLevel().init(price));
        }
        return priceLevels;
    }

    private static List<Long> bestFirst(Side side, long low, long high) {
        List<Long> prices = new ArrayList<>();
        for (long price = low; price <= high; price += 10) {
            prices.add(price);
        }
        if (side == Side.BID) {
            prices = prices.reversed();
        }
        return new ArrayList<>(prices);
    }

    private static List<Long> pricesOf(PriceLevels priceLevels) {
        List<Long> prices = new ArrayList<>();
        for (int level = 0; level < priceLevels.size(); level++) {
            prices.add(priceLevels.get(level).getPrice());
        }
        return prices;
    }
}
