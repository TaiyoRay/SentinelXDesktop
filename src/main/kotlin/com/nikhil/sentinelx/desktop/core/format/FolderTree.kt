package com.nikhil.sentinelx.desktop.core.format

/**
 * Folders inside folders — "Work › Clients".
 *
 * Identical in all four apps apart from the package line. Change them together.
 *
 * **A sub-folder is its full path, stored in the folder's name.** A note joins its folder
 * by name (see [FolderEntity]), so carrying the path in that name gives nesting without a
 * new column, a migration, an archive version or a sync field, and two parents can each
 * hold a "Bills". A build that predates this shows one flat folder called "Work › Clients"
 * and loses nothing.
 *
 * What follows from it:
 *  - Renaming or moving a folder renames everything beneath it, records and notes, in one
 *    step. [rename] and [dissolve] work that out; nothing else may edit a folder's name.
 *  - **A lock covers everything beneath it.** Always ask [gate], never compare a note's own
 *    folder with the locked set: that check misses every sub-folder.
 *  - A folder may exist only because something beneath it does. [allNames] adds those.
 *  - **A note is its title in its folder** ([noteKey]). "Bills" in Work and "Bills" in Home
 *    are two notes, and the merge, the editors and every move go by that pair.
 */
object FolderTree {

    /** Not on any keyboard, and stripped from typed names, so it can only mean "inside". */
    private const val MARK = '›'
    const val SEPARATOR = " $MARK "

    // ── Paths ────────────────────────────────────────────────────────────────

    fun segments(name: String?): List<String> =
        name.orEmpty().split(MARK).map { it.trim() }.filter { it.isNotEmpty() }

    /** The one spelling a path is stored under; null for blank. */
    fun canonical(name: String?): String? =
        segments(name).joinToString(SEPARATOR).takeIf { it.isNotEmpty() }

    /** What the folder is called, without where it is. */
    fun leaf(name: String): String = segments(name).lastOrNull() ?: name.trim()

    /** The folder this one sits in, or null at the top. Works on names and on keys. */
    fun parent(name: String?): String? =
        segments(name).dropLast(1).joinToString(SEPARATOR).takeIf { it.isNotEmpty() }

    fun depth(name: String?): Int = segments(name).size

    /** [typed] as a folder inside [parent] (null = the top). A typed mark is dropped. */
    fun child(parent: String?, typed: String): String {
        val leaf = segments(typed).joinToString(" ")
        val home = canonical(parent)
        return if (home == null || leaf.isEmpty()) leaf else home + SEPARATOR + leaf
    }

    /** Strictly beneath [folder], at any depth. A folder is not inside itself. */
    fun isInside(name: String?, folder: String?): Boolean {
        val outer = segments(folder?.lowercase())
        val inner = segments(name?.lowercase())
        return outer.isNotEmpty() && inner.size > outer.size && inner.subList(0, outer.size) == outer
    }

    /** Keys from the top folder down to [name] itself. */
    private fun pathKeys(name: String?): List<String> {
        val parts = segments(name?.lowercase())
        return parts.indices.map { parts.subList(0, it + 1).joinToString(SEPARATOR) }
    }

    /** Sorts every folder directly after its parent — "Work 2" must not split "Work" from its own. */
    val ORDER: Comparator<String> = Comparator { a, b ->
        val x = segments(a.lowercase())
        val y = segments(b.lowercase())
        for (i in 0 until minOf(x.size, y.size)) {
            val c = x[i].compareTo(y[i])
            if (c != 0) return@Comparator c
        }
        x.size - y.size
    }

    /**
     * [name] with its deepest known folder swapped for where that folder is now. [landed]
     * maps a folder's key to its present name; a path it does not know comes back unchanged.
     */
    fun follow(name: String, landed: Map<String, String>): String {
        val parts = segments(name)
        for (n in parts.size downTo 1) {
            val now = landed[parts.subList(0, n).joinToString(SEPARATOR).lowercase()] ?: continue
            return (segments(now) + parts.drop(n)).joinToString(SEPARATOR)
        }
        return name
    }

    /** A typed or picked folder, on the spelling already in use: "work" must not fork "Work". */
    fun snap(typed: String?, records: List<FolderEntity>, notes: List<ProphecyEntity>): String? {
        val name = canonical(typed) ?: return null
        val spelled = HashMap<String, String>()
        allNames(records, notes).forEach { spelled[it.lowercase()] = it }
        return follow(name, spelled)
    }

    // ── Locks ────────────────────────────────────────────────────────────────

    /** Keys of the folders whose own lock is still closed. */
    fun closedKeys(records: List<FolderEntity>, unlocked: Set<String> = emptySet()): Set<String> =
        records.filter { it.isLocked }.mapNotNull { folderKey(it.name) }.filterNot { it in unlocked }.toSet()

