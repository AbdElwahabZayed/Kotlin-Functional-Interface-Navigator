package com.funinterface.plugin.markers

import com.funinterface.plugin.analysis.ImplementationFinder
import com.funinterface.plugin.analysis.ImplementationFinder.ImplementationInfo
import com.funinterface.plugin.analysis.isFunInterface
import com.funinterface.plugin.icons.FunInterfaceIcons
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProviderDescriptor
import com.intellij.codeInsight.daemon.impl.PsiElementListNavigator
import com.intellij.ide.util.DefaultPsiElementCellRenderer
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.progress.ProgressManager
import com.intellij.psi.PsiElement
import com.intellij.psi.impl.source.tree.LeafPsiElement
import org.jetbrains.kotlin.psi.KtClass
import java.awt.event.MouseEvent
import java.util.function.Supplier
import javax.swing.Icon

/**
 * Paints the gutter icon next to every `fun interface` declaration.
 *
 * The icon differs depending on whether any implementation exists:
 * - [FunInterfaceIcons.FUN_INTERFACE]                  — at least one implementation
 * - [FunInterfaceIcons.FUN_INTERFACE_NOT_IMPLEMENTED]  — zero implementations (dead / stale API)
 *
 * The implementation search is expensive (`ReferencesSearch` against the whole project), so it
 * runs on the pooled thread via [collectSlowLineMarkers] rather than during per-element
 * highlighting in [getLineMarkerInfo].
 */
class FunInterfaceLineMarkerProvider : LineMarkerProviderDescriptor() {

    override fun getName(): String = "Fun interface declarations"

    override fun getIcon(): Icon = FunInterfaceIcons.FUN_INTERFACE

    /**
     * Fast path: the daemon calls this during highlighting and must not block. The expensive
     * search happens in [collectSlowLineMarkers].
     */
    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? = null

    override fun collectSlowLineMarkers(
        elements: MutableList<out PsiElement>,
        result: MutableCollection<in LineMarkerInfo<*>>
    ) {
        // Runs sequentially on the daemon's own thread — which carries a write-action-priority
        // progress indicator, so ProgressManager.checkCanceled() below aborts the search the moment
        // the EDT needs the write lock. parallelStream() used to fan this onto the FJ common pool,
        // where checkCanceled is a no-op and the read lock was never released — the freeze.
        for (element in elements) {
            ProgressManager.checkCanceled()
            val (leaf, ktClass) = asFunInterfaceNameIdentifier(element) ?: continue
            val impls = ImplementationFinder.findImplementationsOf(ktClass)
            result += buildMarker(leaf, ktClass, impls)
        }
    }

    /**
     * Extracts the `(nameIdentifier, owningClass)` pair when [element] is the name identifier of a
     * fun interface declaration. Targeting a leaf (not the whole class) avoids gutter-icon flicker
     * during re-highlight, per IntelliJ line-marker guidelines.
     */
    private fun asFunInterfaceNameIdentifier(element: PsiElement): Pair<LeafPsiElement, KtClass>? {
        if (element !is LeafPsiElement) return null
        val ktClass = element.parent as? KtClass ?: return null
        if (ktClass.nameIdentifier !== element) return null
        if (!isFunInterface(ktClass)) return null
        return element to ktClass
    }

    private fun buildMarker(
        anchor: LeafPsiElement,
        ktClass: KtClass,
        impls: List<ImplementationInfo>
    ): LineMarkerInfo<PsiElement> {
        val hasImpls = impls.isNotEmpty()
        val icon = if (hasImpls) FunInterfaceIcons.FUN_INTERFACE else FunInterfaceIcons.FUN_INTERFACE_NOT_IMPLEMENTED
        val tooltip = if (hasImpls) "${impls.size} implementation${if (impls.size == 1) "" else "s"}"
        else "No implementations"
        val accessible = if (hasImpls) "Go to implementations" else "No implementations"

        return LineMarkerInfo(
            anchor,
            anchor.textRange,
            icon,
            { tooltip },
            { e, _ -> navigateToImplementations(e, ktClass, impls) },
            GutterIconRenderer.Alignment.LEFT,
            Supplier { accessible }
        )
    }

    /**
     * Jumps to the sole implementation when there's only one; otherwise shows a picker popup.
     * Does nothing when the list is empty.
     */
    private fun navigateToImplementations(
        mouseEvent: MouseEvent,
        funInterface: KtClass,
        impls: List<ImplementationInfo>
    ) {
        when {
            impls.isEmpty() -> Unit
            impls.size == 1 ->
                (impls.first().implementation as? com.intellij.pom.Navigatable)?.navigate(true)

            else ->
                PsiElementListNavigator.openTargets(
                    mouseEvent,
                    impls.map { it.implementation }.toTypedArray(),
                    "Implementations of ${funInterface.name}",
                    null,
                    DefaultPsiElementCellRenderer()
                )
        }
    }
}
