package com.funinterface.plugin.analysis

import com.intellij.openapi.application.runReadAction
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.progress.ProcessCanceledException
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.IndexNotReadyException
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiNamedElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.GlobalSearchScopesCore
import com.intellij.psi.search.searches.ReferencesSearch
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import org.jetbrains.kotlin.idea.KotlinFileType
import org.jetbrains.kotlin.idea.references.mainReference
import org.jetbrains.kotlin.idea.stubindex.KotlinFullClassNameIndex
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.streams.asStream

/**
 * Locates Kotlin `fun interface` declarations and their implementations.
 *
 * Performance notes:
 *  - Fun-interface discovery uses stub indices instead of walking every .kt file's PSI.
 *  - Per-declaration queries are cached via [CachedValuesManager] keyed on
 *    [PsiModificationTracker.MODIFICATION_COUNT], so repeated highlight passes are free.
 *  - A project-level "any fun interfaces exist?" flag short-circuits the hot path entirely
 *    when no fun interfaces are present.
 *  - All loops honour [ProgressManager.checkCanceled] so typing cancels stale work promptly.
 */
object ImplementationFinder {

    private val LOG = logger<ImplementationFinder>()

    /** Per-project cached search scope restricted to production Kotlin sources. */
    private val scopeCache = ConcurrentHashMap<Project, GlobalSearchScope>()

    /**
     * A single fun-interface ↔ implementation pairing discovered by the finder.
     *
     * @property funInterface the declaring `fun interface`.
     * @property implementation the PSI node realising it — a lambda, callable reference target,
     *   or a SAM-typed property/function declaration.
     * @property implementationType how [implementation] is bound to [funInterface].
     * @property isInternal whether the implementation site carries the `internal` modifier
     *   (used by callers to colour/annotate markers differently).
     * @property functionName display name for callable references; `null` for anonymous lambdas.
     */
    data class ImplementationInfo(
        val funInterface: KtClass,
        val implementation: KtElement,
        val implementationType: ImplementationType,
        val isInternal: Boolean,
        val functionName: String?
    )

    /**
     * The syntactic shape of a fun-interface implementation.
     *
     * - [LAMBDA]: lambda literal passed where a fun interface is expected.
     * - [FUNCTION_REFERENCE]: `::name` callable reference passed as a fun-interface argument.
     * - [SAM_CONVERSION]: property/function whose declared type is a fun interface, implicitly
     *   converted from a lambda or callable reference on the RHS.
     */
    enum class ImplementationType { LAMBDA, FUNCTION_REFERENCE, SAM_CONVERSION }

    // ---------------------------------------------------------------------------------------------
    // Public API
    // ---------------------------------------------------------------------------------------------

    /**
     * Returns every `fun interface` declared in the project's production Kotlin sources.
     *
     * Results are stub-index driven and cached until the next PSI modification, making this
     * safe to call on hot paths (e.g. line-marker passes).
     */
    fun findAllFunInterfaces(project: Project): List<KtClass> =
        CachedValuesManager.getManager(project).getCachedValue(project) {
            val value = safeRead(emptyList()) { computeAllFunInterfaces(project) }
            CachedValueProvider.Result.create(
                value,
                PsiModificationTracker.MODIFICATION_COUNT
            )
        }

    /**
     * Fast pre-check for line-marker providers: if this returns false, skip all reference
     * searches entirely.
     */
    fun projectHasAnyFunInterface(project: Project): Boolean =
        findAllFunInterfaces(project).isNotEmpty()

    /**
     * Finds every implementation of [funInterface] — lambdas, callable references, and SAM
     * conversions — across production Kotlin sources.
     *
     * Returns an empty list during dumb mode (indices unavailable). Cached on [funInterface]
     * until the next PSI modification.
     */
    fun findImplementationsOf(funInterface: KtClass): List<ImplementationInfo> {
        val project = funInterface.project
        return CachedValuesManager.getCachedValue(funInterface) {
            val value = safeRead(emptyList()) {
                if (DumbService.isDumb(project)) return@safeRead emptyList()
                computeImplementationsOf(funInterface)
            }
            CachedValueProvider.Result.create(
                value,
                PsiModificationTracker.MODIFICATION_COUNT
            )
        }
    }

    /**
     * Reverse lookup: returns the fun interfaces that [declaration] implements via callable
     * reference (`::declaration`) at a fun-interface-typed site.
     *
     * Backed by a single project-wide index ([implementationsByDeclaration]) computed once per PSI
     * modification, so this is an O(1) map lookup. This replaces the old per-declaration
     * project-wide `ReferencesSearch`, which made a per-file highlight pass cost
     * O(declarations × project size) — the root cause of the multi-second UI freezes.
     */
    fun findFunInterfacesImplementedBy(
        declaration: KtNamedDeclaration
    ): List<ImplementationInfo> {
        val project = declaration.project
        // Cheap short-circuit — avoids indexing work when project has zero fun interfaces.
        if (!projectHasAnyFunInterface(project)) return emptyList()
        return implementationsByDeclaration(project)[declaration].orEmpty()
    }

