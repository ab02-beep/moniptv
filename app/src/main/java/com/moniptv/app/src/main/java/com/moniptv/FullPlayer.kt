package com.moniptv

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs

class AOpt(val group: Tracks.Group, val idx: Int, val label: String, val sel: Boolean)

fun langName(l: String?, label: String?, n: Int): String {
    val base = if (!l.isNullOrBlank() && l != "und") {
        val code = mapOf("fre" to "fra", "ger" to "deu", "dut" to "nld", "chi" to "zho", "gre" to "ell", "cze" to "ces", "per" to "fas", "rum" to "ron")[l] ?: l
        Locale.forLanguageTag(code).getDisplayLanguage(Locale.FRENCH).replaceFirstChar { it.uppercase() }
    } else if (!label.isNullOrBlank()) label else "Piste $n"
    return if (!label.isNullOrBlank() && label != base && !l.isNullOrBlank() && l != "und") "$base ($label)" else base
}

fun audioOptions(t: Tracks): List<AOpt> {
    val r = mutableListOf<AOpt>()
    t.groups.forEach { g ->
        if (g.type == C.TRACK_TYPE_AUDIO) {
            for (i in 0 until g.length) {
                if (g.isTrackSupported(i)) {
                    val f = g.getTrackFormat(i)
                    r += AOpt(g, i, langName(f.language, f.label, r.size + 1), g.isTrackSelected(i))
                }
            }
        }
    }
    return r
}

