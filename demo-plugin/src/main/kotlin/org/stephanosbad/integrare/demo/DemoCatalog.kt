/*
 * Integrare demo plugin - exercises the library's own functionality
 * Copyright (C) 2025 StephanosBad
 */
package org.stephanosbad.integrare.demo

import org.bukkit.Material
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.plugin.Plugin
import org.stephanosbad.integrare.catalog.CatalogItem
import org.stephanosbad.integrare.catalog.CatalogRecipe
import org.stephanosbad.integrare.catalog.Ingredient
import org.stephanosbad.integrare.catalog.ItemCatalog
import org.stephanosbad.integrare.catalog.TextureSource

/**
 * Three simple catalog items, one of each kind Integrare supports, plus one
 * recipe of every kind - just enough to exercise every piece of the library
 * end to end against whichever provider is installed. Also includes one
 * deliberately-uncraftable recipe (an unavailable-material ingredient every provider
 * should log a warning for and drop, rather than silently produce nothing) so that path
 * gets exercised live too, not just unit-tested.
 *
 * Named "rooby", not "ruby": Oraxen ships a bundled example item literally called
 * "ruby_helmet" (items/armors.yml) - Oraxen item ids are a flat global namespace, not
 * scoped per plugin, so "ruby_helmet" here silently collided with it (last-loaded
 * definition wins), and a player equipping ours got Oraxen's bundled open-face worn skin
 * instead. Confirmed live on 2026-12-12. The whole "ruby" theme was renamed rather than
 * just the one colliding item, since Oraxen's bundled examples use "ruby" broadly
 * (ruby_helmet/ruby_chestplate/ruby_leggings/ruby_boots, equipment set "ruby").
 */
object DemoCatalog {
    const val NAMESPACE = "integraredemo"

    fun create(plugin: Plugin): ItemCatalog {
        val block = CatalogItem.Block(
            id = "rooby_block",
            displayName = "<red>Rooby Block",
            texture = "block/rooby"
        )
        val sword = CatalogItem.Item(
            id = "rooby_sword",
            displayName = "<red>Rooby Sword",
            texture = "item/rooby_sword",
            baseMaterial = Material.DIAMOND_SWORD,
            handheld = true,
            attackDamage = 8.0,
            attackSpeed = 1.6
        )
        val chair = CatalogItem.Furniture(
            id = "rooby_chair",
            displayName = "<red>Rooby Chair",
            texture = "item/rooby_chair"
        )
        // Armor: supported on ItemsAdder/Oraxen/Nexo only for now - see CatalogItem.Armor.
        // wornLayerTexture: a real worn-skin layer so ItemsAdder specifically can render a
        // normal-looking helmet when worn, instead of its default flat floating icon (see
        // ItemsAdderSetup.appendArmor's own doc). A solid fill, not a detailed skin -
        // matches this whole demo's "rough shapes, not red squares" level of polish.
        val helmet = CatalogItem.Armor(
            id = "rooby_helmet",
            displayName = "<red>Rooby Helmet",
            texture = "item/rooby_helmet",
            slot = EquipmentSlot.HEAD,
            baseMaterial = Material.IRON_HELMET,
            armor = 4.0,
            armorToughness = 1.0,
            wornLayerTexture = "armor/rooby_helmet_layer_1"
        )

        val recipes = listOf(
            // Shaped: 2 rooby blocks + a stick -> a rooby sword
            CatalogRecipe.Shaped(
                id = "rooby_sword_craft",
                result = "rooby_sword",
                shape = listOf("R", "R", "S"),
                keys = mapOf('R' to Ingredient.Custom("rooby_block"), 'S' to Ingredient.Vanilla("STICK"))
            ),
            // Shapeless: 4 redstone -> a rooby block
            CatalogRecipe.Shapeless(
                id = "rooby_block_combine",
                result = "rooby_block",
                ingredients = List(4) { Ingredient.Vanilla("REDSTONE") }
            ),
            // Furnace: smelt rotten flesh into a rooby block. Deliberately NOT an input
            // with its own vanilla furnace recipe (e.g. REDSTONE_ORE -> REDSTONE) -
            // that collides with the vanilla recipe for the same input, and vanilla
            // wins rather than being overridden.
            CatalogRecipe.Furnace(
                id = "rooby_block_smelt",
                result = "rooby_block",
                input = Ingredient.Vanilla("ROTTEN_FLESH"),
                experience = 1.0f,
                cookingTime = 200
            ),
            // Stonecutting: cut a rooby block into a rooby sword. ItemsAdder doesn't offer
            // this recipe at all - see ItemsAdderSetup.registerExtraRecipes.
            CatalogRecipe.Stonecutting(
                id = "rooby_sword_cut",
                result = "rooby_sword",
                input = Ingredient.Custom("rooby_block")
            ),
            // Deliberately uncraftable on every provider: no server version has this
            // material, so each provider's setup should log a warning naming it and drop
            // the recipe, rather than silently producing nothing - confirms that path
            // live rather than only in SetupSupportTest.
            CatalogRecipe.Shapeless(
                id = "rooby_block_from_unobtainium",
                result = "rooby_block",
                ingredients = listOf(Ingredient.Vanilla("UNOBTAINIUM"))
            )
        )

        return ItemCatalog(
            namespace = NAMESPACE,
            items = listOf(block, sword, chair, helmet),
            recipes = recipes,
            textures = TextureSource.fromPluginJar(plugin, fullRoot = "pack/assets/minecraft/textures")
        )
    }
}
