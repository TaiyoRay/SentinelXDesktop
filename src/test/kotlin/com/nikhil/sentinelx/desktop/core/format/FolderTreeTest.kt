package com.nikhil.sentinelx.desktop.core.format

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Folders inside folders, and notes that are only unique within theirs.
 *
 * The same tests run in all four apps (only the imports differ), because the paths, the
 * inherited locks and the numbering have to come out the same on every device.
 */
class FolderTreeTest {

    private var nextId = 1
    private fun folder(name: String, locked: Boolean = false) =
        FolderEntity(id = nextId++, name = name, isLocked = locked, timestamp = 1L)

    private fun note(title: String, folder: String? = null, archived: Boolean = false) =
        ProphecyEntity(
            id = nextId++, title = title, content = "body", folder = folder,
            isArchived = archived, timestamp = 1L
        )

    /** What the vault holds after a change is written, the way both apps write it. */
    private fun after(
        change: FolderTree.Change,
        folders: List<FolderEntity>,
        notes: List<ProphecyEntity>
    ): Pair<List<String>, List<Pair<String?, String>>> {
        val out = (change.dropped + change.records).map { it.id }.toSet()
        val written = change.notes.associateBy { it.id }
        return (folders.filterNot { it.id in out } + change.records).map { it.name }.sortedWith(FolderTree.ORDER) to
            notes.map { written[it.id] ?: it }.map { it.folder to it.title }
    }

    // ── Paths ────────────────────────────────────────────────────────────────

    @Test
    fun `a sub-folder is its path, and knows its parent and its own name`() {
        val path = FolderTree.child("Work", " Clients ")
        assertEquals("Work › Clients", path)
        assertEquals("Clients", FolderTree.leaf(path))
        assertEquals("Work", FolderTree.parent(path))
        assertEquals("Work › Clients › 2026", FolderTree.child(path, "2026"))
        assertNull(FolderTree.parent("Work"))
        assertEquals(3, FolderTree.depth("Work › Clients › 2026"))
    }

    @Test
    fun `an ordinary folder name is untouched, slashes and all`() {
        assertEquals("a/c bills - home", folderKey(" A/C bills - Home "))
        assertEquals(1, FolderTree.depth("A/C bills > home"))
        assertNull(folderKey("   "))
        assertNull(folderKey(null))
    }

    @Test
    fun `the inside mark cannot be typed into a name`() {
        assertEquals("Work › a b", FolderTree.child("Work", "a › b"))
        assertEquals("", FolderTree.child("Work", " › "))
        // However it is spaced, it is one folder.
        assertEquals(folderKey("Work › Clients"), folderKey("work›  clients "))
    }

    @Test
    fun `inside means beneath, not merely starting with the same letters`() {
        assertTrue(FolderTree.isInside("work › Clients", "Work"))
        assertTrue(FolderTree.isInside("Work › Clients › 2026", "Work"))
        assertFalse(FolderTree.isInside("Work", "Work"))
        assertFalse(FolderTree.isInside("Workshop › Tools", "Work"))
        assertFalse(FolderTree.isInside("Work", "Work › Clients"))
        assertFalse(FolderTree.isInside(null, "Work"))
    }

    // ── The tree ─────────────────────────────────────────────────────────────

    @Test
    fun `the tree lists each folder after its parent and counts what is inside`() {
        val folders = listOf(folder("Work 2"), folder("Work"), folder("Home"))
        val notes = listOf(
            note("a", "Work"), note("b", "Work › Clients"), note("c", "work › clients › 2026"), note("d")
        )
        val tree = FolderTree.build(folders, notes, emptySet())
        assertEquals(
            listOf("Home", "Work", "Work › Clients", "work › clients › 2026", "Work 2"), tree.map { it.name }
        )
        val work = tree.single { it.key == "work" }
        assertEquals(3, work.count)
        assertEquals(1, work.children)
        assertEquals("work", tree.single { it.leaf == "Clients" }.parentKey)
        assertEquals(0, tree.single { it.name == "Home" }.count)
    }

