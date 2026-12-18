package dev.mono.remote.ui

import androidx.compose.animation.AnimatedVisibility
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material3.Icon
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.delay
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.mono.remote.data.Session
import dev.mono.remote.data.SpotifyApi

private const val DashboardUrl = "https://developer.spotify.com/dashboard"
private val RedirectUri = dev.mono.remote.BuildConfig.REDIRECT_URI
private val ClientIdPattern = Regex("^[0-9a-fA-F]{32}$")

/** A Client ID that looks right: 32 hex characters (whitespace and quotes ignored). */
fun cleanClientId(raw: String): String? = raw.trim().trim('"', '\'').takeIf { ClientIdPattern.matches(it) }

/**
 * First-run setup: walks through making a (free) Spotify developer app and pasting its Client ID.
 * Spotify requires every app to have its own; nothing here needs a computer.
 */
@Composable
fun SetupScreen(initial: String, onCancel: (() -> Unit)?, onDone: (String) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var input by remember { mutableStateOf(initial) }
    var copied by remember { mutableStateOf(false) }
    /** A Client ID spotted on the clipboard (offered, never pasted silently). */
    var clipId by remember { mutableStateOf<String?>(null) }
    // Look at the clipboard each time Mono comes back to the front (e.g. from the dashboard).
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                clipId = runCatching { clipboard.getText()?.text }.getOrNull()?.let(::cleanClientId)?.takeIf { it != cleanClientId(input) }
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    val valid = cleanClientId(input)

    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF3A0B17), p.bg, p.bg)))
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 18.dp),
    ) {
        if (onCancel != null) {
            Text("Cancel", style = Type.Body, color = Accent, modifier = Modifier.pressable(scaleTo = 0.9f, onClick = onCancel))
        }
        Text("Connect to Spotify", style = Type.LargeTitle, modifier = Modifier.padding(top = 18.dp))
        Text(
            "One-time setup, about two minutes. Spotify gives every app its own free key, so you'll make " +
                "one for Mono. You need Spotify Premium.",
            style = Type.Body, color = p.secondary, modifier = Modifier.padding(top = 8.dp, bottom = 22.dp),
        )

        SetupStep(1, "Create a Spotify app") {
            StepText("Log in with your Spotify account, tap Create app, and give it any name and description (for example “Mono”).")
            StepButton("Open Spotify Dashboard", Icons.AutoMirrored.Rounded.OpenInNew) {
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(DashboardUrl))) }
            }
        }
        SetupStep(2, "Add the Redirect URI") {
            StepText("In the same form, paste this as the Redirect URI and tap Add:")
            Row(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(RedirectUri, style = Type.Body.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.weight(1f))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (copied) Accent.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.1f))
                        .pressable(scaleTo = 0.92f) { clipboard.setText(AnnotatedString(RedirectUri)); copied = true }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(if (copied) "Copied" else "Copy", style = Type.Subhead, color = if (copied) Accent else Color.White)
                }
            }
            StepText("Under “Which API/SDKs are you planning to use?”, tick Web API. Agree to the terms and tap Save.", top = 10.dp)
        }
        SetupStep(3, "Paste your Client ID") {
            StepText("Open the app you just made: the Client ID is at the top. Copy it, come back here and paste it.")
            AnimatedVisibility(clipId != null) {
                Row(
                    Modifier
                        .padding(top = 10.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Accent.copy(alpha = 0.16f))
                        .pressable(scaleTo = 0.96f) { clipId?.let { input = it }; clipId = null }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.ContentPaste, null, tint = Accent, modifier = Modifier.size(18.dp))
                    Text(
                        "Paste ${clipId?.let { it.take(4) + "…" + it.takeLast(4) }.orEmpty()} from clipboard",
                        style = Type.Subhead, color = Accent, modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
            Box(
                Modifier
                    .padding(top = 10.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(horizontal = 14.dp, vertical = 13.dp),
            ) {
                if (input.isEmpty()) Text("32-character Client ID", style = Type.Body, color = Color.White.copy(alpha = 0.35f))
                BasicTextField(
                    value = input,
                    onValueChange = { input = it.trim() },
                    singleLine = true,
                    textStyle = Type.Body.copy(color = Color.White, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(Accent),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { valid?.let(onDone) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val hint = when {
                input.isEmpty() -> null
                valid != null -> "Looks right."
                else -> "A Client ID is 32 letters and numbers (0–9, a–f). Not the Client Secret."
            }
            if (hint != null) {
                Text(hint, style = Type.Footnote, color = if (valid != null) Color(0xFF30D158) else Accent, modifier = Modifier.padding(top = 6.dp))
            }
        }

        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (valid != null) Accent else Color.White.copy(alpha = 0.1f))
                .pressable(enabled = valid != null, scaleTo = 0.97f) { valid?.let(onDone) },
            contentAlignment = Alignment.Center,
        ) {
            Text("Continue to Spotify Login", style = Type.Headline, color = if (valid != null) Color.White else Color.White.copy(alpha = 0.4f))
        }
        Text(
            "If Spotify shows “INVALID_CLIENT: Invalid redirect URI”, step 2 doesn't match exactly. The Client ID " +
                "only stays on this phone.",
            style = Type.Footnote, color = p.secondary, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp),
        )
    }
}

@Composable
private fun SetupStep(n: Int, title: String, content: @Composable () -> Unit) {
    Row(
        Modifier
            .padding(bottom = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(16.dp),
    ) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) {
            Text("$n", style = Type.Subhead.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = Type.Headline, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
            content()
        }
    }
}

@Composable
private fun StepText(text: String, top: androidx.compose.ui.unit.Dp = 0.dp) {
    Text(text, style = Type.Subhead, color = LocalPalette.current.secondary, modifier = Modifier.padding(top = top))
}

@Composable
private fun StepButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier
            .padding(top = 10.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Accent.copy(alpha = 0.16f))
            .pressable(scaleTo = 0.96f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Type.Subhead, color = Accent)
        Icon(icon, null, tint = Accent, modifier = Modifier.padding(start = 6.dp).size(16.dp))
    }
}

