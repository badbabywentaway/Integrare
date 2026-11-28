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
import org.bukkit.inventory.EquipmentSlot
import org.stephanosbad.integrare.ProviderKind
import org.stephanosbad.integrare.catalog.CatalogItem
import org.stephanosbad.integrare.catalog.CatalogRecipe
import org.stephanosbad.integrare.catalog.Ingredient
import org.stephanosbad.integrare.catalog.ItemCatalog
import org.stephanosbad.integrare.catalog.TextureResolution
import java.awt.image.BufferedImage
import java.io.File
import java.util.logging.Logger
import javax.imageio.ImageIO

/**
 * Installs an [ItemCatalog] into Nexo's plugin folder.
 *
 * Writes `items/<namespace>_blocks.yml`, recipe files under `recipes/shaped/`,
 * `recipes/shapeless/`, `recipes/furnace/` and `recipes/stonecutting/`, and
 * models and textures under `pack/assets/<namespace>/`.
 *
 * Written against Nexo's documented config format and the keys its parsers
 * read; not yet run against a live Nexo server (premium license required).
 *
 * @param nexoFolder Nexo's plugin data folder
 * @param pluginName Name used in generated comments and the README
 */
class NexoSetup(
    private val catalog: ItemCatalog,
    private val nexoFolder: File,
    private val logger: Logger,
    private val pluginName: String,
    private val resolveMaterial: (String) -> Material? = Material::matchMaterial
) : ProviderSetup {

    override val kind = ProviderKind.NEXO

    private val namespace = catalog.namespace
    private val itemsFile = File(nexoFolder, "items/${namespace}_blocks.yml")
    private val assetsFolder = File(nexoFolder, "pack/assets/$namespace")
    private val shapedFile = File(nexoFolder, "recipes/shaped/$namespace.yml")
    private val shapelessFile = File(nexoFolder, "recipes/shapeless/$namespace.yml")
    private val furnaceFile = File(nexoFolder, "recipes/furnace/$namespace.yml")
    private val stonecuttingFile = File(nexoFolder, "recipes/stonecutting/$namespace.yml")
    private val readmeFile = File(nexoFolder, "${pluginName}_README.txt")

    private val recipes = catalog.recipes.filter { it.isAvailable(resolveMaterial) }
    private val blocks = catalog.items.filterIsInstance<CatalogItem.Block>()
    private val furniture = catalog.items.filterIsInstance<CatalogItem.Furniture>()
    private val headModelArmor = catalog.items.filterIsInstance<CatalogItem.Armor>()
        .filter { it.slot == EquipmentSlot.HEAD && it.wornHeadModelTexture != null && it.wornLayerTexture == null }
    private val wornLayerArmor = catalog.items.filterIsInstance<CatalogItem.Armor>().filter { it.wornLayerTexture != null }

    override val nextSteps = listOf(
        "Run /nexo reload all",
        "Restart the server (recommended)",
        "Players receive the updated resource pack on join"
    )

    override val serverRequirements = ProviderSetup.NOTE_BLOCK_REQUIREMENTS + listOf(
        "    disable-tripwire-updates: true",
        "    disable-chorus-plant-updates: true"
    )

    override fun isAlreadySetup(): Boolean =
        itemsFile.exists() && (recipes.isEmpty() || shapedFile.exists() || shapelessFile.exists())

    override fun install(force: Boolean): SetupResult {
        val messages = mutableListOf<String>()

        if (isAlreadySetup()) {
            if (!force) {
                return SetupResult(
                    success = true,
                    alreadySetup = true,
                    messages = listOf(
                        "$pluginName Nexo configuration already exists.",
                        "Files are located in: ${itemsFile.parentFile.absolutePath}"
                    )
                )
            }
            messages.add("Force mode enabled - deleting existing configuration...")
            listOf(itemsFile, shapedFile, shapelessFile, furnaceFile, stonecuttingFile, readmeFile).forEach { it.delete() }
            assetsFolder.deleteRecursively()
            messages.add("  ✓ Old configuration deleted")
        }

        return try {
            messages.add("Generating items configuration...")
            itemsFile.parentFile.mkdirs()
            itemsFile.writeText(itemsYaml())
            messages.add("  ✓ Items configuration created (${catalog.items.size} items)")

            messages.add("Copying texture files...")
            var textures = catalog.items.count { item ->
                copyTexture(catalog, item, TextureResolution.REDUCED,
                    File(assetsFolder, "textures/${item.texture}.png"), logger)
            }
            textures += headModelArmor.count { piece ->
                copyTexture(catalog, piece.wornHeadModelTexture!!, TextureResolution.REDUCED,
                    File(assetsFolder, "textures/${piece.wornHeadModelTexture}.png"), logger)
            }
            textures += wornLayerArmor.count { piece ->
                copyTexture(catalog, piece.wornLayerTexture!!, TextureResolution.FULL,
                    File(assetsFolder, "textures/${piece.wornLayerTexture}.png"), logger)
            }
            messages.add("  ✓ Copied $textures texture files")

            messages.add("Generating block models...")
            writeBlockModels()
            messages.add("  ✓ Generated ${blocks.size} block models")

            if (furniture.isNotEmpty()) {
                messages.add("Generating furniture models...")
                writeFurnitureModels()
                messages.add("  ✓ Generated ${furniture.size} furniture models")
            }

            if (headModelArmor.isNotEmpty()) {
                messages.add("Generating armor head models...")
                writeArmorModels()
                messages.add("  ✓ Generated ${headModelArmor.size} armor head models")
            }

            if (wornLayerArmor.isNotEmpty()) {
                messages.add("Generating armor blank layer textures...")
                wornLayerArmor.forEach { writeBlankArmorLayer(it) }
                messages.add("  ✓ ${wornLayerArmor.size} blank layer textures")
            }

            messages.add("Generating recipes...")
            writeRecipes()
            messages.add("  ✓ Recipes configuration created (${recipes.size} recipes)")

            writeReadme(
                readmeFile, pluginName, "Nexo", catalog,
                listOf(
                    "items/${itemsFile.name} - item definitions",
                    "recipes/shaped/$namespace.yml, recipes/shapeless/$namespace.yml, " +
                        "recipes/furnace/$namespace.yml, recipes/stonecutting/$namespace.yml - recipes",
                    "pack/assets/$namespace/ - textures and block models"
                ),
                nextSteps
            )
            messages.add("  ✓ ${readmeFile.name} created")

            messages.add("")
            messages.add("=== Setup Complete! ===")
            messages.add("")
            messages.add("NEXT STEPS:")
            nextSteps.forEachIndexed { index, step -> messages.add("${index + 1}. $step") }
            messages.add("")

            SetupResult(success = true, alreadySetup = false, messages = messages)
        } catch (e: Exception) {
            messages.add("ERROR: ${e.message}")
            logger.severe("Failed to set up Nexo integration: ${e.message}")
            e.printStackTrace()
            SetupResult(success = false, alreadySetup = false, messages = messages)
        }
    }

    /** Model path below models/block, e.g. "cyan/a" for texture "block/cyan/a" */
    private fun modelPath(block: CatalogItem.Block) = block.texture.substringAfter('/')

    private fun itemsYaml(): String = buildString {
        appendLine("# $pluginName Items Configuration for Nexo")
        appendLine("# Auto-generated by $pluginName plugin")
        appendLine("# DO NOT EDIT MANUALLY - changes are overwritten when setup is forced")
        appendLine()
        for (item in catalog.items) {
            when (item) {
                is CatalogItem.Block -> appendBlock(item)
                is CatalogItem.Item -> appendItem(item)
                is CatalogItem.Furniture -> appendFurniture(item)
                is CatalogItem.Armor -> appendArmor(item)
            }
            appendLine()
        }
    }

    private fun StringBuilder.appendBlock(block: CatalogItem.Block) {
        appendLine("${block.id}:")
        appendLine("  itemname: ${yamlQuote(block.displayNameFor(ProviderKind.NEXO))}")
        appendLine("  material: NOTE_BLOCK")
        appendLine("  Pack:")
        appendLine("    model: $namespace:block/${modelPath(block)}")
        appendLine("  Mechanics:")
        appendLine("    custom_block:")
        appendLine("      type: NOTEBLOCK")
        appendLine("      drop:")
        appendLine("        silktouch: false")
        appendLine("        fortune: false")
        appendLine("        minimal_type: ${block.minimumTier.name}")
        appendLine("        best_tool: null")
        appendLine("        loots:")
        appendLine("          - nexo_item: ${block.id}")
    }

    private fun StringBuilder.appendItem(item: CatalogItem.Item) {
        appendLine("${item.id}:")
        appendLine("  itemname: ${yamlQuote(item.displayNameFor(ProviderKind.NEXO))}")
        appendLine("  material: ${item.baseMaterialFor(ProviderKind.NEXO).name}")
        if (item.lore.isNotEmpty()) {
            appendLine("  lore:")
            item.lore.forEach { appendLine("    - ${yamlQuote(it)}") }
        }
        appendLine("  Pack:")
        appendLine("    generate_model: true")
        appendLine("    parent_model: ${yamlQuote(if (item.handheld) "item/handheld" else "item/generated")}")
        appendLine("    textures:")
        appendLine("      layer0: $namespace:${item.texture}")
        val hasTool = item.miningTier != null && item.toolKind != null
        if (item.durability != null || hasTool) {
            appendLine("  Components:")
            item.durability?.let { appendLine("    max_damage: $it") }
            if (hasTool) appendToolComponent(item, "    ")
        }
        if (item.attackDamage != null && item.attackSpeed != null) {
            appendLine("  AttributeModifiers:")
            appendAttribute("attack_damage", formatWhole(item.attackDamage), item.id, "mainhand")
            appendAttribute("attack_speed", item.attackSpeed.toString(), item.id, "mainhand")
        }
    }

    /**
     * Writes a wearable armor piece. Without [wornLayerTexture][CatalogItem.Armor.wornLayerTexture]
     * or [wornHeadModelTexture][CatalogItem.Armor.wornHeadModelTexture], the worn-body appearance
     * is [item]'s own [baseMaterial][CatalogItem.Armor.baseMaterialFor]'s vanilla look - only the
     * inventory icon and optional stat bonuses are custom. `Components.equippable` and
     * `AttributeModifiers` schema per Nexo's component-based (1.21.2+) armor docs.
     *
     * [wornLayerTexture] - confirmed working live for HEAD, contrary to Nexo's own bundled
     * `nexo_armor.yml` example, which only demonstrates `CustomArmor`'s `layer1`/`layer2` for
     * CHEST/LEGS/FEET and uses a plain 3D model for HEAD instead (presumably a stylistic choice
     * in that example, not a real limitation) - takes priority over [wornHeadModelTexture] when
     * both are set, since it keeps the custom flat icon AND gives a properly-shaped worn
     * appearance (reusing the real head UV region), unlike the model path which replaces the
     * icon with a crude 3D-rendered box (see [writeArmorModels]). `CustomArmor.id` is this
     * item's own id - every piece of this one item is its own "set" for now (no shared sets
     * across items yet).
     */
    private fun StringBuilder.appendArmor(item: CatalogItem.Armor) {
        appendLine("${item.id}:")
        appendLine("  itemname: ${yamlQuote(item.displayNameFor(ProviderKind.NEXO))}")
        appendLine("  material: ${item.baseMaterialFor(ProviderKind.NEXO).name}")
        if (item.lore.isNotEmpty()) {
            appendLine("  lore:")
            item.lore.forEach { appendLine("    - ${yamlQuote(it)}") }
        }
        appendLine("  Pack:")
        if (item.wornLayerTexture == null && item.wornHeadModelTexture != null && item.slot == EquipmentSlot.HEAD) {
            appendLine("    model: $namespace:item/${item.id}")
        } else {
            appendLine("    generate_model: true")
            appendLine("    parent_model: \"item/generated\"")
            appendLine("    textures:")
            appendLine("      layer0: $namespace:${item.texture}")
        }
        if (item.wornLayerTexture != null) {
            val populatedLayer = if (item.slot == EquipmentSlot.LEGS) 2 else 1
            val blankLayer = if (populatedLayer == 1) 2 else 1
            appendLine("  CustomArmor:")
            appendLine("    id: ${item.id}")
            appendLine("    layer$populatedLayer: $namespace:${item.wornLayerTexture}")
            appendLine("    layer$blankLayer: $namespace:armor/${item.id}_blank_layer_$blankLayer")
        }
        appendLine("  Components:")
        item.durability?.let { appendLine("    max_damage: $it") }
        appendLine("    equippable:")
        appendLine("      slot: ${item.slot.name}")
        if (item.wornLayerTexture != null) appendLine("      asset_id: $namespace:${item.id}")
        val slot = item.slot.name.lowercase()
        val stats = buildList {
            item.armor?.let { add("armor" to formatWhole(it)) }
            item.armorToughness?.let { add("armor_toughness" to formatWhole(it)) }
            item.knockbackResistance?.let { add("knockback_resistance" to it.toString()) }
        }
        if (stats.isNotEmpty()) {
            appendLine("  AttributeModifiers:")
            stats.forEach { (attribute, amount) -> appendAttribute(attribute, amount, item.id, slot) }
        }
    }

    private fun StringBuilder.appendAttribute(attribute: String, amount: String, id: String, slot: String) {
        appendLine("    - attribute: $attribute")
        appendLine("      amount: $amount")
        appendLine("      operation: ADD_NUMBER")
        appendLine("      slot: $slot")
        appendLine("      key: $namespace:${id}_$attribute")
    }

    /**
     * Writes a static, non-seating furniture piece. Schema confirmed against Nexo's own
     * bundled `items/nexo_defaults/nexo_furniture.yml` example (explicit Pack.model reference,
     * hitbox.barriers, limited_placing); not yet live-tested. Unlike regular items (which use
     * generate_model: true successfully - see appendItem), furniture's bundled examples all use
     * an explicit model reference, so this does the same via writeFurnitureModels() rather than
     * assuming generate_model works the same way under Mechanics.furniture.
     */
    private fun StringBuilder.appendFurniture(item: CatalogItem.Furniture) {
        appendLine("${item.id}:")
        appendLine("  itemname: ${yamlQuote(item.displayNameFor(ProviderKind.NEXO))}")
        appendLine("  material: PAPER")
        if (item.lore.isNotEmpty()) {
            appendLine("  lore:")
            item.lore.forEach { appendLine("    - ${yamlQuote(it)}") }
        }
        appendLine("  Pack:")
        appendLine("    model: $namespace:item/${item.id}")
        appendLine("  Mechanics:")
        appendLine("    furniture:")
        appendLine("      limited_placing:")
        appendLine("        roof: false")
        appendLine("        floor: true")
        appendLine("        wall: false")
        appendLine("      hitbox:")
        appendLine("        barriers:")
        appendLine("        - 0,0,0")
    }

    private fun writeBlockModels() {
        for (block in blocks) {
            val file = File(assetsFolder, "models/block/${modelPath(block)}.json")
            file.parentFile.mkdirs()
            file.writeText("""
                {
                  "parent": "block/cube_all",
                  "textures": {
                    "all": "$namespace:${block.texture}"
                  }
                }
            """.trimIndent())
        }
    }

    private fun writeFurnitureModels() {
        for (piece in furniture) {
            val file = File(assetsFolder, "models/item/${piece.id}.json")
            file.parentFile.mkdirs()
            file.writeText(chairShapedModelJson(namespace, piece.texture))
        }
    }

    private fun writeArmorModels() {
        for (piece in headModelArmor) {
            val file = File(assetsFolder, "models/item/${piece.id}.json")
            file.parentFile.mkdirs()
            file.writeText(helmetShapedModelJson(namespace, piece.wornHeadModelTexture!!))
        }
    }

    /** The layer [piece]'s own [CatalogItem.Armor.wornLayerTexture] doesn't use, left blank. */
    private fun writeBlankArmorLayer(piece: CatalogItem.Armor) {
        val blankLayer = if (piece.slot == EquipmentSlot.LEGS) 1 else 2
        val file = File(assetsFolder, "textures/armor/${piece.id}_blank_layer_$blankLayer.png")
        file.parentFile.mkdirs()
        ImageIO.write(BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB), "png", file)
    }

    private fun writeRecipes() {
        val shapeless = recipes.filterIsInstance<CatalogRecipe.Shapeless>()
        val shaped = recipes.filterIsInstance<CatalogRecipe.Shaped>()
        val furnace = recipes.filterIsInstance<CatalogRecipe.Furnace>()
        val stonecutting = recipes.filterIsInstance<CatalogRecipe.Stonecutting>()
        if (shapeless.isNotEmpty()) writeRecipeFile(shapelessFile, "Shapeless") { shapeless.forEach { appendShapeless(it) } }
        if (shaped.isNotEmpty()) writeRecipeFile(shapedFile, "Shaped") { shaped.forEach { appendShaped(it) } }
        if (furnace.isNotEmpty()) writeRecipeFile(furnaceFile, "Furnace") { furnace.forEach { appendFurnace(it) } }
        if (stonecutting.isNotEmpty()) writeRecipeFile(stonecuttingFile, "Stonecutting") { stonecutting.forEach { appendStonecutting(it) } }
    }

    private fun writeRecipeFile(file: File, title: String, body: StringBuilder.() -> Unit) {
        file.parentFile.mkdirs()
        file.writeText(buildString {
            appendLine("# $pluginName $title Recipes")
            appendLine("# Auto-generated by $pluginName plugin")
            appendLine()
            body()
        })
    }

    private fun StringBuilder.appendIngredient(ingredient: Ingredient) = when (ingredient) {
        is Ingredient.Vanilla -> appendLine("      minecraft_type: ${ingredient.material}")
        is Ingredient.Custom -> appendLine("      nexo_item: ${ingredient.id}")
    }

    private fun StringBuilder.appendResult(recipe: CatalogRecipe) {
        appendLine("${recipe.id}:")
        appendLine("  result:")
        appendLine("    nexo_item: ${recipe.result}")
        appendLine("    amount: ${recipe.amount}")
        appendLine("  ingredients:")
    }

    private fun StringBuilder.appendShapeless(recipe: CatalogRecipe.Shapeless) {
        appendResult(recipe)
        recipe.ingredients.forEachIndexed { index, ingredient ->
            appendLine("    ${'A' + index}:")
            appendLine("      amount: 1")
            appendIngredient(ingredient)
        }
        appendLine()
    }

    private fun StringBuilder.appendShaped(recipe: CatalogRecipe.Shaped) {
        appendResult(recipe)
        for ((key, ingredient) in recipe.keys) {
            // Not recipe.count(key): Nexo's loader treats an ingredient's "amount" > 1 on
            // a SHAPED recipe as "this many in one matching cell" (confirmed by decompiling
            // RecipeLoader.recipeIngredient - it switches to a stack-size-checking predicate
            // choice), not "this key occupies this many cells in the pattern". A letter that
            // repeats across the shape already means one matching cell per occurrence, each
            // needing exactly 1 - same as Bukkit's own ShapedRecipe.setIngredient(char, ...).
            appendLine("    $key:")
            appendLine("      amount: 1")
            appendIngredient(ingredient)
        }
        appendLine("  shape:")
        recipe.shape.forEach { row -> appendLine("    - ${if (' ' in row) "'$row'" else row}") }
        appendLine()
    }

    private fun StringBuilder.appendFurnace(recipe: CatalogRecipe.Furnace) {
        appendLine("${recipe.id}:")
        appendLine("  experience: ${recipe.experience}")
        appendLine("  cookingTime: ${recipe.cookingTime}")
        appendLine("  result:")
        appendLine("    nexo_item: ${recipe.result}")
        appendLine("    amount: ${recipe.amount}")
        appendLine("  input:")
        appendIngredient(recipe.input)
        appendLine()
    }

    private fun StringBuilder.appendStonecutting(recipe: CatalogRecipe.Stonecutting) {
        appendLine("${recipe.id}:")
        appendLine("  result:")
        appendLine("    nexo_item: ${recipe.result}")
        appendLine("    amount: ${recipe.amount}")
        appendLine("  input:")
        appendIngredient(recipe.input)
        appendLine()
    }
}
