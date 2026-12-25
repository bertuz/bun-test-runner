package io.github.bertuz.buntestrunner

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.sm.runner.SMTestProxy
import com.intellij.execution.testframework.sm.runner.ui.SMTRunnerConsoleView
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.newvfs.impl.VfsRootAccess
import com.intellij.psi.PsiManager
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ThrowableRunnable
import io.github.bertuz.buntestrunner.run.BunExecutable
import io.github.bertuz.buntestrunner.run.BunTestConfiguration
import org.junit.Assume
import java.nio.file.Files
import java.nio.file.Path

/** Runs the real Bun executable, because its report and its inspector are the contract of this plugin. */
abstract class BunRunTestCase : BasePlatformTestCase() {
    protected lateinit var projectDirectory: Path

    override fun runTestRunnable(testRunnable: ThrowableRunnable<Throwable>) {
        Assume.assumeTrue("Bun is not installed", BunExecutable.detect() != null)
        super.runTestRunnable(testRunnable)
    }

    override fun setUp() {
        super.setUp()
        projectDirectory = Files.createTempDirectory("bun test runner").toRealPath()
        VfsRootAccess.allowRootAccess(testRootDisposable, projectDirectory.toString())
        Files.writeString(projectDirectory.resolve("package.json"), "{}")
        Files.createDirectory(projectDirectory.resolve("src"))
    }

    override fun tearDown() {
        try {
            projectDirectory.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    protected fun writeTestFile(name: String, code: String): Path =
        Files.writeString(projectDirectory.resolve("src").resolve(name), code)

    protected fun configurationAt(testFile: Path, text: String): BunTestConfiguration {
        val virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(testFile)!!
        val file = PsiManager.getInstance(project).findFile(virtualFile)!!
        val context = ConfigurationContext(file.findElementAt(file.text.indexOf(text))!!)

        return context.configurationsFromContext!!.first().configuration as BunTestConfiguration
    }

    protected fun run(configuration: BunTestConfiguration): SMTestProxy.SMRootTestProxy =
        start(configuration).also { it.waitForEnd() }.root

    protected fun start(configuration: BunTestConfiguration): StartedRun {
        val executor = DefaultRunExecutor.getRunExecutorInstance()
        val environment = ExecutionEnvironmentBuilder.create(project, executor, configuration).build()
        val runner = ProgramRunner.getRunner(executor.id, configuration)!!
        val result = configuration.getState(executor, environment).execute(executor, runner)
        val console = result.executionConsole as SMTRunnerConsoleView
        Disposer.register(testRootDisposable, console)

        val run = StartedRun(result.processHandler, console.resultsViewer.testsRootNode)
        run.processHandler.startNotify()
        return run
    }

    protected class StartedRun(val processHandler: ProcessHandler, val root: SMTestProxy.SMRootTestProxy) {
        private val outputBuffer = StringBuffer()

        val output get() = outputBuffer.toString()

        init {
            processHandler.addProcessListener(object : ProcessListener {
                override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                    outputBuffer.append(event.text)
                }
            })
        }

        fun find(name: String): SMTestProxy? = root.allTests.firstOrNull { it.name == name }

        fun waitForEnd() = PlatformTestUtil.waitWithEventsDispatching("Bun did not finish", {
            processHandler.isProcessTerminated && !root.isInProgress
        }, 30)
    }

    protected fun render(root: SMTestProxy) = root.children.flatMap { renderLines(it, 0) }.joinToString("\n")

    private fun renderLines(node: SMTestProxy, depth: Int): List<String> {
        val state = when {
            node.isSuite -> ""
            node.isIgnored -> ": ignored"
            node.isDefect -> ": failed"
            node.isPassed -> ": passed"
            else -> ": unknown"
        }
        return listOf("  ".repeat(depth) + node.name + state) + node.children.flatMap { renderLines(it, depth + 1) }
    }
}
