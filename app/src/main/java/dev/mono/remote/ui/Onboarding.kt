package dev.mono.remote.ui

import androidx.compose.animation.AnimatedVisibility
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

/** Shown until a Spotify Client ID is put in local.properties. */
@Composable
fun SetupScreen() {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxSize().background(p.bg).systemBarsPadding().padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("One step left", style = Type.LargeTitle)
        Text(
            "Add your Spotify Client ID to local.properties (spotify.clientId=…) and rebuild. " +
                "See README.md in the project for the 2-minute setup.",
            style = Type.Body, color = p.secondary, modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
fun WelcomeScreen(error: String?, onConnect: () -> Unit) {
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
