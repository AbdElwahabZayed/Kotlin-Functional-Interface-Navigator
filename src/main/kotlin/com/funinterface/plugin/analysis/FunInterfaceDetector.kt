package com.funinterface.plugin.analysis

import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClass

/**
 * `true` if [ktClass] is a Kotlin `fun interface`.
 *
 * The `fun` modifier alone is definitive — the compiler enforces the single-abstract-method rule,
 * so there is no need to re-count members here.
 */
internal fun isFunInterface(ktClass: KtClass): Boolean =
    ktClass.isInterface() && ktClass.hasModifier(KtTokens.FUN_KEYWORD)
