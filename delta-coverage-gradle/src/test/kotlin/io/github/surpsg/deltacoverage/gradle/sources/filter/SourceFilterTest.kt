package io.github.surpsg.deltacoverage.gradle.sources.filter

import io.github.surpsg.deltacoverage.gradle.DeltaCoverageConfiguration
import io.github.surpsg.deltacoverage.gradle.dsl.view.view
import io.github.surpsg.deltacoverage.gradle.unittest.applyDeltaCoveragePlugin
import io.github.surpsg.deltacoverage.gradle.unittest.testJavaProject
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSingleElement
import org.gradle.api.Project
import org.gradle.api.file.FileCollection
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import java.io.File

class SourceFilterTest {

    @Test
    fun `should build composite filter with include filter`() {
        // GIVEN
        val includePattern = "**/some/example/*ShouldBeKept*"
        val fileToInclude = "some/example/ShouldBeKept.class"
        val fileToExclude = "some/another/ExpectedToBeExcluded.class"

        val viewName = "sourceFilterBuildTest"
        val proj = testJavaProject {
            applyDeltaCoveragePlugin()
            extensions.configure(DeltaCoverageConfiguration::class.java) { config ->
                config.reportViews.view(viewName) {
                    it.includeClasses.add(includePattern)
                }
            }
        }

        val expectedFile: File = proj.layout.buildDirectory.file(fileToInclude).get().asFile
        val originSources = proj.files(
            fileToExclude,
            expectedFile
        ).onEach {
            it.parentFile.mkdirs()
            it.createNewFile()
        }

        val actualFilters: ClassesFilter = proj.classesFilter(viewName)

        // WHEN
        val actualFilteredFiles: FileCollection = actualFilters.filter(originSources)

        // THEN
        assertSoftly(actualFilteredFiles) {
            map { file -> file.name } shouldHaveSingleElement expectedFile.name
        }
    }

    @ParameterizedTest
    @MethodSource("includeExcludeTestParameters")
    fun `should properly resolve files to be kept after filtering`(
        viewName: String,
        includePatterns: List<String>,
        excludePatterns: List<String>,
    ) {
        // GIVEN
        val expectedFiles = listOf(
            "ShouldBeKept1.class",
            "ShouldBeKept2.class"
        )
        val proj = testJavaProject {
            applyDeltaCoveragePlugin()
            extensions.configure(DeltaCoverageConfiguration::class.java) { config ->
                config.reportViews.view(viewName) {
                    it.includeClasses.addAll(includePatterns)
                    it.excludeClasses.addAll(excludePatterns)
                }
            }
        }

        val originSources = proj.files(expectedFiles).onEach {
            it.parentFile.mkdirs()
            it.createNewFile()
        }

        val actualFilters: ClassesFilter = proj.classesFilter(viewName)

        // WHEN
        val actualFilteredFiles: FileCollection = actualFilters.filter(originSources)

        // THEN
        assertSoftly(actualFilteredFiles) {
            map { file -> file.name } shouldContainExactlyInAnyOrder expectedFiles
        }
    }

    private fun Project.classesFilter(viewName: String): ClassesFilter {
        val config = extensions.getByType(DeltaCoverageConfiguration::class.java)
        val view = config.reportViews.getByName(viewName)
        return ClassesFilter.build {
            include(view.includeClasses.get())
            exclude(config.excludeClasses.get() + view.excludeClasses.get())
        }
    }

    private companion object {
        @JvmStatic
        fun includeExcludeTestParameters() = listOf(
            arguments("noOpFilterTest", emptyList<String>(), emptyList<String>()),
            arguments("noOpFilterTest", listOf(""), listOf("")),

            arguments("excludeUnknownFilesView", emptyList<String>(), listOf("**/UnknownFiles*")),
            arguments("includeKnownFiles", listOf("**/ShouldBeKept*.*"), emptyList<String>()),
        )
    }
}
