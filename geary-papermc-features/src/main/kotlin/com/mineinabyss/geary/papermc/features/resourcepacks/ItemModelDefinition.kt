package com.mineinabyss.geary.papermc.features.resourcepacks

import com.charleskorn.kaml.YamlInput
import com.charleskorn.kaml.YamlList
import com.charleskorn.kaml.YamlMap
import com.charleskorn.kaml.YamlNode
import com.charleskorn.kaml.YamlNull
import com.charleskorn.kaml.YamlScalar
import com.charleskorn.kaml.YamlTaggedNode
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.mineinabyss.geary.papermc.features.resourcepacks.ItemModelSchema.itemModel
import com.mineinabyss.jsonschema.dsl.JsonSchemaDescriptor
import com.mineinabyss.jsonschema.dsl.SchemaContext
import com.mineinabyss.jsonschema.dsl.SchemaProperty
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.buildSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import net.kyori.adventure.key.Key
import team.unnamed.creative.item.ItemModel
import team.unnamed.creative.serialize.minecraft.item.ItemSerializer

@Serializable(ItemModelDefinitionSerializer::class)
class ItemModelDefinition(val json: JsonElement)

object ItemModelDefinitionSerializer : KSerializer<ItemModelDefinition>, JsonSchemaDescriptor {
    // Contextual like ContextualSerializer so kaml hands over any node, named so schema generation can tell it apart
    @OptIn(InternalSerializationApi::class)
    override val descriptor: SerialDescriptor = buildSerialDescriptor("geary:item_model_definition", SerialKind.CONTEXTUAL)

    context(context: SchemaContext)
    override fun SchemaProperty.defineSchema() = itemModel()

    override fun deserialize(decoder: Decoder): ItemModelDefinition {
        val input = decoder as? YamlInput ?: return ItemModelDefinition(JsonParser.parseString(decoder.decodeString()))
        return ItemModelDefinition(input.node.toJson())
    }

    override fun serialize(encoder: Encoder, value: ItemModelDefinition) = encoder.encodeString(value.json.toString())

    // Select cases are matched against strings, so `when: 1` has to stay "1" while creative reads colors and thresholds only from JSON numbers
    private fun YamlNode.toJson(asStrings: Boolean = false): JsonElement = when (this) {
        is YamlMap -> JsonObject().also { json ->
            entries.forEach { (key, value) ->
                val converted = value.toJson(asStrings || key.content == "when")
                json.add(key.content.camelToSnake(), if (key.content == "tints" && converted.isJsonObject) JsonArray().apply { add(converted) } else converted)
            }
        }
        is YamlList -> JsonArray().also { json -> items.forEach { json.add(it.toJson(asStrings)) } }
        is YamlScalar -> if (asStrings) JsonPrimitive(content) else scalar(content)
        is YamlTaggedNode -> innerNode.toJson(asStrings)
        is YamlNull -> JsonNull.INSTANCE
    }

    private fun scalar(content: String): JsonPrimitive =
        content.toLongOrNull()?.let(::JsonPrimitive)
            ?: content.toDoubleOrNull()?.let(::JsonPrimitive)
            ?: content.toBooleanStrictOrNull()?.let(::JsonPrimitive)
            ?: JsonPrimitive(content)

    private fun String.camelToSnake() = replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase()
}

class ItemModelResolver(
    private val builder: ModelBuilder,
    private val fallbackModel: Key,
) {
    fun resolve(definition: ItemModelDefinition): ItemModel =
        ItemSerializer.INSTANCE.deserializeItemModel(expand(definition.json.deepCopy()))

    private fun expand(model: JsonElement): JsonElement {
        if (model.isJsonPrimitive) return reference(Key.key(model.asString), null)
        val node = model.asJsonObject
        node.get("transformation")?.let { node.add("transformation", transformation(it)) }

        val type = node.get("type")?.asString ?: when {
            node.has("texture") -> "texture"
            node.has("bbmodel") -> "bbmodel"
            else -> "reference"
        }
        when (type) {
            "texture" -> {
                val parent = node.key("parent_model") ?: Key.key("minecraft:item/generated")
                val texture = node.get("texture")
                val model = if (texture.isJsonObject) builder.fromTextureVariables(texture.asJsonObject.entrySet().associate { it.key to Key.key(it.value.asString) }, parent)
                else builder.fromTexture(Key.key(texture.asString), parent)
                return reference(model, node)
            }
            "bbmodel" -> return reference(builder.fromBBModel(node.key("bbmodel")!!), node)
            "reference" -> return reference(node.key("model") ?: fallbackModel, node)
        }

        MODEL_FIELDS.filter { node.get(it)?.isJsonNull == true }.forEach(node::remove)
        MODEL_FIELDS.filter(node::has).forEach { node.add(it, expand(node.get(it))) }
        node.get("models")?.asJsonArray?.let { models -> models.forEachIndexed { i, it -> models.set(i, expand(it)) } }
        ENTRY_LISTS.mapNotNull { node.get(it)?.asJsonArray }.flatten().map(JsonElement::getAsJsonObject).forEach { entry ->
            entry.add("model", expand(entry.inlinedModel()))
        }
        return node
    }

    private fun reference(model: Key, node: JsonObject?) = JsonObject().apply {
        addProperty("type", "minecraft:model")
        addProperty("model", model.asString())
        node?.get("tints")?.let { add("tints", it) }
        node?.get("transformation")?.let { add("transformation", it) }
    }

    // Creative reads all four fields as number arrays, so left out ones get their identity value and "x,y,z" strings are split like idofront's vector serializers
    private fun transformation(transformation: JsonElement): JsonObject {
        val given = transformation.asJsonObject
        return JsonObject().apply {
            TRANSFORMATION_DEFAULTS.forEach { (field, default) ->
                val value = given.get(field)
                val numbers = when {
                    value == null -> default
                    value.isJsonPrimitive -> value.asString.split(",").map { it.trim().toFloat() }
                    else -> value.asJsonArray.map { it.asFloat }
                }
                require(numbers.size == default.size) { "transformation.$field needs ${default.size} numbers, got $value" }
                add(field, JsonArray().apply { numbers.forEach(::add) })
            }
        }
    }

    private fun JsonObject.key(name: String): Key? = get(name)?.asString?.let(Key::key)

    // An entry holding only `model` besides its `when` or `threshold` nests the model, anything else is the model written inline
    private fun JsonObject.inlinedModel(): JsonElement {
        val modelFields = keySet() - ENTRY_FIELDS
        if (modelFields == setOf("model")) return get("model")
        return JsonObject().also { model -> modelFields.forEach { model.add(it, remove(it)) } }
    }

    private companion object {
        val MODEL_FIELDS = listOf("on_true", "on_false", "fallback")
        val ENTRY_LISTS = listOf("cases", "entries")
        val ENTRY_FIELDS = setOf("when", "threshold")
        val TRANSFORMATION_DEFAULTS = mapOf(
            "translation" to listOf(0f, 0f, 0f),
            "left_rotation" to listOf(0f, 0f, 0f, 1f),
            "scale" to listOf(1f, 1f, 1f),
            "right_rotation" to listOf(0f, 0f, 0f, 1f),
        )
    }
}
