package com.funinterface.plugin.icons

import com.intellij.openapi.util.IconLoader
import javax.swing.Icon

/**
 * Gutter icons for this plugin. [IconLoader] auto-selects the `*_dark.svg` sibling under dark
 * themes, so only the light path is registered here.
 */
object FunInterfaceIcons {

    /** `fun interface` declaration that has at least one implementation. */
    @JvmField
    val FUN_INTERFACE: Icon = IconLoader.getIcon("/icons/funInterfaceImplemented.svg", javaClass)

    /** `fun interface` declaration with no implementations — likely dead or stale API. */
    @JvmField
    val FUN_INTERFACE_NOT_IMPLEMENTED: Icon =
        IconLoader.getIcon("/icons/funInterfaceNotImplemented.svg", javaClass)

    /** A function/property used as the SAM implementation of a `fun interface`. */
    @JvmField
    val IMPLEMENTATION: Icon = IconLoader.getIcon("/icons/funInterfaceImplementing.svg", javaClass)
}
