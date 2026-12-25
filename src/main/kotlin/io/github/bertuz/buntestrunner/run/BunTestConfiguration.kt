package io.github.bertuz.buntestrunner.run

import com.intellij.execution.Executor
import com.intellij.execution.configuration.EnvironmentVariablesData
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.LocatableConfigurationBase
import com.intellij.execution.configurations.LocatableRunConfigurationOptions
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import java.nio.file.Files
import java.nio.file.Path

class BunTestOptions : LocatableRunConfigurationOptions() {
    var testPath by string()
    var testNamePattern by string()
    var workingDirectory by string()
    var bunPath by string()
    var bunArguments by string()
    var environment by map<String, String>()
    var passParentEnvironment by property(true)
}

class BunTestConfiguration(project: Project, factory: ConfigurationFactory) :
    LocatableConfigurationBase<BunTestOptions>(project, factory) {

    public override fun getOptions() = super.getOptions() as BunTestOptions

    var environmentData: EnvironmentVariablesData
        get() = EnvironmentVariablesData.create(options.environment, options.passParentEnvironment)
        set(value) {
            options.environment = value.envs.toMutableMap()
            options.passParentEnvironment = value.isPassParentEnvs
        }

    val effectiveWorkingDirectory: String?
        get() = options.workingDirectory?.ifBlank { null } ?: project.basePath

    val effectiveBunPath: String?
        get() = options.bunPath?.ifBlank { null } ?: BunExecutable.detect()

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = BunTestConfigurationEditor(project)

    override fun getState(executor: Executor, environment: ExecutionEnvironment) =
        BunTestRunProfileState(this, environment)

    override fun checkConfiguration() {
        val directory = effectiveWorkingDirectory
        if (directory == null || !Files.isDirectory(Path.of(directory))) {
            throw RuntimeConfigurationError("The working directory does not exist")
        }
        if (effectiveBunPath == null) {
            throw RuntimeConfigurationError("Bun was not found. Specify the path of the Bun executable")
        }
    }
}
