package io.github.bertuz.buntestrunner.run

import com.intellij.execution.configurations.PathEnvironmentVariableUtil
import com.intellij.openapi.util.SystemInfo
import java.nio.file.Files
import java.nio.file.Path

object BunExecutable {
    private val fileName = if (SystemInfo.isWindows) "bun.exe" else "bun"

    fun detect(): String? =
        PathEnvironmentVariableUtil.findFirst(fileName)?.toString()
            ?: wellKnownPaths().firstOrNull(Files::isExecutable)?.toString()

    private fun wellKnownPaths() = listOf(
        Path.of(System.getProperty("user.home"), ".bun", "bin", fileName),
        Path.of("/opt/homebrew/bin", fileName),
        Path.of("/usr/local/bin", fileName),
    )
}
