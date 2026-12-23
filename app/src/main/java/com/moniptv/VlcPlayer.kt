package com.moniptv

import android.net.Uri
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
import kotlinx.coroutines.delay
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout
import kotlin.math.abs

@Composable
fun VlcPlayer(url: String, startMs: Long, title: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val lib = remember { LibVLC(ctx, arrayListOf("--network-caching=3000", "--http-user-agent=VLC/3.0.18")) }
    val mp = remember { MediaPlayer(lib) }
    val fr = remember { FocusRequester() }
    var pos by remember { mutableLongStateOf(0L) }
    var len by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    var err by remember { mutableStateOf("") }
    var pending by remember { mutableIntStateOf(0) }
    var showUi by remember { mutableStateOf(true) }
    var token by remember { mutableIntStateOf(0) }
    var audioMenu by remember { mutableStateOf(false) }
    var hw by remember { mutableStateOf(false) }

    fun load(startAt: Long) {
        mp.stop()
        val m = Media(lib, Uri.parse(url))
        m.setHWDecoderEnabled(hw, false)
        if (startAt > 5000) m.addOption(":start-time=${startAt / 1000}")
        mp.setMedia(m)
        m.release()
        mp.play()
    }
    fun switchDecode() { val at = mp.time; hw = !hw; load(at) }

    DisposableEffect(Unit) {
        mp.setEventListener(MediaPlayer.EventListener { e ->
            when (e.type) {
                MediaPlayer.Event.EncounteredError -> err = "Lecture impossible, même avec le moteur intégré."
                MediaPlayer.Event.Playing -> { playing = true; err = "" }
                MediaPlayer.Event.Paused -> playing = false
            }
        })
        load(startMs)
        onDispose {
            mp.setEventListener(null)
            mp.stop()
            mp.detachViews()
            mp.release()
            lib.release()
        }
    }
    LaunchedEffect(Unit) { while (true) { pos = mp.time; len = mp.length; delay(400) } }
    LaunchedEffect(token) { showUi = true; delay(4000); showUi = false }
    LaunchedEffect(audioMenu) { if (!audioMenu) { try { fr.requestFocus() } catch (e: Exception) { } } }

    val seekable = len > 0
    fun poke() { token++ }
    fun seekBy(sec: Int) { mp.setTime((mp.time + sec * 1000L).coerceIn(0L, if (len > 0) len else Long.MAX_VALUE)) }
    fun toggle() { if (mp.isPlaying) mp.pause() else mp.play() }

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
                        if (pending != 0) { seekBy(pending); pending = 0 } else toggle()
                        poke(); true
                    }
                    Key.DirectionUp -> { audioMenu = true; true }
                    Key.DirectionDown -> { switchDecode(); poke(); true }
                    Key.MediaPlayPause -> { toggle(); poke(); true }
                    else -> false
                }
            }
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { poke() }
    ) {
        AndroidView(
            { c ->
                VLCVideoLayout(c).also {
                    it.isFocusable = false
                    mp.attachViews(it, null, false, false)
                    mp.setVideoScale(MediaPlayer.ScaleType.SURFACE_BEST_FIT)
                }
            },
            Modifier.fillMaxSize()
        )
        if (showUi || pending != 0 || !playing || err.isNotEmpty()) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(16.dp)) {
                if (err.isNotEmpty()) Text(err, color = Color(0xFFFF6B6B), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                if (title.isNotEmpty()) Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Moteur intégré · décodage " + (if (hw) "matériel" else "logiciel"),
                    color = Color(0xFF8B90A3), fontSize = 12.sp
                )
                if (seekable) {
                    LinearProgressIndicator(progress = { (pos.toFloat() / len).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    val target = (pos + pending * 1000L).coerceIn(0L, len)
                    Text(
                        if (pending != 0) "${fmt(pos)} → ${fmt(target)}  (${if (pending > 0) "+" else "−"}${abs(pending)} s)  ·  OK pour valider"
                        else "${fmt(pos)} / ${fmt(len)}",
                        color = Color.White, fontSize = 14.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (seekable) TextButton({ seekBy(-30); poke() }) { Text("−30 s", color = Color.White) }
                    TextButton({ toggle(); poke() }) { Text(if (playing) "⏸" else "▶", color = Color.White) }
                    if (seekable) TextButton({ seekBy(30); poke() }) { Text("+30 s", color = Color.White) }
                    TextButton({ audioMenu = true }) { Text("Audio", color = Color.White) }
                    TextButton({ switchDecode(); poke() }) { Text("Décodage : " + (if (hw) "matériel" else "logiciel"), color = Color.White) }
                }
                Text("◀ ▶ ±30 s · OK valider · ▲ Audio · ▼ Changer de décodage", color = Color(0xFF8B90A3), fontSize = 12.sp)
            }
        }
    }

    if (audioMenu) {
        val opts = mp.audioTracks?.toList()?.filter { it.id >= 0 } ?: emptyList()
        val curId = mp.audioTrack
        AlertDialog(
            onDismissRequest = { audioMenu = false },
            confirmButton = { TextButton({ audioMenu = false }) { Text("Fermer") } },
            title = { Text("Langue audio") },
            text = {
                if (opts.isEmpty()) Text("Aucune autre piste audio dans ce flux")
                else LazyColumn {
                    items(opts) { o ->
                        Text(
                            (if (o.id == curId) "✔ " else "") + o.name,
                            Modifier.fillMaxWidth().tv().clickable { mp.setAudioTrack(o.id); audioMenu = false }.padding(12.dp)
                        )
                    }
                }
            }
        )
    }
}