    /**
     * Project-wide reverse index: named declaration ➜ the fun interfaces it implements via a
     * callable reference (`::name`) or SAM conversion.
     *
     * Built from a single traversal of [findAllImplementations] (which itself does one cached
     * `ReferencesSearch` per fun interface) and cached on [PsiModificationTracker.MODIFICATION_COUNT].
     * Lambda implementations have no named declaration to key on and are naturally excluded.
     */
    private fun implementationsByDeclaration(
        project: Project
    ): Map<KtNamedDeclaration, List<ImplementationInfo>> =
        CachedValuesManager.getManager(project).getCachedValue(project) {
            val value = safeRead(emptyMap<KtNamedDeclaration, List<ImplementationInfo>>()) {
                if (DumbService.isDumb(project)) {
                    return@safeRead emptyMap<KtNamedDeclaration, List<ImplementationInfo>>()
                }
                findAllImplementations(project)
                    .asSequence()
                    .mapNotNull { info ->
                        (info.implementation as? KtNamedDeclaration)?.let { it to info }
                    }
                    .groupBy({ it.first }, { it.second })
            }
            CachedValueProvider.Result.create(
                value,
                PsiModificationTracker.MODIFICATION_COUNT
            )
        }

    /**
     * Convenience: cross-join of [findAllFunInterfaces] and [findImplementationsOf].
     * Intended for batch tooling (reports, actions) rather than per-file highlighting.
     */
    fun findAllImplementations(project: Project): List<ImplementationInfo> =
        findAllFunInterfaces(project).flatMap { fi ->
            ProgressManager.checkCanceled()
            findImplementationsOf(fi)
        }

    // ---------------------------------------------------------------------------------------------
    // Computation (called from read action; assume PSI is valid)
    // ---------------------------------------------------------------------------------------------

    /**
     * Scans the Kotlin FQN stub index and filters to classes carrying both `fun` and `interface`
     * modifiers. Avoids PSI loading for non-matching classes entirely.
     */
    private fun computeAllFunInterfaces(project: Project): List<KtClass> {
        val scope = productionKotlinScope(project)
        val result = ArrayList<KtClass>()
        val stubIndex = StubIndex.getInstance()
        val key = KotlinFullClassNameIndex.indexKey

        stubIndex.processAllKeys(key, project) { fqName ->
            ProgressManager.checkCanceled()
            stubIndex.processElements(
                key, fqName, project, scope, KtClassOrObject::class.java
            ) { candidate ->
                if (candidate is KtClass
                    && candidate.hasModifier(KtTokens.FUN_KEYWORD)
                    && candidate.isInterface()
                    && isFunInterface(candidate)
                ) {
                    result.add(candidate)
                }
                true
            }
            true
        }
        return result
    }

    /**
     * Walks every reference to [funInterface] and classifies surrounding PSI into concrete
     * implementation sites. Deduplicates by implementation element to avoid double-marking
     * when a single lambda is referenced through multiple resolve paths.
     */
    private fun computeImplementationsOf(funInterface: KtClass): List<ImplementationInfo> {
        val scope = productionKotlinScope(funInterface.project)
        // Deduplicate during accumulation instead of afterwards.
        val seen = LinkedHashMap<KtElement, ImplementationInfo>()
        ReferencesSearch.search(funInterface, scope).asSequence().asStream().forEach { reference ->
            ProgressManager.checkCanceled()
            analyzeReference(reference.element, funInterface) { info ->
                seen.putIfAbsent(info.implementation, info)
            }
        }
        return seen.values.toList()
    }

    // ---------------------------------------------------------------------------------------------
    // Analysis helpers (unchanged semantics, minor performance tweaks)
    // ---------------------------------------------------------------------------------------------

    /**
     * Dispatches a single reference hit of [funInterface] based on its immediate parent:
     * constructor-style calls contribute lambda/callable-ref args; type references contribute
     * SAM conversions.
     */
    private inline fun analyzeReference(
        element: PsiElement,
        funInterface: KtClass,
        sink: (ImplementationInfo) -> Unit
    ) {
        when (val parent = element.parent) {
            is KtCallExpression -> analyzeCallExpression(parent, funInterface, sink)
            is KtTypeReference -> analyzeTypeReference(parent, funInterface, sink)
            else -> Unit
        }
    }

