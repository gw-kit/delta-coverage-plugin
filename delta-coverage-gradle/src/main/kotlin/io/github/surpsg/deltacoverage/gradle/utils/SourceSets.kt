package io.github.surpsg.deltacoverage.gradle.utils

import org.gradle.api.Project
import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.SourceSetContainer

const val MAIN_SOURCE_SET = "main"

val Project.mainSourceSet: SourceSet?
    get() = sourceSet(MAIN_SOURCE_SET)

internal fun Project.sourceSet(name: String): SourceSet? =
    extensions.findByType(SourceSetContainer::class.java)?.getByName(name)
