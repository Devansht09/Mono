package dev.mono.remote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.mono.remote.data.Collection
import dev.mono.remote.data.NeedsPermission
import dev.mono.remote.data.RemoteController
import dev.mono.remote.data.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SongAdd { Adding, Added, Failed }

/** Add songs to a playlist: search Spotify, or pick from what you've played lately. */
@Composable
fun AddSongsPanel(
    state: PanelState,
    playlist: Collection,
    origin: PanelOrigin,
    remote: RemoteController,
    haze: HazeState?,
    onClose: () -> Unit,
) {
    if (!state.showing) return
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var query by remember(playlist.uri) { mutableStateOf("") }
    var results by remember(playlist.uri) { mutableStateOf<List<Song>?>(null) }
    var recent by remember(playlist.uri) { mutableStateOf<List<Song>?>(null) }
    var needsPermission by remember { mutableStateOf(false) }
    val states = remember(playlist.uri) { mutableStateMapOf<String, SongAdd>() }
    var addedCount by remember(playlist.uri) { mutableStateOf(0) }

    LaunchedEffect(playlist.uri) { recent = runCatching { remote.api.recentlyPlayed().take(20) }.getOrDefault(emptyList()) }
    LaunchedEffect(query) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(280) // debounce typing
        results = runCatching { remote.api.search(query.trim()).songs }.getOrDefault(emptyList())
    }

    fun add(song: Song) {
        val st = states[song.uri]
        if (st == SongAdd.Adding || st == SongAdd.Added) return
        states[song.uri] = SongAdd.Adding
        scope.launch {
            val ok = try {
                remote.api.addToPlaylist(playlist, song.uri)
            } catch (_: NeedsPermission) {
                needsPermission = true; false
            } catch (_: Exception) { false }
            states[song.uri] = if (ok) SongAdd.Added else SongAdd.Failed
            if (ok) addedCount++
        }
    }

    MorphPanel(
        state = state,
        origin = origin,
        title = "Add Songs",
        subtitle = if (addedCount > 0) "${playlist.title} · $addedCount added" else playlist.title,
        drawScrim = false,
        haze = haze,
        onClose = { focus.clearFocus(); onClose() },
    ) {
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .height(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, null, tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(20.dp))
            Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (query.isEmpty()) Text("Search songs", style = Type.Body, color = Color.White.copy(alpha = 0.45f), maxLines = 1)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = Type.Body.copy(color = Color.White),
                    cursorBrush = SolidColor(Accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Rounded.Cancel, "Clear", tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(18.dp).pressable(scaleTo = 0.8f) { query = "" },
                )
            }
        }
        val list = if (query.isBlank()) recent else results
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 12.dp)) {
            if (needsPermission) item(key = "permission") {
                AddRow(
                    title = "Allow editing playlists",
                    subtitle = "Spotify needs to give Mono permission once. Tap to sign in.",
                    art = {},
                    trailing = {},
                    onClick = { remote.api.requestPermissions() },
                )
            }
            item(key = "header") {
                Text(
                    if (query.isBlank()) "RECENTLY PLAYED" else "SONGS",
                    style = Type.Caption, color = Color.White.copy(alpha = 0.5f),
                    modifier = Modifier.padding(start = 20.dp, top = 6.dp, bottom = 6.dp),
                )
            }
            when {
                list == null -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White.copy(alpha = 0.6f), strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                    }
                }
                list.isEmpty() -> item(key = "empty") {
                    Text(
                        if (query.isBlank()) "Nothing played recently." else "No songs found.",
                        style = Type.Footnote, color = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                else -> items(list, key = { "s" + it.uri }) { song ->
                    val st = states[song.uri]
                    AddRow(
                        title = song.title,
                        subtitle = if (st == SongAdd.Failed) "Couldn't add. Tap to retry." else song.artist,
                        art = { Art(song.imageUrl, Modifier.size(48.dp), corner = 6.dp) },
                        trailing = {
                            when (st) {
                                SongAdd.Adding -> CircularProgressIndicator(color = Color.White.copy(alpha = 0.7f), strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                SongAdd.Added -> Icon(Icons.Rounded.Check, "Added", tint = Accent, modifier = Modifier.size(22.dp))
                                else -> Icon(Icons.Rounded.Add, "Add", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
                            }
                        },
                        onClick = { add(song) },
                    )
                }
            }
        }
    }
}