    @Test
    fun `a parent exists as long as something is inside it`() {
        val tree = FolderTree.build(emptyList(), listOf(note("a", "Work › Clients")), emptySet())
        assertEquals(listOf("Work", "Work › Clients"), tree.map { it.name })
        assertNull(tree.first().record)
        assertEquals(0, tree.first().entity().id)
    }

    @Test
    fun `two folders can each have a sub-folder of the same name`() {
        val folders = listOf(folder("Work › Bills"), folder("Home › Bills"))
        val tree = FolderTree.build(folders, listOf(note("a", "Work › Bills")), emptySet())
        assertEquals(1, tree.single { it.name == "Work › Bills" }.count)
        assertEquals(0, tree.single { it.name == "Home › Bills" }.count)
        assertEquals(2, tree.count { it.leaf == "Bills" })
    }

    // ── Locks ────────────────────────────────────────────────────────────────

    @Test
    fun `a lock covers everything inside the folder`() {
        val folders = listOf(folder("Work", locked = true), folder("Work › Clients"))
        val closed = FolderTree.closedKeys(folders)
        assertEquals("work", FolderTree.gate("Work", closed))
        assertEquals("work", FolderTree.gate("Work › Clients", closed))
        assertEquals("work", FolderTree.gate("Work › Clients › 2026", closed))
        assertNull(FolderTree.gate("Workshop", closed))
        assertNull(FolderTree.gate(null, closed))

        val tree = FolderTree.build(folders, emptyList(), emptySet())
        assertTrue(tree.single { it.name == "Work" }.let { it.sealed && !it.hidden })
        assertTrue(tree.single { it.leaf == "Clients" }.let { !it.sealed && it.hidden })
    }

    @Test
    fun `opening a folder leaves a lock further in still closed`() {
        val folders = listOf(folder("Work", locked = true), folder("Work › Pay", locked = true))
        assertEquals("work", FolderTree.gate("Work › Pay", FolderTree.closedKeys(folders)))
        val opened = FolderTree.closedKeys(folders, setOf("work"))
        assertNull(FolderTree.gate("Work", opened))
        assertEquals("work › pay", FolderTree.gate("Work › Pay", opened))
        // The inner one open is worth nothing while the outer one is closed.
        assertEquals("work", FolderTree.gate("Work › Pay", FolderTree.closedKeys(folders, setOf("work › pay"))))
    }

    // ── Rename and move ──────────────────────────────────────────────────────

    @Test
    fun `renaming a folder takes everything inside with it`() {
        val folders = listOf(folder("Work", locked = true), folder("Work › Clients"), folder("Workshop"))
        val notes = listOf(
            note("a", "work"), note("b", "Work › Clients"), note("c", "Work › Clients › 2026", archived = true),
            note("d", "Workshop"), note("e")
        )
        val change = FolderTree.rename(folders[0], "Office", folders, notes)
        val (names, filed) = after(change, folders, notes)
        assertEquals(listOf("Office", "Office › Clients", "Workshop"), names)
        assertEquals(
            listOf("Office", "Office › Clients", "Office › Clients › 2026", "Workshop", null), filed.map { it.first }
        )
        assertTrue(change.records.single { it.name == "Office" }.isLocked)
        // What was open stays open; what was not does not open.
        assertEquals(setOf("work", "office"), change.carry(setOf("work")))
    }

    @Test
    fun `a folder moves into another and back out through its path`() {
        val folders = listOf(folder("Clients"), folder("Work"), folder("Clients › Old"))
        val notes = listOf(note("a", "Clients"), note("b", "Clients › Old"))
        val into = FolderTree.rename(folders[0], "Work › Clients", folders, notes)
        assertEquals(
            listOf("Work", "Work › Clients", "Work › Clients › Old") to
                listOf("Work › Clients" to "a", "Work › Clients › Old" to "b"),
            after(into, folders, notes)
        )
    }

    @Test
    fun `a folder cannot go inside itself or onto another`() {
        val folders = listOf(folder("Work"), folder("Work › Clients"), folder("Home"))
        val notes = listOf(note("a", "Work"))
        assertEquals(FolderTree.Change(), FolderTree.rename(folders[0], "Work › Clients › Work", folders, notes))
        assertEquals(FolderTree.Change(), FolderTree.rename(folders[0], "home", folders, notes))
    }

