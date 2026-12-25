package io.github.bertuz.buntestrunner.report

import com.intellij.execution.Location
import com.intellij.execution.PsiLocation
import com.intellij.execution.testframework.sm.runner.SMTestLocator
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope

object BunTestLocator : SMTestLocator {
    override fun getLocation(
        protocol: String,
        path: String,
        project: Project,
        scope: GlobalSearchScope,
    ): List<Location<*>> {
        if (protocol != BunTestLocation.PROTOCOL) return emptyList()
        val (filePath, line) = BunTestLocation.parsePath(path) ?: return emptyList()
        val virtualFile = LocalFileSystem.getInstance().findFileByPath(filePath) ?: return emptyList()
        val file = PsiManager.getInstance(project).findFile(virtualFile) ?: return emptyList()

        return listOf(PsiLocation.fromPsiElement(line?.let { file.firstElementAtLine(it) } ?: file))
    }

    private fun PsiFile.firstElementAtLine(line: Int): PsiElement? {
        val document = viewProvider.document ?: return null
        if (line > document.lineCount) return null
        val lineStart = document.getLineStartOffset(line - 1)
        val lineText = document.charsSequence.subSequence(lineStart, document.getLineEndOffset(line - 1))
        val indentation = lineText.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)

        return findElementAt(lineStart + indentation)
    }
}
