package dev.lucascosta.awslocalmanager.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProtoSchemaInspectorTest {
    @Test
    fun `extracts multiple and nested message types while excluding map entries`() {
        val proto =
            """
            syntax = "proto3";
            package com.example.orders;

            message OrderCreated {
              string order_id = 1;
              map<string, string> metadata = 2;
              Item item = 3;

              message Item {
                string sku = 1;
                int32 quantity = 2;
              }
            }

            message OrderCancelled {
              string order_id = 1;
              string reason = 2;
            }
            """.trimIndent()

        val types = ProtoSchemaInspector.extractMessageTypes(proto).getOrThrow()

        assertEquals(
            listOf(
                "com.example.orders.OrderCreated",
                "com.example.orders.OrderCreated.Item",
                "com.example.orders.OrderCancelled",
            ),
            types,
        )
    }

    @Test
    fun `handles proto without package declaration`() {
        val proto =
            """
            syntax = "proto3";

            message SimpleEvent {
              string id = 1;
            }
            """.trimIndent()

        val types = ProtoSchemaInspector.extractMessageTypes(proto).getOrThrow()

        assertEquals(listOf("SimpleEvent"), types)
    }

    @Test
    fun `falls back to regex when external imports cannot be resolved locally`() {
        val proto =
            """
            syntax = "proto3";
            package acme.events;
            import "external/common.proto";

            message PaymentEvent {
              string payment_id = 1;
              acme.common.Money amount = 2;
            }
            """.trimIndent()

        val types = ProtoSchemaInspector.extractMessageTypesWithFallback(proto)

        assertTrue("acme.events.PaymentEvent" in types)
    }
}
