package com.moniptv

import android.app.Activity
import android.content.SharedPreferences
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.mediarouter.app.MediaRouteButton
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs

data class Item(
    val n: String, val i: String?, val c: String, val u: String? = null, val sid: Int? = null,
    val id: String? = null, val rating: Double = 0.0, val added: Long = 0L
)
data class Cat(val id: String, val name: String)
data class Ep(val season: Int, val num: Int, val title: String, val url: String)
data class Info(val plot: String, val rating: String, val meta: String, val eps: List<Ep>)
class Data(val items: List<List<Item>>, val cats: List<List<Cat>>, val cred: Triple<String, String, String>?)
class Hist(val type: String, val title: String, val sub: String, val img: String, val url: String, val ts: Long)

class HomeState {
    var tab by mutableIntStateOf(0)
    var inSection by mutableStateOf(false)
    var cat by mutableStateOf("")
    var q by mutableStateOf("")
    var sort by mutableIntStateOf(0)
    var liveUrl by mutableStateOf<String?>(null)
    var fs by mutableStateOf(false)
    var fsLive by mutableStateOf(false)
    var detail by mutableStateOf<Item?>(null)
    var info by mutableStateOf<Info?>(null)
    var epList by mutableStateOf<List<Ep>>(emptyList())
    var epIndex by mutableIntStateOf(-1)
    var epSeries by mutableStateOf("")
    var epImage by mutableStateOf("")
    var curTitle by mutableStateOf("")
    var curImg by mutableStateOf("")
    var curUrl by mutableStateOf<String?>(null)
    var err by mutableStateOf("")
    var castName by mutableStateOf("")
    var grid by mutableStateOf(LazyGridState())
    var live by mutableStateOf(LazyListState())
    var cats by mutableStateOf(LazyListState())
    fun resetScroll() { grid = LazyGridState(); live = LazyListState() }
}

fun mediaItemFor(u: String, cast: Boolean): MediaItem {
    val path = u.substringBefore('?').lowercase()
    val mt = when {
        path.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        path.endsWith(".mp4") || path.endsWith(".m4v") -> MimeTypes.VIDEO_MP4
        path.endsWith(".mkv") -> MimeTypes.VIDEO_MATROSKA
        path.endsWith(".webm") -> MimeTypes.VIDEO_WEBM
        path.endsWith(".ts") -> MimeTypes.VIDEO_MP2T
        cast -> MimeTypes.VIDEO_MP4
        else -> null
    }
    val b = MediaItem.Builder().setUri(u)
    if (mt != null) b.setMimeType(mt)
    return b.build()
}

fun errHint(e: PlaybackException): String {
    val f = (e as? ExoPlaybackException)?.rendererFormat
    val det = if (f != null) " [" + (f.sampleMimeType ?: "?") + (if (f.width > 0) " ${f.width}x${f.height}" else "") + "]" else ""
    val msg = when (e.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "Cet appareil ne sait pas décoder cette vidéo (codec ou résolution)."
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Problème de connexion au serveur."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Le serveur a refusé la vidéo."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "Format de fichier non reconnu."
        PlaybackException.ERROR_CODE_REMOTE_ERROR -> "La Chromecast n'a pas pu lire cette vidéo (format non géré ou lien refusé)."
        else -> "Erreur de lecture."
    }
    return "$msg (${e.errorCodeName})$det"
}

fun loadHist(h: SharedPreferences): List<Hist> {
    val a = try { JSONArray(h.getString("l", "[]")) } catch (e: Exception) { JSONArray() }
    return (0 until a.length()).map {
        val o = a.getJSONObject(it)
        Hist(o.optString("t"), o.optString("n"), o.optString("s"), o.optString("i"), o.optString("u"), o.optLong("ts"))
    }
}

fun addHist(h: SharedPreferences, e: Hist) {
    val old = loadHist(h).filter { if (e.type == "episode") !(it.type == "episode" && it.title == e.title) else it.url != e.url }
    val a = JSONArray()
    (listOf(e) + old).take(30).forEach {
        a.put(JSONObject().put("t", it.type).put("n", it.title).put("s", it.sub).put("i", it.img).put("u", it.url).put("ts", it.ts))
    }
    h.edit().putString("l", a.toString()).apply()
}

