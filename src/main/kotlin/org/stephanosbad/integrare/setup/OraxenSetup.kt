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
import org.stephanosbad.integrare.catalog.ToolTier
import java.awt.image.BufferedImage
import java.io.File
import java.util.logging.Logger
import javax.imageio.ImageIO

/**
 * Installs an [ItemCatalog] into Oraxen's plugin folder.
 *
 * Writes `items/<namespace>_blocks.yml`, appends recipes to Oraxen's shared
 * `recipes/shaped.yml`, `recipes/shapeless.yml`, `recipes/furnace.yml` and
 * `recipes/stonecutting.yml` (keys prefixed with the namespace), and adds
 * models and textures to Oraxen's pack folder. Blocks are note block
 * mechanics numbered by `catalog.slotOrdered(ORAXEN)`.
 *
 * Oraxen item ids have no namespace, so catalog ids must be unique across the
 * server's Oraxen items.
 *
 * @param oraxenFolder Oraxen's plugin data folder
 * @param pluginName Name used in generated comments and the README
 * @param variationOffset Added to every block's `custom_variation` number, so
 *   this catalog's numbering doesn't collide with another Integrare-based
 *   plugin's blocks on the same server. Get this from [org.stephanosbad.integrare.SlotRegistry]
 *   rather than hardcoding it, unless migrating numbers already in use.
 */
