package io.github.surpsg.deltacoverage.gradle

import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import org.gradle.api.Project
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider

internal fun Project.coverageReportsDir(
    config: DeltaCoverageConfiguration,
): Provider<Directory> = layout.dir(
    config.reportConfiguration.baseReportDir.map { baseDir ->
        file(baseDir).resolve(DeltaCoverageTask.BASE_COVERAGE_REPORTS_DIR)
    }
)
