package dev.lucascosta.awslocalmanager.domain

import com.amazonaws.services.schemaregistry.deserializers.protobuf.ProtobufSchemaParser
import com.amazonaws.services.schemaregistry.deserializers.protobuf.ProtobufWireFormatDecoder
import com.amazonaws.services.schemaregistry.serializers.protobuf.MessageIndexFinder
import com.amazonaws.services.schemaregistry.utils.ProtobufMessageType
import com.google.protobuf.DynamicMessage
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaDataFormat
import dev.lucascosta.awslocalmanager.data.remote.KafkaRecordPayload
import org.apache.avro.Schema
import org.apache.avro.generic.GenericDatumReader
import org.apache.avro.generic.GenericRecord
import org.apache.avro.io.DecoderFactory
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GlueSchemaPayloadEncoderTest {
    private val versionUuid = "11111111-2222-3333-4444-555555555555"

    @Test
    fun `encodes protobuf payload in valid AWS Glue wire format and decodes with official Glue decoder`() {
        val proto =
            """
            syntax = "proto3";
            package com.example.orders;

            message OrderCreated {
              string order_id = 1;
              int32 total_cents = 2;
            }

            message OrderCancelled {
              string order_id = 1;
              string reason = 2;
            }
            """.trimIndent()

        val encoded =
            GlueSchemaPayloadEncoder.encode(
                schemaDefinition = proto,
                schemaVersionId = versionUuid,
                dataFormat = GlueSchemaDataFormat.PROTOBUF,
                jsonPayload = """{"order_id":"ord-42","reason":"customer_request"}""",
                protobufMessageType = "com.example.orders.OrderCancelled",
            ).getOrThrow()

        assertGlueHeader(encoded, versionUuid)
        val detected = assertIs<KafkaRecordPayload.GlueEncoded>(KafkaRecordPayload.from(encoded))
        assertEquals(versionUuid, detected.schemaVersionId)

        val fileDescriptor = ProtobufSchemaParser.parse(proto, "schema.proto")
        val decoder = ProtobufWireFormatDecoder(MessageIndexFinder())
        val decoded =
            decoder.decode(encoded.copyOfRange(18, encoded.size), fileDescriptor, ProtobufMessageType.DYNAMIC_MESSAGE) as DynamicMessage

        assertEquals("com.example.orders.OrderCancelled", decoded.descriptorForType.fullName)
        assertEquals("ord-42", decoded.getField(decoded.descriptorForType.findFieldByName("order_id")))
        assertEquals("customer_request", decoded.getField(decoded.descriptorForType.findFieldByName("reason")))
    }

    @Test
    fun `encodes avro payload in valid AWS Glue wire format`() {
        val avroSchema =
            """
            {
              "type": "record",
              "name": "PaymentApproved",
              "namespace": "com.example.payments",
              "fields": [
                {"name": "id", "type": "string"},
                {"name": "amount", "type": "long"}
              ]
            }
            """.trimIndent()

        val encoded =
            GlueSchemaPayloadEncoder.encode(
                schemaDefinition = avroSchema,
                schemaVersionId = versionUuid,
                dataFormat = GlueSchemaDataFormat.AVRO,
                jsonPayload = """{"id":"pay-99","amount":1500}""",
            ).getOrThrow()

        assertGlueHeader(encoded, versionUuid)

        val schema = Schema.Parser().parse(avroSchema)
        val binaryDecoder = DecoderFactory.get().binaryDecoder(encoded, 18, encoded.size - 18, null)
        val record = GenericDatumReader<GenericRecord>(schema).read(null, binaryDecoder)
        assertEquals("pay-99", record.get("id").toString())
        assertEquals(1500L, record.get("amount"))
    }

    @Test
    fun `encodes json schema payload and rejects invalid json against schema`() {
        val jsonSchema =
            """
            {
              "${"$"}schema": "http://json-schema.org/draft-07/schema#",
              "type": "object",
              "required": ["id"],
              "properties": {
                "id": { "type": "string" }
              }
            }
            """.trimIndent()

        val encoded =
            GlueSchemaPayloadEncoder.encode(
                schemaDefinition = jsonSchema,
                schemaVersionId = versionUuid,
                dataFormat = GlueSchemaDataFormat.JSON,
                jsonPayload = """{"id": "evt-1"}""",
            ).getOrThrow()

        assertGlueHeader(encoded, versionUuid)
        assertEquals("""{"id":"evt-1"}""", String(encoded.copyOfRange(18, encoded.size), Charsets.UTF_8))

        val invalidResult =
            GlueSchemaPayloadEncoder.encode(
                schemaDefinition = jsonSchema,
                schemaVersionId = versionUuid,
                dataFormat = GlueSchemaDataFormat.JSON,
                jsonPayload = """{"other": 123}""",
            )
        assertTrue(invalidResult.isFailure)
    }

    private fun assertGlueHeader(
        bytes: ByteArray,
        expectedUuid: String,
    ) {
        assertTrue(bytes.size > 18)
        assertEquals(3.toByte(), bytes[0])
        assertEquals(0.toByte(), bytes[1])
        val buffer = ByteBuffer.wrap(bytes, 2, 16)
        assertEquals(UUID.fromString(expectedUuid), UUID(buffer.long, buffer.long))
    }
}
