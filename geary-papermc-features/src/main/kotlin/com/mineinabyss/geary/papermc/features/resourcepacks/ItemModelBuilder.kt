package com.mineinabyss.geary.papermc.features.resourcepacks

import com.google.gson.JsonObject
import com.mineinabyss.geary.papermc.features.resourcepacks.ItemModelSchema.itemModelComponent
import com.mineinabyss.geary.serialization.serializers.InnerSerializer
import com.mineinabyss.jsonschema.dsl.JsonSchemaDescriptor
import com.mineinabyss.jsonschema.dsl.SchemaContext
import com.mineinabyss.jsonschema.dsl.SchemaProperty
import kotlinx.serialization.Serializable
import net.kyori.adventure.key.Key
import team.unnamed.creative.ResourcePack
import team.unnamed.creative.metadata.pack.PackFormat
import team.unnamed.creative.model.Model
import team.unnamed.creative.model.ModelTexture
import team.unnamed.creative.model.ModelTextures

@Serializable(ItemModelBuilder.Serializer::class)
data class ItemModelBuilder(
    val model: ItemModelDefinition,
    val key: Key? = null,
    val oversizedInGui: Boolean = false,
) {
    // The model may sit under `model` or inline at the root, a root holding only `model` reads the same either way
    object Serializer : InnerSerializer<ItemModelDefinition, ItemModelBuilder>(
        serialName = "geary:item_model",
        inner = ItemModelDefinitionSerializer,
        transform = { definition ->
            val root = definition.json.takeIf { it.isJsonObject }?.asJsonObject?.deepCopy()
            val key = root?.remove("key")?.asString?.let(Key::key)
            val oversized = root?.remove("oversized_in_gui")?.asBoolean ?: false
            val model = root?.takeIf { it.keySet() == setOf("model") }?.get("model") ?: root ?: definition.json
            ItemModelBuilder(ItemModelDefinition(model), key, oversized)
        },
        inverseTransform = { builder ->
            ItemModelDefinition(JsonObject().apply {
                add("model", builder.model.json)
                builder.key?.let { addProperty("key", it.asString()) }
                if (builder.oversizedInGui) addProperty("oversized_in_gui", true)
            })
        },
    ), JsonSchemaDescriptor {
        context(context: SchemaContext)
        override fun SchemaProperty.defineSchema() = itemModelComponent()
    }
}

/** Generates the models an [ItemModelDefinition] asks for, off the textures and .bbmodels an artist provides */
class ModelBuilder(
    private val pack: ResourcePack,
    format: PackFormat,
) {
    private val bbModels = BBModelGenerator(pack, format)

    /** Flat models are written at their texture's own path, the way prefabs already name the two in step */
    fun fromTexture(texture: Key, parentModel: Key): Key {
        val modelTextures = ModelTextures.of(listOf(ModelTexture.ofKey(texture)), null, emptyMap())
        Model.model().key(texture).parent(parentModel).textures(modelTextures).build().addTo(pack)

        return texture
    }

    /** Models filling a parent's texture variables, like `all` for block/cube_all, are written at the first variable's texture */
    fun fromTextureVariables(variables: Map<String, Key>, parentModel: Key): Key {
        val key = requireNotNull(variables.values.firstOrNull()) { "texture needs at least one variable" }
        val textures = variables.mapValues { ModelTexture.ofKey(it.value) }
        val modelTextures = ModelTextures.of(emptyList(), textures["particle"], textures - "particle")
        Model.model().key(key).parent(parentModel).textures(modelTextures).build().addTo(pack)

        return key
    }

    fun fromBBModel(bbmodel: Key): Key = bbModels.generate(bbmodel)
}
