package io.github.bertuz.buntestrunner.inspector

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.github.bertuz.buntestrunner.report.BunTestTree
import io.github.bertuz.buntestrunner.report.SourceItem
import io.github.bertuz.buntestrunner.report.TestFilePaths
import io.github.bertuz.buntestrunner.report.TestOutcome

private const val NANOS_PER_MILLI = 1_000_000
private val reporterDomains = setOf("TestReporter", "LifecycleReporter")
private val ansiColor = Regex("\u001B\\[[0-9;]*m")

/** Applies the messages of the Bun inspector to the test tree. */
class BunInspectorEvents(private val tree: BunTestTree, private val filePaths: TestFilePaths) {
    private val foundItems = mutableMapOf<Int, FoundItem>()
    private val waitingTests = mutableListOf<FoundItem>()
    private val tests = mutableMapOf<Int, BunTestTree.Test>()
    private val errors = mutableListOf<TestOutcome.Failed>()

    fun accept(message: String) {
        val event = JsonParser.parseString(message).asJsonObject
        val method = event["method"]?.asString ?: return
        val params = event["params"]?.asJsonObject ?: return
        // A debugger on the same inspector causes many other events.
        if (method.substringBefore('.') !in reporterDomains) return

        if (method != "TestReporter.found") addWaitingTests()
        if (method == "LifecycleReporter.error") {
            errors += toFailure(params)
            return
        }
        when (method) {
            "TestReporter.found" -> onFound(params)
            "TestReporter.start" -> testOf(params)?.let(tree::start)
            "TestReporter.end" -> onEnd(params)
        }
        // Errors do not contain a test ID, but Bun sends them immediately before the end of their test.
        errors.clear()
    }

    private fun onFound(params: JsonObject) {
        val id = params["id"].asInt
        val parent = params["parentId"]?.asInt?.let(foundItems::get)
        val item = SourceItem(
            filePath = filePaths.normalize(params.string("url")),
            title = params.string("name").ifEmpty { "(unnamed)" },
            line = params["line"]?.asInt,
            parent = parent?.item,
        )
        val foundItem = FoundItem(id, item, parent?.idPath.orEmpty() + id)
        foundItems[id] = foundItem
        if (params.string("type") == "test" && !tree.isExcluded(item)) waitingTests += foundItem
    }

    /** Bun sends the tests of a file one nesting level at a time, but the tree must show the order of the source. */
    private fun addWaitingTests() {
        waitingTests.sortedWith { first, second -> compareIdPaths(first.idPath, second.idPath) }
            .forEach { tests[it.id] = tree.add(it.item) }
        waitingTests.clear()
    }

    private fun compareIdPaths(first: List<Int>, second: List<Int>) =
        first.zip(second, Int::compareTo).firstOrNull { it != 0 } ?: first.size.compareTo(second.size)

    private fun onEnd(params: JsonObject) {
        val test = testOf(params) ?: return
        val outcome = when (params.string("status")) {
            "pass" -> TestOutcome.Passed
            "skip", "skipped_because_label" -> TestOutcome.Ignored("")
            "todo" -> TestOutcome.Ignored("TODO")
            // Without an error, the JUnit report supplies the reason of the failure, such as a timeout.
            else -> combinedErrors() ?: return
        }
        val durationInMillis = (params["elapsed"]?.asLong ?: 0) / NANOS_PER_MILLI
        tree.finish(test, outcome, durationInMillis)
    }

    private fun combinedErrors(): TestOutcome.Failed? {
        val first = errors.firstOrNull() ?: return null
        val otherErrors = errors.drop(1).map { "\n${it.message}\n${it.details}" }
        return first.copy(details = (listOf(first.details) + otherErrors).joinToString("\n"))
    }

    private fun toFailure(params: JsonObject): TestOutcome.Failed {
        val urls = params["urls"]?.asJsonArray?.map { it.asString }.orEmpty()
        val positions = params["lineColumns"]?.asJsonArray?.map { it.asInt }.orEmpty().chunked(2)
        val frames = urls.zip(positions) { url, position -> "      at $url:${position.joinToString(":")}" }

        val message = params.string("message").replace(ansiColor, "").trimEnd('\n')
        return TestOutcome.Failed.of(params.string("name"), message, frames.joinToString("\n"))
    }

    private fun testOf(params: JsonObject) = params["id"]?.asInt?.let(tests::get)

    private fun JsonObject.string(name: String) = this[name]?.takeUnless { it.isJsonNull }?.asString.orEmpty()

    private class FoundItem(val id: Int, val item: SourceItem, val idPath: List<Int>)
}
