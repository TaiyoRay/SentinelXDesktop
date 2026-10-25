package com.nikhil.sentinelx.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nikhil.sentinelx.desktop.ui.components.requestWhenReady
import com.nikhil.sentinelx.desktop.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MIN_PASSWORD = 8

/**
 * Master-password gate — the desktop equivalent of the phone's Seal screen,
 * Obsidian Court edition.
 *
 * The sigil's molten ring fills while Argon2id derives the key (about a second by
 * design), so the wait reads as the seal turning rather than a frozen window. On
 * success the sigil flashes; [onUnlocked] then hands over to the shell, which opens
 * under [SealCurtain] drawing this exact frame split in two. A wrong password drains
 * the ring and shakes the sigil.
 *
 * Branches on whether a vault already exists: first run asks for a new password
 * twice, subsequent runs just unlock.
 *
 * @param onUnlocked called once the flash has played, with the subtitle the gate
 *   was showing (the curtain must draw the same words).
 */
@Composable
fun UnlockScreen(state: AppState, onUnlocked: (subtitle: String) -> Unit) {
    val creating = !state.vaultExists
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val progress = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    val shake = remember { Animatable(0f) }
    val emphasis by animateFloatAsState(if (working) 1f else 0f, spring(dampingRatio = 1f, stiffness = 160f), label = "emphasis")
    val subtitle = if (creating) "FORGE THE SEAL" else "SPEAK THE WORD"

    LaunchedEffect(Unit) { focus.requestWhenReady() }

    val tooShort = creating && password.isNotEmpty() && password.length < MIN_PASSWORD
    val mismatch = creating && confirm.isNotEmpty() && password != confirm
    val canSubmit = password.length >= (if (creating) MIN_PASSWORD else 1) &&
            (!creating || password == confirm) &&
            state.busy == null && !working

    fun submit() {
        if (!canSubmit) return
        working = true
        scope.launch {
            // The ring runs ahead of the key derivation and waits near the top for it,
            // so a fast machine never shows a ring that stalls halfway.
            val ring = launch { progress.animateTo(0.88f, tween(1_100, easing = FastOutSlowInEasing)) }
            // Argon2id is deliberately slow (~1s at 64 MB). Run it off the UI thread,
            // or the window visibly freezes while the key derives.
            val ok = withContext(Dispatchers.Default) {
                if (creating) state.create(password.toCharArray())
                else state.unlock(password.toCharArray())
            }
            ring.cancel()
            password = ""
            confirm = ""
            if (ok) {
                progress.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
                val rise = (ObsidianMotion.SEAL_FLASH_MS * 0.3f).toInt()
                flash.animateTo(1f, tween(rise, easing = FastOutSlowInEasing))
                flash.animateTo(0f, tween(ObsidianMotion.SEAL_FLASH_MS - rise, easing = LinearOutSlowInEasing))
                onUnlocked(subtitle)
            } else {
                working = false
                launch { progress.animateTo(0f, spring(dampingRatio = 1f, stiffness = 340f)) }
                shake.snapTo(0f)
                shake.animateTo(0f, spring(dampingRatio = 0.12f, stiffness = 900f), initialVelocity = 2600f)
            }
        }
    }

    GateFace(
        progress = progress.value,
        flash = flash.value,
        emphasis = emphasis,
        subtitle = subtitle,
        sigil = Modifier.graphicsLayer { translationX = shake.value }
    ) {
        if (flash.value > 0f || (working && state.error == null && !state.locked)) {
            SealStatusUnsealed()
            return@GateFace
        }
        SealField(
            value = password,
            onValueChange = { password = it },
            label = if (creating) "NEW MASTER PASSWORD" else "MASTER PASSWORD",
            modifier = Modifier.focusRequester(focus),
            onSubmit = { if (!creating) submit() }
        )

        if (creating) {
            Spacer(Modifier.height(14.dp))
            SealField(
                value = confirm,
                onValueChange = { confirm = it },
                label = "CONFIRM",
                onSubmit = { submit() }
            )
        }

        Spacer(Modifier.height(10.dp))

        val message: Pair<String, Color>? = when {
            state.error != null -> state.error!! to ExpenseRed
            mismatch -> "Passwords do not match." to ExpenseRed
            tooShort -> "At least $MIN_PASSWORD characters." to AmberWarn
            creating -> "There is no recovery. Forgetting this loses the vault." to TextMuted
            else -> null
        }
        Box(Modifier.height(34.dp), contentAlignment = Alignment.Center) {
            message?.let { (text, color) ->
                Text(text, color = color, fontSize = 13.sp, letterSpacing = 0.3.sp)
            }
        }

        GoldButton(
            text = when {
                state.busy != null -> state.busy!!.uppercase()
                creating -> "FORGE VAULT"
                else -> "UNSEAL"
            },
            enabled = canSubmit,
            onClick = { submit() }
        )

        if (creating) {
            Spacer(Modifier.height(16.dp))
            Text(
                "Vault location: ${state.vaultLocation}",
                color = TextMuted.copy(0.8f),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun SealField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    onSubmit: () -> Unit = {}
) {
    Column(Modifier.fillMaxWidth()) {
        Text(
            label,
            color = GoldTarnished,
            fontSize = 10.sp,
            fontFamily = CinzelFamily,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            modifier = Modifier.padding(start = 2.dp, bottom = 6.dp)
        )
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CyanGlow.copy(0.7f),
                unfocusedBorderColor = GoldDark.copy(0.3f),
                focusedTextColor = TextParchment,
                unfocusedTextColor = TextParchment,
                cursorColor = CyanGlow,
                focusedContainerColor = SurfaceGem,
                unfocusedContainerColor = SurfaceStone
            )
        )
    }
}

@Composable
private fun GoldButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (enabled) Brush.linearGradient(listOf(GoldBright, GoldTarnished))
                else Brush.linearGradient(listOf(SurfaceGem, SurfaceStone))
            )
            .border(
                1.dp,
                if (enabled) GoldIce.copy(0.35f) else GoldDark.copy(0.2f),
                RoundedCornerShape(14.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxSize()) {
            Text(
                text,
                color = if (enabled) BackgroundVoid else TextMuted,
                fontFamily = CinzelFamily,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 3.sp,
                fontSize = 14.sp
            )
        }
    }
}