class OraxenSetup(
    private val catalog: ItemCatalog,
    private val oraxenFolder: File,
    private val logger: Logger,
    private val pluginName: String,
    private val resolveMaterial: (String) -> Material? = Material::matchMaterial,
    private val variationOffset: Int = 0
) : ProviderSetup {

    override val kind = ProviderKind.ORAXEN

    private val namespace = catalog.namespace
    private val itemsFolder = File(oraxenFolder, "items")
    private val packFolder = File(oraxenFolder, "pack")
    private val recipesFolder = File(oraxenFolder, "recipes")
    private val itemsFile = File(itemsFolder, "${namespace}_blocks.yml")
    private val shapedFile = File(recipesFolder, "shaped.yml")
    private val shapelessFile = File(recipesFolder, "shapeless.yml")
    private val furnaceFile = File(recipesFolder, "furnace.yml")
    private val stonecuttingFile = File(recipesFolder, "stonecutting.yml")
    private val readmeFile = File(itemsFolder, "${pluginName.uppercase()}_README.txt")

    private val recipes = catalog.recipes.withAvailableMaterials(resolveMaterial, logger)
    private val blocks = catalog.items.filterIsInstance<CatalogItem.Block>()
    private val furniture = catalog.items.filterIsInstance<CatalogItem.Furniture>()
    private val wornLayerArmor = catalog.items.filterIsInstance<CatalogItem.Armor>().filter { it.wornLayerTexture != null }

    override val nextSteps = listOf("Run /oraxen reload all", "Restart the server (recommended)")

    override val serverRequirements = ProviderSetup.NOTE_BLOCK_REQUIREMENTS

    private fun recipeKey(recipe: CatalogRecipe) = "${namespace}_${recipe.id}"

    override fun isAlreadySetup(): Boolean {
        if (!itemsFile.exists()) return false
        val shapeless = recipes.filterIsInstance<CatalogRecipe.Shapeless>().firstOrNull() ?: return true
        return shapelessFile.exists() && shapelessFile.readText().contains("${recipeKey(shapeless)}:")
    }

    override fun install(force: Boolean): SetupResult {
        val messages = mutableListOf<String>()

        if (isAlreadySetup()) {
            if (!force) {
                return SetupResult(
                    success = true,
                    alreadySetup = true,
                    messages = listOf(
                        "$pluginName Oraxen configuration already exists.",
                        "Files are located in: ${itemsFolder.absolutePath}"
                    )
                )
            }
            messages.add("Force mode enabled - deleting existing configuration...")
            try {
                removePreviousInstall()
                messages.add("  ✓ Old configuration deleted")
            } catch (e: Exception) {
                messages.add("  ✗ Failed to delete old configuration: ${e.message}")
                return SetupResult(false, false, messages)
            }
        }

        return try {
            messages.add("Creating directory structure...")
            itemsFolder.mkdirs()
            recipesFolder.mkdirs()

            messages.add("Generating items configuration...")
            itemsFile.writeText(itemsYaml())
            messages.add("  ✓ Items configuration created (${catalog.items.size} items)")

            messages.add("Generating recipes configuration...")
            appendRecipes()
            messages.add("  ✓ Recipes configuration created (${recipes.size} recipes)")

            messages.add("Generating model files...")
            messages.add("  ✓ Generated ${writeModels()} model files (blocks + items)")

            messages.add("Copying texture files...")
            val textures = catalog.items.count { item ->
                copyTexture(catalog, item, TextureResolution.REDUCED,
                    File(packFolder, "assets/$namespace/textures/${item.texture}.png"), logger)
            }
            messages.add("  ✓ Copied $textures texture files")

            if (wornLayerArmor.isNotEmpty()) {
                messages.add("Generating armor layer textures...")
                wornLayerArmor.forEach { writeArmorLayerTextures(it) }
                messages.add("  ✓ ${wornLayerArmor.size} armor layer texture sets")
            }

            messages.add("Creating README...")
            writeReadme(
                readmeFile, pluginName, "Oraxen", catalog,
                listOf(
                    "items/${itemsFile.name} - item definitions",
                    "recipes/shaped.yml, recipes/shapeless.yml, recipes/furnace.yml, recipes/stonecutting.yml - recipes prefixed '${namespace}_'",
                    "pack/assets/$namespace/textures/ - textures",
                    "pack/assets/minecraft/models/ - block and item models"
                ),
                nextSteps
            )
            messages.add("  ✓ ${readmeFile.name} created")

            messages.add("")
            messages.add("=== Setup Complete! ===")
            messages.add("Files copied to: ${itemsFolder.absolutePath}")
            messages.add("")
            messages.add("NEXT STEPS:")
            nextSteps.forEachIndexed { index, step -> messages.add("${index + 1}. $step") }
            messages.add("")

            SetupResult(success = true, alreadySetup = false, messages = messages)
        } catch (e: Exception) {
            messages.add("ERROR: ${e.message}")
            logger.severe("Failed to set up Oraxen configuration: ${e.message}")
            e.printStackTrace()
            SetupResult(success = false, alreadySetup = false, messages = messages)
        }
    }

    // ── Items ────────────────────────────────────────────────────────────────

    private fun itemsYaml(): String = buildString {
        appendLine("# $pluginName - Oraxen Items Configuration")
        appendLine("# Auto-generated by $pluginName plugin")
        appendLine("# Total: ${catalog.items.size} items (${blocks.size} blocks + ${catalog.items.size - blocks.size} other items)")
        appendLine("")

        val variations = catalog.slotOrdered(ProviderKind.ORAXEN)
            .filterIsInstance<CatalogItem.Block>()
            .withIndex().associate { (index, block) -> block.id to variationOffset + index + 1 }

        for (item in catalog.items) {
            when (item) {
                is CatalogItem.Block -> appendBlock(item, variations.getValue(item.id))
                is CatalogItem.Item -> appendItem(item)
                is CatalogItem.Furniture -> appendFurniture(item)
                is CatalogItem.Armor -> appendArmor(item)
            }
            appendLine("")
        }
    }

    private fun StringBuilder.appendBlock(block: CatalogItem.Block, variation: Int) {
        appendLine("${block.id}:")
        appendLine("  displayname: ${yamlQuote(block.displayNameFor(ProviderKind.ORAXEN))}")
        appendLine("  material: PAPER")
        appendLine("  Pack:")
        appendLine("    generate_model: false")
        appendLine("    model: item/${block.id}")
        appendLine("  Mechanics:")
        appendLine("    noteblock:")
        appendLine("      custom_variation: $variation")
        appendLine("      directional: false")
        appendLine("      hardness: ${block.hardness}")
        appendLine("      block_model: block/${block.id}")
        appendLine("      drop:")
        appendLine("        silktouch: false")
        appendLine("        minimal_type:")
        for (tier in ToolTier.entries.filter { it >= block.minimumTier }) {
            for (kind in block.breakTools) appendLine("          - ${tier.name}_${kind.name}")
        }
        appendLine("        loots:")
        appendLine("          - { oraxen_item: ${block.id}, probability: 1.0 }")
    }

    /**
     * Writes a static, non-seating furniture piece. Schema confirmed against Oraxen's own
     * bundled `items/furniture.yml` example (DISPLAY_ENTITY type, barrier, limited_placing) -
     * live-tested and found that without `hitboxes`/`display_entity_properties`,
     * `OraxenFurniture.getFurnitureMechanic(id)` returns null (no mechanic ever registers,
     * `/integraredemo furniture place` fails silently) even though the item itself loads
     * fine. Every DISPLAY_ENTITY example in that bundled file has both, so they're added
     * here even for a plain non-seating piece.
     */
    private fun StringBuilder.appendFurniture(item: CatalogItem.Furniture) {
        appendLine("${item.id}:")
        appendLine("  displayname: ${yamlQuote(item.displayNameFor(ProviderKind.ORAXEN))}")
        appendLine("  material: PAPER")
        if (item.lore.isNotEmpty()) {
            appendLine("  lore:")
            item.lore.forEach { appendLine("    - ${yamlQuote(it)}") }
        }
        appendLine("  Pack:")
        appendLine("    generate_model: false")
        appendLine("    model: item/${item.id}")
        appendLine("  Mechanics:")
        appendLine("    furniture:")
        appendLine("      type: DISPLAY_ENTITY")
        appendLine("      hitboxes:")
        appendLine("        - 0,0,0 1.0,1.0")
        appendLine("      display_entity_properties:")
        appendLine("        display_transform: FIXED")
        appendLine("      barrier: true")
        appendLine("      limited_placing:")
        appendLine("        roof: false")
        appendLine("        floor: true")
        appendLine("        wall: false")
        appendLine("      drop:")
        appendLine("        silktouch: false")
        appendLine("        loots:")
        appendLine("          - { oraxen_item: ${item.id}, probability: 1.0 }")
    }

    private fun StringBuilder.appendItem(item: CatalogItem.Item) {
        appendLine("${item.id}:")
        appendLine("  displayname: ${yamlQuote(item.displayNameFor(ProviderKind.ORAXEN))}")
        appendLine("  material: ${item.baseMaterialFor(ProviderKind.ORAXEN).name}")
        if (item.handheld) appendLine("  excludeFromInventory: false")
        if (item.lore.isNotEmpty()) {
            appendLine("  lore:")
            item.lore.forEach { appendLine("    - ${yamlQuote(it)}") }
        }
        appendLine("  Pack:")
        appendLine("    generate_model: true")
        appendLine("    parent_model: ${yamlQuote(if (item.handheld) "item/handheld" else "item/generated")}")
        appendLine("    textures:")
        appendLine("      layer0: $namespace:${item.texture}")
        item.durability?.let {
            appendLine("  Mechanics:")
            appendLine("    durability:")
            appendLine("      value: $it")
        }
        if (item.attackDamage != null && item.attackSpeed != null) {
            appendLine("  AttributeModifiers:")
            appendAttributeModifier("ATTACK_DAMAGE", formatWhole(item.attackDamage), "HAND")
            appendAttributeModifier("ATTACK_SPEED", item.attackSpeed.toString(), "HAND")
        }
        if (item.miningTier != null && item.toolKind != null) {
            appendLine("  Components:")
            appendToolComponent(item, "    ")
        }
    }

    /**
     * Writes a wearable armor piece. Without [wornLayerTexture][CatalogItem.Armor.wornLayerTexture],
     * the worn-body appearance is [item]'s own [baseMaterial][CatalogItem.Armor.baseMaterialFor]'s
     * vanilla look - only the inventory icon and optional stat bonuses are custom.
     * `Components.equippable` schema per Oraxen's component-based (1.21.2+) armor docs
     * and the `AttributeModifiers` schema per its own bundled items/weapons.yml example
     * (see [appendItem]).
     *
     * With [wornLayerTexture][CatalogItem.Armor.wornLayerTexture], `equippable.model` points
     * at this item's own id as the shared equipment-asset id - confirmed by decompiling
     * Oraxen's own `ComponentArmorModels.armorPrefix`/`copyArmorLayerTextures`: it scans every
     * texture file for one whose *filename* (any folder) ends with `_armor_layer_1.png` or
     * `_armor_layer_2.png`, strips that suffix for the prefix, and uses the prefix as the
     * equipment-asset id - matching its own bundled `items/armors.yml` example, where
     * `ruby_helmet`/`ruby_chestplate`/etc. all share `equippable.model: oraxen:ruby` and a
     * `ruby_armor_layer_1/2.png` pair with no per-item YAML layer reference at all. See
     * [writeArmorLayerTextures].
     *
     * The generated equipment asset always lands under the **`oraxen:`** namespace
     * (`assets/oraxen/equipment/<id>.json`, `assets/oraxen/textures/entity/equipment/...`),
     * regardless of which plugin's pack folder the source texture came from - confirmed by
     * inspecting a compiled `pack.zip` directly. `model:` must reference it as `oraxen:<id>`,
     * not `$namespace:<id>`; this item's own namespace never contains the generated asset.
     * A prior version of this code used `$namespace:${item.id}`, which happened to look
     * correct only because of an unrelated item-id collision that masked it - see
     * `DemoCatalog`'s own "rooby" rename history.
     */
    private fun StringBuilder.appendArmor(item: CatalogItem.Armor) {
        appendLine("${item.id}:")
        appendLine("  displayname: ${yamlQuote(item.displayNameFor(ProviderKind.ORAXEN))}")
        appendLine("  material: ${item.baseMaterialFor(ProviderKind.ORAXEN).name}")
        if (item.lore.isNotEmpty()) {
            appendLine("  lore:")
            item.lore.forEach { appendLine("    - ${yamlQuote(it)}") }
        }
        appendLine("  Pack:")
        appendLine("    generate_model: true")
        appendLine("    parent_model: \"item/generated\"")
        appendLine("    textures:")
        appendLine("      layer0: $namespace:${item.texture}")
        appendLine("  Components:")
        appendLine("    equippable:")
        appendLine("      slot: ${item.slot.name}")
        if (item.wornLayerTexture != null) appendLine("      model: oraxen:${item.id}")
        item.durability?.let {
            appendLine("  Mechanics:")
            appendLine("    durability:")
            appendLine("      value: $it")
        }
        val stats = buildList {
            item.armor?.let { add("ARMOR" to formatWhole(it)) }
            item.armorToughness?.let { add("ARMOR_TOUGHNESS" to formatWhole(it)) }
            item.knockbackResistance?.let { add("KNOCKBACK_RESISTANCE" to it.toString()) }
        }
        if (stats.isNotEmpty()) {
            appendLine("  AttributeModifiers:")
            stats.forEach { (attribute, amount) -> appendAttributeModifier(attribute, amount, item.slot.name) }
        }
    }

    /**
     * Schema confirmed against Oraxen's own bundled items/weapons.yml example: a list of
     * inline maps, keyed by the current Bukkit Attribute enum name (no "GENERIC_" prefix -
     * that was removed from org.bukkit.attribute.Attribute).
     */
    private fun StringBuilder.appendAttributeModifier(attribute: String, amount: String, slot: String) {
        appendLine("    - { attribute: $attribute, amount: $amount, operation: 0, slot: $slot }")
    }

    /**
     * Writes the two layer textures Oraxen's naming-convention armor-layer system picks up
     * for [item] (see [appendArmor]) - [item]'s own
     * [wornLayerTexture][CatalogItem.Armor.wornLayerTexture] goes into whichever layer its
     * [slot][CatalogItem.Armor.slot] actually uses (layer_1 for HEAD/CHEST/FEET, layer_2 for
     * LEGS, matching vanilla's own armor-layer convention); the other layer, unused by this
     * piece, is a blank transparent placeholder generated on the fly. The destination
     * filenames - not their folder - are what Oraxen's own code matches on.
     */
    private fun writeArmorLayerTextures(item: CatalogItem.Armor) {
        val wornTexture = item.wornLayerTexture ?: return
        val populatedLayer = if (item.slot == EquipmentSlot.LEGS) 2 else 1
        val blankLayer = if (populatedLayer == 1) 2 else 1
        copyTexture(
            catalog, wornTexture, TextureResolution.FULL,
            File(packFolder, "assets/$namespace/textures/armor/${item.id}_armor_layer_$populatedLayer.png"),
            logger
        )
        val blankFile = File(packFolder, "assets/$namespace/textures/armor/${item.id}_armor_layer_$blankLayer.png")
        blankFile.parentFile.mkdirs()
        ImageIO.write(BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB), "png", blankFile)
    }

    // ── Recipes ──────────────────────────────────────────────────────────────

    /**
     * Appends the catalog's recipes to Oraxen's shared recipe files, first removing
     * any entries a previous install left there (e.g. after its items file was
     * deleted), so repeated installs never duplicate keys.
     */
    private fun appendRecipes() {
        removeOwnRecipes()
        val shapeless = recipes.filterIsInstance<CatalogRecipe.Shapeless>()
        val shaped = recipes.filterIsInstance<CatalogRecipe.Shaped>()
        val furnace = recipes.filterIsInstance<CatalogRecipe.Furnace>()
        val stonecutting = recipes.filterIsInstance<CatalogRecipe.Stonecutting>()
        if (shapeless.isNotEmpty()) shapelessFile.appendText(buildString { shapeless.forEach { appendShapeless(it) } })
        if (shaped.isNotEmpty()) shapedFile.appendText(buildString { shaped.forEach { appendShaped(it) } })
        if (furnace.isNotEmpty()) furnaceFile.appendText(buildString { furnace.forEach { appendFurnace(it) } })
        if (stonecutting.isNotEmpty()) stonecuttingFile.appendText(buildString { stonecutting.forEach { appendStonecutting(it) } })
    }

    private fun StringBuilder.appendIngredient(ingredient: Ingredient, indent: String) = when (ingredient) {
        is Ingredient.Vanilla -> appendLine("${indent}minecraft_type: ${ingredient.material}")
        is Ingredient.Custom -> appendLine("${indent}oraxen_item: ${ingredient.id}")
    }

    private fun StringBuilder.appendResult(recipe: CatalogRecipe) {
        appendLine("  result:")
        appendLine("    oraxen_item: ${recipe.result}")
        if (recipe.amount != 1) appendLine("    amount: ${recipe.amount}")
    }

    private fun StringBuilder.appendShapeless(recipe: CatalogRecipe.Shapeless) {
        appendLine("")
        appendLine("# $pluginName recipe")
        appendLine("${recipeKey(recipe)}:")
        appendResult(recipe)
        appendLine("  ingredients:")
        recipe.ingredients.forEachIndexed { index, ingredient ->
            appendLine("    ${'A' + index}:")
            appendLine("      amount: 1")
            appendIngredient(ingredient, "      ")
        }
    }

    private fun StringBuilder.appendShaped(recipe: CatalogRecipe.Shaped) {
        appendLine("")
        appendLine("# $pluginName recipe")
        appendLine("${recipeKey(recipe)}:")
        appendLine("  shape:")
        recipe.shape.forEach { appendLine("    - ${it.replace(' ', '_')}") }
        appendResult(recipe)
        appendLine("  ingredients:")
        for ((key, ingredient) in recipe.keys) {
            appendLine("    $key:")
            appendIngredient(ingredient, "      ")
        }
    }

    private fun StringBuilder.appendFurnace(recipe: CatalogRecipe.Furnace) {
        appendLine("")
        appendLine("# $pluginName recipe")
        appendLine("${recipeKey(recipe)}:")
        appendLine("  experience: ${recipe.experience}")
        appendLine("  cookingTime: ${recipe.cookingTime}")
        appendResult(recipe)
        appendLine("  input:")
        appendIngredient(recipe.input, "    ")
    }

    private fun StringBuilder.appendStonecutting(recipe: CatalogRecipe.Stonecutting) {
        appendLine("")
        appendLine("# $pluginName recipe")
        appendLine("${recipeKey(recipe)}:")
        appendResult(recipe)
        appendLine("  input:")
        appendIngredient(recipe.input, "    ")
    }

    // ── Pack ─────────────────────────────────────────────────────────────────

    /**
     * Oraxen resolves `model: item/<id>` and `block_model: block/<id>` in the
     * minecraft namespace, so block and item models are written there.
     */
    private fun writeModels(): Int {
        val blockModels = File(packFolder, "assets/minecraft/models/block")
        val itemModels = File(packFolder, "assets/minecraft/models/item")
        blockModels.mkdirs()
        itemModels.mkdirs()
        for (block in blocks) {
            File(blockModels, "${block.id}.json").writeText("""
{
  "parent": "minecraft:block/cube_all",
  "textures": {
    "all": "$namespace:${block.texture}"
  }
}
            """.trimIndent())
            File(itemModels, "${block.id}.json").writeText("""
{
  "parent": "minecraft:block/${block.id}"
}
            """.trimIndent())
        }
        for (piece in furniture) {
            File(itemModels, "${piece.id}.json").writeText(chairShapedModelJson(namespace, piece.texture))
        }
        return blocks.size * 2 + furniture.size
    }

    /** Removes everything a previous [install] wrote, leaving other Oraxen content alone. */
    private fun removePreviousInstall() {
        itemsFile.delete()
        readmeFile.delete()
        File(packFolder, "assets/$namespace").deleteRecursively()
        for (block in blocks) {
            File(packFolder, "assets/minecraft/models/block/${block.id}.json").delete()
            File(packFolder, "assets/minecraft/models/item/${block.id}.json").delete()
        }
        for (piece in furniture) {
            File(packFolder, "assets/minecraft/models/item/${piece.id}.json").delete()
        }
        removeOwnRecipes()
    }

    /** Removes every entry keyed with one of the catalog's recipe keys, and its comment. */
    private fun removeOwnRecipes() {
        val keys = catalog.recipes.map { Regex.escape(recipeKey(it)) }
        val recipeBlock = Regex(
            "(\\n# ${Regex.escape(pluginName)} recipe)?\\n(${keys.joinToString("|")}):.*?(?=\\n#|\\n\\w+:|$)",
            RegexOption.DOT_MATCHES_ALL
        )
        for (file in listOf(shapedFile, shapelessFile, furnaceFile, stonecuttingFile)) {
            if (file.exists()) file.writeText(("\n" + file.readText()).replace(recipeBlock, "").removePrefix("\n"))
        }
    }
}
