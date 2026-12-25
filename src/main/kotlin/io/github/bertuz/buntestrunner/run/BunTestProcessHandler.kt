package io.github.bertuz.buntestrunner.run

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.KillableColoredProcessHandler
import com.intellij.execution.process.ProcessOutputType
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.util.JDOMUtil
import com.intellij.openapi.util.Key
import io.github.bertuz.buntestrunner.inspector.BunInspectorClient
import io.github.bertuz.buntestrunner.inspector.BunInspectorEvents
import io.github.bertuz.buntestrunner.report.BunJUnitReport
import io.github.bertuz.buntestrunner.report.BunTestTree
import io.github.bertuz.buntestrunner.report.TestFilePaths
import org.jdom.JDOMException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

private const val DRAIN_TIMEOUT_IN_MILLIS = 1_000L

/** Shows the live events of the inspector, and completes them with the JUnit report when Bun exits. */
class BunTestProcessHandler(
    commandLine: GeneralCommandLine,
    val inspector: BunInspectorClient,
    private val reportFile: Path,
    private val filePaths: TestFilePaths,
    namePattern: String?,
) : KillableColoredProcessHandler(commandLine) {

    private val tree = BunTestTree(filePaths, namePattern, ::publish)
    private val events = BunInspectorEvents(tree, filePaths)
    private val bannerFilter = InspectorBannerFilter()
    private var isCompleted = false

    override fun startNotify() {
        super.startNotify()
        inspector.connect(::acceptInspectorMessage)
    }

    override fun coloredTextAvailable(text: String, outputType: Key<*>) {
        if (ProcessOutputType.isStderr(outputType) && bannerFilter.isBanner(text)) return
        super.coloredTextAvailable(text, outputType)
    }

    override fun notifyProcessTerminated(exitCode: Int) {
        try {
            inspector.drainAndStop(DRAIN_TIMEOUT_IN_MILLIS)
            completeTree()
        } finally {
            super.notifyProcessTerminated(exitCode)
        }
    }

    private fun acceptInspectorMessage(message: String): Unit = synchronized(tree) {
        if (isCompleted) return
        try {
            events.accept(message)
        } catch (error: RuntimeException) {
            // The format can change between Bun versions. The JUnit report still supplies the results.
            logger<BunTestProcessHandler>().warn("Cannot read a message of the Bun inspector", error)
        }
    }

    private fun completeTree(): Unit = synchronized(tree) {
        isCompleted = true
        try {
            // The report stays empty when the user stops the process or when Bun does not start the tests.
            if (!Files.exists(reportFile) || Files.size(reportFile) == 0L) return
            tree.complete(BunJUnitReport(JDOMUtil.load(reportFile), filePaths).results())
        } catch (error: IOException) {
            showReportError(error)
        } catch (error: JDOMException) {
            showReportError(error)
        } finally {
            Files.deleteIfExists(reportFile)
        }
    }

    // A test can write to stdout without a final line break, and a message must start on its own line.
    private fun publish(serviceMessage: String) = notifyTextAvailable("\n$serviceMessage\n", ProcessOutputTypes.STDOUT)

    private fun showReportError(error: Exception) =
        notifyTextAvailable("Cannot read the Bun test report: ${error.message}\n", ProcessOutputTypes.STDERR)
}

/** Bun prints the address of the inspector between two marker lines, which is noise for the user. */
private class InspectorBannerFilter {
    private var markerCount = 0

    fun isBanner(text: String): Boolean {
        if (markerCount == 2) return false
        if (!marker.containsMatchIn(text)) return markerCount == 1

        markerCount++
        return true
    }

    private companion object {
        val marker = Regex("-{5,} Bun Inspector -{5,}")
    }
}
