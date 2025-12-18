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
import org.jetbrains.kotlin.psi.*
import java.awt.event.MouseEvent
import java.util.function.Supplier

/**
 * Line marker provider that adds icons beside implementations of fun interfaces
 * Marks lambdas and function references that are passed to fun interfaces
 */
class FunInterfaceImplementationLineMarkerProvider : LineMarkerProvider {

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        return when (element) {
            is KtNamedFunction -> markFunctionIfUsedAsFunInterfaceImpl(element)
            // TODO: Add lambda marking support (requires different approach for PsiElement type)
            // is KtLambdaExpression -> markLambdaIfFunInterfaceImpl(element)
            else -> null
        }
    }

    /**
     * Mark a named function if it's used as a fun interface implementation
     */
    private fun markFunctionIfUsedAsFunInterfaceImpl(function: KtNamedFunction): LineMarkerInfo<*>? {
        val usages = ImplementationFinder.isFunctionUsedAsFunInterfaceImpl(function)
        if (usages.isEmpty()) return null

        val identifier = function.nameIdentifier ?: return null

        val tooltipText = buildTooltipText(usages)

        return LineMarkerInfo(
            identifier,
            identifier.textRange,
            FunInterfaceIcons.IMPLEMENTATION,
            { tooltipText },
            { e, elt -> navigateToFunInterface(e, usages) },
            GutterIconRenderer.Alignment.LEFT,
            Supplier { "Fun Interface Implementation" }
        )
    }

    // TODO: Implement lambda marking - currently disabled due to PsiElement type inference issues
    // /**
    //  * Mark a lambda if it's a fun interface implementation
    //  * Note: This is more complex and requires checking the parent context
    //  */
    // private fun markLambdaIfFunInterfaceImpl(lambda: KtLambdaExpression): LineMarkerInfo<*>? {
    //     // Implementation placeholder
    //     return null
    // }

    /**
     * Find the fun interface that a lambda implements
     */
    private fun findFunInterfaceForLambda(lambda: KtLambdaExpression): KtClass? {
        // Check parent context to determine if this lambda is passed to a fun interface
        val parent = lambda.parent

        when (parent) {
            is KtLambdaArgument -> {
                // Lambda argument: MyFunInterface { }
                val callExpr = parent.parent as? KtCallExpression
                return findFunInterfaceFromCallExpression(callExpr)
            }
            is KtValueArgument -> {
                // Value argument: MyFunInterface({ })
                val callExpr = parent.parent?.parent as? KtCallExpression
                return findFunInterfaceFromCallExpression(callExpr)
            }
            is KtProperty -> {
                // Property initializer: val x: FunInterface = { }
                val typeReference = parent.typeReference
                return findFunInterfaceFromTypeReference(typeReference)
            }
        }

        return null
    }

    /**
     * Find fun interface from a call expression
     */
    private fun findFunInterfaceFromCallExpression(callExpr: KtCallExpression?): KtClass? {
        if (callExpr == null) return null

        val callee = callExpr.calleeExpression as? KtNameReferenceExpression ?: return null
        val resolved = callee.reference?.resolve()

        return when (resolved) {
            is KtClass -> if (FunInterfaceDetector.isFunInterface(resolved)) {
                resolved
            } else null
            is KtPrimaryConstructor -> {
                val containingClass = resolved.getContainingClassOrObject() as? KtClass
                if (containingClass != null && FunInterfaceDetector.isFunInterface(containingClass)) {
                    containingClass
                } else null
            }
            else -> null
        }
    }

    /**
     * Find fun interface from a type reference
     */
    private fun findFunInterfaceFromTypeReference(typeRef: KtTypeReference?): KtClass? {
        if (typeRef == null) return null

        val typeElement = typeRef.typeElement as? KtUserType ?: return null
        val referenceExpr = typeElement.referenceExpression ?: return null
        val resolved = referenceExpr.reference?.resolve() as? KtClass ?: return null

        return if (FunInterfaceDetector.isFunInterface(resolved)) {
            resolved
        } else null
    }

    /**
     * Build tooltip text for implementations
     */
    private fun buildTooltipText(usages: List<ImplementationFinder.ImplementationInfo>): String {
        return buildString {
            append("Implements fun interface")
            if (usages.first().isInternal) append(" (internal)")
            append(":\n")
            usages.forEach { usage ->
                append("• ${usage.funInterface.name}\n")
            }
        }.trim()
    }

    /**
     * Navigate to fun interface when clicked
     */
    private fun navigateToFunInterface(
        e: MouseEvent,
        usages: List<ImplementationFinder.ImplementationInfo>
    ) {
        when {
            usages.isEmpty() -> return
            usages.size == 1 -> {
                val funInterface = usages.first().funInterface
                (funInterface as? com.intellij.pom.Navigatable)?.navigate(true)
            }
            else -> {
                val elements = usages.map { it.funInterface }
                    .filterIsInstance<NavigatablePsiElement>()
                    .toTypedArray()

                if (elements.isNotEmpty()) {
                    PsiElementListNavigator.openTargets(
                        e,
                        elements,
                        "Navigate to Fun Interface",
                        null,
                        DefaultPsiElementCellRenderer()
                    )
                }
            }
        }
    }

    /**
     * Navigate to a single element
     */
    private fun navigateToElement(e: MouseEvent, element: PsiElement) {
        (element as? com.intellij.pom.Navigatable)?.navigate(true)
    }
}
