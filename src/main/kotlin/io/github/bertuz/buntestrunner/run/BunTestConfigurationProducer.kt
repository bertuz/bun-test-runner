package io.github.bertuz.buntestrunner.run

import com.intellij.execution.actions.ConfigurationContext
import com.intellij.execution.actions.ConfigurationFromContext
import com.intellij.execution.actions.LazyRunConfigurationProducer
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.openapi.util.Ref
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDirectory
import com.intellij.psi.PsiElement
import io.github.bertuz.buntestrunner.psi.BunTestCall
import io.github.bertuz.buntestrunner.psi.bunWorkingDirectory
import io.github.bertuz.buntestrunner.psi.isBunTestFile
import io.github.bertuz.buntestrunner.psi.isInBunProject

class BunTestConfigurationProducer : LazyRunConfigurationProducer<BunTestConfiguration>() {
    override fun getConfigurationFactory(): ConfigurationFactory = BunTestConfigurationType.getInstance()

    override fun setupConfigurationFromContext(
        configuration: BunTestConfiguration,
        context: ConfigurationContext,
        sourceElement: Ref<PsiElement>,
    ): Boolean {
        val target = context.psiLocation?.let(TestTarget::from) ?: return false

        configuration.name = target.name
        configuration.options.testPath = target.file.path
        configuration.options.testNamePattern = target.namePattern
        configuration.options.workingDirectory = target.file.bunWorkingDirectory().path
        sourceElement.set(target.element)
        return true
    }

    override fun isConfigurationFromContext(
        configuration: BunTestConfiguration,
        context: ConfigurationContext,
    ): Boolean {
        val target = context.psiLocation?.let(TestTarget::from) ?: return false
        val options = configuration.options

        return options.testPath == target.file.path &&
            options.testNamePattern.orEmpty() == target.namePattern.orEmpty()
    }

    override fun isPreferredConfiguration(self: ConfigurationFromContext, other: ConfigurationFromContext) = true

    /** The JetBrains Bun plugin offers to run a test file as a script, which fails outside `bun test`. */
    override fun shouldReplace(self: ConfigurationFromContext, other: ConfigurationFromContext) =
        other.configuration.javaClass.name.startsWith("com.intellij.javascript.bun.")
}

private class TestTarget(
    val element: PsiElement,
    val file: VirtualFile,
    val name: String,
    val namePattern: String?,
) {
    companion object {
        fun from(element: PsiElement): TestTarget? {
            if (element is PsiDirectory) return fromDirectory(element)
            val file = element.containingFile ?: return null
            val virtualFile = file.originalFile.virtualFile ?: return null
            if (!file.isBunTestFile()) return null

            val call = BunTestCall.enclosing(element) ?: return TestTarget(file, virtualFile, file.name, null)
            return TestTarget(call.element, virtualFile, call.displayPath.joinToString(" > "), call.namePattern)
        }

        private fun fromDirectory(directory: PsiDirectory): TestTarget? {
            val virtualFile = directory.virtualFile
            if (!virtualFile.isInBunProject()) return null

            return TestTarget(directory, virtualFile, "Bun tests in ${directory.name}", null)
        }
    }
}
