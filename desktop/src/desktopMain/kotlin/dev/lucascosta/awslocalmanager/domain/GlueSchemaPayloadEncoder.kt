package dev.lucascosta.awslocalmanager.domain

import com.amazonaws.services.schemaregistry.serializers.json.JsonValidator
import com.amazonaws.services.schemaregistry.serializers.protobuf.MessageIndexFinder
import com.amazonaws.services.schemaregistry.serializers.protobuf.ProtobufWireFormatEncoder
import com.amazonaws.services.schemaregistry.utils.AWSSchemaRegistryConstants
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.protobuf.DynamicMessage
import com.google.protobuf.util.JsonFormat
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaDataFormat
import org.apache.avro.Schema
import org.apache.avro.generic.GenericDatumReader
import org.apache.avro.generic.GenericDatumWriter
import org.apache.avro.io.DecoderFactory
import org.apache.avro.io.EncoderFactory
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.UUID

object GlueSchemaPayloadEncoder {
    private const val GLUE_HEADER_SIZE = 18
    private val objectMapper = ObjectMapper()
    private val jsonValidator = JsonValidator()
    private val protobufWireFormatEncoder = ProtobufWireFormatEncoder(MessageIndexFinder())

    fun encode(
        schemaDefinition: String,
        schemaVersionId: String,
        dataFormat: GlueSchemaDataFormat,
        jsonPayload: String,
        protobufMessageType: String? = null,
    ): Result<ByteArray> =
        runCatching {
            val uuid = UUID.fromString(schemaVersionId)
            val body =
                when (dataFormat) {
                    GlueSchemaDataFormat.PROTOBUF -> encodeProtobuf(schemaDefinition, jsonPayload, protobufMessageType)
                    GlueSchemaDataFormat.AVRO -> encodeAvro(schemaDefinition, jsonPayload)
                    GlueSchemaDataFormat.JSON -> encodeJson(schemaDefinition, jsonPayload)
                }
            wrapWithGlueHeader(uuid, body)
        }

    private fun encodeProtobuf(
        schemaDefinition: String,
        jsonPayload: String,
        messageType: String?,
    ): ByteArray {
        val fileDescriptor = ProtoSchemaInspector.parseFileDescriptor(schemaDefinition).getOrThrow()
        val descriptor = ProtoSchemaInspector.findDescriptor(fileDescriptor, messageType)
        val builder = DynamicMessage.newBuilder(descriptor)
        JsonFormat.parser().merge(jsonPayload, builder)
        return protobufWireFormatEncoder.encode(builder.build(), fileDescriptor)
    }

    private fun encodeAvro(
        schemaDefinition: String,
        jsonPayload: String,
    ): ByteArray {
        val schema = Schema.Parser().parse(schemaDefinition)
        val decoder = DecoderFactory.get().jsonDecoder(schema, jsonPayload)
        val datum = GenericDatumReader<Any>(schema).read(null, decoder)
        val output = ByteArrayOutputStream()
        val encoder = EncoderFactory.get().binaryEncoder(output, null)
        GenericDatumWriter<Any>(schema).write(datum, encoder)
        encoder.flush()
        return output.toByteArray()
    }

    private fun encodeJson(
        schemaDefinition: String,
        jsonPayload: String,
    ): ByteArray {
        val dataNode = objectMapper.readTree(jsonPayload)
        val schemaNode = objectMapper.readTree(schemaDefinition)
        jsonValidator.validateDataWithSchema(schemaNode, dataNode)
        return objectMapper.writeValueAsBytes(dataNode)
    }

    private fun wrapWithGlueHeader(
        schemaVersionId: UUID,
        payload: ByteArray,
    ): ByteArray =
        ByteBuffer.allocate(GLUE_HEADER_SIZE + payload.size)
            .put(AWSSchemaRegistryConstants.HEADER_VERSION_BYTE)
            .put(AWSSchemaRegistryConstants.COMPRESSION_DEFAULT_BYTE)
            .putLong(schemaVersionId.mostSignificantBits)
            .putLong(schemaVersionId.leastSignificantBits)
            .put(payload)
            .array()
}
