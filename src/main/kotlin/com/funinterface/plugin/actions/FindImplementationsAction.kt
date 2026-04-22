package com.funinterface.plugin.actions

import com.funinterface.plugin.analysis.ImplementationFinder
import com.funinterface.plugin.analysis.ImplementationFinder.ImplementationInfo
import com.funinterface.plugin.analysis.isFunInterface
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.pom.Navigatable
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType

/**
 * Caret-aware navigator between `fun interface` declarations and their implementations.
 *
 * Dispatch order: fun-interface at caret → its implementations; named function at caret → the fun
 * interfaces it satisfies via `::ref`; otherwise → every implementation in the project.
 *
 * Keybinding: `Ctrl+Alt+F` / `Cmd+Alt+F`.
 */
class FindImplementationsAction : AnAction() {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val psiFile = e.getData(CommonDataKeys.PSI_FILE) ?: return

        val caretElement = psiFile.findElementAt(editor.caretModel.offset)
        val funInterface = caretElement?.getParentOfType<KtClass>(strict = false)?.takeIf(::isFunInterface)
        val function = caretElement?.getParentOfType<KtNamedFunction>(strict = false)

        when {
            funInterface != null -> showImplementationsOf(project, editor, funInterface)
            function != null     -> showFunInterfacesFor(project, editor, function)
            else                 -> showAllImplementations(project, editor)
        }
    }

    private fun showImplementationsOf(project: Project, editor: Editor, funInterface: KtClass) {
        val impls = ImplementationFinder.findImplementationsOf(funInterface)
        if (impls.isEmpty()) {
            Messages.showInfoMessage(
                project,
                "No implementations found for ${funInterface.name}",
                FINDER_TITLE
            )
            return
        }
        showPopup(editor, "Implementations of ${funInterface.name}", impls) { it.implementation }
    }

    private fun showFunInterfacesFor(project: Project, editor: Editor, function: KtNamedFunction) {
        val usages = ImplementationFinder.findFunInterfacesImplementedBy(function)
        if (usages.isEmpty()) {
            Messages.showInfoMessage(
                project,
                "${function.name} is not used as a fun interface implementation",
                FINDER_TITLE
            )
            return
        }
        showPopup(editor, "${function.name} implements", usages) { it.funInterface }
    }

    private fun showAllImplementations(project: Project, editor: Editor) {
        val impls = ImplementationFinder.findAllImplementations(project)
        if (impls.isEmpty()) {
            Messages.showInfoMessage(project, "No fun interface implementations found", FINDER_TITLE)
            return
        }
        showPopup(editor, "All Fun Interface Implementations", impls) { it.implementation }
    }

    /** Selection popup anchored to [editor]; [navTarget] extracts the navigation target per row. */
    private fun showPopup(
        editor: Editor,
        title: String,
        items: List<ImplementationInfo>,
        navTarget: (ImplementationInfo) -> Any
    ) {
        JBPopupFactory.getInstance()
            .createPopupChooserBuilder(items)
            .setRenderer { _, value, _, _, _ -> javax.swing.JLabel(formatRow(value)) }
            .setTitle(title)
            .setMovable(true)
            .setResizable(true)
            .setItemChosenCallback { chosen ->
                (navTarget(chosen) as? Navigatable)?.navigate(true)
            }
            .createPopup()
            .showInBestPositionFor(editor)
    }

    /** Row format: `MyInterface: lambda (handleClick) [internal]`. */
    private fun formatRow(impl: ImplementationInfo): String {
        val type = impl.implementationType.name.lowercase().replace('_', ' ')
        val name = impl.functionName?.let { " ($it)" }.orEmpty()
        val internal = if (impl.isInternal) " [internal]" else ""
        return "${impl.funInterface.name}: $type$name$internal"
    }

    private companion object {
        const val FINDER_TITLE = "Fun Interface Finder"
    }
}
