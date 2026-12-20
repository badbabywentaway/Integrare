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
package org.stephanosbad.integrare

import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.entity.Entity
import org.bukkit.inventory.ItemStack
import org.junit.jupiter.api.Test
import org.stephanosbad.integrare.catalog.CatalogItem
import org.stephanosbad.integrare.catalog.ItemCatalog
import org.stephanosbad.integrare.catalog.TextureSource
import kotlin.test.assertEquals
import kotlin.test.assertNull

private class FakeProvider(private val stackFor: (String) -> ItemStack?) : CustomItemProvider {
    var lookups = 0
    override fun getItemStack(namespacedId: String): ItemStack? {
        lookups++
        return stackFor(namespacedId)
    }
    override fun getCustomItem(itemStack: ItemStack) = null
    override fun getCustomBlock(block: Block) = null
    override fun removeCustomBlock(block: Block) = false
    override fun getProviderName() = "Fake"
    override fun isAvailable() = true
    override fun placeFurniture(namespacedId: String, location: org.bukkit.Location, blockFace: org.bukkit.block.BlockFace) = null
    override fun getFurniture(entity: Entity) = null
    override fun removeFurniture(entity: Entity) = false
}

class CatalogItemsTest {

    private val sword = CatalogItem.Item(
        id = "sword", displayName = "Sword", texture = "item/sword", baseMaterial = Material.STONE
    )
    private val catalog = ItemCatalog("test", listOf(sword), textures = TextureSource { _, _ -> null })

    @Test
    fun `provider having no item for a known id returns null instead of throwing`() {
        // Regression: a plain `cache.getOrPut` resolves to ConcurrentMap's getOrPut, which
        // calls putIfAbsent(key, null) on a miss - ConcurrentHashMap throws NPE on a null
        // value. This is exactly what happens for Native + armor/furniture (filtered out of
        // registration) or any provider queried before setup has run.
        val provider = FakeProvider { null }
        val items = CatalogItems(catalog) { provider }

        assertNull(items.get("sword"))
        assertNull(items.get("sword")) // second call must not throw either
    }

    @Test
    fun `unknown id returns null without ever calling the provider`() {
        val provider = FakeProvider { error("should not be called for an id not in the catalog") }
        val items = CatalogItems(catalog) { provider }

        assertNull(items.get("not_in_catalog"))
    }

    // The caching/cloning path (a resolved item is cloned before being returned) needs
    // a real ItemStack, which needs a live server registry - not exercisable here, so
    // it's covered by manual testing instead.
}