    /**
     * The key of the outermost closed folder on the way down to [name], or null if nothing
     * bars it. The outermost, because that is the one to open first — and because the name
     * of a folder inside a sealed one is itself something the seal hides.
     */
    fun gate(name: String?, closed: Set<String>): String? =
        if (closed.isEmpty()) null else pathKeys(name).firstOrNull { it in closed }

    // ── Notes in folders ─────────────────────────────────────────────────────

    /** What makes two notes the same note: the title and the folder it is in. */
    fun noteKey(title: String, folder: String?): String =
        (folderKey(folder) ?: "") + "\u0000" + title.trim().lowercase()

    fun noteKey(note: ProphecyEntity): String = noteKey(note.title, note.folder)

    /**
     * The other note that already has this title in this folder, if any. [editing] is the
     * note being saved; leaving its title and folder as they were is never a clash.
     */
    fun titleClash(
        title: String,
        folder: String?,
        editing: ProphecyEntity?,
        notes: List<ProphecyEntity>
    ): ProphecyEntity? {
        val key = noteKey(title, folder)
        if (title.isBlank() || (editing != null && noteKey(editing) == key)) return null
        return notes.firstOrNull { it.id != editing?.id && noteKey(it) == key }
    }

    /** "Bills" → "Bills (2)", the first one free in [folder]. */
    fun freeTitle(title: String, folder: String?, notes: List<ProphecyEntity>): String {
        val taken = notes.mapTo(HashSet()) { noteKey(it) }
        return numbered(title.trim()) { noteKey(it, folder) !in taken }
    }

    /**
     * The notes to write when [ids] move to [folder] (null = no folder). One already there
     * is left alone; one whose title is taken there is numbered, never written over.
     */
    fun moveNotes(
        ids: Collection<Int>,
        folder: String?,
        records: List<FolderEntity>,
        notes: List<ProphecyEntity>
    ): List<ProphecyEntity> {
        val target = snap(folder, records, notes)
        val wanted = ids.toSet()
        return settle(
            notes.filter { it.id in wanted && folderKey(it.folder) != folderKey(target) }
                .map { it.copy(folder = target) },
            notes
        )
    }

    /** [arriving] already carry their new folder; number the ones whose title is taken there. */
    private fun settle(arriving: List<ProphecyEntity>, notes: List<ProphecyEntity>): List<ProphecyEntity> {
        val moving = arriving.mapTo(HashSet()) { it.id }
        val taken = notes.filterNot { it.id in moving }.mapTo(HashSet()) { noteKey(it) }
        return arriving.map { note ->
            if (taken.add(noteKey(note))) note
            else note.copy(title = numbered(note.title.trim()) { taken.add(noteKey(it, note.folder)) })
        }
    }

    private fun numbered(name: String, free: (String) -> Boolean): String =
        generateSequence(2) { it + 1 }.map { "$name ($it)" }.first(free)

    // ── The tree a screen draws ──────────────────────────────────────────────

    /** Every folder that exists: records, folders named only by notes, and all their parents. */
    fun allNames(records: List<FolderEntity>, notes: List<ProphecyEntity>): List<String> {
        val seen = LinkedHashMap<String, String>()
        fun add(name: String?) {
            canonical(name)?.let { seen.putIfAbsent(it.lowercase(), it) }
        }
        records.forEach { add(it.name) }
        notes.forEach { add(it.folder) }
        seen.values.toList().forEach { name ->
            var up = parent(name)
            while (up != null) {
                add(up)
                up = parent(up)
            }
        }
        return seen.values.sortedWith(ORDER)
    }

    /** All folders, each directly after its parent. [notes] are the ones that count (not archived). */
    fun build(
        records: List<FolderEntity>,
        notes: List<ProphecyEntity>,
        unlocked: Set<String>
    ): List<FolderNode> {
        val closed = closedKeys(records, unlocked)
        val byKey = HashMap<String, FolderEntity>()
        records.forEach { rec -> folderKey(rec.name)?.let { byKey.putIfAbsent(it, rec) } }

        val within = HashMap<String, Int>()
        notes.forEach { note -> pathKeys(note.folder).forEach { within[it] = (within[it] ?: 0) + 1 } }

        val names = allNames(records, notes)
        val children = names.mapNotNull { folderKey(parent(it)) }.groupingBy { it }.eachCount()

        return names.map { name ->
            val key = name.lowercase()
            val record = byKey[key]
            FolderNode(
                record = record,
                name = name,
                key = key,
                count = within[key] ?: 0,
                children = children[key] ?: 0,
                locked = record?.isLocked == true,
                sealed = key in closed,
                hidden = gate(parent(name), closed) != null,
                glyph = record?.displayGlyph() ?: NoteFolders.DEFAULT_GLYPH,
                colorHex = record?.colorHex
            )
        }
    }

    // ── Moving folders ───────────────────────────────────────────────────────

