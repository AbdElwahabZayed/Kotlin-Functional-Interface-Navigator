package com.funinterface.plugin.actions

import com.funinterface.plugin.analysis.FunInterfaceDetector
import com.funinterface.plugin.analysis.ImplementationFinder
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.psi.PsiElement
import com.intellij.ui.components.JBList
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType
import javax.swing.DefaultListModel

/**
 * Action to find all fun interface implementations
 * Triggered by Ctrl+Alt+F keyboard shortcut
 */
class FindImplementationsAction : AnAction() {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val psiFile = e.getData(CommonDataKeys.PSI_FILE) ?: return

        val offset = editor.caretModel.offset
        val element = psiFile.findElementAt(offset)

        // Check if we're on a fun interface
        val funInterface = element?.getParentOfType<KtClass>(false)?.takeIf {
            FunInterfaceDetector.isFunInterface(it)
        }

        // Check if we're on a function
        val function = element?.getParentOfType<KtNamedFunction>(false)

        when {
            funInterface != null -> {
                showImplementationsOfFunInterface(project, funInterface, e)
            }
            function != null -> {
                showFunInterfaceUsagesOfFunction(project, function, e)
            }
            else -> {
                showAllFunInterfaceImplementations(project, e)
            }
        }
    }

    /**
     * Show implementations of a specific fun interface
     */
    private fun showImplementationsOfFunInterface(
        project: Project,
        funInterface: KtClass,
        e: AnActionEvent
    ) {
        val implementations = ImplementationFinder.findImplementationsOf(funInterface)

        if (implementations.isEmpty()) {
            Messages.showInfoMessage(
                project,
                "No implementations found for ${funInterface.name}",
                "Fun Interface Finder"
            )
            return
        }

        showImplementationsList(
            implementations,
            "Implementations of ${funInterface.name}",
            e
        )
    }

    /**
     * Show fun interfaces that a function implements
     */
    private fun showFunInterfaceUsagesOfFunction(
        project: Project,
        function: KtNamedFunction,
        e: AnActionEvent
    ) {
        val usages = ImplementationFinder.isFunctionUsedAsFunInterfaceImpl(function)

        if (usages.isEmpty()) {
            Messages.showInfoMessage(
                project,
                "${function.name} is not used as a fun interface implementation",
                "Fun Interface Finder"
            )
            return
        }

        showImplementationsList(
            usages,
            "${function.name} implements",
            e
        )
    }

    /**
     * Show all fun interface implementations in the project
     */
    private fun showAllFunInterfaceImplementations(
        project: Project,
        e: AnActionEvent
    ) {
        val implementations = ImplementationFinder.findAllImplementations(project)

        if (implementations.isEmpty()) {
            Messages.showInfoMessage(
                project,
                "No fun interface implementations found",
                "Fun Interface Finder"
            )
            return
        }

        showImplementationsList(
            implementations,
            "All Fun Interface Implementations",
            e
        )
    }

    /**
     * Show a list of implementations in a popup
     */
    private fun showImplementationsList(
        implementations: List<ImplementationFinder.ImplementationInfo>,
        title: String,
        e: AnActionEvent
    ) {
        val listModel = DefaultListModel<String>()
        implementations.forEach { impl ->
            val typeName = impl.implementationType.name.lowercase().replace("_", " ")
            val internalTag = if (impl.isInternal) " [internal]" else ""
            val funcName = impl.functionName?.let { " ($it)" } ?: ""
            listModel.addElement("${impl.funInterface.name}: $typeName$funcName$internalTag")
        }

        val list = JBList(listModel)
        list.addListSelectionListener {
            if (!it.valueIsAdjusting) {
                val index = list.selectedIndex
                if (index >= 0 && index < implementations.size) {
                    val impl = implementations[index]
                    (impl.implementation as? com.intellij.pom.Navigatable)?.navigate(true)
                }
            }
        }

        val editor = e.getData(CommonDataKeys.EDITOR)
        if (editor != null) {
            JBPopupFactory.getInstance()
                .createListPopupBuilder(list)
                .setTitle(title)
                .setMovable(true)
                .setResizable(true)
                .createPopup()
                .showInBestPositionFor(editor)
        }
    }

    override fun update(e: AnActionEvent) {
        val project = e.project
        e.presentation.isEnabledAndVisible = project != null
    }
}
