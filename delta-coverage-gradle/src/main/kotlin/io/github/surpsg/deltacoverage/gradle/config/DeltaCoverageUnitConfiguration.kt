package io.github.surpsg.deltacoverage.gradle.config

import io.github.surpsg.deltacoverage.gradle.Coverage
import io.github.surpsg.deltacoverage.gradle.CoverageEngine
import io.github.surpsg.deltacoverage.gradle.DeltaCoverageConfiguration
import io.github.surpsg.deltacoverage.gradle.DiffSourceConfiguration
import io.github.surpsg.deltacoverage.gradle.ReportView
import io.github.surpsg.deltacoverage.gradle.ReportsConfiguration
import io.github.surpsg.deltacoverage.gradle.ViolationRules
import io.github.surpsg.deltacoverage.gradle.coverageReportsDir
import io.github.surpsg.deltacoverage.gradle.utils.mainSourceSet
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.file.FileCollection
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSet

/**
 * The part of the root [DeltaCoverageConfiguration] that applies to a single project.
 *
 * Root values are read on access, so it must be queried no earlier than tasks configuration.
 */
internal class DeltaCoverageUnitConfiguration(
    private val project: Project,
    val root: DeltaCoverageConfiguration,
) {

    private val mainSourceSet: List<SourceSet>
        get() = listOfNotNull(project.mainSourceSet)

    val coverage: Coverage
        get() = root.coverage

    val engine: Provider<CoverageEngine>
        get() = root.coverage.engine

    val diffSource: DiffSourceConfiguration
        get() = root.diffSource

    val reports: ReportsConfiguration
        get() = root.reportConfiguration

    val reportsDir: Provider<Directory>
        get() = project.coverageReportsDir(root)

    val sources: FileCollection
        get() = root.sources ?: project.files(mainSourceSet.flatMap { it.allJava.srcDirs })

    val classesRoots: FileCollection
        get() = project.files(mainSourceSet.flatMap { it.output.classesDirs })

    val classes: FileCollection
        get() = root.classesDirs ?: project.files(mainSourceSet.flatMap { it.output })

    fun view(name: String): UnitViewConfiguration {
        val view: ReportView? = root.reportViews.findByName(name)
        return UnitViewConfiguration(
            name = name,
            enabled = view?.enabled?.orElse(true) ?: project.provider { true },
            coverageBinaryFiles = view?.coverageBinaryFiles,
            violationRules = view?.violationRules,
            includeClasses = view?.includeClasses?.get().orEmpty(),
            excludeClasses = view?.excludeClasses?.get().orEmpty() + root.excludeClasses.get(),
        )
    }
}

/**
 * Settings of one view within a project. Null values mean that the view doesn't override the default.
 */
internal class UnitViewConfiguration(
    val name: String,
    val enabled: Provider<Boolean>,
    val coverageBinaryFiles: FileCollection?,
    val violationRules: ViolationRules?,
    val includeClasses: List<String>,
    val excludeClasses: List<String>,
)
