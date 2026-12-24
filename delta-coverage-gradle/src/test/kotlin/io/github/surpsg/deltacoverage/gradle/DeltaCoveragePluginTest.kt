package io.github.surpsg.deltacoverage.gradle

import io.github.surpsg.deltacoverage.gradle.DeltaCoverageNames.Tasks
import io.github.surpsg.deltacoverage.gradle.task.DeltaCoverageTask
import io.github.surpsg.deltacoverage.gradle.task.NativeGitDiffTask
import io.github.surpsg.deltacoverage.gradle.unittest.applyDeltaCoveragePlugin
import io.github.surpsg.deltacoverage.gradle.unittest.applyPlugin
import io.github.surpsg.deltacoverage.gradle.unittest.newProject
import io.github.surpsg.deltacoverage.gradle.unittest.testJavaProject
import io.kotest.assertions.assertSoftly
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.types.shouldBeInstanceOf
import org.gradle.api.internal.project.ProjectInternal
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.tasks.TaskProvider
import org.junit.jupiter.api.Test

class DeltaCoveragePluginTest {

    @Test
    fun `apply plugin should automatically create aggregated view and views from test tasks`() {
        // GIVEN
        val customViewName = "custom"
        val parentProj: ProjectInternal = testJavaProject(attachSettings = true) {
            newProject {
                withName("child")
                withParent(this@testJavaProject)
            }
            allprojects { proj -> proj.applyPlugin<JavaPlugin>() }
            applyDeltaCoveragePlugin()
            extensions.configure(DeltaCoverageConfiguration::class.java) { config ->
                config.reportViews.register(customViewName) {
                    it.coverageBinaryFiles = files("1.txt")
                }
            }
        }

        // WHEN
        val config = parentProj.extensions.getByType(DeltaCoverageConfiguration::class.java)

        // THEN
        config.reportViews.names.shouldContainExactlyInAnyOrder(TEST_VIEW, AGGREGATED_VIEW, customViewName)

        // AND THEN
        val deltaCoverageTasks = parentProj.tasks.withType(DeltaCoverageTask::class.java)
        assertSoftly(deltaCoverageTasks.toList()) {
            forEach { task ->
                task.sourcesFiles.get().shouldNotBeEmpty()
                task.classesFiles.get().shouldNotBeEmpty()

                task.coverageBinaryFiles.get().shouldNotBeEmpty()
            }
        }

        // AND THEN
        deltaCoverageTasks.names shouldContainExactlyInAnyOrder listOf(
            "deltaCoverageTest",
            "deltaCoverageCustom",
            "deltaCoverageAggregated",
        )

        // AND THEN
        with(deltaCoverageTasks.getByName("deltaCoverageAggregated")) {
            onlyIf.isSatisfiedBy(this).shouldBeTrue()
        }
    }

    @Test
    fun `apply plugin should create aggregated view task with disabled state when there is only one view`() {
        // GIVEN
        val parentProj: ProjectInternal = testJavaProject(attachSettings = true) {
            applyDeltaCoveragePlugin()
        }

        // WHEN
        val config = parentProj.extensions.getByType(DeltaCoverageConfiguration::class.java)

        // THEN
        config.reportViews.names.shouldContainExactlyInAnyOrder(TEST_VIEW, AGGREGATED_VIEW)

        // AND THEN
        val deltaCoverageTasks = parentProj.tasks.withType(DeltaCoverageTask::class.java)
        deltaCoverageTasks.names shouldContainExactlyInAnyOrder listOf(
            "deltaCoverageTest",
            "deltaCoverageAggregated",
        )

        // AND THEN
        with(deltaCoverageTasks.getByName("deltaCoverageAggregated")) {
            onlyIf.isSatisfiedBy(this).shouldBeFalse()
        }
    }

    @Test
    fun `apply plugin should create aggregated view task with disabled state when there is only one view enabled`() {
        // GIVEN
        val parentProj: ProjectInternal = testJavaProject(attachSettings = true) {
            applyDeltaCoveragePlugin()
            extensions.configure(DeltaCoverageConfiguration::class.java) { config ->
                config.reportViews.register("custom") {
                    it.enabled.set(false)
                }
            }
        }
        val aggView = parentProj.tasks.withType(DeltaCoverageTask::class.java)
            .getByName("deltaCoverageAggregated")

        // WHEN
        val isViewEnabled = aggView.onlyIf.isSatisfiedBy(aggView)

        // THEN
        isViewEnabled.shouldBeFalse()
    }

