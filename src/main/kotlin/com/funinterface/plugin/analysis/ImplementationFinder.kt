package com.funinterface.plugin.analysis

import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.ReferencesSearch
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*

/**
 * Finds fun interface implementations in the codebase
 */
object ImplementationFinder {

    /**
     * Data class representing an implementation of a fun interface
     */
    data class ImplementationInfo(
        val funInterface: KtClass,
        val implementation: KtElement,
        val implementationType: ImplementationType,
        val isInternal: Boolean,
        val functionName: String?
    )

    /**
     * Types of fun interface implementations
     */
    enum class ImplementationType {
        LAMBDA,
        FUNCTION_REFERENCE,
        SAM_CONVERSION
    }

    /**
     * Find all fun interfaces in the project
     */
    fun findAllFunInterfaces(project: Project): List<KtClass> {
        val funInterfaces = mutableListOf<KtClass>()
        val scope = GlobalSearchScope.projectScope(project)

        // Get all Kotlin files
        val ktFiles = FileTypeIndex.getFiles(KotlinFileType.INSTANCE, scope)

        ktFiles.forEach { virtualFile ->
            val psiFile = com.intellij.psi.PsiManager.getInstance(project)
                .findFile(virtualFile) as? KtFile ?: return@forEach

            // Find fun interfaces in this file
            psiFile.declarations.filterIsInstance<KtClass>().forEach { ktClass ->
                if (FunInterfaceDetector.isFunInterface(ktClass)) {
                    funInterfaces.add(ktClass)
                }
            }
        }

        return funInterfaces
    }

    /**
     * Find all implementations of a specific fun interface
     */
    fun findImplementationsOf(funInterface: KtClass): List<ImplementationInfo> {
        val implementations = mutableListOf<ImplementationInfo>()
        val scope = GlobalSearchScope.projectScope(funInterface.project)

        try {
            // Find all references to the fun interface
            ReferencesSearch.search(funInterface, scope).forEach { reference ->
                val element = reference.element
                analyzeReference(element, funInterface, implementations)
            }
        } catch (e: Exception) {
            // Gracefully handle any PSI analysis exceptions
            // Log error if needed
        }

        // Deduplicate by implementation element to avoid showing duplicates
        return implementations.distinctBy { it.implementation }
    }

    /**
     * Find all fun interface implementations in the project
     */
    fun findAllImplementations(project: Project): List<ImplementationInfo> {
        val funInterfaces = findAllFunInterfaces(project)
        return funInterfaces.flatMap { findImplementationsOf(it) }
    }