@Composable
fun FullPlayer(
    ex: Player, title: String, hasNext: Boolean, hasPrev: Boolean, error: String, castOk: Boolean, castName: String,
    onRetry: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onTick: () -> Unit, onBack: () -> Unit
) {
    val ctx = LocalContext.current
    var vlcUrl by remember { mutableStateOf<String?>(null) }
    var vlcStart by remember { mutableLongStateOf(0L) }

    DisposableEffect(Unit) {
        val a = ctx as? Activity
        a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    val u = vlcUrl
    if (u != null) {
        VlcPlayer(u, vlcStart, title, onBack)
    } else {
        ExoFull(
            ex, title, hasNext, hasPrev, error, castOk, castName, onRetry, onNext, onPrev, onTick, onBack,
            onVlc = {
                vlcUrl = ex.currentMediaItem?.localConfiguration?.uri?.toString()
                vlcStart = ex.currentPosition
                if (vlcUrl != null) ex.stop()
            }
        )
    }
}

@Composable
fun ExoFull(
    ex: Player, title: String, hasNext: Boolean, hasPrev: Boolean, error: String, castOk: Boolean, castName: String,
    onRetry: () -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onTick: () -> Unit, onBack: () -> Unit, onVlc: () -> Unit
) {
    val fr = remember { FocusRequester() }
    var pending by remember { mutableIntStateOf(0) }
    var showUi by remember { mutableStateOf(true) }
    var token by remember { mutableIntStateOf(0) }
    var audioMenu by remember { mutableStateOf(false) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember(ex) { mutableStateOf(ex.playWhenReady) }
    var tracks by remember(ex) { mutableStateOf(ex.currentTracks) }
    val nextCb by rememberUpdatedState(onNext)
    val tickCb by rememberUpdatedState(onTick)
    val hasNextNow by rememberUpdatedState(hasNext)
    val canVlc = error.isNotEmpty() && castName.isEmpty()

    DisposableEffect(ex) {
        val l = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { playing = playWhenReady }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED && hasNextNow) nextCb() }
        }
        ex.addListener(l)
        onDispose { ex.removeListener(l) }
    }
    LaunchedEffect(ex) {
        var n = 0
        while (true) {
            pos = ex.currentPosition; dur = ex.duration.coerceAtLeast(0L)
            n++; if (n % 12 == 0) tickCb()
            delay(400)
        }
    }
    LaunchedEffect(token) { showUi = true; delay(4000); showUi = false }
    LaunchedEffect(title) { pending = 0 }
    LaunchedEffect(audioMenu) { if (!audioMenu) { try { fr.requestFocus() } catch (e: Exception) { } } }

    val seekable = dur > 0 && !ex.isCurrentMediaItemLive
    fun poke() { token++ }
    fun seekBy(sec: Int) { ex.seekTo((ex.currentPosition + sec * 1000L).coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)) }
    fun toggle() { ex.playWhenReady = !ex.playWhenReady }

    BackHandler { if (pending != 0) pending = 0 else onBack() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(fr)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) false
                else when (e.key) {
                    Key.DirectionLeft -> { if (seekable) pending -= 30; poke(); true }
                    Key.DirectionRight -> { if (seekable) pending += 30; poke(); true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (error.isNotEmpty()) onRetry()
                        else if (pending != 0) { seekBy(pending); pending = 0 } else toggle()
                        poke(); true
                    }
                    Key.DirectionUp -> { audioMenu = true; true }
                    Key.DirectionDown -> {
                        if (canVlc) onVlc()
                        else if (hasNext) onNext()
                        else audioMenu = true
                        true
                    }
                    Key.MediaNext -> { if (hasNext) onNext(); true }
                    Key.MediaPrevious -> { if (hasPrev) onPrev(); true }
                    Key.MediaPlayPause -> { toggle(); poke(); true }
                    else -> false
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { poke() }
    ) {
        AndroidView(
            { PlayerView(it).apply { player = ex; useController = false; isFocusable = false; keepScreenOn = true } },
            Modifier.fillMaxSize(),
            update = { it.player = ex }
        )
        if (castName.isNotEmpty()) Text(
            "Lecture sur $castName", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center)
        )

        if (showUi || pending != 0 || !playing || error.isNotEmpty()) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(16.dp)) {
                if (error.isNotEmpty()) {
                    Text(error, color = Color(0xFFFF6B6B), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    TextButton({ onRetry() }) { Text("↻ Réessayer  (OK)", color = Color.White) }
                    if (canVlc) TextButton({ onVlc() }) { Text("▶ Moteur intégré  (touche ▼)", color = Color.White) }
                }
                if (title.isNotEmpty()) Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                if (seekable) {
                    LinearProgressIndicator(progress = { (pos.toFloat() / dur).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    val target = (pos + pending * 1000L).coerceIn(0L, dur)
                    Text(
                        if (pending != 0) "${fmt(pos)} → ${fmt(target)}  (${if (pending > 0) "+" else "−"}${abs(pending)} s)  ·  OK pour valider"
                        else "${fmt(pos)} / ${fmt(dur)}",
                        color = Color.White, fontSize = 14.sp
                    )
                } else Text("EN DIRECT", color = Color.White, fontSize = 14.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (hasPrev) TextButton({ onPrev() }) { Text("⏮", color = Color.White) }
                    if (seekable) TextButton({ seekBy(-30); poke() }) { Text("−30 s", color = Color.White) }
                    TextButton({ toggle(); poke() }) { Text(if (playing) "⏸" else "▶", color = Color.White) }
                    if (seekable) TextButton({ seekBy(30); poke() }) { Text("+30 s", color = Color.White) }
                    if (hasNext) TextButton({ onNext() }) { Text("⏭ Suivant", color = Color.White) }
                    TextButton({ audioMenu = true }) { Text("Audio", color = Color.White) }
                    if (castOk) CastButton()
                }
                Text(
                    (if (seekable) "◀ ▶ ±30 s · OK valider · ▲ Audio" else "▲ Audio") + (if (hasNext) " · ▼ Épisode suivant" else ""),
                    color = Color(0xFF8B90A3), fontSize = 12.sp
                )
            }
        }
    }

    if (audioMenu) {
        val opts = audioOptions(tracks)
        AlertDialog(
            onDismissRequest = { audioMenu = false },
            confirmButton = { TextButton({ audioMenu = false }) { Text("Fermer") } },
            title = { Text("Langue audio") },
            text = {
                if (opts.isEmpty()) Text("Aucune autre piste audio dans ce flux")
                else LazyColumn {
                    items(opts) { o ->
                        Text(
                            (if (o.sel) "✔ " else "") + o.label,
                            Modifier.fillMaxWidth().tv().clickable {
                                ex.trackSelectionParameters = ex.trackSelectionParameters.buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(o.group.mediaTrackGroup, o.idx)).build()
                                audioMenu = false
                            }.padding(12.dp)
                        )
                    }
                }
            }
        )
    }
}
