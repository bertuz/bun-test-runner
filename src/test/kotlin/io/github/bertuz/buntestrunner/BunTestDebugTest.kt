package io.github.bertuz.buntestrunner

import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.sm.runner.ui.SMTRunnerConsoleView
import com.intellij.execution.ui.ConsoleView
import com.intellij.javascript.nodejs.interpreter.NodeJsInterpreterManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XDebuggerManager
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator
import com.intellij.xdebugger.frame.XFullValueEvaluator
import com.intellij.xdebugger.frame.XValue
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import com.intellij.xdebugger.frame.presentation.XValuePresentation
import com.intellij.xdebugger.impl.ui.tree.nodes.XValuePresentationUtil
import io.github.bertuz.buntestrunner.run.BunTestConfiguration
import org.junit.Assume
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import javax.swing.Icon

/** Uses the debug adapter of the JetBrains Bun plugin, which needs Node.js. */
class BunTestDebugTest : BunRunTestCase() {
    private var console: ConsoleView? = null

    fun `test stops at a breakpoint and then completes the test tree`() {
        val testFile = writeTestFile("debug.test.ts", sampleTest)
        toggleBreakpoint(testFile, "expect(answer)")

        val session = debug(configurationAt(testFile, "import"))
        waitForBreakpoint(session)

        val position = session.currentPosition!!
        assertEquals(testFile.fileName.toString(), position.file.name)
        assertEquals(lineOf("expect(answer)"), position.line)
        assertEquals("true", evaluate(session, "answer === 42"))

        val root = (session.consoleView as SMTRunnerConsoleView).resultsViewer.testsRootNode
        assertTrue(root.allTests.first { it.name == "answer" }.isInProgress)

        session.resume()
        waitFor("The session did not end") { session.isStopped && !root.isInProgress }
        assertEquals("src/debug.test.ts\n  answer: passed", render(root))
    }

    fun `test stops Bun when the user stops the session at a breakpoint`() {
        val testFile = writeTestFile("debug.test.ts", sampleTest)
        toggleBreakpoint(testFile, "const answer")

        val session = debug(configurationAt(testFile, "import"))
        waitForBreakpoint(session)

        val processHandler = session.debugProcess.processHandler
        session.stop()
        waitFor("Bun still runs") { processHandler.isProcessTerminated }
    }

    fun `test runs all the tests without breakpoints`() {
        val session = debug(configurationAt(writeTestFile("debug.test.ts", sampleTest), "import"))
        val root = (session.consoleView as SMTRunnerConsoleView).resultsViewer.testsRootNode

        waitFor("The session did not end") { session.isStopped && !root.isInProgress }
        assertEquals("src/debug.test.ts\n  answer: passed", render(root))
    }

    override fun setUp() {
        super.setUp()
        Assume.assumeNotNull(NodeJsInterpreterManager.getInstance(project).interpreter)
        // The debug adapter starts in the project directory, which the light test project does not create.
        Files.createDirectories(Path.of(project.basePath!!))
    }

    override fun tearDown() {
        try {
            XDebuggerManager.getInstance(project).debugSessions.forEach { it.stop() }
            // No tool window owns the console in a headless test.
            console?.let(Disposer::dispose)
            val editorManager = FileEditorManager.getInstance(project)
            editorManager.openFiles.forEach(editorManager::closeFile)
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
        } finally {
            super.tearDown()
        }
    }

    private fun debug(configuration: BunTestConfiguration): XDebugSession {
        val executor = DefaultDebugExecutor.getDebugExecutorInstance()
        val runner = ProgramRunner.getRunner(executor.id, configuration)
        assertNotNull("No debugger is available for Bun tests", runner)
        runner!!.execute(ExecutionEnvironmentBuilder.create(project, executor, configuration).runner(runner).build())

        val debuggerManager = XDebuggerManager.getInstance(project)
        waitFor("The debug session did not start") { debuggerManager.debugSessions.isNotEmpty() }
        val session = debuggerManager.debugSessions.single()
        console = session.consoleView
        return session
    }

    private fun waitForBreakpoint(session: XDebugSession) {
        waitFor("The debugger did not stop at the breakpoint") { session.isSuspended || session.isStopped }
        assertTrue("The session ended before the breakpoint", session.isSuspended)
    }

    private fun evaluate(session: XDebugSession, expression: String): String {
        val result = CompletableFuture<XValue>()
        session.currentStackFrame!!.evaluator!!.evaluate(
            expression,
            object : XDebuggerEvaluator.XEvaluationCallback {
                override fun evaluated(value: XValue) {
                    result.complete(value)
                }

                override fun errorOccurred(errorMessage: String) {
                    result.completeExceptionally(AssertionError(errorMessage))
                }
            },
            null,
        )
        waitFor("The expression has no value") { result.isDone }

        val text = CompletableFuture<String>()
        result.get().computePresentation(PresentedValue(text), XValuePlace.TREE)
        waitFor("The value has no presentation") { text.isDone }
        return text.get()
    }

    private class PresentedValue(private val text: CompletableFuture<String>) : XValueNode {
        override fun setPresentation(icon: Icon?, type: String?, value: String, hasChildren: Boolean) {
            text.complete(value)
        }

        override fun setPresentation(icon: Icon?, presentation: XValuePresentation, hasChildren: Boolean) {
            text.complete(XValuePresentationUtil.computeValueText(presentation))
        }

        override fun setFullValueEvaluator(evaluator: XFullValueEvaluator) = Unit
    }

    private fun toggleBreakpoint(testFile: Path, text: String) {
        val virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(testFile)!!
        XDebuggerUtil.getInstance().toggleLineBreakpoint(project, virtualFile, lineOf(text))
        val breakpointManager = XDebuggerManager.getInstance(project).breakpointManager
        waitFor("The breakpoint was not added") {
            breakpointManager.allBreakpoints.any { it.sourcePosition?.file == virtualFile }
        }
    }

    private fun lineOf(text: String) = sampleTest.substringBefore(text).count { it == '\n' }

    private fun waitFor(message: String, condition: () -> Boolean) =
        PlatformTestUtil.waitWithEventsDispatching(message, condition, 20)

    private companion object {
        val sampleTest = """
            import { expect, test } from "bun:test";

            test("answer", () => {
              const answer: number = 42;
              expect(answer).toBe(42);
            });
        """.trimIndent()
    }
}