    /**
     * Emits implementations passed directly to a `FunInterface(...)` call: trailing lambdas,
     * lambda arguments, and callable references. Non-callable value arguments are ignored.
     */
    private inline fun analyzeCallExpression(
        callExpr: KtCallExpression,
        funInterface: KtClass,
        sink: (ImplementationInfo) -> Unit
    ) {
        callExpr.lambdaArguments.forEach { lambdaArg ->
            lambdaArg.getLambdaExpression()?.let { lambda ->
                sink(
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
        callExpr.valueArguments.forEach { arg ->
            when (val argExpr = arg.getArgumentExpression()) {
                is KtLambdaExpression ->
                    sink(
                        ImplementationInfo(
                            funInterface = funInterface,
                            implementation = argExpr,
                            implementationType = ImplementationType.LAMBDA,
                            isInternal = false,
                            functionName = null
                        )
                    )

                is KtCallableReferenceExpression ->
                    resolveCallableRef(argExpr)?.let { resolved ->
                        sink(
                            ImplementationInfo(
                                funInterface = funInterface,
                                implementation = resolved,
                                implementationType = ImplementationType.FUNCTION_REFERENCE,
                                isInternal = resolved.hasInternalModifier(),
                                functionName = (resolved as? PsiNamedElement)?.name
                            )
                        )
                    }

                else -> Unit
            }
        }
    }

    /**
     * Emits SAM conversions: a property/function declared with a fun-interface type whose
     * RHS is a lambda or callable reference. Propagates the declaration's `internal` modifier
     * onto the resulting [ImplementationInfo].
     */
    private inline fun analyzeTypeReference(
        typeRef: KtTypeReference,
        funInterface: KtClass,
        sink: (ImplementationInfo) -> Unit
    ) {
        val owner = typeRef.parent ?: return
        val body: KtExpression? = when (owner) {
            is KtProperty -> owner.initializer
            is KtNamedFunction -> owner.bodyExpression
            else -> null
        }
        val rhs = body ?: return
        val isInternal = (owner as? KtModifierListOwner)?.hasModifier(KtTokens.INTERNAL_KEYWORD) == true
        when (rhs) {
            is KtLambdaExpression ->
                sink(
                    ImplementationInfo(
                        funInterface = funInterface,
                        implementation = rhs,
                        implementationType = ImplementationType.SAM_CONVERSION,
                        isInternal = isInternal,
                        functionName = null
                    )
                )

            is KtCallableReferenceExpression ->
                resolveCallableRef(rhs)?.let { resolved ->
                    sink(
                        ImplementationInfo(
                            funInterface = funInterface,
                            implementation = resolved,
                            implementationType = ImplementationType.SAM_CONVERSION,
                            isInternal = resolved.hasInternalModifier() || isInternal,
                            functionName = (resolved as? PsiNamedElement)?.name
                        )
                    )
                }

            else -> Unit
        }
    }

    /** Resolves `::name` to the underlying function, property, or parameter declaration. */
    private fun resolveCallableRef(ref: KtCallableReferenceExpression): KtElement? =
        when (val resolved = ref.callableReference.mainReference.resolve()) {
            is KtNamedFunction -> resolved
            is KtProperty -> resolved
            is KtParameter -> resolved
            else -> null
        }

    /**
     * Extracts the `fun interface` being constructed by [callExpr], handling both the class
     * itself and its primary constructor as resolve targets.
     */
    private fun findFunInterfaceFromCallExpression(callExpr: KtCallExpression): KtClass? {
        val callee = callExpr.calleeExpression as? KtNameReferenceExpression ?: return null
        return when (val resolved = callee.mainReference.resolve()) {
            is KtClass -> resolved.takeIf(::isFunInterface)
            is KtPrimaryConstructor ->
                (resolved.getContainingClassOrObject() as? KtClass)?.takeIf(::isFunInterface)

            else -> null
        }
    }

    private fun KtElement.hasInternalModifier(): Boolean =
        (this as? KtModifierListOwner)?.hasModifier(KtTokens.INTERNAL_KEYWORD) == true

    // ---------------------------------------------------------------------------------------------
    // Infrastructure
    // ---------------------------------------------------------------------------------------------

    /**
     * Returns (and memoises) a scope covering production Kotlin sources only — test code and
     * non-Kotlin files are excluded so markers never point into them.
     */
    private fun productionKotlinScope(project: Project): GlobalSearchScope =
        scopeCache.getOrPut(project) {
            GlobalSearchScope.getScopeRestrictedByFileTypes(
                GlobalSearchScopesCore.projectProductionScope(project),
                KotlinFileType.INSTANCE
            )
        }

    /**
     * Runs [block] inside a read action, swallowing transient failures expected from the
     * platform: [IndexNotReadyException] during indexing, generic exceptions get logged.
     * [ProcessCanceledException] is always rethrown so cancellation stays honest.
     */
    private fun <T> safeRead(fallback: T, block: () -> T): T = try {
        runReadAction(block)
    } catch (e: ProcessCanceledException) {
        throw e
    } catch (e: IndexNotReadyException) {
        fallback
    } catch (e: Exception) {
        LOG.warn("Fun-interface analysis failed", e)
        fallback
    }
}