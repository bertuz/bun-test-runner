package io.github.bertuz.buntestrunner.report

import org.jdom.Element
import kotlin.math.roundToLong

/** Reads the JUnit report that Bun writes when it exits. */
class BunJUnitReport(private val root: Element, private val filePaths: TestFilePaths) {
    fun results(): List<TestResult> = root.getChildren(SUITE).flatMap { results(it, parent = null) }

    private fun results(suite: Element, parent: SourceItem?): List<TestResult> =
        suite.children.flatMap { child ->
            when (child.name) {
                SUITE -> results(child, toSourceItem(child, parent))
                TEST -> listOf(toResult(child, parent))
                else -> emptyList()
            }
        }

    private fun toResult(test: Element, parent: SourceItem?) = TestResult(
        item = toSourceItem(test, parent),
        outcome = outcomeOf(test),
        durationInMillis = ((test.attribute("time").toDoubleOrNull() ?: 0.0) * 1000).roundToLong(),
    )

    private fun toSourceItem(element: Element, parent: SourceItem?) = SourceItem(
        filePath = filePaths.normalize(element.attribute("file")),
        title = element.attribute("name"),
        line = element.attribute("line").toIntOrNull(),
        parent = parent,
    )

    private fun outcomeOf(test: Element): TestOutcome {
        test.getChild("skipped")?.let { return TestOutcome.Ignored(it.attribute("message")) }
        val failure = test.getChild("failure") ?: test.getChild("error") ?: return TestOutcome.Passed

        val type = failure.attribute("type")
        val message = failure.attribute("message")
        // The IDE prints the message before the details, so the details must not repeat it.
        val details = failure.text.removePrefix("$type: ").removePrefix(message).trimStart('\n')
        return TestOutcome.Failed.of(type, message, details)
    }

    private fun Element.attribute(name: String) = getAttributeValue(name).orEmpty()

    private companion object {
        const val SUITE = "testsuite"
        const val TEST = "testcase"
    }
}