suspend fun http(u: String): String = withContext(Dispatchers.IO) {
    val c = URL(u).openConnection() as HttpURLConnection
    c.setRequestProperty("User-Agent", "VLC/3.0.18")
    c.connectTimeout = 20000; c.readTimeout = 60000; c.instanceFollowRedirects = true
    c.inputStream.bufferedReader().use { it.readText() }
}

fun cats(a: JSONArray) = (0 until a.length()).map { val o = a.getJSONObject(it); Cat(o.optString("category_id"), o.optString("category_name")) }

suspend fun xtream(srv: String, u: String, p: String): Data {
    val base = "$srv/player_api.php?username=$u&password=$p"
    val auth = JSONObject(http(base)).optJSONObject("user_info")?.optString("auth")
    if (auth != "1") throw Exception("Identifiants refusés")
    val d = coroutineScope {
        listOf("get_live_categories", "get_live_streams", "get_vod_categories", "get_vod_streams", "get_series_categories", "get_series")
            .map { async { JSONArray(http("$base&action=$it")) } }.awaitAll()
    }
    fun list(a: JSONArray, f: (JSONObject) -> Item) = (0 until a.length()).map { f(a.getJSONObject(it)) }
    val live = list(d[1]) { Item(it.optString("name"), it.optString("stream_icon"), it.optString("category_id"), "$srv/live/$u/$p/${it.optString("stream_id")}.m3u8") }
    val vod = list(d[3]) {
        val e = it.optString("container_extension").ifEmpty { "mp4" }
        Item(
            it.optString("name"), it.optString("stream_icon"), it.optString("category_id"),
            "$srv/movie/$u/$p/${it.optString("stream_id")}.$e", id = it.optString("stream_id"),
            rating = it.optString("rating").toDoubleOrNull() ?: 0.0,
            added = it.optString("added").toLongOrNull() ?: 0L
        )
    }
    val ser = list(d[5]) {
        Item(
            it.optString("name"), it.optString("cover"), it.optString("category_id"), sid = it.optInt("series_id"),
            rating = it.optString("rating").toDoubleOrNull() ?: 0.0,
            added = it.optString("last_modified").toLongOrNull() ?: 0L
        )
    }
    return Data(listOf(live, vod, ser), listOf(cats(d[0]), cats(d[2]), cats(d[4])), Triple(srv, u, p))
}

fun parseEps(c: Triple<String, String, String>, o: JSONObject?): List<Ep> {
    if (o == null) return emptyList()
    val (srv, u, p) = c
    val r = mutableListOf<Ep>()
    o.keys().forEach { s ->
        val a = o.getJSONArray(s)
        for (k in 0 until a.length()) {
            val e = a.getJSONObject(k)
            val ext = e.optString("container_extension").ifEmpty { "mp4" }
            r += Ep(
                s.toIntOrNull() ?: 0, e.optString("episode_num").toIntOrNull() ?: (k + 1), e.optString("title"),
                "$srv/series/$u/$p/${e.optString("id")}.$ext"
            )
        }
    }
    return r.sortedWith(compareBy({ it.season }, { it.num }))
}

fun meta(i: JSONObject?): String {
    if (i == null) return ""
    return listOf(i.optString("genre"), i.optString("releasedate").ifEmpty { i.optString("releaseDate") }, i.optString("duration"))
        .filter { it.isNotBlank() && it != "null" }.joinToString(" · ")
}

suspend fun loadInfo(c: Triple<String, String, String>?, item: Item): Info {
    if (c == null) return Info("", "", "", emptyList())
    val (srv, u, p) = c
    val base = "$srv/player_api.php?username=$u&password=$p&action="
    fun clean(s: String?) = if (s == null || s == "null") "" else s
    return if (item.sid != null) {
        val j = JSONObject(http(base + "get_series_info&series_id=${item.sid}"))
        val i = j.optJSONObject("info")
        Info(clean(i?.optString("plot")), clean(i?.optString("rating")), meta(i), parseEps(c, j.optJSONObject("episodes")))
    } else {
        val j = JSONObject(http(base + "get_vod_info&vod_id=${item.id}"))
        val i = j.optJSONObject("info")
        Info(clean(i?.optString("plot") ?: i?.optString("description")), clean(i?.optString("rating")), meta(i), emptyList())
    }
}

