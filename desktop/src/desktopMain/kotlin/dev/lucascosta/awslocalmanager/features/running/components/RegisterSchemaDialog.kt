package dev.lucascosta.awslocalmanager.features.running.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lucascosta.awslocalmanager.components.openFileDialog
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaDataFormat
import dev.lucascosta.awslocalmanager.data.model.resources.GlueSchemaResource
import dev.lucascosta.awslocalmanager.features.running.KafkaPublishAction
import dev.lucascosta.awslocalmanager.features.running.KafkaRegistrationAction
import dev.lucascosta.awslocalmanager.features.running.KafkaSchemaRegistrationState
import dev.lucascosta.awslocalmanager.features.running.KafkaSerializationMode
import dev.lucascosta.awslocalmanager.i18n.LocalKafkaPublishStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegisterSchemaDialog(
    state: KafkaSchemaRegistrationState,
    existingGlueRegistries: List<String>,
    onAction: (KafkaPublishAction) -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    val scope = rememberCoroutineScope()
    val isGlue = state.targetRegistry == KafkaSerializationMode.GLUE
    val title = if (isGlue) strings.registerDialogTitleGlue else strings.registerDialogTitleConfluent

    AlertDialog(
        onDismissRequest = { if (!state.isSubmitting) onAction(KafkaRegistrationAction.Close) },
        modifier = Modifier.widthIn(min = 520.dp),
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !isGlue,
                        onClick = {
                            onAction(
                                KafkaRegistrationAction.Update {
                                    it.copy(targetRegistry = KafkaSerializationMode.CONFLUENT)
                                },
                            )
                        },
                        label = { Text(strings.modeConfluent, style = MaterialTheme.typography.labelSmall) },
                    )
                    FilterChip(
                        selected = isGlue,
                        onClick = {
                            onAction(
                                KafkaRegistrationAction.Update {
                                    it.copy(targetRegistry = KafkaSerializationMode.GLUE)
                                },
                            )
                        },
                        label = { Text(strings.modeGlue, style = MaterialTheme.typography.labelSmall) },
                    )
                }

                if (isGlue) {
                    GlueRegistryField(state, existingGlueRegistries, onAction)
                }

                OutlinedTextField(
                    value = state.subjectOrSchemaName,
                    onValueChange = { value -> onAction(KafkaRegistrationAction.Update { it.copy(subjectOrSchemaName = value) }) },
                    label = {
                        Text(
                            if (isGlue) strings.registerSchemaNameLabel else strings.registerSubjectLabel,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(strings.registerFormatLabel, style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlueSchemaDataFormat.entries.forEach { format ->
                        FilterChip(
                            selected = state.dataFormat == format,
                            onClick = { onAction(KafkaRegistrationAction.Update { it.copy(dataFormat = format) }) },
                            label = { Text(format.name, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }

                if (isGlue) {
                    Text(strings.registerCompatibilityLabel, style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        GlueSchemaResource.COMPATIBILITY_MODES.forEach { mode ->
                            FilterChip(
                                selected = state.compatibility == mode,
                                onClick = { onAction(KafkaRegistrationAction.Update { it.copy(compatibility = mode) }) },
                                label = { Text(mode, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                val path = openFileDialog(strings.registerLoadFile)
                                if (path != null) onAction(KafkaRegistrationAction.LoadFile(path))
                            }
                        },
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.registerLoadFile, style = MaterialTheme.typography.labelSmall)
                    }
                    state.loadedFileName?.let { fileName ->
                        Text(
                            fileName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                OutlinedTextField(
                    value = state.schemaDefinition,
                    onValueChange = { value -> onAction(KafkaRegistrationAction.Update { it.copy(schemaDefinition = value) }) },
                    label = { Text(strings.registerDefinitionLabel, style = MaterialTheme.typography.bodySmall) },
                    placeholder = { Text(strings.registerDefinitionHint, style = MaterialTheme.typography.bodySmall) },
                    minLines = 6,
                    maxLines = 12,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth(),
                )

                state.error?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = { onAction(KafkaRegistrationAction.Close) },
                enabled = !state.isSubmitting,
            ) {
                Text(strings.registerCancel)
            }
        },
        confirmButton = {
            Button(
                onClick = { onAction(KafkaRegistrationAction.Submit) },
                enabled = state.canSubmit,
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(strings.registerSubmitting)
                } else {
                    Text(strings.registerSubmit)
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlueRegistryField(
    state: KafkaSchemaRegistrationState,
    existingGlueRegistries: List<String>,
    onAction: (KafkaPublishAction) -> Unit,
) {
    val strings = LocalKafkaPublishStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = state.glueRegistryName,
            onValueChange = { value -> onAction(KafkaRegistrationAction.Update { it.copy(glueRegistryName = value) }) },
            label = { Text(strings.registerGlueRegistryLabel, style = MaterialTheme.typography.bodySmall) },
            placeholder = { Text(strings.registerGlueRegistryHint, style = MaterialTheme.typography.bodySmall) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (existingGlueRegistries.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                existingGlueRegistries.forEach { registry ->
                    FilterChip(
                        selected = state.glueRegistryName == registry,
                        onClick = { onAction(KafkaRegistrationAction.Update { it.copy(glueRegistryName = registry) }) },
                        label = { Text(registry, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }
    }
}
