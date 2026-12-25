package io.github.bertuz.buntestrunner.run

import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.SimpleConfigurationType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.IconLoader
import com.intellij.openapi.util.NotNullLazyValue

class BunTestConfigurationType : SimpleConfigurationType(
    "BunTestInGutter",
    "Bun Test",
    "Runs tests with bun test",
    NotNullLazyValue.createValue { IconLoader.getIcon("/icons/bunTest.svg", BunTestConfigurationType::class.java) },
) {
    override fun createTemplateConfiguration(project: Project) = BunTestConfiguration(project, this)

    override fun getOptionsClass() = BunTestOptions::class.java

    companion object {
        fun getInstance() = ConfigurationTypeUtil.findConfigurationType(BunTestConfigurationType::class.java)
    }
}
