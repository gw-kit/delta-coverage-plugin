package io.github.surpsg.deltacoverage.gradle.aggregation

import io.github.surpsg.deltacoverage.gradle.DeltaCoverageConfiguration
import io.github.surpsg.deltacoverage.gradle.ReportView
import io.github.surpsg.deltacoverage.gradle.coverageReportsDir
import io.github.surpsg.deltacoverage.gradle.sources.filter.ClassesFilter
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTaskConfigurer.AGGREGATED_REPORT_VIEW_NAME
import org.gradle.api.Project
import org.gradle.api.file.FileCollection

/**
 * Configures the root task that covers all views of all projects.
 */
internal object AggregatedTaskConfigurer {

    fun configure(
        root: Project,
        config: DeltaCoverageConfiguration,
        task: DeltaCoverageTask,
    ) {
        task.viewName.set(AGGREGATED_REPORT_VIEW_NAME)
        task.deltaCoverageConfig.set(config)
        task.coverageEngine.set(config.coverage.engine)
        task.diffSource.set(config.diffSource)
        task.reports.set(config.reportConfiguration)
        task.reportsDir.set(root.coverageReportsDir(config))
        task.excludeClasses.addAll(config.excludeClasses)
        config.reportViews.findByName(AGGREGATED_REPORT_VIEW_NAME)?.let {
            task.violationRules.set(it.violationRules)
        }

        val views: () -> List<ReportView> = {
            config.reportViews.filter { it.name != AGGREGATED_REPORT_VIEW_NAME }
        }
        val classesDirs: FileCollection = config.classesDirs ?: CoverageVariants.classes(root)
        val sources: FileCollection = config.sources ?: CoverageVariants.sources(root)
        val binaries: FileCollection = root.files(
            root.provider {
                views().map { view ->
                    view.coverageBinaryFiles ?: CoverageVariants.binaries(root, view.name)
                }
            }
        )
        val classes: FileCollection = root.files(
            root.provider {
                views().map { view -> view.filterClasses(classesDirs, config) }
            }
        ).builtBy(classesDirs)

        task.sourcesFiles.set(sources)
        task.classesRoots.set(classesDirs)
        task.classesFiles.set(classes)
        task.coverageBinaryFiles.set(binaries)
        task.dependsOn(classesDirs)
    }

    private fun ReportView.filterClasses(
        classes: FileCollection,
        config: DeltaCoverageConfiguration,
    ): FileCollection = ClassesFilter.build {
        include(includeClasses.get())
        exclude(config.excludeClasses.get() + excludeClasses.get())
    }.filter(classes)
}
