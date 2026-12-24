package io.github.surpsg.deltacoverage.gradle

import io.github.surpsg.deltacoverage.gradle.DeltaCoverageNames.DELTA_COVERAGE_REPORT_EXTENSION
import io.github.surpsg.deltacoverage.gradle.DeltaCoverageNames.Tasks
import io.github.surpsg.deltacoverage.gradle.aggregation.AggregatedTaskConfigurer
import io.github.surpsg.deltacoverage.gradle.aggregation.CoverageVariants
import io.github.surpsg.deltacoverage.gradle.autoapply.CoverageEngineAutoApply
import io.github.surpsg.deltacoverage.gradle.reportview.ViewLookup
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTaskConfigurer
import io.github.surpsg.deltacoverage.gradle.task.NativeGitDiffTask
import io.github.surpsg.deltacoverage.gradle.utils.deltaCoverageConfig
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

open class DeltaCoveragePlugin : Plugin<Project> {

    @Transient
    private val registeredViews: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override fun apply(project: Project) = with(project) {
        extensions.create(
            DELTA_COVERAGE_REPORT_EXTENSION,
            DeltaCoverageConfiguration::class.java,
            objects,
        )

        val nativeGitDiffTask: TaskProvider<NativeGitDiffTask> = createNativeGitDiffTask()

        CoverageVariants.prepareRoot(this)

        autoRegisterReportViews()

        val allLifecycle = lifecycleTask(Tasks.DELTA_COVERAGE_ALL, "Runs all delta coverage tasks of the build")
        val aggregatedTask = registerAggregatedTask(nativeGitDiffTask)
        allLifecycle.configure { it.dependsOn(aggregatedTask) }
        lifecycleTask(Tasks.DELTA_COVERAGE_LIFECYCLE, "Runs all delta coverage tasks of the project")

        // wires units into the root tasks, so they have to be registered already
        UnitProjectsWiring.wire(this)

        afterEvaluate {
            // Views declared in the DSL with own coverage binaries have no test task
            deltaCoverageConfig.reportViews.asSequence()
                .filter { view -> view.name != DeltaCoverageTaskConfigurer.AGGREGATED_REPORT_VIEW_NAME }
                .filter { view -> view.name !in registeredViews && view.coverageBinaryFiles != null }
                .forEach { view -> createManualViewTask(view.name, nativeGitDiffTask) }
        }
    }

    private fun Project.registerAggregatedTask(
        nativeGitDiffTask: TaskProvider<NativeGitDiffTask>,
    ): TaskProvider<DeltaCoverageTask> {
        val config: DeltaCoverageConfiguration = deltaCoverageConfig
        val enabled: Provider<Boolean> = provider { isAggregationEnabled(config) }
        return tasks.register(Tasks.DELTA_COVERAGE_AGGREGATED, DeltaCoverageTask::class.java) { task ->
            AggregatedTaskConfigurer.configure(this, config, task)
            task.dependsOn(nativeGitDiffTask)
            task.onlyIf { enabled.get() }
        }
    }

    // aggregation makes sense only if there is more than one calculation to combine
    private fun isAggregationEnabled(config: DeltaCoverageConfiguration): Boolean {
        val aggregatedView = config.reportViews.getByName(DeltaCoverageTaskConfigurer.AGGREGATED_REPORT_VIEW_NAME)
        return aggregatedView.enabled.orNull ?: config.projectViews.get()
            .count { projectView ->
                config.reportViews.findByName(projectView.substringAfterLast(':'))?.isEnabled() ?: true
            }
            .let { it > 1 }
    }

    private fun Project.createManualViewTask(
        viewName: String,
        nativeGitDiffTask: TaskProvider<NativeGitDiffTask>,
    ) {
        val config: DeltaCoverageConfiguration = deltaCoverageConfig
        val deltaTask = createDeltaCoverageViewTask(viewName, config)
        deltaTask.dependsOn(nativeGitDiffTask)

        viewLifecycleTask(viewName).configure { it.dependsOn(deltaTask) }
        tasks.named(Tasks.DELTA_COVERAGE_ALL) { it.dependsOn(deltaTask) }
        config.projectViews.add("$path:$viewName")
    }

    private fun Project.autoRegisterReportViews() =
        extensions.configure<DeltaCoverageConfiguration>(DELTA_COVERAGE_REPORT_EXTENSION) { config ->
            // auto-register views from test tasks
            ViewLookup.lookup(this) { project, viewName: String ->
                config.reportViews.maybeCreate(viewName).apply {
                    autoDiscovered.set(true)
                    associatedProjects.add(project.path)
                }
                // the task itself is registered per project by DeltaCoverageUnitPlugin
                registeredViews.add(viewName)
            }
        }

    private fun Project.createDeltaCoverageViewTask(
        viewName: String,
        config: DeltaCoverageConfiguration,
    ): DeltaCoverageTask {
        val taskName: String = Tasks.view(viewName)
        return project.tasks.create(taskName, DeltaCoverageTask::class.java) { deltaCoverageTask ->
            DeltaCoverageTaskConfigurer.configure(viewName, config, deltaCoverageTask)
            deltaCoverageTask.onlyIf {
                config.reportViews.getByName(viewName).isEnabled()
            }
        }
    }

    private fun Project.createNativeGitDiffTask(): TaskProvider<NativeGitDiffTask> {
        return tasks.register(Tasks.GIT_DIFF, NativeGitDiffTask::class.java) { gitDiffTask ->
            gitDiffTask.enabled = project.deltaCoverageConfig.diffSource.git.useNativeGit.get()

            val diffSource = deltaCoverageConfig.diffSource
            gitDiffTask.targetBranch.set(diffSource.git.diffBase)

            diffSource.git.nativeGitDiffFile.set(gitDiffTask.diffFile)
        }
    }

    private fun ReportView.isEnabled(): Boolean = enabled.getOrElse(true)

    companion object {
        internal fun Project.viewLifecycleTask(viewName: String): TaskProvider<Task> = lifecycleTask(
            Tasks.allView(viewName),
            "Runs delta coverage of the '$viewName' view in all projects",
        )

        val log: Logger = LoggerFactory.getLogger(DeltaCoveragePlugin::class.java)
    }
}
