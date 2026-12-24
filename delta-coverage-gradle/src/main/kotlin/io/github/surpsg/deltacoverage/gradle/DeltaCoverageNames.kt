package io.github.surpsg.deltacoverage.gradle

/**
 * Names of everything the plugin registers in a build.
 */
internal object DeltaCoverageNames {

    const val DELTA_COVERAGE_REPORT_EXTENSION = "deltaCoverageReport"

    private const val PREFIX = "deltaCoverage"

    object Tasks {
        const val DELTA_COVERAGE_LIFECYCLE = PREFIX
        const val DELTA_COVERAGE_ALL = "${PREFIX}All"
        const val DELTA_COVERAGE_AGGREGATED = "${PREFIX}Aggregated"
        const val GIT_DIFF = "gitDiff"

        fun view(viewName: String): String = DELTA_COVERAGE_LIFECYCLE + viewName.capitalized()

        fun allView(viewName: String): String = DELTA_COVERAGE_ALL + viewName.capitalized()
    }

    object Configurations {
        const val AGGREGATION_BUCKET = "${PREFIX}Aggregation"

        fun elements(element: String, viewName: String? = null): String =
            "$PREFIX${element.capitalized()}Elements${viewName.orEmpty().capitalized()}"

        fun resolvable(element: String, viewName: String? = null): String =
            AGGREGATION_BUCKET + element.capitalized() + viewName.orEmpty().capitalized()
    }

    private fun String.capitalized(): String = replaceFirstChar(Char::uppercaseChar)
}
