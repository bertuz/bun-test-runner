package io.github.bertuz.buntestrunner.run

import com.intellij.execution.lineMarker.RunLineMarkerContributor
import com.intellij.psi.PsiElement
import io.github.bertuz.buntestrunner.psi.BunTestCall
import io.github.bertuz.buntestrunner.psi.isBunTestFile
import io.github.bertuz.buntestrunner.report.BunTestLocation

class BunTestLineMarkerContributor : RunLineMarkerContributor() {
    override fun getInfo(element: PsiElement): Info? {
        val call = BunTestCall.fromCalleeLeaf(element) ?: return null
        val file = element.containingFile
        if (!file.isBunTestFile()) return null
        val filePath = file.originalFile.virtualFile?.path ?: return null
        val document = file.viewProvider.document ?: return null

        val line = document.getLineNumber(element.textRange.startOffset) + 1
        val url = BunTestLocation(filePath, line, call.displayPath).toUrl()
        return withExecutorActions(getTestStateIcon(url, element.project, call.isSuite))
    }
}
