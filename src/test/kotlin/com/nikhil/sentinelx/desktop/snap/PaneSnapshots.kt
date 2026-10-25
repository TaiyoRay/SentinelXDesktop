package com.nikhil.sentinelx.desktop.snap

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.ImageComposeScene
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
 * Visual QA harness for the Obsidian Court redesign — NOT part of the normal suite.
 *
 * Runs only when the flag file /tmp/oc-snap-on exists (its content may list sections,
 * e.g. "LOGINS,BILLS"); /tmp/oc-tools/desktop-snap.sh wraps that:
 *   echo LOGINS > /tmp/oc-snap-on && ./gradlew test --tests '*PaneSnapshots*'; rm /tmp/oc-snap-on
 * Builds a throwaway vault (temp dir, sample data, never the real one), renders the
 * app shell at 1280×800 on every section after letting animations settle, and
 * writes /tmp/oc-pane-<section>.png.
 */
class PaneSnapshots {
    private val day = 86_400_000L
    private val now = System.currentTimeMillis()

    private fun sample() = MasterBackup(
        logins = listOf(
            LoginEntity(1, "Google", "nikhil.sharma@gmail.com", "x7#Kq!9mP2"),
            LoginEntity(2, "GitHub", "TaiyoRay", "gh-9fK!2qL"),
            LoginEntity(3, "Airtel Thanks", "9876500000", "", isOtpOnly = true),
            LoginEntity(4, "HDFC NetBanking", "nikhil733", "Hdfc#2026!"),
            LoginEntity(5, "Jio", "nikhil@jio", "jio12345"),
            LoginEntity(6, "Amazon", "nikhil.sharma@gmail.com", "Am@z0n!Prime"),
        ),
        artifacts = listOf(
            ArtifactEntity(1, "BANK", "HDFC Millennia", "4321 8765 0000 1234", "NIKHIL SHARMA", "09/29", secret = "123"),
            ArtifactEntity(2, "BANK", "SBI Debit", "5555 1111 2222 3333", "NIKHIL SHARMA", "04/28", secret = "456"),
            ArtifactEntity(3, "PAN", "Nikhil Sharma", "ABCDE1234F", "01/01/1998"),
            ArtifactEntity(4, "AADHAAR", "Nikhil Sharma", "1234 5678 9012", "Sikar, Rajasthan"),
        ),
        prophecies = listOf(
            ProphecyEntity(1, "Server checklist", "", "GENERAL", now - day, type = Notes.TYPE_CHECKLIST,
                checkItems = listOf(CheckItem("Renew domain", true), CheckItem("Rotate backups", false), CheckItem("Patch cloudflared", false)).encodeCheckItems(), isPinned = true),
            ProphecyEntity(2, "Diwali gifts", "Mom - shawl\nDad - watch\nRiya - headphones", "GENERAL", now - 2 * day, folder = "Personal"),
            ProphecyEntity(3, "Wi-Fi guest", "SSID Sentinel-Guest", "GENERAL", now - 3 * day, folder = "Home"),
            ProphecyEntity(4, "Ideas", "Split-flap bills board for the phone", "GENERAL", now - 5 * day),
        ),
        chronicles = listOf(
            ChronicleEntity(1, "Vehicle RC", "2024", "RTO Sikar", pages = ""),
            ChronicleEntity(2, "Rent Agreement", "2026", "Notary", pages = ""),
        ),
        accounts = listOf(AccountEntity(1, "Wallet", "#D4A853", "GENERAL", now), AccountEntity(2, "HDFC Savings", "#00E5FF", "GENERAL", now)),
        ledger = listOf(
            TransactionEntity(1, 1, "Salary", 85_000.0, true, "INCOME", now - 6 * day),
            TransactionEntity(2, 1, "Groceries", 3_420.50, false, "FOOD", now - 4 * day),
            TransactionEntity(3, 2, "Electricity", 1_830.0, false, "BILLS", now - 3 * day),
            TransactionEntity(4, 2, "Freelance", 12_000.0, true, "INCOME", now - 2 * day),
            TransactionEntity(5, 1, "Fuel", 2_100.0, false, "TRAVEL", now - day),
        ),
        bills = listOf(
            BillEntity(1, Bills.TYPE_WIFI, "Jio Air Home", "1572358442", 1_199.0, businessDateOf(now + 3 * day).toBusinessDate()),
            BillEntity(2, Bills.TYPE_ELECTRICITY, "Ajmer Vidyut Nigam", "120133006864", 2_340.0, businessDateOf(now - 3 * day).toBusinessDate()),
            BillEntity(3, Bills.TYPE_PHONE, "Vi Sikar Corporate", "Riddhi", 649.0, businessDateOf(now + 5 * day).toBusinessDate()),
            BillEntity(4, Bills.TYPE_WIFI, "Back Office BSNL", "01572237245", 899.0, businessDateOf(now - 8 * day).toBusinessDate(), status = Bills.PAID, paidDate = businessDateOf(now - 9 * day).toBusinessDate()),
        ),
    )

    /** Writes the sample vault as a Migration Seal for seeding the phone emulator (flag /tmp/oc-sxv-on). */
    @Test fun writeSampleArchive() {
        if (!File("/tmp/oc-sxv-on").exists()) return
        com.nikhil.sentinelx.desktop.core.format.SxvArchive.write(File("/tmp/oc-sample.sxv"), sample(), emptyMap(), "snapshot-pass".toCharArray())
    }

    @Test fun render() {
        if (!File("/tmp/oc-snap-on").exists()) return
        val dir = Files.createTempDirectory("oc-vault").toFile()
        val state = AppState(VaultStore(dir))
        check(state.create("snapshot-pass".toCharArray(), sample())) { "vault create failed" }
        // The flag file may list sections to render (comma-separated); empty = all.
        val only = File("/tmp/oc-snap-on").readText().trim().takeIf { it.isNotEmpty() }?.split(",")?.map { it.trim().uppercase() }
        Section.entries.filter { only == null || it.name in only }.forEach { section ->
            state.section = section
            ImageComposeScene(1280, 800, Density(1f)) {
                MaterialTheme(typography = ObsidianTypography, colorScheme = darkColorScheme(primary = GoldTarnished, background = BackgroundDeep, surface = SurfaceStone)) {
                    AppShell(state)
                }
            }.use { scene ->
                var img = scene.render(0)
                for (i in 1..90) img = scene.render(i * 16_000_000L)   // ~1.4 s: entrances settle
                File("/tmp/oc-pane-${section.name.lowercase()}.png").writeBytes(img.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            }
        }
        dir.deleteRecursively()
    }
}