fun m3u(t: String): Data {
    val L = List(3) { mutableListOf<Item>() }
    val G = List(3) { linkedSetOf<String>() }
    var n = ""; var ic: String? = null; var c = ""; var has = false
    val reLogo = Regex("tvg-logo=\"([^\"]*)\""); val reGrp = Regex("group-title=\"([^\"]*)\"")
    for (ln in t.lineSequence()) {
        if (ln.startsWith("#EXTINF")) {
            n = ln.substringAfterLast(',').trim()
            ic = reLogo.find(ln)?.groupValues?.get(1)
            c = reGrp.find(ln)?.groupValues?.get(1) ?: "Autres"
            has = true
        } else if (has && ln.isNotBlank() && !ln.startsWith("#")) {
            val u = ln.trim()
            val k = if ("/series/" in u) 2 else if ("/movie/" in u) 1 else 0
            G[k] += c; L[k] += Item(n, ic, c, u); has = false
        }
    }
    if (L.all { it.isEmpty() }) throw Exception("Liste M3U vide ou invalide")
    return Data(L, G.map { s -> s.map { Cat(it, it) } }, null)
}

fun fmt(ms: Long): String {
    val s = ms / 1000; val h = s / 3600; val m = (s % 3600) / 60; val x = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, x) else "%02d:%02d".format(m, x)
}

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

class MainActivity : FragmentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFE50914), background = Color(0xFF0B0D14), surface = Color(0xFF161A26))) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Intro { App() } }
            }
        }
    }
}

