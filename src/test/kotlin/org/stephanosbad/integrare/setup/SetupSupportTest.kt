/*
 * Integrare - Custom item provider abstraction for Paper plugins
 * Copyright (C) 2025 StephanosBad
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 3 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library. If not, see <https://www.gnu.org/licenses/>.
 */
package org.stephanosbad.integrare.setup

import org.bukkit.Material
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.stephanosbad.integrare.catalog.CatalogRecipe
import org.stephanosbad.integrare.catalog.Ingredient
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger

class SetupSupportTest {

    private fun capturingLogger(): Pair<Logger, MutableList<String>> {
        val messages = mutableListOf<String>()
        val logger = Logger.getLogger("SetupSupportTest-${System.nanoTime()}")
        logger.useParentHandlers = false
        logger.addHandler(object : Handler() {
            override fun publish(record: LogRecord) { messages.add(record.message) }
            override fun flush() {}
            override fun close() {}
        })
        return logger to messages
    }

    @Test
    fun `recipes with every material available pass through untouched`() {
        val (logger, messages) = capturingLogger()
        val recipe = CatalogRecipe.Shapeless("r", "result", listOf(Ingredient.Vanilla("STONE")))

        val result = listOf(recipe).withAvailableMaterials({ Material.STONE }, logger)

        assertEquals(listOf(recipe), result)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun `a recipe needing an unavailable material is dropped and logged`() {
        val (logger, messages) = capturingLogger()
        val recipe = CatalogRecipe.Shapeless("r", "result", listOf(Ingredient.Vanilla("NETHERITE_SCRAP")))

        val result = listOf(recipe).withAvailableMaterials({ null }, logger)

        assertTrue(result.isEmpty())
        assertEquals(1, messages.size)
        assertTrue(messages[0].contains("r"))
        assertTrue(messages[0].contains("NETHERITE_SCRAP"))
    }

    @Test
    fun `a custom ingredient never counts as unavailable`() {
        val (logger, messages) = capturingLogger()
        val recipe = CatalogRecipe.Shapeless("r", "result", listOf(Ingredient.Custom("other_item")))

        val result = listOf(recipe).withAvailableMaterials({ null }, logger)

        assertEquals(listOf(recipe), result)
        assertTrue(messages.isEmpty())
    }
}
