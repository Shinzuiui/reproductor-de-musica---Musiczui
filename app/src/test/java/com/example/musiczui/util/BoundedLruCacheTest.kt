package com.example.musiczui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class BoundedLruCacheTest {

    @Test
    fun evictsLeastRecentlyUsedEntryWhenCapacityExceeded() {
        val cache = BoundedLruCache<String, Int>(maxEntries = 3)
        cache["a"] = 1
        cache["b"] = 2
        cache["c"] = 3

        // Access "a" so "b" becomes least recently used
        assertEquals(1, cache["a"])

        cache["d"] = 4

        assertEquals(3, cache.size)
        assertNull(cache["b"])
        assertEquals(1, cache["a"])
        assertEquals(3, cache["c"])
        assertEquals(4, cache["d"])
    }

    @Test
    fun getOrPutReusesExistingInstanceWithoutCallingFactoryAgain() {
        val cache = BoundedLruCache<String, Any>(maxEntries = 2)
        var calls = 0
        val first = cache.getOrPut("k") {
            calls++
            Any()
        }
        val second = cache.getOrPut("k") {
            calls++
            Any()
        }
        assertSame(first, second)
        assertEquals(1, calls)
    }

    @Test
    fun removeAndClearWorkAsExpected() {
        val cache = BoundedLruCache<String, String>(maxEntries = 2)
        cache["a"] = "alpha"
        cache["b"] = "beta"

        assertEquals("alpha", cache.remove("a"))
        assertNull(cache["a"])
        assertEquals(1, cache.size)

        cache.clear()
        assertEquals(0, cache.size)
        assertNull(cache["b"])
    }
}
