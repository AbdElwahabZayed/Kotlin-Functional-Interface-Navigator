package com.funinterface.plugin.markers

import com.funinterface.plugin.analysis.ImplementationFinder
import com.funinterface.plugin.analysis.ImplementationFinder.ImplementationInfo
import com.funinterface.plugin.icons.FunInterfaceIcons
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor
import com.intellij.codeInsight.daemon.impl.PsiElementListNavigator
import com.intellij.ide.util.DefaultPsiElementCellRenderer
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.DumbService
import com.intellij.psi.PsiElement
import com.intellij.psi.impl.source.tree.LeafPsiElement
import org.jetbrains.kotlin.psi.KtNamedDeclaration
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import java.awt.event.MouseEvent
import java.util.function.Supplier
import javax.swing.Icon

/**
 * Paints the gutter icon next to every named function that is used as a `fun interface`
 * implementation via a callable reference (`::functionName`).
 *
 * Lambda implementations are deliberately *not* marked here: they are visually associated with
 * their call site already (the `MyFunInterface { … }` block), so adding a second gutter icon on
 * the lambda body would be redundant noise.
 *
 * Like [FunInterfaceLineMarkerProvider], the reference search runs in [collectSlowLineMarkers] on
 * a pooled thread rather than during per-element highlighting, which keeps the editor responsive
 * on large files.
 */
class FunInterfaceImplementationLineMarkerProvider : LineMarkerProviderDescriptor() {

    override fun getName(): String = "Fun interface implementations"
    override fun getIcon(): Icon = FunInterfaceIcons.IMPLEMENTATION
    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? = null

    override fun collectSlowLineMarkers(
        elements: MutableList<out PsiElement>,
        result: MutableCollection<in LineMarkerInfo<*>>
    ) {
        if (elements.isEmpty()) return

        // Single cheap project-wide pre-check: if there are no fun interfaces in the
        // project at all, skip every reference search on this file.
        val project = elements.first().project
        if (DumbService.isDumb(project)) return
        if (!ImplementationFinder.projectHasAnyFunInterface(project)) return
        // Sequential on the daemon thread so ProgressManager.checkCanceled() actually cancels when
        // the EDT wants the write lock. Each lookup is now an O(1) hit against a cached project-wide
        // index (see ImplementationFinder.findFunInterfacesImplementedBy), not a per-declaration
        // project-wide reference search.
        for (element in elements) {
            ProgressManager.checkCanceled()
            val (leaf, declaration) = asReferenceableDeclarationIdentifier(element) ?: continue
            val usages = ImplementationFinder.findFunInterfacesImplementedBy(declaration)
            if (usages.isNotEmpty()) {
                result += buildMarker(leaf, usages)
            }
        }
    }

    private fun asReferenceableDeclarationIdentifier(
        element: PsiElement
    ): Pair<LeafPsiElement, KtNamedDeclaration>? {
        if (element !is LeafPsiElement) return null
        val declaration: KtNamedDeclaration = when (val parent = element.parent) {
            is KtNamedFunction -> parent
            is KtProperty      -> parent
            is KtParameter     -> parent.takeIf { it.hasValOrVar() } ?: return null
            else               -> return null
        }
        if (declaration.nameIdentifier !== element) return null
        return element to declaration
    }

    private fun buildMarker(
        anchor: LeafPsiElement,
        usages: List<ImplementationInfo>
    ): LineMarkerInfo<PsiElement> {
        val tooltip = buildTooltip(usages)
        return LineMarkerInfo(
            anchor,
            anchor.textRange,
            FunInterfaceIcons.IMPLEMENTATION,
            { tooltip },
            { e, _ -> navigateToFunInterfaces(e, usages) },
            GutterIconRenderer.Alignment.LEFT,
            Supplier { "Go to fun interface" }
        )
    }

    private fun buildTooltip(usages: List<ImplementationInfo>): String = buildString {
        append("Implements fun interface")
        if (usages.all { it.isInternal }) append(" (internal)")
        append(':')
        usages.asSequence().forEach { usage ->
            append("\n• ")
            append(usage.funInterface.name ?: "<anonymous>")
        }
    }

    private fun navigateToFunInterfaces(
        mouseEvent: MouseEvent,
        usages: List<ImplementationInfo>
    ) {
        when (usages.size) {
            0 -> Unit
            1 -> (usages.first().funInterface as? com.intellij.pom.Navigatable)?.navigate(true)
            else ->
                PsiElementListNavigator.openTargets(
                    mouseEvent,
                    usages.map { it.funInterface }.toTypedArray(),
                    "Navigate to Fun Interface",
                    null,
                    DefaultPsiElementCellRenderer()
                )
        }
    }
}