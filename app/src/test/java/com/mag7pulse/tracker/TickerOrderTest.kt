package com.mag7pulse.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TickerOrderTest {
    private class MemoryStorage(var value: List<String> = emptyList()) : TickerOrderStorage {
        override fun load(): List<String> = value
        override fun save(order: List<String>) {
            value = order
        }
    }

    @Test
    fun defaultOrderContainsAllElevenSymbols() {
        assertEquals(
            listOf("AAPL", "MSFT", "NVDA", "AMZN", "META", "GOOGL", "TSLA", "SPY", "VEEV", "GLD", "SLV"),
            TickerOrderRules.defaultOrder,
        )
        assertEquals(TickerOrderRules.defaultOrder, TickerOrderRules.sanitize(null))
    }

    @Test
    fun unknownAndDuplicateSymbolsAreRemovedAndNewSymbolsAppended() {
        assertEquals(
            listOf("SPY", "NVDA", "AAPL", "MSFT", "AMZN", "META", "GOOGL", "TSLA", "VEEV", "GLD", "SLV"),
            TickerOrderRules.sanitize(listOf("SPY", "NVDA", "SPY", "UNKNOWN", "AAPL")),
        )
    }

    @Test
    fun userOrderPersistsAcrossRepositoryRecreation() {
        val storage = MemoryStorage()
        val first = TickerOrderRepository(storage)
        first.move(7, 0)
        val expected = first.order()
        assertEquals("SPY", expected.first())

        val reopened = TickerOrderRepository(storage)
        assertEquals(expected, reopened.order())
        assertEquals("SPY", reopened.order().first())
    }

    @Test
    fun resetRestoresDefaultOrderAndPersistsIt() {
        val storage = MemoryStorage()
        val repository = TickerOrderRepository(storage)
        repository.move(0, 7)
        assertNotEquals(TickerOrderRules.defaultOrder, repository.order())

        assertEquals(TickerOrderRules.defaultOrder, repository.reset())
        assertEquals(TickerOrderRules.defaultOrder, TickerOrderRepository(storage).order())
    }

    @Test
    fun repeatedReadsAndRefreshLikeReconciliationDoNotChangeOrder() {
        val storage = MemoryStorage()
        val repository = TickerOrderRepository(storage)
        repository.move(0, 7)
        val expected = repository.order()
        repeat(5) {
            assertEquals(expected, repository.order())
            assertEquals(expected, repository.reconcile())
        }
    }

    @Test
    fun movingToSamePositionIsStable() {
        val repository = TickerOrderRepository(MemoryStorage())
        val before = repository.order()
        assertEquals(before, repository.move(2, 2))
        assertEquals(before, repository.order())
    }
}
