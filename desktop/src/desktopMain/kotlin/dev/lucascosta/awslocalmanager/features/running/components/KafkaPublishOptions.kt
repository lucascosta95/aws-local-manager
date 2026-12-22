package dev.lucascosta.awslocalmanager.features.running.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lucascosta.awslocalmanager.data.remote.GlueSchemaInfo
import dev.lucascosta.awslocalmanager.data.remote.KafkaSchemaSubject
import dev.lucascosta.awslocalmanager.features.running.KafkaHeaderEntry
import dev.lucascosta.awslocalmanager.features.running.KafkaMetadataAction
import dev.lucascosta.awslocalmanager.features.running.KafkaPublishAction
import dev.lucascosta.awslocalmanager.features.running.KafkaPublishState
import dev.lucascosta.awslocalmanager.features.running.KafkaRegistrationAction
import dev.lucascosta.awslocalmanager.features.running.KafkaSchemaAction
import dev.lucascosta.awslocalmanager.features.running.KafkaSerializationMode
import dev.lucascosta.awslocalmanager.i18n.LocalKafkaPublishStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KafkaPublishOptions(
    state: KafkaPublishState,
    onAction: (KafkaPublishAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalKafkaPublishStrings.current

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ModeChip(
                    selected = state.mode == KafkaSerializationMode.PLAIN,
                    label = strings.modePlain,
                    onClick = { onAction(KafkaSchemaAction.SelectMode(KafkaSerializationMode.PLAIN)) },
                )
                ModeChip(
                    selected = state.mode == KafkaSerializationMode.CONFLUENT,
                    label = strings.modeConfluent,
                    onClick = { onAction(KafkaSchemaAction.SelectMode(KafkaSerializationMode.CONFLUENT)) },
                )
                ModeChip(
                    selected = state.mode == KafkaSerializationMode.GLUE,
                    label = strings.modeGlue,
                    onClick = { onAction(KafkaSchemaAction.SelectMode(KafkaSerializationMode.GLUE)) },
                )
            }

            if (state.mode != KafkaSerializationMode.PLAIN) {
                IconButton(
                    onClick = { onAction(KafkaSchemaAction.RefreshSchemas) },
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = strings.refreshSchemas, modifier = Modifier.size(16.dp))
                }
                OutlinedButton(
                    onClick = { onAction(KafkaRegistrationAction.Open) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(strings.registerSchemaButton, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        when (state.mode) {
            KafkaSerializationMode.PLAIN -> Unit
            KafkaSerializationMode.CONFLUENT -> ConfluentSchemaSection(state, onAction)
            KafkaSerializationMode.GLUE -> GlueSchemaSection(state, onAction)
        }

        if (state.mode != KafkaSerializationMode.PLAIN) {
            state.schemaError?.let { error ->
                Text(error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            if (state.isReadyToSend) {
                Text(
                    strings.schemaInputHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        KeyAndHeadersSection(state, onAction)
    }
}

@Composable
private fun ModeChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
    )
}

@Composable
private fun ConfluentSchemaSection(
    state: KafkaPublishState,
    onAction: (KafkaPublishAction) -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    if (state.isLoadingSchemas) {
        LoadingSchemasRow()
        return
    }
    if (state.confluentSubjects.isEmpty()) {
        EmptySchemaBanner(message = strings.confluentNoSchemas, onRegister = { onAction(KafkaRegistrationAction.Open) })
        return
    }

    CompactDropdownSelector(
        label = strings.confluentSubjectLabel,
        selectedLabel = state.selectedConfluentSubject?.let(::formatConfluentSubject).orEmpty(),
        items = state.confluentSubjects,
        itemLabel = ::formatConfluentSubject,
        onSelect = { onAction(KafkaSchemaAction.SelectConfluentSubject(it)) },
    )

    if (state.isProtobufMode) {
        ProtoMessageTypeSelector(
            messageTypes = state.protoMessageTypes,
            selected = state.selectedProtoMessageType.orEmpty(),
            onSelect = { onAction(KafkaSchemaAction.SelectProtoMessageType(it)) },
        )
    }
}

@Composable
private fun GlueSchemaSection(
    state: KafkaPublishState,
    onAction: (KafkaPublishAction) -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    if (state.isLoadingSchemas && state.glueRegistries.isEmpty()) {
        LoadingSchemasRow()
        return
    }
    if (state.glueRegistries.isEmpty()) {
        EmptySchemaBanner(message = strings.glueNoRegistries, onRegister = { onAction(KafkaRegistrationAction.Open) })
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactDropdownSelector(
            label = strings.glueRegistryLabel,
            selectedLabel = state.selectedGlueRegistry.orEmpty(),
            items = state.glueRegistries,
            itemLabel = { it },
            onSelect = { onAction(KafkaSchemaAction.SelectGlueRegistry(it)) },
            modifier = Modifier.weight(0.45f),
        )

        if (state.isLoadingSchemas) {
            Box(modifier = Modifier.weight(0.55f).padding(top = 12.dp), contentAlignment = Alignment.CenterStart) {
                LoadingSchemasRow()
            }
        } else if (state.glueSchemas.isEmpty()) {
            Box(modifier = Modifier.weight(0.55f).padding(top = 12.dp), contentAlignment = Alignment.CenterStart) {
                Text(
                    strings.glueNoSchemas,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val selectedInfo = state.glueSchemas.firstOrNull { it.name == state.selectedGlueSchema?.name }
            CompactDropdownSelector(
                label = strings.glueSchemaLabel,
                selectedLabel = selectedInfo?.let(::formatGlueSchema).orEmpty(),
                items = state.glueSchemas,
                itemLabel = ::formatGlueSchema,
                onSelect = { onAction(KafkaSchemaAction.SelectGlueSchema(it)) },
                modifier = Modifier.weight(0.55f),
            )
        }
    }

    if (state.isProtobufMode && !state.isLoadingSchemas) {
        ProtoMessageTypeSelector(
            messageTypes = state.protoMessageTypes,
            selected = state.selectedProtoMessageType.orEmpty(),
            onSelect = { onAction(KafkaSchemaAction.SelectProtoMessageType(it)) },
        )
    }
}

@Composable
private fun ProtoMessageTypeSelector(
    messageTypes: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    if (messageTypes.isNotEmpty()) {
        CompactDropdownSelector(
            label = strings.protoMessageTypeLabel,
            selectedLabel = selected,
            items = messageTypes,
            itemLabel = { it },
            onSelect = onSelect,
        )
    } else {
        OutlinedTextField(
            value = selected,
            onValueChange = onSelect,
            label = { Text(strings.protoMessageTypeLabel, style = MaterialTheme.typography.labelSmall) },
            placeholder = { Text(strings.protoMessageTypeHint, style = MaterialTheme.typography.bodySmall) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun KeyAndHeadersSection(
    state: KafkaPublishState,
    onAction: (KafkaPublishAction) -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    val validHeadersCount = state.headers.count { it.key.isNotBlank() }
    val summaryParts =
        buildList {
            if (state.messageKey.isNotBlank()) add("key: ${state.messageKey}")
            if (validHeadersCount > 0) add("$validHeadersCount ${strings.headersLabel.lowercase()}")
        }

    Surface(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .clickable { onAction(KafkaMetadataAction.ToggleKeyHeaders) }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = if (state.isKeyHeadersExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(strings.keyAndHeadersTitle, style = MaterialTheme.typography.labelMedium)
                if (summaryParts.isNotEmpty()) {
                    Text(
                        summaryParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (state.isKeyHeadersExpanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = state.messageKey,
                        onValueChange = { onAction(KafkaMetadataAction.UpdateKey(it)) },
                        label = { Text(strings.keyLabel, style = MaterialTheme.typography.labelSmall) },
                        placeholder = { Text(strings.keyHint, style = MaterialTheme.typography.bodySmall) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(strings.headersLabel, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { onAction(KafkaMetadataAction.AddHeader) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(strings.addHeader, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    state.headers.forEach { header ->
                        HeaderRow(header = header, onAction = onAction)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderRow(
    header: KafkaHeaderEntry,
    onAction: (KafkaPublishAction) -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedTextField(
            value = header.key,
            onValueChange = { onAction(KafkaMetadataAction.UpdateHeader(header.id, it, header.value)) },
            placeholder = { Text(strings.headerKeyHint, style = MaterialTheme.typography.bodySmall) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(0.45f),
        )
        OutlinedTextField(
            value = header.value,
            onValueChange = { onAction(KafkaMetadataAction.UpdateHeader(header.id, header.key, it)) },
            placeholder = { Text(strings.headerValueHint, style = MaterialTheme.typography.bodySmall) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(0.55f),
        )
        IconButton(
            onClick = { onAction(KafkaMetadataAction.RemoveHeader(header.id)) },
            modifier = Modifier.size(28.dp),
        ) {
            Icon(
                Icons.Outlined.Delete,
                contentDescription = strings.removeHeader,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun LoadingSchemasRow() {
    val strings = LocalKafkaPublishStrings.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 4.dp),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        Text(strings.loadingSchemas, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptySchemaBanner(
    message: String,
    onRegister: () -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRegister, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text(strings.registerSchemaButton, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun <T> CompactDropdownSelector(
    label: String,
    selectedLabel: String,
    items: List<T>,
    itemLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { expanded = true },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = selectedLabel.ifBlank { "-" },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Outlined.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                items.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(itemLabel(item), style = MaterialTheme.typography.bodySmall) },
                        onClick = {
                            expanded = false
                            onSelect(item)
                        },
                    )
                }
            }
        }
    }
}

private fun formatConfluentSubject(subject: KafkaSchemaSubject): String = "${subject.subject} (v${subject.version} · ${subject.type})"

private fun formatGlueSchema(schema: GlueSchemaInfo): String = "${schema.name} (v${schema.latestVersion} · ${schema.dataFormat})"
