package dev.lucascosta.awslocalmanager.di

import dev.lucascosta.awslocalmanager.features.dashboard.DashboardViewModel
import dev.lucascosta.awslocalmanager.features.infrastructure.InfrastructureViewModel
import dev.lucascosta.awslocalmanager.features.inspector.InspectorViewModel
import dev.lucascosta.awslocalmanager.features.logs.LogsViewModel
import dev.lucascosta.awslocalmanager.features.project.ProjectSelectorViewModel
import dev.lucascosta.awslocalmanager.features.quick.QuickViewModel
import dev.lucascosta.awslocalmanager.features.running.RunningPublishDependencies
import dev.lucascosta.awslocalmanager.features.running.RunningViewModel
import dev.lucascosta.awslocalmanager.features.settings.SettingsViewModel
import dev.lucascosta.awslocalmanager.features.setup.SetupViewModel
import dev.lucascosta.awslocalmanager.features.skills.SkillsViewModel
import dev.lucascosta.awslocalmanager.features.update.UpdateViewModel
import org.koin.dsl.module

val presentationModule =
    module {
        single { DashboardViewModel(get(), get(), get()) }
        single { SettingsViewModel(get()) }
        single { SetupViewModel(get(), get()) }
        single { LogsViewModel() }
        single { ProjectSelectorViewModel(get(), get(), get(), get()) }
        single { InfrastructureViewModel(get(), get(), get(), get(), get(), get(), get()) }
        single {
            RunningViewModel(
                preferencesRepository = get(),
                terraformReader = get(),
                serviceHealthRepository = get(),
                runningResourceRepository = get(),
                associateResources = get(),
                publishDependencies =
                    RunningPublishDependencies(
                        savedPayloadRepository = get(),
                        messageRepositoryFactory = get(),
                        kafkaSchemaRegistryRepository = get(),
                    ),
            )
        }
        single { QuickViewModel(get(), get(), get(), get()) }
        single { UpdateViewModel(get(), get()) }
        single { InspectorViewModel(get()) }
        single { SkillsViewModel(get(), get(), get()) }
    }
