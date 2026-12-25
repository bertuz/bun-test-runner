package io.github.bertuz.buntestrunner.report

import com.intellij.execution.filters.Filter
import com.intellij.execution.filters.OpenFileHyperlinkInfo
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import java.nio.file.InvalidPathException
import java.nio.file.Path

/** Makes links from the `at path/to/file.ts:5:39` frames. */
class BunStackTraceFilter(private val project: Project, private val workingDirectory: Path) : Filter {
    override fun applyFilter(line: String, entireLength: Int): Filter.Result? {
        val frame = stackFrame.find(line) ?: return null
        val location = frame.groups["location"] ?: return null
        val filePath = resolve(frame.groups["path"]!!.value) ?: return null
        val file = LocalFileSystem.getInstance().findFileByNioFile(filePath) ?: return null
        val lineIndex = frame.groups["line"]!!.value.toInt() - 1
        val columnIndex = frame.groups["column"]!!.value.toInt() - 1
        val lineStart = entireLength - line.length

        return Filter.Result(
            lineStart + location.range.first,
            lineStart + location.range.last + 1,
            OpenFileHyperlinkInfo(project, file, lineIndex, columnIndex),
        )
    }

    private fun resolve(path: String): Path? = try {
        workingDirectory.resolve(path).normalize()
    } catch (_: InvalidPathException) {
        null
    }

    private companion object {
        val stackFrame = Regex(
            """^\s*at (?:.*\()?(?<location>(?<path>.+?\.[cm]?[jt]sx?):(?<line>\d{1,9}):(?<column>\d{1,9}))\)?\s*$""",
        )
    }
}
