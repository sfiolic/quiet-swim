package io.github.quietswim.core

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SwimHistoryTest {
    private val dir: File = createTempDirectory().toFile()
    private val history = SwimHistory(dir)
    private fun swim(at: Long) = SwimState(SwimConfig(SwimMode.Pool), at).reduce(SwimEvent.End(at + 1_000))

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun `newest first, survives reopening`() {
        history.add(swim(1))
        history.add(swim(3))
        history.add(swim(2))
        assertEquals(listOf(3L, 2L, 1L), SwimHistory(dir).all().map { it.startedAtMs })
    }

    @Test
    fun `adding the same swim twice keeps one`() {
        history.add(swim(1))
        history.add(swim(1))
        assertEquals(1, history.all().size)
    }

    @Test
    fun `saving a finished swim clears the one in progress`() {
        history.saveCurrent(swim(1))
        assertEquals(1L, history.current()?.startedAtMs)
        history.add(swim(1))
        assertNull(history.current())
    }

    @Test
    fun `delete removes one swim`() {
        history.add(swim(1))
        history.add(swim(2))
        history.delete(1)
        assertEquals(listOf(2L), history.all().map { it.startedAtMs })
    }

    @Test
    fun `swims saved without a pool length are 25 m, and 25 yd is kept`() {
        File(dir, "swims.json").writeText(
            """{"swims":[{"config":{"mode":"Pool"},"startedAtMs":1,"phase":"Ended","countedLengths":4}]}""",
        )
        assertEquals(100.0, history.all().single().distanceMeters)

        history.add(SwimState(SwimConfig(SwimMode.Pool, PoolLength.Default), 2))
        assertEquals(listOf("25 yd", "25 m"), SwimHistory(dir).all().map { it.config.pool.label })
    }

    @Test
    fun `unreadable file is set aside, not overwritten`() {
        File(dir, "swims.json").writeText("{ nope")
        assertEquals(emptyList(), history.all())
        assertTrue(File(dir, "swims.json.unreadable").exists())
    }
}
