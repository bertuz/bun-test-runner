package io.github.bertuz.buntestrunner.run

import com.intellij.execution.configuration.EnvironmentVariablesTextFieldWithBrowseButton
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.ui.components.JBTextField
import com.intellij.ui.components.fields.ExpandableTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

class BunTestConfigurationEditor(project: Project) : SettingsEditor<BunTestConfiguration>() {
    private val testPath = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(project, FileChooserDescriptorFactory.singleFileOrDir())
    }
    private val testNamePattern = JBTextField()
    private val workingDirectory = TextFieldWithBrowseButton().apply {
        addBrowseFolderListener(project, FileChooserDescriptorFactory.singleDir())
    }
    private val bunPath = TextFieldWithBrowseButton(
        JBTextField().apply { emptyText.text = "Detect automatically" },
    ).apply {
        addBrowseFolderListener(project, FileChooserDescriptorFactory.singleFile())
    }
    private val bunArguments = ExpandableTextField()
    private val environment = EnvironmentVariablesTextFieldWithBrowseButton(project)

    override fun createEditor(): JComponent = panel {
        row("Test file or directory:") {
            cell(testPath).align(AlignX.FILL).comment("Leave empty to run all the tests of the working directory")
        }
        row("Test name pattern:") { cell(testNamePattern).align(AlignX.FILL) }
        row("Working directory:") { cell(workingDirectory).align(AlignX.FILL) }
        row("Bun executable:") { cell(bunPath).align(AlignX.FILL) }
        row("Bun test arguments:") { cell(bunArguments).align(AlignX.FILL) }
        row("Environment variables:") { cell(environment).align(AlignX.FILL) }
    }

    override fun resetEditorFrom(configuration: BunTestConfiguration) {
        val options = configuration.options
        testPath.text = options.testPath.orEmpty()
        testNamePattern.text = options.testNamePattern.orEmpty()
        workingDirectory.text = options.workingDirectory.orEmpty()
        bunPath.text = options.bunPath.orEmpty()
        bunArguments.text = options.bunArguments.orEmpty()
        environment.data = configuration.environmentData
    }

    override fun applyEditorTo(configuration: BunTestConfiguration) {
        val options = configuration.options
        options.testPath = testPath.text.trim()
        options.testNamePattern = testNamePattern.text
        options.workingDirectory = workingDirectory.text.trim()
        options.bunPath = bunPath.text.trim()
        options.bunArguments = bunArguments.text.trim()
        configuration.environmentData = environment.data
    }
}
