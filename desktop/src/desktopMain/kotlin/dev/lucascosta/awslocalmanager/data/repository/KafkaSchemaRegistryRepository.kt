package dev.lucascosta.awslocalmanager.data.repository

import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaDataFormat
import dev.lucascosta.awslocalmanager.data.remote.AwsGlueSchemaRegistryClient
import dev.lucascosta.awslocalmanager.data.remote.GlueLatestSchemaVersion
import dev.lucascosta.awslocalmanager.data.remote.GlueSchemaDefinition
import dev.lucascosta.awslocalmanager.data.remote.GlueSchemaInfo
import dev.lucascosta.awslocalmanager.data.remote.KafkaBrokerClient
import dev.lucascosta.awslocalmanager.data.remote.KafkaSchemaSubject
import dev.lucascosta.awslocalmanager.domain.GlueSchemaProvisioner

class KafkaSchemaRegistryRepository(
    private val kafkaBrokerClient: KafkaBrokerClient,
    private val glueSchemaProvisioner: GlueSchemaProvisioner = GlueSchemaProvisioner(),
    private val glueClientFactory: (String) -> AwsGlueSchemaRegistryClient = ::AwsGlueSchemaRegistryClient,
) {
    suspend fun loadConfluentSchemas(cluster: String): Result<List<KafkaSchemaSubject>> {
        val container =
            kafkaBrokerClient.findBrokerContainer(cluster)
                ?: return Result.failure(IllegalStateException("No broker container found for cluster $cluster"))
        return kafkaBrokerClient.listSchemaSubjects(container)
    }

    suspend fun registerConfluentSchema(
        cluster: String,
        subject: String,
        format: GlueSchemaDataFormat,
        schemaDefinition: String,
    ): Result<Unit> {
        val container =
            kafkaBrokerClient.findBrokerContainer(cluster)
                ?: return Result.failure(IllegalStateException("No broker container found for cluster $cluster"))
        return kafkaBrokerClient.registerSchema(container, subject, format.name.lowercase(), schemaDefinition)
    }

    suspend fun loadGlueRegistries(endpoint: String): Result<List<String>> =
        glueClientFactory(endpoint).listRegistries().map { it.sorted() }

    suspend fun loadGlueSchemas(
        endpoint: String,
        registry: String,
    ): Result<List<GlueSchemaInfo>> =
        runCatching {
            val client = glueClientFactory(endpoint)
            client.listSchemaNames(registry).getOrThrow()
                .map { name -> client.getSchema(registry, name).getOrThrow() }
                .sortedBy { it.name }
        }

    suspend fun loadGlueLatestVersion(
        endpoint: String,
        registry: String,
        schema: String,
    ): Result<GlueLatestSchemaVersion> = glueClientFactory(endpoint).getLatestSchemaVersion(registry, schema)

    suspend fun registerGlueSchema(
        endpoint: String,
        definition: GlueSchemaDefinition,
    ): Result<Unit> =
        runCatching {
            glueClientFactory(endpoint).createRegistryIfMissing(definition.registry).getOrThrow()
            glueSchemaProvisioner.apply(endpoint, definition).getOrThrow()
        }
}
