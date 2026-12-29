package com.hft.tradingengine.orderbook.onheap;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import com.hft.tradingengine.orderbook.Side;

import static com.hft.tradingengine.orderbook.OrderBook.NULL_PRICE;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
            inserted.add(priceLevels.findOrInsert(price, new ArrayDeque<>()));
        }

        for (PriceLevel level : inserted) {
            assertSame(level, priceLevels.findOrInsert(level.getPrice(), new ArrayDeque<>()));
        }
        assertEquals(SHUFFLED_PRICES.length, priceLevels.size());
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldInsertAbsentPricesInOrder(Side side) {
        PriceLevels priceLevels = filled(side, 4);
        List<Long> expected = bestFirst(side, 10, 200);
        for (long price : new long[] {5, 15, 195, 205}) {
            priceLevels.findOrInsert(price, new ArrayDeque<>());
            expected.add(price);
        }

        expected.sort(side == Side.BID ? Comparator.reverseOrder() : Comparator.naturalOrder());
        assertEquals(expected, pricesOf(priceLevels));
    }

    @ParameterizedTest
    @EnumSource(Side.class)
    void shouldTakeLevelFromPoolOnlyForAbsentPrice(Side side) {
        PriceLevels priceLevels = new PriceLevels(side, 4, LINEAR_SEARCH_LEVELS);
        PriceLevel used = new PriceLevel().init(300);
        used.quantity = 7;
        used.orderCount = 2;
        PriceLevel spare = new PriceLevel();
        ArrayDeque<PriceLevel> pool = new ArrayDeque<>(List.of(used, spare));

        PriceLevel inserted = priceLevels.findOrInsert(100, pool);
        PriceLevel found = priceLevels.findOrInsert(100, pool);

        assertAll(
                () -> assertSame(used, inserted),
                () -> assertSame(used, found),
                () -> assertEquals(100, inserted.getPrice()),
                () -> assertEquals(0, inserted.getQuantity()),
                () -> assertEquals(0, inserted.getOrderCount()),
                () -> assertEquals(1, pool.size())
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
                () -> assertEquals(side == Side.BID ? 190 : 20, priceLevels.bestPrice())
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
            priceLevels.findOrInsert(price, new ArrayDeque<>());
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
