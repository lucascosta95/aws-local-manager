package dev.lucascosta.awslocalmanager.domain

import com.amazonaws.services.schemaregistry.deserializers.protobuf.ProtobufSchemaParser
import com.google.protobuf.Descriptors

object ProtoSchemaInspector {
    private const val DEFAULT_FILE_NAME = "schema.proto"
    private val packageRegex = Regex("""^\s*package\s+([A-Za-z0-9_.]+)\s*;""", RegexOption.MULTILINE)
    private val messageRegex = Regex("""\bmessage\s+([A-Za-z_][A-Za-z0-9_]*)\s*\{""")

    fun parseFileDescriptor(
        schemaDefinition: String,
        fileName: String = DEFAULT_FILE_NAME,
    ): Result<Descriptors.FileDescriptor> =
        runCatching {
            ProtobufSchemaParser.parse(schemaDefinition, fileName)
        }

    fun extractMessageTypes(schemaDefinition: String): Result<List<String>> =
        parseFileDescriptor(schemaDefinition).map { fileDescriptor ->
            collectDescriptors(fileDescriptor.messageTypes).map { it.fullName }
        }

    // Falls back to regex scanning when a .proto imports external registry references that cannot be linked locally.
    fun extractMessageTypesWithFallback(schemaDefinition: String): List<String> =
        extractMessageTypes(schemaDefinition).getOrElse { extractMessageTypesByRegex(schemaDefinition) }

    fun findDescriptor(
        fileDescriptor: Descriptors.FileDescriptor,
        messageType: String?,
    ): Descriptors.Descriptor {
        val allDescriptors = collectDescriptors(fileDescriptor.messageTypes)
        require(allDescriptors.isNotEmpty()) { "Protobuf schema defines no message types" }
        if (messageType.isNullOrBlank()) {
            return allDescriptors.first()
        }
        return allDescriptors.firstOrNull { it.fullName == messageType }
            ?: allDescriptors.firstOrNull { it.name == messageType }
            ?: error("Message type '$messageType' not found in schema. Available: ${allDescriptors.joinToString { it.fullName }}")
    }

    private fun collectDescriptors(descriptors: List<Descriptors.Descriptor>): List<Descriptors.Descriptor> =
        descriptors
            .filterNot { it.options.mapEntry }
            .flatMap { descriptor -> listOf(descriptor) + collectDescriptors(descriptor.nestedTypes) }

    private fun extractMessageTypesByRegex(schemaDefinition: String): List<String> {
        val pkg = packageRegex.find(schemaDefinition)?.groupValues?.get(1).orEmpty()
        return messageRegex.findAll(schemaDefinition)
            .map { match ->
                val name = match.groupValues[1]
                if (pkg.isBlank()) name else "$pkg.$name"
            }
            .distinct()
            .toList()
    }
}