    /**
     * Check if a function is used as a fun interface implementation
     */
    fun isFunctionUsedAsFunInterfaceImpl(function: KtNamedFunction): List<ImplementationInfo> {
        val implementations = mutableListOf<ImplementationInfo>()
        val project = function.project
        val scope = GlobalSearchScope.projectScope(project)

        try {
            // Find references to this function
            ReferencesSearch.search(function, scope).forEach { reference ->
                val refElement = reference.element

                // Check for callable reference usage (::functionName)
                val callableRef = refElement.parent as? KtCallableReferenceExpression
                    ?: return@forEach

                // Check if this callable reference is passed to a fun interface
                val callExpr = callableRef.parent as? KtValueArgument
                val parentCallExpr = callExpr?.parent?.parent as? KtCallExpression
                    ?: return@forEach

                // Find the fun interface from the call expression
                findFunInterfaceFromCallExpression(parentCallExpr)?.let { funInterface ->
                    implementations.add(
                        ImplementationInfo(
                            funInterface = funInterface,
                            implementation = function,
                            implementationType = ImplementationType.FUNCTION_REFERENCE,
                            isInternal = function.hasModifier(KtTokens.INTERNAL_KEYWORD),
                            functionName = function.name
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // Gracefully handle exceptions
        }

        // Deduplicate by fun interface to avoid showing duplicates
        return implementations.distinctBy { it.funInterface }
    }

    /**
     * Analyze a reference to determine if it's a fun interface implementation
     */
    private fun analyzeReference(
        element: PsiElement,
        funInterface: KtClass,
        implementations: MutableList<ImplementationInfo>
    ) {
        val parent = element.parent ?: return

        when {
            // Pattern: MyFunInterface { lambda } or MyFunInterface(::function)
            parent is KtCallExpression -> {
                analyzeLambdaOrFunctionReference(parent, funInterface, implementations)
            }
            // Pattern: val listener: MyFunInterface = { }
            parent is KtTypeReference -> {
                analyzeTypeReference(parent, funInterface, implementations)
            }
        }
    }

    /**
     * Analyze lambda or function reference implementations
     */
    private fun analyzeLambdaOrFunctionReference(
        callExpr: KtCallExpression,
        funInterface: KtClass,
        implementations: MutableList<ImplementationInfo>
    ) {
        // Check lambda arguments: MyFunInterface { lambda }
        callExpr.lambdaArguments.forEach { lambdaArg ->
            lambdaArg.getLambdaExpression()?.let { lambda ->
                implementations.add(
                    ImplementationInfo(
                        funInterface = funInterface,
                        implementation = lambda,
                        implementationType = ImplementationType.LAMBDA,
                        isInternal = false,
                        functionName = null
                    )
                )
            }
        }

        // Check value arguments for function references: MyFunInterface(::function)
        callExpr.valueArguments.forEach { arg ->
            when (val argExpr = arg.getArgumentExpression()) {
                is KtCallableReferenceExpression -> {
                    val resolved = argExpr.callableReference.reference?.resolve()
                    if (resolved is KtNamedFunction) {
                        implementations.add(
                            ImplementationInfo(
                                funInterface = funInterface,
                                implementation = resolved,
                                implementationType = ImplementationType.FUNCTION_REFERENCE,
                                isInternal = resolved.hasModifier(KtTokens.INTERNAL_KEYWORD),
                                functionName = resolved.name
                            )
                        )
                    }
                }
                is KtLambdaExpression -> {
                    implementations.add(
                        ImplementationInfo(
                            funInterface = funInterface,
                            implementation = argExpr,
                            implementationType = ImplementationType.LAMBDA,
                            isInternal = false,
                            functionName = null
                        )
                    )
                }
            }
        }
    }

    /**
     * Analyze type reference for SAM conversion
     */
    private fun analyzeTypeReference(
        typeRef: KtTypeReference,
        funInterface: KtClass,
        implementations: MutableList<ImplementationInfo>
    ) {
        val property = typeRef.parent?.parent as? KtProperty ?: return

        property.initializer?.let { initializer ->
            when (initializer) {
                is KtLambdaExpression -> {
                    implementations.add(
                        ImplementationInfo(
                            funInterface = funInterface,
                            implementation = initializer,
                            implementationType = ImplementationType.SAM_CONVERSION,
                            isInternal = property.hasModifier(KtTokens.INTERNAL_KEYWORD),
                            functionName = null
                        )
                    )
                }
                is KtCallableReferenceExpression -> {
                    val resolved = initializer.callableReference.reference?.resolve()
                    if (resolved is KtNamedFunction) {
                        implementations.add(
                            ImplementationInfo(
                                funInterface = funInterface,
                                implementation = resolved,
                                implementationType = ImplementationType.SAM_CONVERSION,
                                isInternal = resolved.hasModifier(KtTokens.INTERNAL_KEYWORD),
                                functionName = resolved.name
                            )
                        )
                    } else {
                        // Not a named function, ignore
                    }
                }
                else -> {
                    // Other expression types are not handled
                }
            }
        }
    }

    /**
     * Find the fun interface from a call expression
     */
    private fun findFunInterfaceFromCallExpression(callExpr: KtCallExpression): KtClass? {
        val callee = callExpr.calleeExpression as? KtNameReferenceExpression ?: return null
        val resolved = callee.reference?.resolve()

        return when (resolved) {
            is KtClass -> {
                if (FunInterfaceDetector.isFunInterface(resolved)) resolved else null
            }
            is KtPrimaryConstructor -> {
                val containingClass = resolved.getContainingClassOrObject() as? KtClass
                if (containingClass != null && FunInterfaceDetector.isFunInterface(containingClass)) {
                    containingClass
                } else {
                    null
                }
            }
            else -> null
        }
    }
}
