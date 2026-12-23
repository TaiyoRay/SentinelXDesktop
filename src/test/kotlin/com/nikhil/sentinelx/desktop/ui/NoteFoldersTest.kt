package com.nikhil.sentinelx.desktop.ui

import com.nikhil.sentinelx.desktop.core.format.*
import com.nikhil.sentinelx.desktop.core.store.VaultStore
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sub-folders through the real vault: what a click in the notes pane actually saves. */
class NoteFoldersTest {

    private fun withVault(vault: MasterBackup, block: (AppState) -> Unit) {
        val dir = Files.createTempDirectory("note-folders").toFile()
        try {
            val state = AppState(VaultStore(dir))
            check(state.create("folder-pass".toCharArray(), vault)) { "vault create failed" }
            block(state)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun note(id: Int, title: String, folder: String? = null, content: String = title) =
        ProphecyEntity(id = id, title = title, content = content, folder = folder, timestamp = id.toLong())

    private val vault = MasterBackup(
        noteFolders = listOf(
            FolderEntity(id = 1, name = "Work", isLocked = true, timestamp = 1),
            FolderEntity(id = 2, name = "Work › Clients", timestamp = 1),
            FolderEntity(id = 3, name = "Home", timestamp = 1)
        ),
        prophecies = listOf(
            note(1, "Bills", "Work", "office rent"), note(2, "Bills", "Work › Clients", "invoices"),
            note(3, "Bills", "Home", "electricity"), note(4, "Loose")
        )
    )

    private fun AppState.where() = backup.prophecies.sortedBy { it.id }.map { it.folder to it.title }

    @Test
    fun `a sub-folder is made, renamed with its parent, and stays open through it`() = withVault(vault) { state ->
        state.saveFolder(FolderEntity(name = FolderTree.child("Work › Clients", "2026")))
        state.markFolderUnlocked("Work")
        state.renameFolder(state.backup.noteFolders.first { it.name == "Work" }, "Office")

        assertEquals(
            listOf("Home", "Office", "Office › Clients", "Office › Clients › 2026"),
            state.backup.noteFolders.map { it.name }.sortedWith(FolderTree.ORDER)
        )
        assertEquals(listOf("Office", "Office › Clients", "Home", null), state.where().map { it.first })
        assertEquals(4, state.backup.noteFolders.map { it.id }.toSet().size)
        assertTrue(state.backup.noteFolders.first { it.name == "Office" }.isLocked)
        assertTrue("office" in state.unlockedFolders)
        // Timestamps are untouched: filing a note is not editing it.
        assertEquals(listOf(1L, 2L, 3L, 4L), state.backup.prophecies.map { it.timestamp }.sorted())
    }

    @Test
    fun `dissolving a folder brings its sub-folders and notes out, and loses none`() = withVault(vault) { state ->
        state.deleteFolder(state.backup.noteFolders.first { it.name == "Work" })
        assertEquals(listOf("Clients", "Home"), state.backup.noteFolders.map { it.name }.sorted())
        assertEquals(listOf(null to "Bills", "Clients" to "Bills", "Home" to "Bills", null to "Loose"), state.where())
    }

    @Test
    fun `the same title lives in several folders, and a move numbers it instead of overwriting`() = withVault(vault) { state ->
        state.upsertProphecy(note(0, "Bills", "work › CLIENTS › New", "a fourth"))
        assertEquals("Work › Clients › New", state.backup.prophecies.first { it.content == "a fourth" }.folder)
        assertEquals(4, state.backup.prophecies.count { it.title == "Bills" })

        state.moveNotesToFolder(listOf(2, 3), "Work")
        assertEquals(
            setOf("office rent" to "Bills", "invoices" to "Bills (2)", "electricity" to "Bills (3)"),
            state.backup.prophecies.filter { it.folder == "Work" }.map { it.content to it.title }.toSet()
        )
        state.moveNotesToFolder(listOf(1), null)
        assertNull(state.backup.prophecies.first { it.content == "office rent" }.folder)
    }

    @Test
    fun `a folder moves inside another and the sealed one hides it from the quick search`() = withVault(vault) { state ->
        state.renameFolder(state.backup.noteFolders.first { it.name == "Home" }, "Work › Home")
        assertEquals("Work › Home", state.backup.prophecies.first { it.content == "electricity" }.folder)
        val shut = com.nikhil.sentinelx.desktop.ui.components.buildIndex(
            state.backup, FolderTree.closedKeys(state.backup.noteFolders, state.unlockedFolders)
        ).map { it.title }
        assertEquals(listOf("Work", "Loose"), shut)
        state.markFolderUnlocked("Work")
        val open = com.nikhil.sentinelx.desktop.ui.components.buildIndex(
            state.backup, FolderTree.closedKeys(state.backup.noteFolders, state.unlockedFolders)
        )
        assertEquals(3 + 4, open.size)
    }
}
