package com.egelon.digitalpet.core.content

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

object SceneRowsSerializer : JsonTransformingSerializer<List<SceneRow>>(ListSerializer(SceneRow.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement =
        if (element is JsonPrimitive) JsonArray(listOf(buildJsonObject { put("scene", element) })) else element
}

object SelectionSerializer : KSerializer<Selection> {
    private val delegate = ListSerializer(String.serializer())
    override val descriptor: SerialDescriptor = SerialDescriptor("Selection", JsonElement.serializer().descriptor)

    override fun deserialize(decoder: Decoder): Selection {
        val json = decoder as JsonDecoder
        val element = json.decodeJsonElement()
        if (element is JsonPrimitive) {
            if (element.content != "all") throw SerializationException("expected \"all\" or a list of ids")
            return Selection.All
        }
        return Selection.Only(json.json.decodeFromJsonElement(delegate, element))
    }

    override fun serialize(encoder: Encoder, value: Selection) {
        val json = encoder as JsonEncoder
        json.encodeJsonElement(
            when (value) {
                Selection.All -> JsonPrimitive("all")
                is Selection.Only -> JsonArray(value.ids.map(::JsonPrimitive))
            },
        )
    }
}

object NoteSerializer : KSerializer<Note> {
    override val descriptor: SerialDescriptor = SerialDescriptor("Note", JsonElement.serializer().descriptor)

    override fun deserialize(decoder: Decoder): Note {
        val element = (decoder as JsonDecoder).decodeJsonElement()
        if (element !is JsonArray || element.size != 2) {
            throw SerializationException("a note is [pitch, length in ms]")
        }
        return Note(element[0].jsonPrimitive.content, element[1].jsonPrimitive.int)
    }

    override fun serialize(encoder: Encoder, value: Note) {
        (encoder as JsonEncoder).encodeJsonElement(JsonArray(listOf(JsonPrimitive(value.pitch), JsonPrimitive(value.lengthMs))))
    }
}
