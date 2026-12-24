package io.github.surpsg.deltacoverage.gradle

import io.github.surpsg.deltacoverage.gradle.DeltaCoverageNames.Tasks
import io.github.surpsg.deltacoverage.gradle.DeltaCoveragePlugin.Companion.viewLifecycleTask
import io.github.surpsg.deltacoverage.gradle.aggregation.CoverageVariants
import io.github.surpsg.deltacoverage.gradle.config.DeltaCoverageUnitConfiguration
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import io.github.surpsg.deltacoverage.gradle.utils.deltaCoverageConfig
import org.gradle.api.Project
import org.gradle.api.tasks.TaskProvider

/**
 * Applies [DeltaCoverageUnitPlugin] to java projects and connects their tasks to the root ones.
 *
 * The root tasks must be registered before wiring.
 */
internal object UnitProjectsWiring {

    fun wire(root: Project) = root.allprojects { proj ->
        proj.pluginManager.withPlugin("java") {
            applyUnitPlugin(root, proj)
        }
    }

    private fun applyUnitPlugin(root: Project, unit: Project) {
        val unitPlugin: DeltaCoverageUnitPlugin = unit.plugins.apply(DeltaCoverageUnitPlugin::class.java)
        wireUnitTasks(root, unit)

        val unitConfig = DeltaCoverageUnitConfiguration(unit, root.deltaCoverageConfig)
        unitPlugin.registerViews(unit, unitConfig) { viewName, viewTask ->
            wireView(root, unit, viewName, viewTask)
        }
    }

    private fun wireUnitTasks(root: Project, unit: Project) {
        val unitLifecycle = unit.tasks.named(Tasks.DELTA_COVERAGE_LIFECYCLE)
        root.tasks.named(Tasks.DELTA_COVERAGE_ALL) { it.dependsOn(unitLifecycle) }
        root.tasks.named(Tasks.DELTA_COVERAGE_AGGREGATED) { aggregatedTask ->
            DeltaCoverageUnitPlugin.MUST_RUN_AFTER_DEPS.forEach {
                aggregatedTask.mustRunAfter(unit.tasks.withType(it))
            }
        }
    }

    private fun wireView(
        root: Project,
        unit: Project,
        viewName: String,
        viewTask: TaskProvider<DeltaCoverageTask>,
    ) {
        // todo: must depends on artifact. jgit should be generated in the same gitDiff task by strategy: native, jgit
        val gitDiffTask = root.tasks.named(Tasks.GIT_DIFF)
        viewTask.configure { it.dependsOn(gitDiffTask) }
        root.viewLifecycleTask(viewName).configure { it.dependsOn(viewTask) }
        CoverageVariants.declareRootBinaries(root, viewName)
        root.deltaCoverageConfig.projectViews.add("${unit.path}:$viewName")
    }
}
