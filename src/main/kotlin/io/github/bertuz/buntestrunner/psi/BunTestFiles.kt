package io.github.bertuz.buntestrunner.psi

import com.intellij.lang.javascript.psi.JSFile
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager

private val bunProjectFiles = listOf("bun.lock", "bun.lockb", "bunfig.toml")
private val packageRootFiles = listOf("package.json", "bunfig.toml")
private val bunTestFileName = Regex(""".*[._](test|spec)\.[cm]?[jt]sx?""")
private val bunTestImport = importOf("bun:test")
private val otherFrameworkImport = importOf("vitest", "@jest/globals", "node:test", "@playwright/test")

private fun importOf(vararg modules: String) =
    Regex("""(from\s*|require\(\s*)["'](${modules.joinToString("|", transform = Regex::escape)})["']""")

fun PsiFile.isBunTestFile(): Boolean {
    if (this !is JSFile) return false

    return CachedValuesManager.getCachedValue(this) {
        CachedValueProvider.Result.create(
            detectBunTestFile(this),
            this,
            VirtualFileManager.VFS_STRUCTURE_MODIFICATIONS,
        )
    }
}

private fun detectBunTestFile(file: PsiFile): Boolean {
    if (bunTestImport.containsMatchIn(file.text)) return true
    if (!bunTestFileName.matches(file.name)) return false
    if (otherFrameworkImport.containsMatchIn(file.text)) return false

    return file.originalFile.virtualFile?.parent?.isInBunProject() == true
}

fun VirtualFile.isInBunProject() = nearestDirectoryWith(bunProjectFiles) != null

/** Bun reads `bunfig.toml` and resolves the preloads from the working directory. */
fun VirtualFile.bunWorkingDirectory(): VirtualFile {
    val directory = if (isDirectory) this else parent
    return directory.nearestDirectoryWith(packageRootFiles) ?: directory
}

private fun VirtualFile.nearestDirectoryWith(fileNames: List<String>) =
    generateSequence(this) { it.parent }
        .firstOrNull { directory -> fileNames.any { directory.findChild(it) != null } }
