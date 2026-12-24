package dev.lucascosta.awslocalmanager.features.running

import dev.lucascosta.awslocalmanager.data.model.aws.RunningResource
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaDataFormat
import dev.lucascosta.awslocalmanager.data.model.resources.MskTopicResource
import dev.lucascosta.awslocalmanager.data.remote.GlueLatestSchemaVersion
import dev.lucascosta.awslocalmanager.data.remote.GlueSchemaDefinition
import dev.lucascosta.awslocalmanager.data.remote.GlueSchemaInfo
import dev.lucascosta.awslocalmanager.data.remote.KafkaSchemaSubject
import dev.lucascosta.awslocalmanager.data.repository.KafkaSchemaRegistryRepository
import dev.lucascosta.awslocalmanager.data.repository.PreferencesRepository
import dev.lucascosta.awslocalmanager.domain.ProtoSchemaInspector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface KafkaPublishAction

sealed interface KafkaSchemaAction : KafkaPublishAction {
    data class SelectMode(val mode: KafkaSerializationMode) : KafkaSchemaAction

    data object RefreshSchemas : KafkaSchemaAction

    data class SelectConfluentSubject(val subject: KafkaSchemaSubject) : KafkaSchemaAction

    data class SelectGlueRegistry(val registry: String) : KafkaSchemaAction

    data class SelectGlueSchema(val schema: GlueSchemaInfo) : KafkaSchemaAction

    data class SelectProtoMessageType(val messageType: String) : KafkaSchemaAction

    data object OpenSchemaDialog : KafkaSchemaAction

    data object CloseSchemaDialog : KafkaSchemaAction
}

sealed interface KafkaMetadataAction : KafkaPublishAction {
    data class UpdateKey(val key: String) : KafkaMetadataAction

    data object OpenKeyHeadersDialog : KafkaMetadataAction

    data object CloseKeyHeadersDialog : KafkaMetadataAction

    data object AddHeader : KafkaMetadataAction

    data class UpdateHeader(val id: String, val key: String, val value: String) : KafkaMetadataAction

    data class RemoveHeader(val id: String) : KafkaMetadataAction
}

sealed interface KafkaRegistrationAction : KafkaPublishAction {
    data object Open : KafkaRegistrationAction

    data object Close : KafkaRegistrationAction

    data class Update(val transform: (KafkaSchemaRegistrationState) -> KafkaSchemaRegistrationState) : KafkaRegistrationAction

    data class LoadFile(val path: String) : KafkaRegistrationAction

    data object Submit : KafkaRegistrationAction
}

