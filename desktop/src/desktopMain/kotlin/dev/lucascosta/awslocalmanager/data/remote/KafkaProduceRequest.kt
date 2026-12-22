package dev.lucascosta.awslocalmanager.data.remote

import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaDataFormat

sealed interface KafkaProducePayload {
    data class PlainText(val value: String) : KafkaProducePayload

    data class ConfluentSchema(
        val schemaId: Int,
        val schemaType: String? = null,
        val jsonValue: String,
    ) : KafkaProducePayload

    data class RawBinary(val bytes: ByteArray) : KafkaProducePayload {
        override fun equals(other: Any?): Boolean = this === other || (other is RawBinary && bytes.contentEquals(other.bytes))

        override fun hashCode(): Int = bytes.contentHashCode()
    }
}

data class KafkaProduceRequest(
    val topic: String,
    val payload: KafkaProducePayload,
    val key: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

sealed interface KafkaPublishEncoding {
    data object Plain : KafkaPublishEncoding

    data class Confluent(
        val schemaId: Int,
        val messageType: String? = null,
    ) : KafkaPublishEncoding

    data class Glue(
        val registry: String,
        val schemaName: String,
        val dataFormat: GlueSchemaDataFormat,
        val schemaVersionId: String,
        val schemaDefinition: String,
        val messageType: String? = null,
    ) : KafkaPublishEncoding
}
