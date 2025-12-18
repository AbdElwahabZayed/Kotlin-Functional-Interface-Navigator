package com.funinterface.plugin.markers

import com.funinterface.plugin.analysis.FunInterfaceDetector
import com.funinterface.plugin.analysis.ImplementationFinder
import com.funinterface.plugin.icons.FunInterfaceIcons
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.codeInsight.daemon.impl.PsiElementListNavigator
import com.intellij.ide.util.DefaultPsiElementCellRenderer
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.psi.PsiElement
import com.intellij.psi.NavigatablePsiElement
import com.intellij.ui.awt.RelativePoint
import org.jetbrains.kotlin.psi.KtClass
import java.awt.event.MouseEvent
import java.util.function.Supplier

/**
 * Line marker provider that adds icons beside fun interface declarations
 */
class FunInterfaceLineMarkerProvider : LineMarkerProvider {

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        // Only process KtClass elements
        val ktClass = element as? KtClass ?: return null

        // Check if this is a fun interface
        if (!FunInterfaceDetector.isFunInterface(ktClass)) return null

        // Get the identifier for the marker
        val identifier = ktClass.nameIdentifier ?: return null

        return LineMarkerInfo(
            identifier,
            identifier.textRange,
            FunInterfaceIcons.FUN_INTERFACE,
            { "Fun Interface: ${ktClass.name}\nClick to find implementations" },
            { e, elt -> navigateToImplementations(e, ktClass) },
            GutterIconRenderer.Alignment.LEFT,
            Supplier { "Fun Interface Implementation Marker" }
        )
    }

    /**
     * Navigate to implementations when gutter icon is clicked
     */
    private fun navigateToImplementations(e: MouseEvent, funInterface: KtClass) {
        val implementations = ImplementationFinder.findImplementationsOf(funInterface)

        when {
            implementations.isEmpty() -> {
                // No implementations found - do nothing or show notification
                return
            }
            implementations.size == 1 -> {
                // Navigate directly to single implementation
                val impl = implementations.first().implementation
                (impl as? com.intellij.pom.Navigatable)?.navigate(true)
            }
            else -> {
                // Show popup with all implementations
                val elements = implementations.map { it.implementation }
                    .filterIsInstance<NavigatablePsiElement>()
                    .toTypedArray()

                if (elements.isNotEmpty()) {
                    PsiElementListNavigator.openTargets(
                        e,
                        elements,
                        "Implementations of ${funInterface.name}",
                        null,
                        DefaultPsiElementCellRenderer()
                    )
                }
            }
        }
    }
}
