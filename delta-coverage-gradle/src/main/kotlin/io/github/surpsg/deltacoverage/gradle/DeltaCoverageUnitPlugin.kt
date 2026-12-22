package io.github.surpsg.deltacoverage.gradle

import io.github.gwkit.coverjet.gradle.task.CovAgentProperties
import io.github.surpsg.deltacoverage.gradle.aggregation.CoverageVariants
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_AGGREGATED_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_ALL_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_REPORT_EXTENSION
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.GIT_DIFF_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.viewLifecycleTask
import io.github.surpsg.deltacoverage.gradle.sources.lookup.SourceSetsLookup.Companion.MAIN_SOURCE_SET
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.TaskProvider
import org.gradle.api.tasks.testing.Test
import org.slf4j.Logger
import org.slf4j.LoggerFactory

internal open class DeltaCoverageUnitPlugin : Plugin<Project> {

    private val MUST_RUN_AFTER_DEPS: List<Class<out Task>> = listOf(
        Test::class.java,
        CovAgentProperties::class.java,
    )

    override fun apply(project: Project) = project.pluginManager.withPlugin("java") {
        project.rootProject.extensions.configure<DeltaCoverageConfiguration>(DELTA_COVERAGE_REPORT_EXTENSION) { conf ->
            project.setupProjectViews(conf)
        }
    }

    private fun Project.setupProjectViews(config: DeltaCoverageConfiguration) {
        val projectLifecycle = lifecycleTask(DELTA_COVERAGE_TASK, "Runs all delta coverage tasks of the project")
        rootProject.tasks.named(DELTA_COVERAGE_ALL_TASK) { it.dependsOn(projectLifecycle) }
        val classesTask: TaskProvider<Task> = tasks.named(JavaPlugin.CLASSES_TASK_NAME)
        val mainSourceSet: List<SourceSet> = listOfNotNull(
            project.extensions.findByType(SourceSetContainer::class.java)?.getByName(MAIN_SOURCE_SET)
        )
        mainSourceSet.forEach { CoverageVariants.publishSources(project, it) }
        orderAggregatedTaskAfterTests()
        // TODO: it's automatic views
        tasks.withType(Test::class.java) { task ->
            CoverageVariants.publishBinaries(project, task.name, config)
            task.createDeltaCoverageTask(config, classesTask, mainSourceSet)
        }
        // TODO: it's manual views:
    }

    private fun Project.orderAggregatedTaskAfterTests() {
        val projectTasks = tasks
        rootProject.tasks.named(DELTA_COVERAGE_AGGREGATED_TASK) { aggregatedTask ->
            MUST_RUN_AFTER_DEPS.forEach { taskType ->
                aggregatedTask.mustRunAfter(projectTasks.withType(taskType))
            }
        }
    }

    private fun Test.createDeltaCoverageTask(
        config: DeltaCoverageConfiguration,
        classesTask: TaskProvider<Task>,
        mainSourceSet: List<SourceSet>,
    ) {
        val testTask = this
        val viewName = testTask.name
        val taskName = DELTA_COVERAGE_TASK + viewName.capitalize()
        val deltaTaskProvider = project.tasks.register(taskName, DeltaCoverageTask::class.java) { deltaTask ->
            deltaTask.onlyIf {
                config.maybeView(viewName)?.isEnabled() ?: true
            }
            // Configure dependencies
            deltaTask.dependsOn(classesTask)
            deltaTask.dependsOn(project.rootProject.tasks.named(GIT_DIFF_TASK))
            MUST_RUN_AFTER_DEPS.forEach { taskType ->
                deltaTask.mustRunAfter(project.tasks.withType(taskType))
            }

            // Basic config
            deltaTask.viewName.set(viewName)
            deltaTask.coverageEngine.set(config.coverage.engine)
            deltaTask.diffSource.set(config.diffSource)
            deltaTask.deltaCoverageConfig.set(config)
            deltaTask.reportsDir.set(project.coverageReportsDir(config))

            // Configure sources
            val testProject = testTask.project
            val coverageBinaries = testProject.files(
                testProject.provider {
                    CoverageVariants.coverageBinaries(testProject, viewName, config.coverage.engine.get())
                }
            )
            deltaTask.configureSources(viewName, config, mainSourceSet, coverageBinaries)

            // Configure reports and violations
            deltaTask.reports.set(config.reportConfiguration)
            config.maybeView(viewName)?.let {
                deltaTask.violationRules.set(it.violationRules)
            }
        }
        project.tasks.named(DELTA_COVERAGE_TASK) { it.dependsOn(deltaTaskProvider) }
        project.rootProject.viewLifecycleTask(viewName).configure { it.dependsOn(deltaTaskProvider) }
        config.projectViews.add("${project.path}:$viewName")
    }

    private fun DeltaCoverageTask.configureSources(
        viewName: String,
        config: DeltaCoverageConfiguration,
        mainSourceSet: List<SourceSet>,
        coverageBinaries: FileCollection,
    ) {
        coverageBinaryFiles.set(
            config.maybeView(viewName)?.coverageBinaryFiles ?: coverageBinaries
        )
        sourcesFiles.set(
            config.sources ?: project.files(mainSourceSet.flatMap { it.allJava.srcDirs })
        )
        classesRoots.set(
            project.files(mainSourceSet.flatMap { it.output.classesDirs })
        )
        classesFiles.set(
            config.classesDirs ?: project.files(mainSourceSet.flatMap { it.output })
        )
        config.maybeView(viewName)?.let {
            includeClasses.addAll(it.includeClasses)
            excludeClasses.addAll(it.excludeClasses)
        }
        excludeClasses.addAll(config.excludeClasses)
    }

    private fun DeltaCoverageConfiguration.maybeView(
        viewName: String
    ): ReportView? = reportViews.findByName(viewName)

    private fun ReportView.isEnabled(): Boolean = enabled.getOrElse(true)

    companion object {
        val log: Logger = LoggerFactory.getLogger(DeltaCoverageUnitPlugin::class.java)
    }
}