@Composable
fun CastButton() {
    AndroidView(
        factory = { c -> MediaRouteButton(c).also { CastButtonFactory.setUpMediaRouteButton(c.applicationContext, it) } },
        modifier = Modifier.size(48.dp)
    )
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("iptv", 0) }
    val res = remember { ctx.getSharedPreferences("resume", 0) }
    val hist = remember { ctx.getSharedPreferences("history", 0) }
    val sc = rememberCoroutineScope()
    var data by remember { mutableStateOf<Data?>(null) }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(sp.getString("mode", "x")!!) }
    var srv by remember { mutableStateOf(sp.getString("srv", "")!!) }
    var usr by remember { mutableStateOf(sp.getString("usr", "")!!) }
    var pwd by remember { mutableStateOf(sp.getString("pwd", "")!!) }
    var murl by remember { mutableStateOf(sp.getString("m3u", "")!!) }
    val pill = RoundedCornerShape(50)
    val hs = remember { HomeState() }
    val local = remember {
        val f = DefaultHttpDataSource.Factory().setUserAgent("VLC/3.0.18").setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(20000).setReadTimeoutMs(30000)
        val rf = DefaultRenderersFactory(ctx)
            .setEnableDecoderFallback(true)
            .forceDisableMediaCodecAsynchronousQueueing()
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        ExoPlayer.Builder(ctx, rf).setMediaSourceFactory(DefaultMediaSourceFactory(f)).build()
    }
    val onTv = remember { isTv(ctx) }
    val castCtx = remember { if (onTv) null else try { CastContext.getSharedInstance(ctx) } catch (e: Throwable) { null } }
    val castPlayer = remember { try { castCtx?.let { CastPlayer(it) } } catch (e: Throwable) { null } }
    var cur by remember { mutableStateOf<Player>(local) }

    fun switchTo(np: Player) {
        val old = cur
        if (old === np) return
        val item = old.currentMediaItem
        val pos = old.currentPosition
        val play = old.playWhenReady
        old.stop(); old.clearMediaItems()
        cur = np
        if (item != null) {
            val u = item.localConfiguration?.uri?.toString()
            val mi = if (u != null) mediaItemFor(u, np === castPlayer) else item
            np.setMediaItem(mi, pos); np.prepare(); np.playWhenReady = play
        }
    }

    DisposableEffect(Unit) { onDispose { local.release() } }
    DisposableEffect(castPlayer) {
        val cp = castPlayer
        if (cp != null) {
            cp.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    hs.castName = castCtx?.sessionManager?.currentCastSession?.castDevice?.friendlyName ?: "la TV"
                    switchTo(cp)
                }
                override fun onCastSessionUnavailable() { hs.castName = ""; switchTo(local) }
            })
        }
        onDispose { cp?.setSessionAvailabilityListener(null); cp?.release() }
    }
    DisposableEffect(cur) {
        val l = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) { hs.err = errHint(e) }
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) hs.err = "" }
        }
        cur.addListener(l)
        onDispose { cur.removeListener(l) }
    }

    fun saveRes() {
        val u = hs.curUrl ?: return
        if (hs.fsLive || u == hs.liveUrl) return
        val dur = cur.duration; val pos = cur.currentPosition
        if (dur <= 0 || cur.isCurrentMediaItemLive) return
        if (pos < 5000 || pos > dur - 30000) res.edit().remove("pos:$u").apply()
        else res.edit().putLong("pos:$u", pos).putLong("dur:$u", dur).apply()
    }
    fun record(type: String, title: String, sub: String, img: String, url: String) {
        if (title.isNotBlank()) addHist(hist, Hist(type, title, sub, img, url, System.currentTimeMillis()))
    }
    fun start(u: String, resume: Boolean) {
        val p = if (resume) res.getLong("pos:$u", 0L) else 0L
        hs.curUrl = u; hs.err = ""
        cur.setMediaItem(mediaItemFor(u, cur === castPlayer), if (p > 5000) p else 0L)
        cur.prepare(); cur.playWhenReady = true
    }
    fun stop() { cur.stop(); cur.clearMediaItems(); hs.err = "" }
    fun playEp(i: Int) {
        val e = hs.epList.getOrNull(i) ?: return
        saveRes()
        hs.epIndex = i
        res.edit().putString("last:" + hs.epSeries, e.url).apply()
        record("episode", hs.epSeries, "S${e.season} E${e.num}", hs.epImage, e.url)
        hs.fsLive = false; hs.fs = true
        start(e.url, true)
    }

    val lo = LocalLifecycleOwner.current
    DisposableEffect(lo) {
        val ob = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_STOP) { saveRes(); if (cur === local) cur.pause() }
        }
        lo.lifecycle.addObserver(ob)
        onDispose { lo.lifecycle.removeObserver(ob) }
    }

    fun connect(uri: Uri? = null) {
        sc.launch {
            busy = true; err = ""
            try {
                data = if (mode == "x") xtream(srv.trim().trimEnd('/'), usr.trim(), pwd.trim())
                else m3u(if (uri != null) withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.bufferedReader().readText() } else http(murl.trim()))
                sp.edit().putString("mode", mode).putString("srv", srv).putString("usr", usr).putString("pwd", pwd).putString("m3u", murl).apply()
            } catch (e: Exception) { err = "Échec : ${e.message}" }
            busy = false
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) { mode = "m"; connect(it) } }
    LaunchedEffect(Unit) { if (mode == "x" && srv.isNotEmpty() && usr.isNotEmpty()) connect() else if (mode == "m" && murl.isNotEmpty()) connect() }

    val castOk = castPlayer != null
    val d = data
    when {
        d != null -> if (hs.fs) {
            val c = hs.epList.getOrNull(hs.epIndex)
            FullPlayer(
                cur,
                title = if (c != null) "${hs.epSeries} · S${c.season} E${c.num}" else "",
                hasNext = hs.epIndex >= 0 && hs.epIndex < hs.epList.size - 1,
                hasPrev = hs.epIndex > 0,
                error = hs.err,
                castOk = castOk, castName = hs.castName,
                onRetry = { hs.curUrl?.let { start(it, true) } },
                onNext = { playEp(hs.epIndex + 1) },
                onPrev = { playEp(hs.epIndex - 1) },
                onTick = { saveRes() },
                onBack = { saveRes(); hs.fs = false; if (!hs.fsLive) stop() }
            )
        } else {
            Home(
                d, hs, cur, res, castOk,
                onLive = { u -> if (hs.liveUrl == u) { hs.fsLive = true; hs.fs = true } else { hs.liveUrl = u; start(u, false) } },
                onVod = { u ->
                    hs.epList = emptyList(); hs.epIndex = -1; hs.fsLive = false; hs.fs = true
                    record("movie", hs.curTitle, "", hs.curImg, u)
                    start(u, true)
                },
                onEpisode = { l, i, name -> hs.epList = l; hs.epSeries = name; playEp(i) },
                onStop = { hs.liveUrl = null; stop() },
                out = { hs.liveUrl = null; hs.inSection = false; hs.detail = null; hs.info = null; stop(); data = null }
            )
        }
        else -> Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Row { Text("Mon", fontSize = 36.sp); Text("IPTV", fontSize = 36.sp, color = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((k, t) in listOf("x" to "Xtream Codes", "m" to "M3U")) Button(
                    onClick = { mode = k }, modifier = Modifier.weight(1f).tv(pill),
                    colors = ButtonDefaults.buttonColors(containerColor = if (mode == k) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, contentColor = Color.White)
                ) { Text(t) }
            }
            Spacer(Modifier.height(12.dp))
            if (mode == "x") {
                OutlinedTextField(srv, { srv = it }, Modifier.fillMaxWidth(), label = { Text("Serveur (http://exemple.com:8080)") }, singleLine = true)
                OutlinedTextField(usr, { usr = it }, Modifier.fillMaxWidth(), label = { Text("Utilisateur") }, singleLine = true)
                OutlinedTextField(pwd, { pwd = it }, Modifier.fillMaxWidth(), label = { Text("Mot de passe") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            } else {
                OutlinedTextField(murl, { murl = it }, Modifier.fillMaxWidth(), label = { Text("URL de la liste M3U") }, singleLine = true)
                TextButton({ pick.launch("*/*") }, Modifier.tv(pill)) { Text("…ou choisir un fichier M3U") }
            }
            Spacer(Modifier.height(12.dp))
            Button({ connect() }, Modifier.fillMaxWidth().tv(pill), enabled = !busy) { Text(if (busy) "Chargement…" else "Se connecter") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            if (err.isNotEmpty()) Text(err, color = Color(0xFFFF6B6B), modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun CatRow(name: String, on: Boolean, fs: Int, click: () -> Unit) {
    val sh = RoundedCornerShape(8.dp)
    Text(
        name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = fs.sp,
        color = if (on) Color.White else Color(0xFFB0B5C8),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).tv(sh).clip(sh)
            .background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(onClick = click).padding(horizontal = 10.dp, vertical = 10.dp)
    )
}

@Composable
fun MenuCard(label: String, tv: Boolean, modifier: Modifier = Modifier, click: () -> Unit) {
    val sh = RoundedCornerShape(16.dp)
    val size = if (tv) modifier.size(width = 200.dp, height = 140.dp) else modifier.fillMaxWidth().height(76.dp)
    Box(
        size.tv(sh).clip(sh).background(MaterialTheme.colorScheme.surface).clickable(onClick = click),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = if (tv) 24.sp else 21.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun ChannelRow(item: Item, playing: Boolean, tv: Boolean, click: () -> Unit) {
    val sh = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).tv(sh).clip(sh)
            .background(if (playing) Color(0xFF2A1215) else Color(0xFF161A26))
            .clickable(onClick = click).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(model = item.i, contentDescription = null, modifier = Modifier.size(if (tv) 56.dp else 40.dp), contentScale = ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Text(
            item.n, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = if (tv) 17.sp else 13.sp,
            color = if (playing) MaterialTheme.colorScheme.primary else Color.White
        )
    }
}

@Composable
fun Recents(
    hist: List<Hist>, res: SharedPreferences, tv: Boolean,
    onOpen: (Hist) -> Unit, onClear: () -> Unit, onBack: () -> Unit
) {
    val pill = RoundedCornerShape(50)
    val sh = RoundedCornerShape(10.dp)
    val gold = Color(0xFFFFC107)
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = onBack, modifier = Modifier.tv(pill),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = Color.White)
            ) { Text("◀ Menu", maxLines = 1) }
            Text("RÉCENTS", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            if (hist.isNotEmpty()) TextButton(onClear, Modifier.tv(pill)) { Text("Effacer") }
        }
        if (hist.isEmpty()) {
            Text("Rien pour l'instant. Les films et séries que tu regardes apparaîtront ici.", color = Color(0xFF8B90A3), modifier = Modifier.padding(16.dp))
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(hist) { e ->
                    val pos = res.getLong("pos:" + e.url, 0L)
                    val dur = res.getLong("dur:" + e.url, 0L)
                    val partial = pos > 5000 && dur > 0
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp).tv(sh).clip(sh).background(Color(0xFF161A26))
                            .clickable { onOpen(e) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = e.img.ifEmpty { null }, contentDescription = null,
                            modifier = Modifier.width(if (tv) 80.dp else 56.dp).aspectRatio(0.67f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF0B0D14)),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, fontSize = if (tv) 18.sp else 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (e.sub.isNotEmpty()) Text(e.sub, fontSize = 13.sp, color = Color(0xFFB0B5C8))
                            if (partial) {
                                LinearProgressIndicator(progress = { (pos.toFloat() / dur).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                                Text("À continuer · ${fmt(pos)} / ${fmt(dur)}", fontSize = 12.sp, color = gold, modifier = Modifier.padding(top = 2.dp))
                            } else {
                                Text("Terminé", fontSize = 12.sp, color = Color(0xFF8B90A3), modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DetailScreen(
    item: Item, info: Info?, tv: Boolean, notes: SharedPreferences, res: SharedPreferences,
    onPlay: (String) -> Unit, onEpisode: (List<Ep>, Int) -> Unit, onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val gold = Color(0xFFFFC107)
    val pill = RoundedCornerShape(50)
    val key = "n:" + item.n
    var mine by remember { mutableIntStateOf(notes.getInt(key, 0)) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { try { fr.requestFocus() } catch (e: Exception) { } }

    val eps = info?.eps ?: emptyList()
    val seasons = eps.map { it.season }.distinct().sorted()
    val lastUrl = res.getString("last:" + item.n, null)
    val lastIdx = if (lastUrl != null) eps.indexOfFirst { it.url == lastUrl } else -1
    var seasonSel by remember { mutableStateOf<Int?>(null) }
    val cur = seasonSel ?: (if (lastIdx >= 0) eps[lastIdx].season else seasons.firstOrNull())
    val shown = eps.filter { it.season == cur }

    Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        AsyncImage(
            model = item.i, contentDescription = null,
            modifier = Modifier.width(if (tv) 240.dp else 110.dp).aspectRatio(0.67f).clip(RoundedCornerShape(12.dp)).background(Color(0xFF161A26)),
            contentScale = ContentScale.Crop
        )
        LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
            item {
                Text(item.n, fontSize = if (tv) 28.sp else 18.sp, fontWeight = FontWeight.Bold)
                val r = info?.rating?.toDoubleOrNull()
                if (r != null && r > 0) Text("★ $r / 10", color = gold, fontSize = if (tv) 18.sp else 14.sp, modifier = Modifier.padding(top = 4.dp))
                if (info != null && info.meta.isNotEmpty()) Text(info.meta, color = Color(0xFF8B90A3), fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        info == null -> "Chargement…"
                        info.plot.isBlank() -> "Pas de résumé disponible."
                        else -> info.plot
                    },
                    fontSize = if (tv) 16.sp else 13.sp
                )
                Spacer(Modifier.height(14.dp))
                Text("MA NOTE", fontSize = 11.sp, color = Color(0xFF8B90A3))
                Row {
                    for (n in 1..5) Text(
                        if (n <= mine) "★" else "☆", fontSize = 32.sp, color = gold,
                        modifier = Modifier.tv(CircleShape).clickable {
                            mine = if (mine == n) 0 else n
                            notes.edit().putInt(key, mine).apply()
                        }.padding(6.dp)
                    )
                }
                if (item.u != null) {
                    val saved = res.getLong("pos:" + item.u, 0L)
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button({ onPlay(item.u) }, Modifier.tv(pill).focusRequester(fr)) {
                            Text(if (saved > 5000) "▶ Reprendre à ${fmt(saved)}" else "▶ Lecture")
                        }
                        if (saved > 5000) OutlinedButton({ res.edit().remove("pos:" + item.u).apply(); onPlay(item.u) }, Modifier.tv(pill)) {
                            Text("Depuis le début")
                        }
                    }
                }
                if (item.sid != null) {
                    if (lastIdx >= 0) {
                        val e = eps[lastIdx]
                        Spacer(Modifier.height(10.dp))
                        Button({ onEpisode(eps, lastIdx) }, Modifier.tv(pill).focusRequester(fr)) { Text("▶ Reprendre : S${e.season} E${e.num}") }
                    }
                    if (seasons.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        Text("SAISON", fontSize = 11.sp, color = Color(0xFF8B90A3))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                            items(seasons) { s ->
                                Button(
                                    onClick = { seasonSel = s }, modifier = Modifier.tv(pill),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (s == cur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                        contentColor = Color.White
                                    )
                                ) { Text(if (s == 0) "Spéciaux" else "Saison $s", maxLines = 1) }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("ÉPISODES", fontSize = 11.sp, color = Color(0xFF8B90A3))
                }
            }
            if (item.sid != null) {
                items(shown) { e ->
                    val sv = res.getLong("pos:" + e.url, 0L)
                    Text(
                        "E${e.num} — ${e.title}" + if (sv > 5000) "   ⏵ ${fmt(sv)}" else "",
                        Modifier.fillMaxWidth().padding(vertical = 2.dp).tv().clickable { onEpisode(eps, eps.indexOf(e)) }.padding(12.dp),
                        fontSize = 14.sp
                    )
                }
            }
        }
    }
}

@Composable
fun Home(
    d: Data, hs: HomeState, ex: Player, res: SharedPreferences, castOk: Boolean,
    onLive: (String) -> Unit, onVod: (String) -> Unit, onEpisode: (List<Ep>, Int, String) -> Unit,
    onStop: () -> Unit, out: () -> Unit
) {
    val ctx = LocalContext.current
    val tv = remember { isTv(ctx) }
    val notes = remember { ctx.getSharedPreferences("notes", 0) }
    val histPrefs = remember { ctx.getSharedPreferences("history", 0) }
    var histTick by remember { mutableIntStateOf(0) }
    val pill = RoundedCornerShape(50)
    val gold = Color(0xFFFFC107)
    val sc = rememberCoroutineScope()
    val tab = hs.tab
    val list = remember(tab, hs.cat, hs.q, hs.sort, hs.detail) {
        if (tab > 2) emptyList<Item>() else {
            val base = d.items[tab].filter { (hs.cat.isEmpty() || it.c == hs.cat) && (hs.q.isEmpty() || it.n.contains(hs.q, true)) }
            when (hs.sort) {
                1 -> base.sortedByDescending { it.rating }
                2 -> base.sortedByDescending { notes.getInt("n:" + it.n, 0) }
                3 -> base.sortedByDescending { it.added }
                else -> base
            }
        }
    }
    val names = listOf("Direct", "Films", "Séries", "Récents")
    val labels = listOf("📺 Direct", "🎬 Films", "🍿 Séries", "⏯ Récents")
    val sortNames = listOf("Par défaut", "Meilleure note", "Mes notes", "Ajouts récents")
    val fs = if (tv) 16 else 13

    fun leave() {
        if (hs.liveUrl != null) onStop()
        hs.inSection = false; hs.cat = ""; hs.q = ""
    }
    BackHandler(enabled = hs.inSection && hs.detail == null) { leave() }

    val dt = hs.detail
    if (dt != null) {