    @Test
    fun `renaming a folder that had no record makes one`() {
        val notes = listOf(note("a", "Trips › Goa"))
        val change = FolderTree.rename(FolderEntity(name = "Trips"), "Travel", emptyList(), notes)
        assertEquals("Travel", change.records.single().name)
        assertEquals("Travel › Goa", change.notes.single().folder)
    }

    @Test
    fun `fixing only the capitals of a name works`() {
        val folders = listOf(folder("work"), folder("work › clients"))
        val change = FolderTree.rename(folders[0], "Work", folders, listOf(note("a", "work")))
        assertEquals(listOf("Work", "Work › clients"), change.records.map { it.name })
        assertEquals("Work", change.notes.single().folder)
    }

    // ── Dissolve ─────────────────────────────────────────────────────────────

    @Test
    fun `dissolving a folder moves what it held up one level and deletes nothing`() {
        val folders = listOf(folder("Work"), folder("Work › Clients"), folder("Work › Clients › 2026"))
        val notes = listOf(note("a", "Work › Clients"), note("b", "Work › Clients › 2026"), note("c", "Work"))
        val inner = FolderTree.dissolve(folders[1], folders, notes)
        assertEquals(
            listOf("Work", "Work › 2026") to listOf("Work" to "a", "Work › 2026" to "b", "Work" to "c"),
            after(inner, folders, notes)
        )
        val outer = FolderTree.dissolve(folders[0], folders, notes)
        assertEquals(
            listOf("Clients", "Clients › 2026") to listOf("Clients" to "a", "Clients › 2026" to "b", null to "c"),
            after(outer, folders, notes)
        )
    }

    @Test
    fun `a sub-folder coming out next to one of the same name is numbered, not mixed in`() {
        val folders = listOf(folder("Work"), folder("Work › Bills", locked = true), folder("Bills"))
        val notes = listOf(note("secret", "Work › Bills"), note("open", "Bills"))
        val change = FolderTree.dissolve(folders[0], folders, notes)
        val (names, filed) = after(change, folders, notes)
        assertEquals(listOf("Bills", "Bills (2)"), names)
        assertEquals(listOf("Bills (2)" to "secret", "Bills" to "open"), filed)
        assertTrue(change.records.single().isLocked)
    }

    @Test
    fun `a folder holding one of its own name dissolves cleanly`() {
        val folders = listOf(folder("Work"), folder("Work › Work"), folder("Work › Work › Work"))
        val change = FolderTree.dissolve(folders[0], folders, emptyList())
        assertEquals(listOf("Work", "Work › Work"), after(change, folders, emptyList()).first)
    }

    // ── Notes: the same title in different folders ───────────────────────────

    @Test
    fun `the same title is a different note in another folder`() {
        val notes = listOf(note("Bills", "Work"), note("Bills", "Work › Clients"), note("Bills"))
        assertEquals(3, notes.map { FolderTree.noteKey(it) }.toSet().size)
        assertNull(FolderTree.titleClash("Bills", "Home", null, notes))
        assertEquals(notes[0], FolderTree.titleClash(" bills ", "work", null, notes))
        assertEquals(notes[2], FolderTree.titleClash("Bills", "", null, notes))
        assertEquals("Bills (2)", FolderTree.freeTitle("Bills", "Work", notes))
        assertEquals("Bills (2)", FolderTree.freeTitle("Bills", null, notes))
    }

    @Test
    fun `an existing note can always be saved where it already is`() {
        val twins = listOf(note("Bills", "Work"), note("Bills", "Work"))
        assertNull(FolderTree.titleClash("Bills", "Work", twins[0], twins))
        val other = note("Rent", "Work")
        assertEquals(twins[0], FolderTree.titleClash("Bills", "Work", other, twins + other))
    }

    @Test
    fun `moving notes numbers a title that is taken and never writes over one`() {
        val folders = listOf(folder("Work"))
        val notes = listOf(
            note("Bills", "Work"), note("Bills (2)", "Work"), note("Bills", "Home"), note("bills"), note("Rent")
        )
        val moved = FolderTree.moveNotes(notes.map { it.id }, "work", folders, notes)
        // The two already in Work are left alone; the target takes the folder's own spelling.
        assertEquals(listOf("Bills (3)", "bills (4)", "Rent"), moved.map { it.title })
        assertTrue(moved.all { it.folder == "Work" })
        val out = FolderTree.moveNotes(listOf(notes[0].id), null, folders, notes)
        assertEquals("Bills (2)", out.single().title)
        assertNull(out.single().folder)
    }

