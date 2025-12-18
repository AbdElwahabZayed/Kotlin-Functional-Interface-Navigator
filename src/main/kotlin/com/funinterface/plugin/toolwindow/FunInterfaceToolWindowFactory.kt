package com.funinterface.plugin.toolwindow

import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

/**
 * Factory for creating the Fun Interface Implementations tool window
 */
class FunInterfaceToolWindowFactory : ToolWindowFactory, DumbAware {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = ImplementationsTreePanel(project)
        val content = ContentFactory.getInstance().createContent(
            panel,
            "Implementations",
            false
        )
        toolWindow.contentManager.addContent(content)
    }
}
