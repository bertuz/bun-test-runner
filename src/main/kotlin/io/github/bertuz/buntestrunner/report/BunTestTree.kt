package io.github.bertuz.buntestrunner.report

import com.intellij.execution.testframework.sm.ServiceMessageBuilder

private const val ROOT_ID = 0

/**
 * Builds the test tree of the IDE with service messages.
 *
 * The live events of the inspector fill the tree first. Bun can exit before it sends all of them, so the JUnit report
 * then completes the tree. This class is not thread-safe.
 */
class BunTestTree(
    private val filePaths: TestFilePaths,
    namePattern: String?,
    private val publish: (String) -> Unit,
) {
    // The user can write a JavaScript pattern that Java does not accept. Then the tree shows all the tests.
    private val nameFilter = namePattern?.let { runCatching { Regex(it) }.getOrNull() }
    private val suites = mutableMapOf<NodeKey, Suite>()
    private val tests = linkedMapOf<NodeKey, MutableList<Test>>()
    private var lastId = ROOT_ID

    /** Bun also reports the tests that the name pattern excludes. */
    fun isExcluded(item: SourceItem) =
        nameFilter != null && !nameFilter.containsMatchIn(item.titles.joinToString(" "))

    fun add(item: SourceItem): Test {
        val suite = suiteFor(item.parent, item.filePath)
        val test = Test(++lastId, item, suite)
        tests.getOrPut(nodeKey(item)) { mutableListOf() } += test
        suite.withAncestors().forEach { it.unfinishedTests++ }
        publishTestStarted(test, isRunning = false)
        return test
    }

    fun start(test: Test) {
        if (test.state != TestState.WAITING) return
        test.state = TestState.RUNNING
        publishTestStarted(test, isRunning = true)
    }

    fun finish(test: Test, outcome: TestOutcome, durationInMillis: Long) {
        if (test.state == TestState.FINISHED) return
        start(test)
        test.state = TestState.FINISHED

        val name = test.item.title
        when (outcome) {
            is TestOutcome.Passed -> Unit
            is TestOutcome.Ignored ->
                publish(test.id, ServiceMessageBuilder.testIgnored(name).addAttribute("message", outcome.reason))
            is TestOutcome.Failed -> publish(
                test.id,
                ServiceMessageBuilder.testFailed(name)
                    .addAttribute("message", outcome.message)
                    .addAttribute("details", outcome.details),
            )
        }
        publish(test.id, ServiceMessageBuilder.testFinished(name).addAttribute("duration", "$durationInMillis"))
        test.suite.withAncestors().forEach(::countFinishedTest)
    }

    /** Adds the results that the live events did not contain. */
    fun complete(results: List<TestResult>) {
        val occurrences = mutableMapOf<NodeKey, Int>()
        val testsWithResults = results
            .filterNot { it.outcome is TestOutcome.Ignored && isExcluded(it.item) }
            .map { result ->
                // Tests can have the same titles, for example with --rerun-each.
                val nodeKey = nodeKey(result.item)
                val occurrence = occurrences.getOrDefault(nodeKey, 0)
                occurrences[nodeKey] = occurrence + 1
                val test = tests[nodeKey]?.getOrNull(occurrence) ?: add(result.item)
                test to result
            }

        testsWithResults.forEach { (test, result) -> finish(test, result.outcome, result.durationInMillis) }
        // Bun omits the tests that it did not run, for example after a failure in beforeAll.
        tests.values.flatten().forEach { finish(it, TestOutcome.Ignored("Not run"), 0) }
    }

    private fun suiteFor(item: SourceItem?, filePath: String): Suite {
        val nodeKey = item?.let(::nodeKey) ?: NodeKey(filePath, emptyList())
        suites[nodeKey]?.takeUnless { it.isFinished }?.let { return it }

        val parent = item?.let { suiteFor(it.parent, filePath) }
        val suite = Suite(++lastId, item?.title ?: filePaths.displayName(filePath), parent)
        suites[nodeKey] = suite
        publish(
            suite.id,
            ServiceMessageBuilder.testSuiteStarted(suite.name)
                .addAttribute("parentNodeId", "${parent?.id ?: ROOT_ID}")
                .addAttribute("locationHint", BunTestLocation(filePath, item?.line, nodeKey.titles).toUrl()),
        )
        return suite
    }

    private fun countFinishedTest(suite: Suite) {
        suite.unfinishedTests--
        if (suite.unfinishedTests > 0) return

        suite.isFinished = true
        publish(suite.id, ServiceMessageBuilder.testSuiteFinished(suite.name))
    }

    private fun publishTestStarted(test: Test, isRunning: Boolean) {
        val location = BunTestLocation(test.item.filePath, test.item.line, test.item.titles)
        publish(
            test.id,
            ServiceMessageBuilder.testStarted(test.item.title)
                .addAttribute("parentNodeId", "${test.suite.id}")
                .addAttribute("locationHint", location.toUrl())
                .addAttribute("running", "$isRunning"),
        )
    }

    private fun publish(nodeId: Int, message: ServiceMessageBuilder) =
        publish(message.addAttribute("nodeId", "$nodeId").toString())

    private fun nodeKey(item: SourceItem) = NodeKey(item.filePath, item.titles)

    private data class NodeKey(val filePath: String, val titles: List<String>)

    class Test internal constructor(internal val id: Int, internal val item: SourceItem, internal val suite: Suite) {
        internal var state = TestState.WAITING
    }

    internal class Suite(val id: Int, val name: String, private val parent: Suite?) {
        var unfinishedTests = 0
        var isFinished = false

        fun withAncestors() = generateSequence(this) { it.parent }
    }

    internal enum class TestState { WAITING, RUNNING, FINISHED }
}