    @Test
    fun `notes coming out of a dissolved folder do not land on their namesakes`() {
        val folders = listOf(folder("Work"), folder("Work › Clients"))
        val notes = listOf(note("Bills", "Work"), note("Bills", "Work › Clients"))
        val (_, filed) = after(FolderTree.dissolve(folders[1], folders, notes), folders, notes)
        assertEquals(listOf<Pair<String?, String>>("Work" to "Bills", "Work" to "Bills (2)"), filed)
    }

    @Test
    fun `a typed folder takes the spelling already in use, parents included`() {
        val folders = listOf(folder("Work"))
        val notes = listOf(note("a", "Work › Clients"))
        assertEquals("Work › Clients", FolderTree.snap("work › CLIENTS", folders, notes))
        assertEquals("Work › New", FolderTree.snap("WORK › New", folders, notes))
        assertEquals("Garden", FolderTree.snap(" Garden ", folders, notes))
        assertNull(FolderTree.snap("  ", folders, notes))
    }

    // ── Merge ────────────────────────────────────────────────────────────────

    @Test
    fun `a kept-both folder takes its sub-folders and their notes with it`() {
        // The incoming Work is sealed, and that seal is all that covers Clients. Landing
        // Clients in the open local Work would lay its notes bare.
        val vault = MasterBackup(noteFolders = listOf(FolderEntity(name = "Work", timestamp = 1)))
        val archive = MasterBackup(
            noteFolders = listOf(
                FolderEntity(name = "Work › Clients", timestamp = 1),
                FolderEntity(name = "Work", isLocked = true, timestamp = 1)
            ),
            prophecies = listOf(note("Fees", "Work › Clients"), note("Plan", "Work › Drafts"))
        )
        val merged = VaultMerge.merge(vault, archive, VaultMerge.DuplicatePolicy.KEEP_BOTH).vault
        assertEquals(
            listOf("Work", "Work (imported)", "Work (imported) › Clients"),
            merged.noteFolders.map { it.name }.sortedWith(FolderTree.ORDER)
        )
        assertEquals(
            listOf("Work (imported) › Clients", "Work (imported) › Drafts"), merged.prophecies.map { it.folder }
        )
        val closed = FolderTree.closedKeys(merged.noteFolders)
        assertTrue(merged.prophecies.all { FolderTree.gate(it.folder, closed) != null })
    }

    @Test
    fun `merging the same nested folders twice changes nothing`() {
        val vault = MasterBackup(
            noteFolders = listOf(folder("Work", locked = true), folder("Work › Clients"), folder("Home › Clients")),
            prophecies = listOf(note("Fees", "Work › Clients"), note("Fees", "Home › Clients"), note("Fees"))
        )
        val again = VaultMerge.merge(vault, vault, VaultMerge.DuplicatePolicy.KEEP_BOTH)
        assertEquals(6, again.plan.identical)
        assertEquals(0, again.plan.fresh + again.plan.conflicting)
        assertEquals(3, again.vault.prophecies.size)
        assertEquals(3, again.vault.noteFolders.size)
    }

    @Test
    fun `the same title in two folders merges as two notes, in one folder as one`() {
        val vault = MasterBackup(prophecies = listOf(note("Bills", "Work").copy(content = "mine")))
        val archive = MasterBackup(
            prophecies = listOf(
                note("Bills", "Home").copy(content = "theirs"), note("Bills", "work").copy(content = "newer")
            )
        )
        val plan = VaultMerge.preview(vault, archive)
        assertEquals(1, plan.fresh)
        assertEquals(1, plan.conflicting)
        val merged = VaultMerge.merge(vault, archive, VaultMerge.DuplicatePolicy.OVERWRITE).vault
        assertEquals(
            setOf("Home" to "theirs", "work" to "newer"), merged.prophecies.map { it.folder to it.content }.toSet()
        )
    }
}
