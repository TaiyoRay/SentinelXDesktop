package com.nikhil.sentinelx.desktop.snap

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.use
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.nikhil.sentinelx.desktop.core.format.*
import com.nikhil.sentinelx.desktop.core.store.VaultStore
import com.nikhil.sentinelx.desktop.ui.*
import com.nikhil.sentinelx.desktop.ui.components.BillPaySheet
import com.nikhil.sentinelx.desktop.ui.components.QrCode
import com.nikhil.sentinelx.desktop.ui.components.qrMatrix
import com.nikhil.sentinelx.desktop.ui.theme.*
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The bills pane, type by type, plus its editor and pay window.
 *
 * The QR test always runs. The pictures only with the flag file of [PaneSnapshots]:
 * `echo BILLS > /tmp/oc-snap-on`, output in /tmp/oc-bills-<name>.png.
 */
class BillSnapshots {
    private val today = LocalDate.now()
    private var nextId = 1L

    private fun bill(type: String, who: String, ref: String?, amount: Double, dueIn: Long, paid: Boolean = true, vararg d: Pair<String, String>) =
        BillEntity(
            nextId++, type, who, ref, amount, today.plusDays(dueIn).toBusinessDate(),
            status = if (paid) Bills.PAID else Bills.UNPAID,
            paidDate = if (paid) today.plusDays(dueIn - 1).toBusinessDate() else null,
            details = encodeBillDetails(d.toMap())
        )

    private val bills = buildList {
        listOf(188 to 1480.0, 205 to 1620.0, 295 to 2290.0, 310 to 2410.0).forEachIndexed { i, (u, a) ->
            add(bill(Bills.TYPE_ELECTRICITY, "AVVNL", "100000000001", a, -30L * (4 - i), true, BillKeys.UNITS to "$u", BillKeys.REPEAT to "1M"))
        }
        add(bill(Bills.TYPE_ELECTRICITY, "AVVNL", "100000000001", 1960.0, 4, false, BillKeys.UNITS to "251", BillKeys.REPEAT to "1M"))
        add(bill(Bills.TYPE_WIFI, "Jio Air Home", "1000000002", 1199.0, -3, false, BillKeys.AUTOPAY to BillKeys.ON, BillKeys.AUTOPAY_APP to "PhonePe"))
        add(bill(Bills.TYPE_WIFI, "BSNL Fiber", "00000000003", 899.0, -20))
        add(bill(Bills.TYPE_PHONE, "Airtel", "9000000004", 649.0, -5, false))
        add(bill(Bills.TYPE_GAS, "Indane", "7000000005", 853.0, -11))
        add(bill(Bills.TYPE_RENT, "Ravi Sharma", "Flat 302", 15000.0, 9, false, BillKeys.UPI_ID to "ravi.sharma@okaxis"))
        add(bill(Bills.TYPE_WATER, "PHED", "5521", 412.0, -18))
    }

    @Composable private fun Themed(content: @Composable () -> Unit) = MaterialTheme(
        typography = ObsidianTypography, colorScheme = darkColorScheme(primary = GoldTarnished, background = BackgroundDeep, surface = SurfaceStone), content = content
    )

    private fun ImageComposeScene.settle(from: Int, frames: Int = 45): Image {
        var img = render(from * 30_000_000L)
        for (i in from + 1..from + frames) img = render(i * 30_000_000L)
        return img
    }
    private fun Image.save(name: String) = File("/tmp/oc-bills-$name.png").writeBytes(encodeToData(EncodedImageFormat.PNG)!!.bytes)

    /** What a phone camera sees must be the link the bill means. */
    @Test fun qrReadsBackAsTheBillsLink() {
        val rent = bills.first { it.billType == Bills.TYPE_RENT }
        val link = rent.upiLink()!!
        val png = ImageComposeScene(260, 260, Density(1f)) { Box(Modifier.fillMaxSize().background(ObsidianInk), contentAlignment = Alignment.Center) { QrCode(link, 232.dp) } }
            .use { it.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes }
        val img = ImageIO.read(ByteArrayInputStream(png))
        val source = RGBLuminanceSource(img.width, img.height, img.getRGB(0, 0, img.width, img.height, null, 0, img.width))
        assertEquals(link, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text)
        assertEquals(qrMatrix(link).width, qrMatrix(link).height)
    }

    @Test fun pictures() {
        if (!File("/tmp/oc-snap-on").exists()) return
        val dir = Files.createTempDirectory("oc-bills").toFile()
        val state = AppState(VaultStore(dir))
        check(state.create("snapshot-pass".toCharArray(), MasterBackup(bills = bills))) { "vault create failed" }
        state.section = Section.BILLS
        ImageComposeScene(1280, 1000, Density(1f)) { Themed { AppShell(state) } }.use { s ->
            s.settle(0, 70).save("all")
            // A click on the first type chip, Electricity, right of ALL.
            CHIP.let { at -> s.sendPointerEvent(PointerEventType.Move, at); s.sendPointerEvent(PointerEventType.Press, at); s.sendPointerEvent(PointerEventType.Release, at) }
            s.settle(80).save("type")
            state.panels.open(PanelRequest.Bill(bills.first { it.billType == Bills.TYPE_ELECTRICITY && !it.isPaid() }))
            s.settle(140).save("editor")
        }
        for ((name, b) in listOf("pay-qr" to bills.first { it.billType == Bills.TYPE_RENT }, "pay-number" to bills.first { it.billType == Bills.TYPE_ELECTRICITY }))
            ImageComposeScene(560, 640, Density(1f)) {
                Themed { Box(Modifier.fillMaxSize().background(BackgroundVoid), contentAlignment = Alignment.Center) { BillPaySheet(b, todayBusinessDate(), {}, {}, {}, {}) } }
            }.use { it.settle(0, 20).save(name) }
        dir.deleteRecursively()
    }

    private companion object { val CHIP = Offset(390f, 128f) }
}
