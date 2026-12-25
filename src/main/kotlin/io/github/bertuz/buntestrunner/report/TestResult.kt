package io.github.bertuz.buntestrunner.report

/** A `describe` block or a test, with the blocks that contain it. */
data class SourceItem(val filePath: String, val title: String, val line: Int?, val parent: SourceItem?) {
    val titles: List<String>
        get() = parent?.titles.orEmpty() + title
}

sealed interface TestOutcome {
    data object Passed : TestOutcome

    data class Ignored(val reason: String) : TestOutcome

    data class Failed(val message: String, val details: String) : TestOutcome {
        companion object {
            private val genericErrorTypes = setOf("", "Error", "AssertionError")

            fun of(type: String, message: String, details: String) =
                Failed(if (type in genericErrorTypes) message else "$type: $message", details)
        }
    }
}

data class TestResult(val item: SourceItem, val outcome: TestOutcome, val durationInMillis: Long)
