package com.nikhil.sentinelx.desktop.snap

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import com.nikhil.sentinelx.desktop.core.format.*
import com.nikhil.sentinelx.desktop.core.store.VaultStore
import com.nikhil.sentinelx.desktop.ui.AppShell
import com.nikhil.sentinelx.desktop.ui.AppState
import com.nikhil.sentinelx.desktop.ui.Section
import com.nikhil.sentinelx.desktop.ui.theme.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.nio.file.Files
import kotlin.test.Test

/**
 * Pictures of folders inside folders, clicked through like a user would. Runs only with
 * the flag file of [PaneSnapshots]; its text is lines of "name x,y x,y …", each click made
 * from the fresh notes pane: `echo "work 530,330" > /tmp/oc-snap-folders`. Output in
 * /tmp/oc-folders-<name>.png.
 */
class FolderSnapshots {
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()

    private val vault = MasterBackup(
        noteFolders = listOf(
            FolderEntity(1, "Work", "#3E7A8C", "ᚨ"), FolderEntity(2, "Work › Clients", "#7A8C3E", "ᛟ"),
            FolderEntity(3, "Work › Bills", "#B07C3E", "ᛞ", isLocked = true), FolderEntity(4, "Home", "#7B4E9E", "ᚷ"),
            FolderEntity(5, "Home › Bills", "#B07C3E", "ᛞ"), FolderEntity(6, "Trips", null, "ᛒ")
        ),
        prophecies = listOf(
            ProphecyEntity(1, "Plan", "Things to finish this week", "GENERAL", now - day, folder = "Work"),
            ProphecyEntity(2, "Bills", "Rent for the office", "WEALTH", now - 2 * day, folder = "Work"),
            ProphecyEntity(3, "Bills", "Two invoices to send", "WEALTH", now - 3 * day, folder = "Work › Clients"),
            ProphecyEntity(4, "Bills", "Water and gas", "WEALTH", now - 4 * day, folder = "Home › Bills"),
            ProphecyEntity(5, "Bills", "Not to be seen", "SECRET", now - 4 * day, folder = "Work › Bills"),
            ProphecyEntity(6, "Ideas", "Split-flap bills board for the phone", "GENERAL", now - 5 * day)
        )
    )

    @Test fun render() {
        val script = File("/tmp/oc-snap-folders").takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() } ?: return
        val dir = Files.createTempDirectory("oc-folders").toFile()
        val state = AppState(VaultStore(dir))
        check(state.create("snapshot-pass".toCharArray(), vault)) { "vault create failed" }
        state.section = Section.NOTES
        script.forEach { line ->
            val words = line.trim().split(" ")
            ImageComposeScene(1280, 800, Density(1f)) {
                MaterialTheme(typography = ObsidianTypography, colorScheme = darkColorScheme(primary = GoldTarnished, background = BackgroundDeep, surface = SurfaceStone)) {
                    AppShell(state)
                }
            }.use { scene ->
                var t = 0
                fun settle(frames: Int) = (1..frames).map { scene.render(t++ * 40_000_000L) }.last()
                var img = settle(35)
                words.drop(1).forEach { at ->
                    val (x, y) = at.split(",").map { it.toFloat() }
                    listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)
                        .forEach { scene.sendPointerEvent(it, Offset(x, y)); settle(2) }
                    img = settle(20)
                }
                File("/tmp/oc-folders-${words[0]}.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            }
        }
        dir.deleteRecursively()
    }
}
