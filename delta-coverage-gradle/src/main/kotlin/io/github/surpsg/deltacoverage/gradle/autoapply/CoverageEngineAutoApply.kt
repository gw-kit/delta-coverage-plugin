package io.github.surpsg.deltacoverage.gradle.autoapply

import io.github.surpsg.deltacoverage.gradle.CoverageEngine
import io.github.surpsg.deltacoverage.gradle.Coverage
import org.gradle.api.Project
import org.slf4j.Logger
import org.slf4j.LoggerFactory

internal object CoverageEngineAutoApply {

    fun applyEngine(
        coverageConfiguration: Coverage,
        project: Project,
    ) {
        if (coverageConfiguration.autoApplyPlugin.get()) {
            val pluginId: String = pluginIdByEngine(coverageConfiguration.engine.get())
            project.plugins.apply(pluginId)
            log.info("Auto-applied {} plugin to project '{}'", pluginId, project.name)
        }
    }

    private fun pluginIdByEngine(engine: CoverageEngine): String = when (engine) {
        CoverageEngine.JACOCO -> JACOCO_PLUGIN_ID
        CoverageEngine.INTELLIJ -> COVER_JET_PLUGIN_ID
    }

    companion object {
        const val JACOCO_PLUGIN_ID = "jacoco"
        const val COVER_JET_PLUGIN_ID = "io.github.gw-kit.cover-jet"

        val log: Logger = LoggerFactory.getLogger(CoverageEngineAutoApply::class.java)
    }
}
