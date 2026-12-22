package io.github.surpsg.deltacoverage.gradle.task

import io.github.gwkit.coverjet.gradle.task.CovAgentProperties
import io.github.surpsg.deltacoverage.gradle.DeltaCoverageConfiguration
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.log
import io.github.surpsg.deltacoverage.gradle.coverageReportsDir
import io.github.surpsg.deltacoverage.gradle.sources.SourceType
import io.github.surpsg.deltacoverage.gradle.sources.SourcesResolver
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.testing.Test

internal object DeltaCoverageTaskConfigurer {

    const val AGGREGATED_REPORT_VIEW_NAME = "aggregated"

    private val MUST_RUN_AFTER_DEPS: List<Class<out Task>> = listOf(
        Test::class.java,
        CovAgentProperties::class.java,
    )

    fun configure(
        view: String,
        config: DeltaCoverageConfiguration,
        deltaCoverageTask: DeltaCoverageTask,
    ) = with(deltaCoverageTask) {
        log.info("Configuring {}...", deltaCoverageTask)
        viewName.set(view)
        applyBasicConfig(view, config)
        configureDependencies()
        applySourcesInputs(view, config)
    }

    private fun DeltaCoverageTask.applyBasicConfig(
        view: String,
        config: DeltaCoverageConfiguration,
    ) {
        deltaCoverageConfig.set(config)
        coverageEngine.set(config.coverage.engine)
        diffSource.set(config.diffSource)
        reports.set(config.reportConfiguration)
        reportsDir.set(project.coverageReportsDir(config))
        excludeClasses.addAll(config.excludeClasses)
        config.reportViews.findByName(view)?.let {
            violationRules.set(it.violationRules)
        }
    }

    private fun DeltaCoverageTask.configureDependencies() = project.allprojects { proj ->
        val projectTasks = proj.tasks
        val deltaCoverageTask: DeltaCoverageTask = this
        proj.pluginManager.withPlugin("java") {
            deltaCoverageTask.dependsOn(projectTasks.named(JavaPlugin.CLASSES_TASK_NAME))
            log.info("Configured task {} to depends on {}", deltaCoverageTask, JavaPlugin.CLASSES_TASK_NAME)
            MUST_RUN_AFTER_DEPS.forEach { taskType ->
                deltaCoverageTask.mustRunAfter(projectTasks.withType(taskType))
            }
            log.info("Configured task {} to must run after: {}", deltaCoverageTask, MUST_RUN_AFTER_DEPS)
        }
    }

    private fun DeltaCoverageTask.applySourcesInputs(
        viewName: String,
        config: DeltaCoverageConfiguration
    ) = project.gradle.taskGraph.whenReady {
        val viewSourcesProvider: Provider<ViewSources> = project.obtainViewSources(viewName, config)
        sourcesFiles.set(
            viewSourcesProvider.map { viewSource -> viewSource.sources }
        )
        classesFiles.set(
            viewSourcesProvider.map { viewSource -> viewSource.classes }
        )
        classesRoots.set(
            viewSourcesProvider.map { viewSource -> viewSource.classesRoots }
        )
        coverageBinaryFiles.set(
            viewSourcesProvider.map { viewSource -> viewSource.coverageBinaries }
        )
    }

    private fun Project.obtainViewSources(
        viewName: String,
        config: DeltaCoverageConfiguration,
    ): Provider<ViewSources> {
        val contextBuilder = SourcesResolver.Context.Builder.newBuilder(project, project.objects, config)
        return provider {
            buildViewSources(viewName, contextBuilder)
        }
    }

    private fun buildViewSources(
        viewName: String,
        contextBuilder: SourcesResolver.Context.Builder,
    ): ViewSources = ViewSources(
        viewName = viewName,
        sources = resolveSource(viewName, contextBuilder, SourceType.SOURCES),
        classes = resolveSource(viewName, contextBuilder, SourceType.CLASSES),
        classesRoots = resolveSource(viewName, contextBuilder, SourceType.CLASSES_ROOTS),
        coverageBinaries = resolveSource(viewName, contextBuilder, SourceType.COVERAGE_BINARIES)
    )

    private fun resolveSource(
        viewName: String,
        contextBuilder: SourcesResolver.Context.Builder,
        sourceType: SourceType,
    ): FileCollection {
        val resolveContext: SourcesResolver.Context = contextBuilder.build(viewName, sourceType)
        return SourcesResolver.resolve(resolveContext)
    }

    private data class ViewSources(
        val viewName: String,
        val sources: FileCollection,
        val classes: FileCollection,
        val classesRoots: FileCollection,
        val coverageBinaries: FileCollection,
    )
}
