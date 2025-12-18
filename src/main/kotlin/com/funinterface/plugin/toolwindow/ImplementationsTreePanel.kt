package com.funinterface.plugin.toolwindow

import com.funinterface.plugin.analysis.ImplementationFinder
import com.intellij.openapi.project.Project
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.treeStructure.Tree
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtElement
import java.awt.BorderLayout
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

/**
 * Panel displaying a tree of fun interfaces and their implementations
 */
class ImplementationsTreePanel(private val project: Project) : JPanel(BorderLayout()) {

    private val rootNode = DefaultMutableTreeNode("Fun Interfaces")
    private val treeModel = DefaultTreeModel(rootNode)
    private val tree = Tree(treeModel)

    init {
        val scrollPane = JBScrollPane(tree)
        add(scrollPane, BorderLayout.CENTER)

        // Add refresh button
        val refreshButton = JButton("Refresh")
        refreshButton.addActionListener { refresh() }
        add(refreshButton, BorderLayout.SOUTH)

        // Add tree selection listener for navigation
        tree.addTreeSelectionListener { e ->
            val node = tree.lastSelectedPathComponent as? DefaultMutableTreeNode
            val userObject = node?.userObject

            if (userObject is NavigableNode) {
                userObject.navigate()
            }
        }

        // Initial refresh
        refresh()
    }

    /**
     * Refresh the tree with current implementations
     */
    private fun refresh() {
        rootNode.removeAllChildren()

        try {
            val funInterfaces = ImplementationFinder.findAllFunInterfaces(project)

            funInterfaces.forEach { funInterface ->
                val interfaceNode = DefaultMutableTreeNode(
                    NavigableNode(funInterface.name ?: "Unknown", funInterface)
                )

                val implementations = ImplementationFinder.findImplementationsOf(funInterface)
                implementations.forEach { impl ->
                    val implDescription = buildString {
                        append(impl.implementationType.name.lowercase().replace("_", " "))
                        if (impl.isInternal) append(" [internal]")
                        impl.functionName?.let { append(": $it") }
                    }

                    val implNode = DefaultMutableTreeNode(
                        NavigableNode(implDescription, impl.implementation)
                    )
                    interfaceNode.add(implNode)
                }

                if (implementations.isNotEmpty()) {
                    rootNode.add(interfaceNode)
                }
            }

            treeModel.reload()

            // Expand root node by default
            tree.expandRow(0)
        } catch (e: Exception) {
            // Gracefully handle errors
        }
    }

    /**
     * Node that can navigate to source
     */
    data class NavigableNode(
        val displayName: String,
        val element: KtElement
    ) {
        fun navigate() {
            (element as? com.intellij.pom.Navigatable)?.navigate(true)
        }

        override fun toString(): String = displayName
    }
}
