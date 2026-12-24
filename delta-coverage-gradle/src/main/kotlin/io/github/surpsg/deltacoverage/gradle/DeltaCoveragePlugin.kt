package io.github.surpsg.deltacoverage.gradle

import io.github.surpsg.deltacoverage.gradle.aggregation.AggregatedTaskConfigurer
import io.github.surpsg.deltacoverage.gradle.aggregation.CoverageVariants
import io.github.surpsg.deltacoverage.gradle.autoapply.CoverageEngineAutoApply
import io.github.surpsg.deltacoverage.gradle.reportview.ViewLookup
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTaskConfigurer
import io.github.surpsg.deltacoverage.gradle.task.NativeGitDiffTask
import io.github.surpsg.deltacoverage.gradle.utils.deltaCoverageConfig
import io.github.surpsg.deltacoverage.gradle.utils.withDeltaCoverageConfig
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
        applyPluginAllProjects()

//        CoverageVariants.prepareRoot(this)

        autoRegisterReportViews()

        val allLifecycle = lifecycleTask(DELTA_COVERAGE_ALL_TASK, "Runs all delta coverage tasks of the build")
        val aggregatedTask = registerAggregatedTask(nativeGitDiffTask)
        allLifecycle.configure { it.dependsOn(aggregatedTask) }
        lifecycleTask(DELTA_COVERAGE_TASK, "Runs all delta coverage tasks of the project")

        afterEvaluate {
            // Views declared in the DSL with own coverage binaries have no test task
            deltaCoverageConfig.reportViews.asSequence()
                .filter { view -> view.name != DeltaCoverageTaskConfigurer.AGGREGATED_REPORT_VIEW_NAME }
                .filter { view -> view.name !in registeredViews && view.coverageBinaryFiles != null }
                .forEach { view -> createManualViewTask(view.name, nativeGitDiffTask) }
        }
    }

    private fun Project.applyPluginAllProjects() = withDeltaCoverageConfig { config ->
        allprojects { proj ->
            proj.pluginManager.withPlugin("java") {
                CoverageEngineAutoApply.applyEngine(config.coverage, proj)
                proj.pluginManager.apply(DeltaCoverageUnitPlugin::class.java)
            }
        }
    }

    private fun Project.registerAggregatedTask(
        nativeGitDiffTask: TaskProvider<NativeGitDiffTask>,
    ): TaskProvider<DeltaCoverageTask> {
        val config: DeltaCoverageConfiguration = deltaCoverageConfig
        val enabled: Provider<Boolean> = provider { isAggregationEnabled(config) }
        return tasks.register(DELTA_COVERAGE_AGGREGATED_TASK, DeltaCoverageTask::class.java) { task ->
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
        tasks.named(DELTA_COVERAGE_ALL_TASK) { it.dependsOn(deltaTask) }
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
        val taskName: String = DELTA_COVERAGE_TASK + viewName.capitalize()
        return project.tasks.create(taskName, DeltaCoverageTask::class.java) { deltaCoverageTask ->
            DeltaCoverageTaskConfigurer.configure(viewName, config, deltaCoverageTask)
            deltaCoverageTask.onlyIf {
                config.reportViews.getByName(viewName).isEnabled()
            }
        }
    }

    private fun Project.createNativeGitDiffTask(): TaskProvider<NativeGitDiffTask> {
        return tasks.register(GIT_DIFF_TASK, NativeGitDiffTask::class.java) { gitDiffTask ->
            gitDiffTask.enabled = project.deltaCoverageConfig.diffSource.git.useNativeGit.get()

            val diffSource = deltaCoverageConfig.diffSource
            gitDiffTask.targetBranch.set(diffSource.git.diffBase)

            diffSource.git.nativeGitDiffFile.set(gitDiffTask.diffFile)
        }
    }

    private fun ReportView.isEnabled(): Boolean = enabled.getOrElse(true)

    companion object {
        const val DELTA_COVERAGE_REPORT_EXTENSION = "deltaCoverageReport"
        const val DELTA_COVERAGE_TASK = "deltaCoverage"
        const val DELTA_COVERAGE_ALL_TASK = "${DELTA_COVERAGE_TASK}All"
        const val DELTA_COVERAGE_AGGREGATED_TASK = "${DELTA_COVERAGE_TASK}Aggregated"
        const val GIT_DIFF_TASK = "gitDiff"

        internal fun Project.viewLifecycleTask(viewName: String): TaskProvider<Task> = lifecycleTask(
            DELTA_COVERAGE_ALL_TASK + viewName.replaceFirstChar(Char::uppercaseChar),
            "Runs delta coverage of the '$viewName' view in all projects",
        )

        val log: Logger = LoggerFactory.getLogger(DeltaCoveragePlugin::class.java)
    }
}
