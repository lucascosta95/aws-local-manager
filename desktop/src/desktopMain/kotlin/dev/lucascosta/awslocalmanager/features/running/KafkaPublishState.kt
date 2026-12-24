package dev.lucascosta.awslocalmanager.features.running

import dev.lucascosta.awslocalmanager.constants.AppConstants.EMPTY_STRING
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaDataFormat
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaResource
import dev.lucascosta.awslocalmanager.data.remote.GlueLatestSchemaVersion
import dev.lucascosta.awslocalmanager.data.remote.GlueSchemaInfo
import dev.lucascosta.awslocalmanager.data.remote.KafkaPublishEncoding
import dev.lucascosta.awslocalmanager.data.remote.KafkaSchemaSubject
import java.util.UUID

enum class KafkaSerializationMode {
    PLAIN,
    CONFLUENT,
    GLUE,
}

data class KafkaHeaderEntry(
    val id: String = UUID.randomUUID().toString(),
    val key: String = EMPTY_STRING,
    val value: String = EMPTY_STRING,
)

data class KafkaSchemaRegistrationState(
    val isOpen: Boolean = false,
    val targetRegistry: KafkaSerializationMode = KafkaSerializationMode.CONFLUENT,
    val subjectOrSchemaName: String = EMPTY_STRING,
    val glueRegistryName: String = EMPTY_STRING,
    val dataFormat: GlueSchemaDataFormat = GlueSchemaDataFormat.PROTOBUF,
    val compatibility: String = GlueSchemaResource.DEFAULT_COMPATIBILITY,
    val schemaDefinition: String = EMPTY_STRING,
    val loadedFileName: String? = null,
    val isSubmitting: Boolean = false,
    val error: String? = null,
) {
    val canSubmit: Boolean
        get() =
            !isSubmitting &&
                subjectOrSchemaName.isNotBlank() &&
                schemaDefinition.isNotBlank() &&
                (targetRegistry != KafkaSerializationMode.GLUE || glueRegistryName.isNotBlank())
}

data class KafkaPublishState(
    val mode: KafkaSerializationMode = KafkaSerializationMode.PLAIN,
    val isLoadingSchemas: Boolean = false,
    val schemaError: String? = null,
    val confluentSubjects: List<KafkaSchemaSubject> = emptyList(),
    val selectedConfluentSubject: KafkaSchemaSubject? = null,
    val glueRegistries: List<String> = emptyList(),
    val selectedGlueRegistry: String? = null,
    val glueSchemas: List<GlueSchemaInfo> = emptyList(),
    val selectedGlueSchema: GlueLatestSchemaVersion? = null,
    val protoMessageTypes: List<String> = emptyList(),
    val selectedProtoMessageType: String? = null,
    val messageKey: String = EMPTY_STRING,
    val headers: List<KafkaHeaderEntry> = emptyList(),
    val isSchemaDialogOpen: Boolean = false,
    val isKeyHeadersDialogOpen: Boolean = false,
    val registration: KafkaSchemaRegistrationState = KafkaSchemaRegistrationState(),
) {
    val metadataCount: Int
        get() = headers.count { it.key.isNotBlank() } + if (messageKey.isNotBlank()) 1 else 0
    val activeSchemaFormat: GlueSchemaDataFormat?
        get() =
            when (mode) {
                KafkaSerializationMode.PLAIN -> null
                KafkaSerializationMode.CONFLUENT -> selectedConfluentSubject?.type?.let(GlueSchemaDataFormat::fromCliValue)
                KafkaSerializationMode.GLUE -> selectedGlueSchema?.dataFormat?.let(GlueSchemaDataFormat::fromCliValue)
            }

    val isProtobufMode: Boolean
        get() = activeSchemaFormat == GlueSchemaDataFormat.PROTOBUF

    val isReadyToSend: Boolean
        get() =
            when (mode) {
                KafkaSerializationMode.PLAIN -> true
                KafkaSerializationMode.CONFLUENT -> selectedConfluentSubject != null && !isLoadingSchemas
                KafkaSerializationMode.GLUE -> selectedGlueSchema != null && !isLoadingSchemas
            }

    fun toEncoding(): KafkaPublishEncoding? =
        when (mode) {
            KafkaSerializationMode.PLAIN -> KafkaPublishEncoding.Plain
            KafkaSerializationMode.CONFLUENT ->
                selectedConfluentSubject?.let { subject ->
                    KafkaPublishEncoding.Confluent(
                        schemaId = subject.id,
                        messageType = selectedProtoMessageType?.takeIf { it.isNotBlank() && isProtobufMode },
                    )
                }

            KafkaSerializationMode.GLUE ->
                selectedGlueSchema?.let { schema ->
                    val format = GlueSchemaDataFormat.fromCliValue(schema.dataFormat) ?: return null
                    KafkaPublishEncoding.Glue(
                        registry = schema.registry,
                        schemaName = schema.name,
                        dataFormat = format,
                        schemaVersionId = schema.versionId,
                        schemaDefinition = schema.definition,
                        messageType = selectedProtoMessageType?.takeIf { it.isNotBlank() && format == GlueSchemaDataFormat.PROTOBUF },
                    )
                }
        }

    fun headersMap(): Map<String, String> = headers.filter { it.key.isNotBlank() }.associate { it.key.trim() to it.value }
}
