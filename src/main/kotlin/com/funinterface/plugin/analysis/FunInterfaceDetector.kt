package com.funinterface.plugin.analysis

import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtNamedFunction

/**
 * Detects Kotlin fun interfaces in the codebase
 */
object FunInterfaceDetector {

    /**
     * Check if a KtClass is a fun interface
     * A fun interface is simply an interface with the 'fun' modifier.
     * The Kotlin compiler ensures it has exactly one SAM (Single Abstract Method).
     *
     * This handles both cases:
     * - Explicit SAM: fun interface X { fun method() }
     * - Inherited from functional type: fun interface X : () -> Boolean
     */
    fun isFunInterface(ktClass: KtClass): Boolean {
        return ktClass.isInterface() && ktClass.hasModifier(KtTokens.FUN_KEYWORD)
    }

    /**
     * Get the single abstract method from a fun interface
     * Returns null if the class is not a fun interface
     */
    fun getFunInterfaceMethod(ktClass: KtClass): KtNamedFunction? {
        if (!isFunInterface(ktClass)) return null
        return getAbstractMethods(ktClass).firstOrNull()
    }

    /**
     * Get all abstract methods from a class
     */
    private fun getAbstractMethods(ktClass: KtClass): List<KtNamedFunction> {
        return ktClass.declarations
            .filterIsInstance<KtNamedFunction>()
            .filter { it.hasModifier(KtTokens.ABSTRACT_KEYWORD) || !it.hasBody() }
    }

    /**
     * Validate that a class declaration has the fun modifier
     */
    fun hasFunModifier(ktClass: KtClass): Boolean {
        return ktClass.hasModifier(KtTokens.FUN_KEYWORD)
    }
}