@Composable
fun WelcomeScreen(error: String?, onConnect: () -> Unit, onChangeClientId: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF3A0B17), p.bg, p.bg)))
            .systemBarsPadding()
            .padding(28.dp),
    ) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFFF4F6D), Color(0xFFE0123F)))),
            )
            Text("Mono", style = Type.LargeTitle, modifier = Modifier.padding(top = 22.dp))
            Text(
                "A calm, simple remote for Spotify.",
                style = Type.Body, color = p.secondary, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
            AnimatedVisibility(error != null) {
                Text(error ?: "", style = Type.Footnote, color = Accent, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp))
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Accent)
                    .pressable(scaleTo = 0.97f, onClick = onConnect),
                contentAlignment = Alignment.Center,
            ) {
                Text("Connect Spotify", style = Type.Headline)
            }
            Text(
                "Use a different Client ID",
                style = Type.Footnote, color = p.secondary, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 14.dp).pressable(scaleTo = 0.95f, onClick = onChangeClientId),
            )
        }
    }
}

/** Custom sheet: springs up over a dimmed backdrop. */
@Composable
fun SettingsSheet(
    open: Boolean,
    api: SpotifyApi,
    themeMode: ThemeMode,
    onThemeChange: (ThemeMode) -> Unit,
    onLogout: () -> Unit,
    onReconnect: () -> Unit,
    onClose: () -> Unit,
) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(open, enter = fadeIn(tween(250)), exit = fadeOut(tween(250))) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
            )
        }
        AnimatedVisibility(
            open,
            enter = slideInVertically(Motion.sheet()) { it },
            exit = slideOutVertically(Motion.sheet()) { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(if (p.mode == ThemeMode.Oled) Color(0xFF0A0A0B) else p.surface)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(38.dp, 5.dp).clip(CircleShape).background(p.tertiary))
                Text("Settings", style = Type.Title2, modifier = Modifier.padding(top = 16.dp, bottom = 18.dp))

                Text("APPEARANCE", style = Type.Caption, color = p.secondary, modifier = Modifier.padding(bottom = 8.dp, start = 4.dp))
                SegmentedControl(
                    options = ThemeMode.entries,
                    selected = themeMode,
                    label = { it.label },
                    onSelect = onThemeChange,
                )

                Text("PLAYBACK", style = Type.Caption, color = p.secondary, modifier = Modifier.padding(top = 26.dp, bottom = 8.dp, start = 4.dp))
                // Opens Spotify so it checks in with Spotify's servers, and restarts following it.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.elevated)
                        .rowPress(onReconnect)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Reconnect to Spotify", style = Type.Body, color = Accent)
                        Text("Opens Spotify and picks up what it's playing.", style = Type.Footnote, color = p.secondary)
                    }
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.AutoMirrored.Rounded.OpenInNew, null,
                        tint = Accent, modifier = Modifier.size(20.dp),
                    )
                }
                val context = androidx.compose.ui.platform.LocalContext.current
                val session = remember { Session(context.applicationContext) }
                var keepPlaying by remember { mutableStateOf(session.keepPlaying) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.elevated)
                        .clickable { keepPlaying = !keepPlaying; session.keepPlaying = keepPlaying }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Keep Playing", style = Type.Body)
                        Text(
                            "When an album or playlist ends, continue with similar songs.",
                            style = Type.Footnote, color = p.secondary,
                        )
                    }
                    Switch(
                        checked = keepPlaying,
                        onCheckedChange = { keepPlaying = it; session.keepPlaying = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = Accent,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = Color.White,
                            uncheckedTrackColor = Color.White.copy(alpha = 0.16f),
                            uncheckedBorderColor = Color.Transparent,
                        ),
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }

                Text("ACCOUNT", style = Type.Caption, color = p.secondary, modifier = Modifier.padding(top = 26.dp, bottom = 8.dp, start = 4.dp))
                Column(Modifier.clip(RoundedCornerShape(12.dp)).background(p.elevated)) {
                    Row(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Signed in as", style = Type.Body, modifier = Modifier.weight(1f))
                        Text(api.displayName ?: "—", style = Type.Body, color = p.secondary)
                    }
                    HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = p.separator)
                    Box(Modifier.fillMaxWidth().rowPress(onLogout).padding(16.dp)) {
                        Text("Log Out", style = Type.Body, color = Accent)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** Segmented control whose thumb glides between options. */
@Composable
fun <T> SegmentedControl(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    val p = LocalPalette.current
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(2.dp),
    ) {
        val w = maxWidth / options.size
        val x by animateDpAsState(w * options.indexOf(selected), Motion.bouncy(), label = "seg")
        Box(
            Modifier
                .offset(x = x)
                .width(w)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(if (p.mode == ThemeMode.Oled) Color(0xFF2A2A2D) else Color(0xFF636366)),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEach { o ->
                val color by animateColorAsState(if (o == selected) Color.White else Color.White.copy(alpha = 0.7f), label = "segText")
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(o) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label(o), style = Type.Footnote.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), color = color)
                }
            }
        }
    }
}
