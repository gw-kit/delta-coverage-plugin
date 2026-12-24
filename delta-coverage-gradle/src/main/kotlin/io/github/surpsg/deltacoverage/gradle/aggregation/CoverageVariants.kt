package io.github.surpsg.deltacoverage.gradle.aggregation

import io.github.gwkit.coverjet.gradle.task.CovAgentProperties
import io.github.surpsg.deltacoverage.gradle.CoverageEngine
import io.github.surpsg.deltacoverage.gradle.DeltaCoverageNames.Configurations
import org.gradle.api.Project
import org.gradle.api.artifacts.ConfigurablePublishArtifact
import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.AttributeContainer
import org.gradle.api.attributes.Category
import org.gradle.api.file.FileCollection
import org.gradle.api.plugins.JavaPlugin
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.testing.Test
import org.gradle.testing.jacoco.plugins.JacocoTaskExtension
import java.io.File

/**
 * Shares coverage data of each project with the root project through Gradle variants.
 */
internal object CoverageVariants { // bad object name: CoverageArtifactsConfigurations maybe better

    private const val CATEGORY = "delta-coverage"

    private val ELEMENT: Attribute<String> = Attribute.of("io.github.gwkit.deltacoverage.element", String::class.java)
    private val VIEW: Attribute<String> = Attribute.of("io.github.gwkit.deltacoverage.view", String::class.java)

    private enum class Element {
        SOURCES, CLASSES, BINARIES;

        val id: String get() = name.lowercase()
    }

    /**
     * Creates configurations that must exist before the aggregated task is configured.
     */
    fun prepareRoot(root: Project) {
        root.resolvable(Element.SOURCES)
        root.resolvable(Element.CLASSES)
    }

    /**
     * Publishes sources and class directories of the project and registers the project for aggregation.
     */
    fun declareSources(project: Project, mainSourceSet: SourceSet) {
        project.declareConfiguration(
            Element.SOURCES,
            { mainSourceSet.allJava.srcDirs },
        )

        project.declareConfiguration(
            Element.CLASSES,
            { mainSourceSet.output.classesDirs.files },
        ) { artifact ->
            artifact.builtBy(project.tasks.named(JavaPlugin.CLASSES_TASK_NAME))
        }

        // Will get back later to this
//        project.rootProject.bucket().dependencies.add(
//            project.rootProject.dependencies.create(project.rootProject.project(project.path))
//        )
    }

    /**
     * Publishes coverage binaries of the view and returns them.
     * The artifacts have no task dependencies to not trigger tests.
     */
    fun declareBinaries(project: Project, viewName: String, engine: Provider<CoverageEngine>): FileCollection {
        val configurationName: String = Configurations.elements(Element.BINARIES.id, viewName)
        val elements = project.createConsumableConfiguration(configurationName, Element.BINARIES, viewName) {
            it.outgoing.artifacts(
                project.provider { coverageBinaries(project, viewName, engine.get()) }
            )
        }
        return elements.allArtifacts.files
    }

    /**
     * Creates the configuration that resolves binaries of the view in the root project.
     */
    fun declareRootBinaries(root: Project, viewName: String) {
        root.resolvable(Element.BINARIES, viewName)
    }

    private fun Project.declareConfiguration(
        elementType: Element,
        artifactsSupplier: () -> Iterable<File>,
        configureArtifacts: (ConfigurablePublishArtifact) -> Unit = {},
    ) {
        val configurationName: String = Configurations.elements(elementType.id)
        project.createConsumableConfiguration(configurationName, elementType) { configuration ->
            configuration.outgoing.artifacts(
                provider { artifactsSupplier() },
                configureArtifacts,
            )
        }
    }

    fun sources(root: Project): FileCollection = root.resolvable(Element.SOURCES).lenientFiles()

    fun classes(root: Project): FileCollection = root.resolvable(Element.CLASSES).lenientFiles()

    // a view that has no test tasks has no published binaries
    fun binaries(root: Project, viewName: String): FileCollection = root.configurations
        .findByName(Configurations.resolvable(Element.BINARIES.id, viewName))
        ?.lenientFiles()
        ?: root.files()

    fun coverageBinaries(
        project: Project,
        viewName: String,
        engine: CoverageEngine,
    ): List<File> = with(project) {
        when (engine) {
            CoverageEngine.JACOCO -> listOfNotNull(
                (tasks.findByName(viewName) as? Test)
                    ?.extensions
                    ?.findByType(JacocoTaskExtension::class.java)
                    ?.destinationFile
            )

            CoverageEngine.INTELLIJ -> tasks.withType(CovAgentProperties::class.java)
                .filter { it.taskName.get() == viewName }
                .map { file(it.binaryCoverageFilePath.get()) }
        }
    }

    private fun Project.createConsumableConfiguration(
        name: String,
        element: Element,
        viewName: String? = null,
        configure: (Configuration) -> Unit,
    ): Configuration = configurations.findByName(name) ?: configurations.create(name).also { configuration ->
        configuration.isCanBeConsumed = true
        configuration.isCanBeResolved = false
        configuration.attributes.applyAttributes(this, element, viewName)
        configure(configuration)
    }

    private fun Project.bucket(): Configuration = configurations.findByName(Configurations.AGGREGATION_BUCKET)
        ?: configurations.create(Configurations.AGGREGATION_BUCKET) {
            it.isCanBeConsumed = false
            it.isCanBeResolved = false
        }

    private fun Project.resolvable(element: Element, viewName: String? = null): Configuration {
        val name = Configurations.resolvable(element.id, viewName)
        return configurations.findByName(name) ?: configurations.create(name).also { configuration ->
            configuration.isCanBeConsumed = false
            configuration.isCanBeResolved = true
            configuration.extendsFrom(bucket())
            configuration.attributes.applyAttributes(this, element, viewName)
        }
    }

    private fun AttributeContainer.applyAttributes(project: Project, element: Element, viewName: String?) {
        attribute(Category.CATEGORY_ATTRIBUTE, project.objects.named(Category::class.java, CATEGORY))
        attribute(ELEMENT, element.name)
        viewName?.let { attribute(VIEW, it) }
    }

    // lenient: a project may not have a test task for the requested view
    private fun Configuration.lenientFiles(): FileCollection = incoming
        .artifactView { it.lenient(true) }
        .files
}
