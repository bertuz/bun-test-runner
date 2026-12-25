package io.github.bertuz.buntestrunner.debug

import com.intellij.execution.ExecutionException
import com.intellij.execution.ExecutionResult
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.ui.ExecutionConsole
import com.intellij.platform.dap.DapDebugSession
import com.intellij.platform.dap.DapStartRequest
import com.intellij.platform.dap.DebugAdapterDescriptor
import com.intellij.platform.dap.connection.DebugAdapterHandle
import com.intellij.platform.dap.xdebugger.DapXDebugProcess
import com.intellij.xdebugger.XDebugSession
import io.github.bertuz.buntestrunner.run.BunTestProcessHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.future.await
import java.io.IOException

class BunTestDebugAdapterDescriptor(private val bunAdapter: DebugAdapterDescriptor<*>) :
    DebugAdapterDescriptor<BunTestDebugAdapter>() {

    override val id = BunTestDebugAdapter
    override val breakpointsDescription get() = bunAdapter.breakpointsDescription
    override val customization get() = bunAdapter.customization

    override suspend fun launchDebugAdapter(
        environment: ExecutionEnvironment,
        executionResult: ExecutionResult?,
        sessionId: String,
    ): DebugAdapterHandle {
        // The adapter stops the session if Bun does not listen yet.
        try {
            executionResult.bunProcess().inspector.connected.await()
        } catch (error: IOException) {
            throw ExecutionException("Bun exited before the debugger connected", error)
        }
        return bunAdapter.launchDebugAdapter(environment, executionResult, sessionId)
    }

    override fun createXDebugProcess(
        session: XDebugSession,
        dapDebugSession: DapDebugSession,
        xDebugProcessScope: CoroutineScope,
        globalScope: CoroutineScope,
        debugAdapterDescriptor: DebugAdapterDescriptor<*>,
        executionEnvironment: ExecutionEnvironment,
        executionResult: ExecutionResult?,
        startRequestType: DapStartRequest,
        startRequestArguments: Map<String, Any?>,
    ): DapXDebugProcess {
        val bunProcess = executionResult.bunProcess()
        return object : DapXDebugProcess(
            session,
            dapDebugSession,
            xDebugProcessScope,
            globalScope,
            debugAdapterDescriptor,
            executionEnvironment,
            executionResult,
            startRequestType,
            startRequestArguments + ("url" to bunProcess.inspector.url),
        ) {
            override fun doGetProcessHandler() = bunProcess

            override fun createConsole(): ExecutionConsole = executionResult!!.executionConsole
        }
    }

    private fun ExecutionResult?.bunProcess() = this?.processHandler as? BunTestProcessHandler
        ?: throw ExecutionException("The debugger supports only Bun test configurations")
}
