package io.github.surpsg.deltacoverage.gradle

import io.github.gwkit.coverjet.gradle.task.CovAgentProperties
import io.github.surpsg.deltacoverage.gradle.DeltaCoverageNames.Tasks
import io.github.surpsg.deltacoverage.gradle.aggregation.CoverageVariants
import io.github.surpsg.deltacoverage.gradle.autoapply.CoverageEngineAutoApply
import io.github.surpsg.deltacoverage.gradle.config.DeltaCoverageUnitConfiguration
import io.github.surpsg.deltacoverage.gradle.config.UnitViewConfiguration
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import io.github.surpsg.deltacoverage.gradle.utils.mainSourceSet
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test

/**
 * Sets up delta coverage of a single project. Knows nothing about other projects.
 */
internal open class DeltaCoverageUnitPlugin : Plugin<Project> {

    override fun apply(project: Project) {
        project.lifecycleTask(Tasks.DELTA_COVERAGE_LIFECYCLE, "Runs all delta coverage tasks of the project")
        project.mainSourceSet?.let { CoverageVariants.declareSources(project, it) }
    }

    fun registerViews(
        project: Project,
        config: DeltaCoverageUnitConfiguration,
        onViewRegistered: (viewName: String, viewTask: TaskProvider<DeltaCoverageTask>) -> Unit,
    ) {
        // deferred to let the build script configure the engine
        project.afterEvaluate { CoverageEngineAutoApply.applyEngine(config.coverage, it) }
        // TODO: it's automatic views
        project.tasks.withType(Test::class.java) { testTask ->
            onViewRegistered(testTask.name, project.registerView(testTask.name, config))
        }
        // TODO: it's manual views: later, when i ask
    }

    private fun Project.registerView(
        viewName: String,
        config: DeltaCoverageUnitConfiguration,
    ): TaskProvider<DeltaCoverageTask> {
        val binaries: FileCollection = CoverageVariants.declareBinaries(this, viewName, config.engine)
        val viewTask = tasks.register(Tasks.view(viewName), DeltaCoverageTask::class.java) { task ->
            task.configureView(config, config.view(viewName), binaries)
        }
        tasks.named(Tasks.DELTA_COVERAGE_LIFECYCLE) { it.dependsOn(viewTask) }
        return viewTask
    }

    private fun DeltaCoverageTask.configureView(
        config: DeltaCoverageUnitConfiguration,
        view: UnitViewConfiguration,
        binaries: FileCollection,
    ) {
        val enabled = view.enabled
        onlyIf { enabled.get() }

        dependsOn(project.tasks.named(JavaPlugin.CLASSES_TASK_NAME))
        // todo: must run after corresponding test task. custom views is open question, decide later when i ask
        MUST_RUN_AFTER_DEPS.forEach { mustRunAfter(project.tasks.withType(it)) }

        deltaCoverageConfig.set(config.root)
        viewName.set(view.name)
        coverageEngine.set(config.engine)

        diffSource.set(config.diffSource)

        reports.set(config.reports)
        reportsDir.set(config.reportsDir)

        coverageBinaryFiles.set(view.coverageBinaryFiles ?: binaries)
        sourcesFiles.set(config.sources)
        classesRoots.set(config.classesRoots)
        classesFiles.set(config.classes)

        includeClasses.addAll(view.includeClasses)
        excludeClasses.addAll(view.excludeClasses)

        view.violationRules?.let(violationRules::set)
    }

    companion object {
        val MUST_RUN_AFTER_DEPS: List<Class<out Task>> = listOf(
            Test::class.java,
            CovAgentProperties::class.java,
        )
    }
}