class KafkaPublishController(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<RunningUiState>,
    private val preferencesRepository: PreferencesRepository,
    private val schemaRepository: KafkaSchemaRegistryRepository,
) {
    fun onTargetSelected(resource: RunningResource) {
        if (resource.type != MskTopicResource) {
            updateKafka { KafkaPublishState() }
            return
        }
        updateKafka { KafkaPublishState(isLoadingSchemas = true) }
        loadAllSchemasForTarget(resource.name, autoSelectMode = true)
    }

    fun handle(action: KafkaPublishAction) {
        when (action) {
            is KafkaSchemaAction -> handleSchemaAction(action)
            is KafkaMetadataAction -> handleMetadataAction(action)
            is KafkaRegistrationAction -> handleRegistrationAction(action)
        }
    }

    private fun handleSchemaAction(action: KafkaSchemaAction) {
        when (action) {
            is KafkaSchemaAction.SelectMode -> selectMode(action.mode)
            KafkaSchemaAction.RefreshSchemas -> currentTargetName()?.let { loadAllSchemasForTarget(it, autoSelectMode = false) }
            is KafkaSchemaAction.SelectConfluentSubject -> selectConfluentSubject(action.subject)
            is KafkaSchemaAction.SelectGlueRegistry -> selectGlueRegistry(action.registry)
            is KafkaSchemaAction.SelectGlueSchema -> selectGlueSchema(action.schema)
            is KafkaSchemaAction.SelectProtoMessageType -> updateKafka { it.copy(selectedProtoMessageType = action.messageType) }
            KafkaSchemaAction.OpenSchemaDialog -> updateKafka { it.copy(isSchemaDialogOpen = true) }
            KafkaSchemaAction.CloseSchemaDialog -> updateKafka { it.copy(isSchemaDialogOpen = false) }
        }
    }

    private fun handleMetadataAction(action: KafkaMetadataAction) {
        when (action) {
            is KafkaMetadataAction.UpdateKey -> updateKafka { it.copy(messageKey = action.key) }
            KafkaMetadataAction.OpenKeyHeadersDialog -> updateKafka { it.copy(isKeyHeadersDialogOpen = true) }
            KafkaMetadataAction.CloseKeyHeadersDialog -> updateKafka { it.copy(isKeyHeadersDialogOpen = false) }
            KafkaMetadataAction.AddHeader -> updateKafka { it.copy(headers = it.headers + KafkaHeaderEntry()) }
            is KafkaMetadataAction.UpdateHeader ->
                updateKafka { kafka ->
                    kafka.copy(
                        headers =
                            kafka.headers.map { entry ->
                                if (entry.id == action.id) entry.copy(key = action.key, value = action.value) else entry
                            },
                    )
                }

            is KafkaMetadataAction.RemoveHeader ->
                updateKafka { kafka -> kafka.copy(headers = kafka.headers.filterNot { it.id == action.id }) }
        }
    }

    private fun handleRegistrationAction(action: KafkaRegistrationAction) {
        when (action) {
            KafkaRegistrationAction.Open -> openRegistrationDialog()
            KafkaRegistrationAction.Close -> updateRegistration { it.copy(isOpen = false, error = null) }
            is KafkaRegistrationAction.Update -> updateRegistration(action.transform)
            is KafkaRegistrationAction.LoadFile -> loadSchemaFile(action.path)
            KafkaRegistrationAction.Submit -> submitRegistration()
        }
    }

    private fun selectMode(mode: KafkaSerializationMode) {
        val current = state.value.kafkaPublish
        updateKafka { it.copy(mode = mode, schemaError = null) }
        when (mode) {
            KafkaSerializationMode.PLAIN -> Unit
            KafkaSerializationMode.CONFLUENT -> {
                val subject = current.selectedConfluentSubject ?: current.confluentSubjects.firstOrNull()
                if (subject != null) {
                    selectConfluentSubject(subject)
                } else {
                    currentTargetName()?.let { loadAllSchemasForTarget(it, autoSelectMode = false) }
                }
            }

            KafkaSerializationMode.GLUE -> {
                val registry = current.selectedGlueRegistry ?: current.glueRegistries.firstOrNull()
                if (registry != null && current.selectedGlueSchema == null) {
                    selectGlueRegistry(registry)
                } else if (registry == null) {
                    currentTargetName()?.let { loadAllSchemasForTarget(it, autoSelectMode = false) }
                } else {
                    syncProtoTypesForGlue(current.selectedGlueSchema)
                }
            }
        }
    }

    private fun selectConfluentSubject(subject: KafkaSchemaSubject) {
        val protoTypes = extractProtoTypesIfNeeded(subject.type, subject.schema)
        updateKafka {
            it.copy(
                selectedConfluentSubject = subject,
                protoMessageTypes = protoTypes,
                selectedProtoMessageType = protoTypes.firstOrNull(),
                schemaError = null,
            )
        }
    }

    private fun selectGlueRegistry(registry: String) {
        val topic = currentTargetName()?.let(MskTopicResource::topicOf).orEmpty()
        updateKafka {
            it.copy(
                selectedGlueRegistry = registry,
                glueSchemas = emptyList(),
                selectedGlueSchema = null,
                protoMessageTypes = emptyList(),
                selectedProtoMessageType = null,
                isLoadingSchemas = true,
                schemaError = null,
            )
        }
        scope.launch {
            val endpoint = preferencesRepository.preferences.first().endpoint
            schemaRepository.loadGlueSchemas(endpoint, registry)
                .onSuccess { schemas ->
                    val preferred =
                        schemas.firstOrNull { it.name == topic || it.name == "$topic-value" }
                            ?: schemas.firstOrNull()
                    updateKafka { it.copy(glueSchemas = schemas, isLoadingSchemas = preferred != null) }
                    if (preferred != null) {
                        loadGlueSchemaVersion(endpoint, registry, preferred.name)
                    }
                }
                .onFailure { error ->
                    updateKafka { it.copy(isLoadingSchemas = false, schemaError = error.message) }
                }
        }
    }

    private fun selectGlueSchema(schema: GlueSchemaInfo) {
        updateKafka {
            it.copy(
                isLoadingSchemas = true,
                schemaError = null,
                protoMessageTypes = emptyList(),
                selectedProtoMessageType = null,
            )
        }
        scope.launch {
            val endpoint = preferencesRepository.preferences.first().endpoint
            loadGlueSchemaVersion(endpoint, schema.registry, schema.name)
        }
    }

    private suspend fun loadGlueSchemaVersion(
        endpoint: String,
        registry: String,
        schemaName: String,
    ) {
        schemaRepository.loadGlueLatestVersion(endpoint, registry, schemaName)
            .onSuccess { latest ->
                val protoTypes = extractProtoTypesIfNeeded(latest.dataFormat, latest.definition)
                updateKafka {
                    it.copy(
                        selectedGlueSchema = latest,
                        protoMessageTypes = protoTypes,
                        selectedProtoMessageType = protoTypes.firstOrNull(),
                        isLoadingSchemas = false,
                        schemaError = null,
                    )
                }
            }
            .onFailure { error ->
                updateKafka { it.copy(isLoadingSchemas = false, schemaError = error.message) }
            }
    }

    private fun loadAllSchemasForTarget(
        qualifiedTopic: String,
        autoSelectMode: Boolean,
    ) {
        val cluster = MskTopicResource.clusterOf(qualifiedTopic)
        updateKafka { it.copy(isLoadingSchemas = true, schemaError = null) }
        scope.launch {
            val endpoint = preferencesRepository.preferences.first().endpoint
            val confluentSubjects = schemaRepository.loadConfluentSchemas(cluster).getOrElse { emptyList() }
            val glueRegistries = schemaRepository.loadGlueRegistries(endpoint).getOrElse { emptyList() }
            if (currentTargetName() != qualifiedTopic) return@launch
            applyLoadedSchemas(endpoint, qualifiedTopic, confluentSubjects, glueRegistries, autoSelectMode)
        }
    }

    private suspend fun applyLoadedSchemas(
        endpoint: String,
        qualifiedTopic: String,
        confluentSubjects: List<KafkaSchemaSubject>,
        glueRegistries: List<String>,
        autoSelectMode: Boolean,
    ) {
        val topic = MskTopicResource.topicOf(qualifiedTopic)
        val matchedConfluent = confluentSubjects.firstOrNull { it.subject == "$topic-value" || it.subject == topic }
        val nextMode =
            if (autoSelectMode && matchedConfluent != null) {
                KafkaSerializationMode.CONFLUENT
            } else {
                state.value.kafkaPublish.mode
            }
        val selectedConfluent = resolveConfluentSelection(confluentSubjects, matchedConfluent)
        val selectedRegistry = resolveGlueRegistrySelection(glueRegistries)

        updateKafka {
            it.copy(
                mode = nextMode,
                confluentSubjects = confluentSubjects,
                selectedConfluentSubject = selectedConfluent,
                glueRegistries = glueRegistries,
                selectedGlueRegistry = selectedRegistry,
                isLoadingSchemas = false,
            )
        }

        when {
            nextMode == KafkaSerializationMode.CONFLUENT && selectedConfluent != null -> selectConfluentSubject(selectedConfluent)
            nextMode == KafkaSerializationMode.GLUE && selectedRegistry != null -> selectGlueRegistry(selectedRegistry)
            autoSelectMode && matchedConfluent == null && glueRegistries.isNotEmpty() ->
                tryAutoDetectGlueSchema(endpoint, qualifiedTopic, topic, glueRegistries)
        }
    }

    private fun resolveConfluentSelection(
        subjects: List<KafkaSchemaSubject>,
        matched: KafkaSchemaSubject?,
    ): KafkaSchemaSubject? {
        val previous = state.value.kafkaPublish.selectedConfluentSubject
        return previous?.let { prev -> subjects.firstOrNull { it.subject == prev.subject } }
            ?: matched
            ?: subjects.firstOrNull()
    }

    private fun resolveGlueRegistrySelection(registries: List<String>): String? =
        state.value.kafkaPublish.selectedGlueRegistry?.takeIf { it in registries } ?: registries.firstOrNull()

    private suspend fun tryAutoDetectGlueSchema(
        endpoint: String,
        qualifiedTopic: String,
        topic: String,
        registries: List<String>,
    ) {
        for (registry in registries) {
            val schemas = schemaRepository.loadGlueSchemas(endpoint, registry).getOrNull().orEmpty()
            val match = schemas.firstOrNull { it.name == topic || it.name == "$topic-value" } ?: continue
            if (currentTargetName() != qualifiedTopic) return
            updateKafka {
                it.copy(
                    mode = KafkaSerializationMode.GLUE,
                    selectedGlueRegistry = registry,
                    glueSchemas = schemas,
                    isLoadingSchemas = true,
                )
            }
            loadGlueSchemaVersion(endpoint, registry, match.name)
            return
        }
    }

    private fun openRegistrationDialog() {
        val topic = currentTargetName()?.let(MskTopicResource::topicOf).orEmpty()
        val kafka = state.value.kafkaPublish
        val targetRegistry =
            if (kafka.mode == KafkaSerializationMode.GLUE) KafkaSerializationMode.GLUE else KafkaSerializationMode.CONFLUENT
        val defaultName =
            if (targetRegistry == KafkaSerializationMode.CONFLUENT && topic.isNotBlank()) "$topic-value" else topic
        updateKafka {
            it.copy(
                isSchemaDialogOpen = false,
                registration =
                    KafkaSchemaRegistrationState(
                        isOpen = true,
                        targetRegistry = targetRegistry,
                        subjectOrSchemaName = defaultName,
                        glueRegistryName = kafka.selectedGlueRegistry ?: kafka.glueRegistries.firstOrNull().orEmpty(),
                    ),
            )
        }
    }

    private fun loadSchemaFile(path: String) {
        scope.launch {
            val file = File(path)
            val content = withContext(Dispatchers.IO) { runCatching { file.readText() } }
            content
                .onSuccess { text ->
                    val detectedFormat = detectFormatFromExtension(file.extension)
                    updateRegistration { current ->
                        current.copy(
                            schemaDefinition = text,
                            loadedFileName = file.name,
                            dataFormat = detectedFormat ?: current.dataFormat,
                            error = null,
                        )
                    }
                }
                .onFailure { error ->
                    updateRegistration { it.copy(error = error.message) }
                }
        }
    }

    private fun submitRegistration() {
        val targetName = currentTargetName() ?: return
        val reg = state.value.kafkaPublish.registration
        if (!reg.canSubmit) return
        updateRegistration { it.copy(isSubmitting = true, error = null) }

        scope.launch {
            val endpoint = preferencesRepository.preferences.first().endpoint
            val cluster = MskTopicResource.clusterOf(targetName)
            val result =
                when (reg.targetRegistry) {
                    KafkaSerializationMode.GLUE ->
                        schemaRepository.registerGlueSchema(
                            endpoint = endpoint,
                            definition =
                                GlueSchemaDefinition(
                                    registry = reg.glueRegistryName.trim(),
                                    schema = reg.subjectOrSchemaName.trim(),
                                    dataFormat = reg.dataFormat.name,
                                    compatibility = reg.compatibility,
                                    definition = reg.schemaDefinition,
                                ),
                        )

                    else ->
                        schemaRepository.registerConfluentSchema(
                            cluster = cluster,
                            subject = reg.subjectOrSchemaName.trim(),
                            format = reg.dataFormat,
                            schemaDefinition = reg.schemaDefinition,
                        )
                }

            result
                .onSuccess { onRegistrationSucceeded(endpoint, cluster, reg) }
                .onFailure { error -> updateRegistration { it.copy(isSubmitting = false, error = error.message) } }
        }
    }

    private suspend fun onRegistrationSucceeded(
        endpoint: String,
        cluster: String,
        reg: KafkaSchemaRegistrationState,
    ) {
        updateRegistration { it.copy(isOpen = false, isSubmitting = false, error = null) }
        if (reg.targetRegistry == KafkaSerializationMode.GLUE) {
            val registry = reg.glueRegistryName.trim()
            val schemaName = reg.subjectOrSchemaName.trim()
            val registries = schemaRepository.loadGlueRegistries(endpoint).getOrElse { listOf(registry) }
            val schemas = schemaRepository.loadGlueSchemas(endpoint, registry).getOrElse { emptyList() }
            updateKafka {
                it.copy(
                    mode = KafkaSerializationMode.GLUE,
                    glueRegistries = registries,
                    selectedGlueRegistry = registry,
                    glueSchemas = schemas,
                    isLoadingSchemas = true,
                )
            }
            loadGlueSchemaVersion(endpoint, registry, schemaName)
        } else {
            val subjects = schemaRepository.loadConfluentSchemas(cluster).getOrElse { emptyList() }
            val created = subjects.firstOrNull { it.subject == reg.subjectOrSchemaName.trim() }
            updateKafka {
                it.copy(
                    mode = KafkaSerializationMode.CONFLUENT,
                    confluentSubjects = subjects,
                    selectedConfluentSubject = created ?: it.selectedConfluentSubject,
                )
            }
            if (created != null) {
                selectConfluentSubject(created)
            }
        }
    }

    private fun syncProtoTypesForGlue(schema: GlueLatestSchemaVersion?) {
        val protoTypes = schema?.let { extractProtoTypesIfNeeded(it.dataFormat, it.definition) }.orEmpty()
        updateKafka {
            it.copy(
                protoMessageTypes = protoTypes,
                selectedProtoMessageType = it.selectedProtoMessageType?.takeIf { sel -> sel in protoTypes } ?: protoTypes.firstOrNull(),
            )
        }
    }

    private fun extractProtoTypesIfNeeded(
        formatName: String,
        definition: String,
    ): List<String> =
        if (GlueSchemaDataFormat.fromCliValue(formatName) == GlueSchemaDataFormat.PROTOBUF) {
            ProtoSchemaInspector.extractMessageTypesWithFallback(definition)
        } else {
            emptyList()
        }

    private fun detectFormatFromExtension(extension: String): GlueSchemaDataFormat? =
        when (extension.lowercase()) {
            "proto" -> GlueSchemaDataFormat.PROTOBUF
            "avsc", "avro" -> GlueSchemaDataFormat.AVRO
            "json" -> GlueSchemaDataFormat.JSON
            else -> null
        }

    private fun currentTargetName(): String? = state.value.publishTarget?.takeIf { it.type == MskTopicResource }?.name

    private fun updateKafka(transform: (KafkaPublishState) -> KafkaPublishState) {
        state.update { it.copy(kafkaPublish = transform(it.kafkaPublish)) }
    }

    private fun updateRegistration(transform: (KafkaSchemaRegistrationState) -> KafkaSchemaRegistrationState) {
        updateKafka { it.copy(registration = transform(it.registration)) }
    }
}
