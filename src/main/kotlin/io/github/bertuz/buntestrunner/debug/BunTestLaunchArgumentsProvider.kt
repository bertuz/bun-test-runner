package io.github.bertuz.buntestrunner.debug

import com.intellij.execution.configurations.RunProfile
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.openapi.project.Project
import com.intellij.platform.dap.DapLaunchArgumentsProvider
import com.intellij.platform.dap.DapStartRequest
import com.intellij.platform.dap.LaunchRequestArguments
import io.github.bertuz.buntestrunner.run.BunTestConfiguration

/** Enables the Debug action for the Bun test configurations. */
class BunTestLaunchArgumentsProvider : DapLaunchArgumentsProvider {
    override fun isApplicable(executorId: String, profile: RunProfile) =
        executorId == DefaultDebugExecutor.EXECUTOR_ID && profile is BunTestConfiguration

    // The platform asks for the arguments before Bun starts, so BunTestDebugAdapterDescriptor adds the address later.
    override fun getLaunchArguments(project: Project, profile: RunProfile) =
        LaunchRequestArguments(BunTestDebugAdapter, DapStartRequest.Attach, emptyMap())
}
