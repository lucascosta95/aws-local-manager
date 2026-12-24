package dev.lucascosta.awslocalmanager.data.remote

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals

class KafkaBrokerClientProduceInputTest {
    @Test
    fun `builds plain produce command with key, headers and compacted json`() {
        val request =
            KafkaProduceRequest(
                topic = "orders",
                payload = KafkaProducePayload.PlainText("{\n  \"id\": \"1\"\n}"),
                key = "order-1",
                headers = linkedMapOf("source" to "local-manager", "  " to "ignored", "trace-id" to "abc"),
            )

        val (args, stdin) = KafkaBrokerClient.buildProduceInput(request)

        assertEquals(
            listOf("topic", "produce", "orders", "-k", "order-1", "-H", "source:local-manager", "-H", "trace-id:abc"),
            args,
        )
        assertEquals("{\"id\":\"1\"}\n", stdin)
    }

    @Test
    fun `builds confluent protobuf produce command with schema id and type`() {
        val request =
            KafkaProduceRequest(
                topic = "orders",
                payload =
                    KafkaProducePayload.ConfluentSchema(
                        schemaId = 7,
                        schemaType = "com.example.OrderCreated",
                        jsonValue = """{"orderId": "ord-1"}""",
                    ),
                key = "ord-1",
            )

        val (args, stdin) = KafkaBrokerClient.buildProduceInput(request)

        assertEquals(
            listOf(
                "topic",
                "produce",
                "orders",
                "-k",
                "ord-1",
                "--schema-id",
                "7",
                "--schema-type",
                "com.example.OrderCreated",
            ),
            args,
        )
        assertEquals("{\"orderId\":\"ord-1\"}\n", stdin)
    }

    @Test
    fun `builds raw binary produce command using base64 format`() {
        val raw = byteArrayOf(3, 0, 1, 2, 3, 4)
        val request =
            KafkaProduceRequest(
                topic = "orders",
                payload = KafkaProducePayload.RawBinary(raw),
                headers = mapOf("content-type" to "application/x-protobuf"),
            )

        val (args, stdin) = KafkaBrokerClient.buildProduceInput(request)

        assertEquals(
            listOf(
                "topic",
                "produce",
                "orders",
                "-H",
                "content-type:application/x-protobuf",
                "--format",
                "%v{base64}\\n",
            ),
            args,
        )
        assertEquals("${Base64.getEncoder().encodeToString(raw)}\n", stdin)
    }
}
