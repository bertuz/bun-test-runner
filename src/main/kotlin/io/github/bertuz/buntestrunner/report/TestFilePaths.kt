package io.github.bertuz.buntestrunner.report

import java.io.IOException
import java.nio.file.Path

/** Gives each test file the same path that the IDE uses, for all the notations that Bun uses. */
class TestFilePaths(private val workingDirectory: Path) {
    // The inspector resolves symbolic links, but the IDE does not.
    private val realWorkingDirectory = try {
        workingDirectory.toRealPath()
    } catch (_: IOException) {
        workingDirectory
    }

    fun normalize(bunPath: String): String {
        val path = workingDirectory.resolve(bunPath).normalize()
        if (!path.startsWith(realWorkingDirectory)) return path.withForwardSlashes()

        return workingDirectory.resolve(realWorkingDirectory.relativize(path)).withForwardSlashes()
    }

    fun displayName(filePath: String): String {
        val path = Path.of(filePath)
        if (!path.startsWith(workingDirectory)) return filePath

        return workingDirectory.relativize(path).withForwardSlashes()
    }

    private fun Path.withForwardSlashes() = toString().replace('\\', '/')
}