    @Test
    fun `apply plugin should create aggregated view task with disabled state disabled manually`() {
        // GIVEN
        val parentProj: ProjectInternal = testJavaProject(attachSettings = true) {
            applyDeltaCoveragePlugin()
            extensions.configure(DeltaCoverageConfiguration::class.java) { config ->
                config.reportViews.named("aggregated") {
                    it.enabled.set(false)
                }
            }
        }

        // WHEN
        val deltaCoverageTasks = parentProj.tasks.withType(DeltaCoverageTask::class.java)

        // AND THEN
        with(deltaCoverageTasks.getByName("deltaCoverageAggregated")) {
            onlyIf.isSatisfiedBy(this).shouldBeFalse()
        }
    }

    @Test
    fun `apply plugin should create native git task`() {
        // GIVEN
        val proj: ProjectInternal = testJavaProject(attachSettings = true) {
            applyDeltaCoveragePlugin()
            extensions.configure(DeltaCoverageConfiguration::class.java) { config ->
                config.diffSource.git.useNativeGit.set(true)
                config.reportViews.register("custom")
            }
        }

        // WHEN // THEN
        proj.tasks.findByName(Tasks.GIT_DIFF)
            .shouldBeInstanceOf<NativeGitDiffTask>()

        // AND THEN
        val deltaCoverageTasks = proj.tasks.withType(DeltaCoverageTask::class.java)
        deltaCoverageTasks
            .forEach { deltaTask ->
                val gitDiffTask = deltaTask.dependsOn.firstNotNullOfOrNull { taskProvider ->
                    taskProvider as? TaskProvider<NativeGitDiffTask>
                }
                gitDiffTask.shouldNotBeNull()
            }
    }

    @Test
    fun `aggregated task should collect data of all projects through variants`() {
        // GIVEN
        val parentProj: ProjectInternal = testJavaProject(attachSettings = true) {
            val child = newProject {
                withName("child")
                withParent(this@testJavaProject)
            }
            allprojects { proj -> proj.applyPlugin<JavaPlugin>() }
            child.file("src/main/java").mkdirs()
            file("src/main/java").mkdirs()
            applyDeltaCoveragePlugin()
        }
        val aggregatedTask = parentProj.tasks.withType(DeltaCoverageTask::class.java)
            .getByName("deltaCoverageAggregated")

        // WHEN
        val sources = aggregatedTask.sourcesFiles.get().files
        val classesRoots = aggregatedTask.classesRoots.get().files
        val binaries = aggregatedTask.coverageBinaryFiles.get().files

        // THEN
        val projects = listOf(parentProj, parentProj.project("child"))
        assertSoftly {
            sources shouldContainAll projects.map { it.file("src/main/java") }
            classesRoots shouldContainAll projects.map { it.file("build/classes/java/main") }
            binaries shouldContainAll projects.map { it.file("build/jacoco/test.exec") }
        }
    }

    @Test
    fun `lifecycle tasks should trigger calculations of their scope`() {
        // GIVEN
        val root: ProjectInternal = testJavaProject(attachSettings = true) {
            val child = newProject {
                withName("child")
                withParent(this@testJavaProject)
            }
            allprojects { proj -> proj.applyPlugin<JavaPlugin>() }
            child.tasks.register("e2e", org.gradle.api.tasks.testing.Test::class.java)
            applyDeltaCoveragePlugin()
        }

        // WHEN // THEN
        assertSoftly {
            root.dependenciesOf("deltaCoverage") shouldContainExactlyInAnyOrder listOf(":deltaCoverageTest")
            root.dependenciesOf("deltaCoverageAll") shouldContainExactlyInAnyOrder listOf(
                ":deltaCoverage",
                ":child:deltaCoverage",
                ":deltaCoverageAggregated",
            )
            root.dependenciesOf("deltaCoverageAllTest") shouldContainExactlyInAnyOrder listOf(
                ":deltaCoverageTest",
                ":child:deltaCoverageTest",
            )
            root.dependenciesOf("deltaCoverageAllE2e") shouldContainExactlyInAnyOrder listOf(
                ":child:deltaCoverageE2e",
            )
            root.dependenciesOf("deltaCoverageAggregated")
                .filter { "deltaCoverage" in it }
                .shouldBeEmpty()
        }
    }

    private fun org.gradle.api.Project.dependenciesOf(taskName: String): List<String> {
        val task = tasks.getByName(taskName)
        return task.taskDependencies.getDependencies(task).map { it.path }
    }

    private companion object {
        const val TEST_VIEW = "test"
        const val AGGREGATED_VIEW = "aggregated"
    }
}
