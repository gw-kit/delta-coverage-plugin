package io.github.surpsg.deltacoverage.gradle

import io.github.gwkit.coverjet.gradle.task.CovAgentProperties
import io.github.surpsg.deltacoverage.gradle.aggregation.CoverageVariants
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_AGGREGATED_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_ALL_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_REPORT_EXTENSION
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.DELTA_COVERAGE_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.GIT_DIFF_TASK
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.viewLifecycleTask
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import io.github.surpsg.deltacoverage.gradle.utils.mainSourceSet
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.tasks.SourceSet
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
        // TODO new instructions. i'm refactoring the code, so don't care about compilation and correctness. I need to create a DeltaCovarageUnitConfig
        //uration. The idea - we have kind of parant configuration in the root and we have subproject configuration.
        // they very similar by content. But in scope of a particular subproject it require limited data comparing
        // to the parant configuration. the idea to create kind of hierarchy of configurations, each subproject creates
        // it's own configuration populated from the root one
        project.rootProject.extensions.configure<DeltaCoverageConfiguration>(DELTA_COVERAGE_REPORT_EXTENSION) { conf ->
            project.setupProjectViews(conf)
        }
    }

    private fun Project.setupProjectViews(config: DeltaCoverageConfiguration) {
        val projectLifecycle = lifecycleTask(DELTA_COVERAGE_TASK, "Runs all delta coverage tasks of the project")
        rootProject.tasks.named(DELTA_COVERAGE_ALL_TASK) { it.dependsOn(projectLifecycle) }

        val classesTask: TaskProvider<Task> = tasks.named(JavaPlugin.CLASSES_TASK_NAME)
        val mainSourceSet: List<SourceSet> = listOfNotNull(project.mainSourceSet)
        mainSourceSet.forEach { CoverageVariants.declareSources(project, it) }
        orderAggregatedTaskAfterTests()
        // TODO: it's automatic views
        tasks.withType(Test::class.java) { task ->
            CoverageVariants.declareBinaries(project, task.name, config)
            task.createDeltaCoverageTask(config, classesTask, mainSourceSet)
        }
        // TODO: it's manual views: later, when i ask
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
        // TODO: create org.gradle.api.artifacts.Configuration for the view:
        // the configuration should have binary coverage files.
        // deltaCoverage<View> task consumes the configuration

        val testTask = this
        val viewName = testTask.name
        val taskName = DELTA_COVERAGE_TASK + viewName.capitalize()
        val deltaTaskProvider = project.tasks.register(taskName, DeltaCoverageTask::class.java) { deltaTask ->
            deltaTask.onlyIf {
                config.maybeView(viewName)?.isEnabled() ?: true
            }
            // Configure dependencies
            deltaTask.dependsOn(classesTask)
            deltaTask.dependsOn(project.rootProject.tasks.named(GIT_DIFF_TASK)) // todo: must depends on artifact. jgit should be generated in the same gitDiff task by strategy: native, jgit
            MUST_RUN_AFTER_DEPS.forEach { taskType ->
                deltaTask.mustRunAfter(project.tasks.withType(taskType)) // todo: must run after corresponding test task. custom views is open question, decide later when i ask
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
        val maybeView = config.maybeView(viewName)
        coverageBinaryFiles.set(
            maybeView?.coverageBinaryFiles ?: coverageBinaries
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
        maybeView?.let {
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
