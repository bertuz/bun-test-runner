package io.github.bertuz.buntestrunner.run

import com.intellij.execution.DefaultExecutionResult
import com.intellij.execution.ExecutionException
import com.intellij.execution.ExecutionResult
import com.intellij.execution.Executor
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.ProgramRunner
import com.intellij.execution.testframework.sm.SMTestRunnerConnectionUtil
import com.intellij.execution.testframework.sm.runner.SMTRunnerConsoleProperties
import com.intellij.execution.testframework.sm.runner.SMTestLocator
import com.intellij.openapi.util.io.FileUtil
import com.intellij.util.execution.ParametersListUtil
import io.github.bertuz.buntestrunner.inspector.BunInspectorClient
import io.github.bertuz.buntestrunner.report.BunStackTraceFilter
import io.github.bertuz.buntestrunner.report.BunTestLocator
import io.github.bertuz.buntestrunner.report.TestFilePaths
import java.nio.file.Path

private const val FRAMEWORK_NAME = "Bun Test"

class BunTestRunProfileState(
    private val configuration: BunTestConfiguration,
    private val environment: ExecutionEnvironment,
) : RunProfileState {

    override fun execute(executor: Executor, runner: ProgramRunner<*>): ExecutionResult {
        val workingDirectory = configuration.effectiveWorkingDirectory
            ?: throw ExecutionException("The working directory is not specified")
        val reportFile = FileUtil.createTempFile("bun-test-report", ".xml", true).toPath()
        val isDebug = executor.id == DefaultDebugExecutor.EXECUTOR_ID
        val inspector = BunInspectorClient(isDebuggerExpected = isDebug)
        val processHandler = BunTestProcessHandler(
            commandLine = createCommandLine(workingDirectory, reportFile, inspector.url, isDebug),
            inspector = inspector,
            reportFile = reportFile,
            filePaths = TestFilePaths(Path.of(workingDirectory)),
            namePattern = configuration.options.testNamePattern?.ifEmpty { null },
        )
        ProcessTerminatedListener.attach(processHandler, environment.project)

        val consoleProperties = BunTestConsoleProperties(configuration, executor)
        val console = SMTestRunnerConnectionUtil.createAndAttachConsole(FRAMEWORK_NAME, processHandler, consoleProperties)
        console.addMessageFilter(BunStackTraceFilter(environment.project, Path.of(workingDirectory)))

        return DefaultExecutionResult(console, processHandler)
    }

    private fun createCommandLine(
        workingDirectory: String,
        reportFile: Path,
        inspectorUrl: String,
        isDebug: Boolean,
    ): GeneralCommandLine {
        val options = configuration.options
        val bunPath = configuration.effectiveBunPath
            ?: throw ExecutionException("Bun was not found. Specify its path in the run configuration")

        val commandLine = GeneralCommandLine(bunPath, "test")
            .withWorkingDirectory(Path.of(workingDirectory))
            .withCharset(Charsets.UTF_8)
            .withEnvironment("FORCE_COLOR", "1")
            .withParameters("--reporter=junit", "--reporter-outfile=$reportFile")
            // The BUN_INSPECT variable has the same effect, but the child processes of the tests inherit it and fail.
            .withParameters("--inspect-wait=$inspectorUrl")
        // The time at a breakpoint counts as test time.
        if (isDebug) commandLine.addParameter("--timeout=0")
        options.testNamePattern?.ifEmpty { null }?.let { commandLine.addParameter("--test-name-pattern=$it") }
        commandLine.addParameters(ParametersListUtil.parse(options.bunArguments.orEmpty()))
        options.testPath?.ifBlank { null }?.let(commandLine::addParameter)
        configuration.environmentData.configureCommandLine(commandLine, true)

        return commandLine
    }
}

private class BunTestConsoleProperties(configuration: BunTestConfiguration, executor: Executor) :
    SMTRunnerConsoleProperties(configuration, FRAMEWORK_NAME, executor) {

    init {
        isPrintTestingStartedTime = false
        isIdBasedTestTree = true
        // The IDE hides passed tests by default, so the tree looks empty after a successful run.
        setIfUndefined(HIDE_PASSED_TESTS, false)
    }

    // Without this method, the console shows an empty line for each service message.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun serviceMessageHasNewLinePrefix() = true

    override fun getTestLocator(): SMTestLocator = BunTestLocator
}
