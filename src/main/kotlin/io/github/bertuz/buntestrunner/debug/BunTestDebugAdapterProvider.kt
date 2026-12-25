package io.github.bertuz.buntestrunner.debug

import com.intellij.execution.ExecutionException
import com.intellij.openapi.project.Project
import com.intellij.platform.dap.DebugAdapterDescriptor
import com.intellij.platform.dap.DebugAdapterId
import com.intellij.platform.dap.DebugAdapterSupportProvider

private const val JETBRAINS_BUN_ADAPTER = "bun"

object BunTestDebugAdapter : DebugAdapterId("bun-test", "Bun Test")

/** Debugs with the adapter of the JetBrains Bun plugin, but keeps the process and the test tree of this plugin. */
class BunTestDebugAdapterProvider : DebugAdapterSupportProvider<BunTestDebugAdapter> {
    override val adapterId = BunTestDebugAdapter

    override fun createDebugAdapterDescriptor(project: Project): DebugAdapterDescriptor<BunTestDebugAdapter> {
        val bunAdapter = DebugAdapterSupportProvider.EP_NAME.extensionList
            .firstOrNull { it.adapterId.type == JETBRAINS_BUN_ADAPTER }
            ?: throw ExecutionException("The JetBrains Bun plugin does not supply a debug adapter")

        return BunTestDebugAdapterDescriptor(bunAdapter.createDebugAdapterDescriptor(project))
    }
}