    /** What a rename or a dissolve comes to. The caller writes all of it or none of it. */
    data class Change(
        /** Records to write under a new name. An id of 0 is new: the folder had no record yet. */
        val records: List<FolderEntity> = emptyList(),
        val dropped: List<FolderEntity> = emptyList(),
        /** Notes to write back: a new `folder`, and a numbered title where that one was taken. */
        val notes: List<ProphecyEntity> = emptyList(),
        /** Old key → new name, for every folder that still exists. */
        val renamed: Map<String, String> = emptyMap()
    ) {
        /** Open folders stay open under their new names, or one re-seals under your feet. */
        fun carry(unlocked: Set<String>): Set<String> =
            unlocked + renamed.filterKeys { it in unlocked }.values.map { it.lowercase() }
    }

    /**
     * Renames [folder] to the full path [to], which is also how it moves into another
     * folder or back out. Everything beneath it goes along. [folder] carries the old name
     * and any new styling. Moving a folder into itself is nothing at all.
     */
    fun rename(
        folder: FolderEntity,
        to: String,
        records: List<FolderEntity>,
        notes: List<ProphecyEntity>
    ): Change {
        val from = canonical(folder.name) ?: return Change()
        val target = canonical(to) ?: return Change()
        if (isInside(target, from)) return Change()

        val moves = subtree(from, target, allNames(records, notes) + from)
        // The dialogs refuse a name that is taken. Should one get here, do nothing rather
        // than let two folders fall into one.
        val landing = moves.values.mapTo(HashSet()) { it.lowercase() }
        if (records.any { rec -> folderKey(rec.name).let { it in landing && it !in moves } }) return Change()
        val moved = records.mapNotNull { rec ->
            if (rec.id == folder.id) null
            else moves[folderKey(rec.name)]?.let { rec.copy(name = it) }
        }
        return Change(
            records = listOf(folder.copy(name = target)) + moved,
            notes = refile(notes, moves),
            renamed = moves
        )
    }

    /**
     * Removes a folder and nothing else: what it held moves up one level, to its parent or
     * to the top. A sub-folder whose name is already taken up there becomes "Bills (2)" —
     * folding the two together could put sealed notes in an open folder.
     */
    fun dissolve(
        folder: FolderEntity,
        records: List<FolderEntity>,
        notes: List<ProphecyEntity>
    ): Change {
        val from = canonical(folder.name) ?: return Change()
        val key = from.lowercase()
        val up = parent(from)
        val names = allNames(records, notes)
        val taken = names.filterNot { it.lowercase() == key || isInside(it, from) }
            .mapTo(HashSet()) { it.lowercase() }

        val moves = LinkedHashMap<String, String>()
        names.filter { folderKey(parent(it)) == key }.forEach { sub ->
            val wanted = child(up, leaf(sub))
            val target = if (taken.add(wanted.lowercase())) wanted
                else numbered(wanted) { taken.add(it.lowercase()) }
            moves += subtree(sub, target, names)
        }
        return Change(
            records = records.mapNotNull { rec -> moves[folderKey(rec.name)]?.let { rec.copy(name = it) } },
            dropped = records.filter { folderKey(it.name) == key },
            notes = refile(notes, moves + (key to up)),
            renamed = moves
        )
    }

    /** Old key → new name for [from] and everything beneath it, once it is called [to]. */
    private fun subtree(from: String, to: String, names: List<String>): Map<String, String> {
        val moves = LinkedHashMap<String, String>()
        names.forEach { name ->
            if (name.equals(from, ignoreCase = true) || isInside(name, from)) {
                moves[name.lowercase()] =
                    (segments(to) + segments(name).drop(depth(from))).joinToString(SEPARATOR)
            }
        }
        return moves
    }

    private fun refile(notes: List<ProphecyEntity>, moves: Map<String, String?>): List<ProphecyEntity> =
        settle(
            notes.filter { note -> folderKey(note.folder)?.let { it in moves } == true }
                .map { it.copy(folder = moves[folderKey(it.folder)]) },
            notes
        )
}

/** One folder as a screen sees it. */
data class FolderNode(
    /** Null for a folder that exists only through its notes or its sub-folders. */
    val record: FolderEntity?,
    /** The full path: what notes store, and what every folder operation takes. */
    val name: String,
    val key: String,
    /** Notes in it, sub-folders included. */
    val count: Int,
    /** Folders directly inside it. */
    val children: Int,
    val locked: Boolean,
    /** Locked and not opened this session — contents hidden everywhere. */
    val sealed: Boolean,
    /** Beneath a sealed folder, so not even its name may be shown. */
    val hidden: Boolean,
    val glyph: String,
    val colorHex: String?
) {
    val leaf: String get() = FolderTree.leaf(name)
    val parent: String? get() = FolderTree.parent(name)
    val parentKey: String? get() = FolderTree.parent(key)
    val depth: Int get() = FolderTree.depth(name)

    /** The record folder operations act on; id 0 creates one for a folder without. */
    fun entity(): FolderEntity = record ?: FolderEntity(name = name)
}
