package com.funinterface.plugin.icons

import com.intellij.openapi.util.IconLoader
import javax.swing.Icon

object FunInterfaceIcons {
    @JvmField
    val FUN_INTERFACE: Icon = IconLoader.getIcon("/icons/funInterface.svg", javaClass)

    @JvmField
    val IMPLEMENTATION: Icon = IconLoader.getIcon("/icons/implementation.svg", javaClass)

    @JvmField
    val TOOL_WINDOW: Icon = IconLoader.getIcon("/icons/toolwindow.svg", javaClass)
}
