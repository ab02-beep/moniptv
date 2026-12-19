package com.moniptv

import android.app.Activity
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Item(val n: String, val i: String?, val c: String, val u: String? = null, val sid: Int? = null)
data class Cat(val id: String, val name: String)
class Data(val items: List<List<Item>>, val cats: List<List<Cat>>, val cred: Triple<String, String, String>?)

class HomeState {
    var tab by mutableIntStateOf(0)
    var inSection by mutableStateOf(false)
    var cat by mutableStateOf("")
    var q by mutableStateOf("")
    var liveUrl by mutableStateOf<String?>(null)
    var fs by mutableStateOf(false)
    var fsLive by mutableStateOf(false)
    var grid by mutableStateOf(LazyGridState())
    var live by mutableStateOf(LazyListState())
    var cats by mutableStateOf(LazyListState())
    fun resetScroll() { grid = LazyGridState(); live = LazyListState() }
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
        Item(it.optString("name"), it.optString("stream_icon"), it.optString("category_id"), "$srv/movie/$u/$p/${it.optString("stream_id")}.$e")
    }
    val ser = list(d[5]) { Item(it.optString("name"), it.optString("cover"), it.optString("category_id"), sid = it.optInt("series_id")) }
    return Data(listOf(live, vod, ser), listOf(cats(d[0]), cats(d[2]), cats(d[4])), Triple(srv, u, p))
}

suspend fun episodes(c: Triple<String, String, String>, sid: Int): List<Pair<String, String>> {
    val (srv, u, p) = c
    val o = JSONObject(http("$srv/player_api.php?username=$u&password=$p&action=get_series_info&series_id=$sid")).optJSONObject("episodes") ?: return emptyList()
    val r = mutableListOf<Pair<String, String>>()
    o.keys().asSequence().sortedBy { it.toIntOrNull() ?: 0 }.forEach { s ->
        val a = o.getJSONArray(s)
        for (k in 0 until a.length()) {
            val e = a.getJSONObject(k)
            val ext = e.optString("container_extension").ifEmpty { "mp4" }
            r += ("S$s · E${e.optString("episode_num")} — ${e.optString("title")}") to "$srv/series/$u/$p/${e.optString("id")}.$ext"
        }
    }
    return r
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

class MainActivity : ComponentActivity() {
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
fun App() {
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("iptv", 0) }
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
    val ex = remember {
        val f = DefaultHttpDataSource.Factory().setUserAgent("VLC/3.0.18").setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(20000).setReadTimeoutMs(30000)
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(f)).build()
    }
    DisposableEffect(Unit) { onDispose { ex.release() } }

    fun start(u: String) { ex.setMediaItem(MediaItem.fromUri(u)); ex.prepare(); ex.playWhenReady = true }
    fun stop() { ex.stop(); ex.clearMediaItems() }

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

    val d = data
    when {
        d != null -> if (hs.fs) {
            FullPlayer(ex) { hs.fs = false; if (!hs.fsLive) stop() }
        } else {
            Home(
                d, hs, ex,
                onLive = { u -> if (hs.liveUrl == u) { hs.fsLive = true; hs.fs = true } else { hs.liveUrl = u; start(u) } },
                onVod = { u -> hs.fsLive = false; hs.fs = true; start(u) },
                onStop = { hs.liveUrl = null; stop() },
                out = { hs.liveUrl = null; hs.inSection = false; stop(); data = null }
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
    val size = if (tv) modifier.size(width = 220.dp, height = 140.dp) else modifier.fillMaxWidth().height(90.dp)
    Box(
        size.tv(sh).clip(sh).background(MaterialTheme.colorScheme.surface).clickable(onClick = click),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = if (tv) 26.sp else 22.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun ChannelRow(it: Item, playing: Boolean, tv: Boolean, click: () -> Unit) {
    val sh = RoundedCornerShape(8.dp)
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).tv(sh).clip(sh)
            .background(if (playing) Color(0xFF2A1215) else Color(0xFF161A26))
            .clickable(onClick = click).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(model = it.i, contentDescription = null, modifier = Modifier.size(if (tv) 56.dp else 40.dp), contentScale = ContentScale.Fit)
        Spacer(Modifier.width(10.dp))
        Text(
            it.n, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = if (tv) 17.sp else 13.sp,
            color = if (playing) MaterialTheme.colorScheme.primary else Color.White
        )
    }
}

@Composable
fun Home(
    d: Data, hs: HomeState, ex: ExoPlayer,
    onLive: (String) -> Unit, onVod: (String) -> Unit, onStop: () -> Unit, out: () -> Unit
) {
    val ctx = LocalContext.current
    val tv = remember { isTv(ctx) }
    val pill = RoundedCornerShape(50)
    var eps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    val sc = rememberCoroutineScope()
    val tab = hs.tab
    val list = remember(tab, hs.cat, hs.q) { d.items[tab].filter { (hs.cat.isEmpty() || it.c == hs.cat) && (hs.q.isEmpty() || it.n.contains(hs.q, true)) } }
    val names = listOf("Direct", "Films", "Séries")
    val labels = listOf("📺 Direct", "🎬 Films", "🍿 Séries")
    val fs = if (tv) 16 else 13

    fun leave() {
        if (hs.liveUrl != null) onStop()
        hs.inSection = false; hs.cat = ""; hs.q = ""
    }
    BackHandler(enabled = hs.inSection) { leave() }

    if (!hs.inSection) {
        val fr = remember { FocusRequester() }
        LaunchedEffect(Unit) { try { fr.requestFocus() } catch (e: Exception) { } }
        val card: @Composable (Int) -> Unit = { i ->
            MenuCard(labels[i], tv, if (i == 0) Modifier.focusRequester(fr) else Modifier) {
                hs.tab = i; hs.cat = ""; hs.q = ""; hs.resetScroll(); hs.cats = LazyListState(); hs.inSection = true
            }
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = if (tv) 0.dp else 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Row { Text("Mon", fontSize = 44.sp, fontWeight = FontWeight.Bold); Text("IPTV", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.height(28.dp))
            if (tv) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { for (i in 0..2) card(i) }
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { for (i in 0..2) card(i) }
            Spacer(Modifier.height(20.dp))
            TextButton(out, Modifier.tv(pill)) { Text("Quitter") }
        }
    } else {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.width(if (tv) 260.dp else 150.dp).fillMaxHeight().background(Color(0xFF10131D)).padding(8.dp)) {
                Button(
                    onClick = { leave() }, modifier = Modifier.fillMaxWidth().tv(pill),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = Color.White)
                ) { Text("◀ Menu", maxLines = 1) }
                Spacer(Modifier.height(10.dp))
                Text(names[tab].uppercase(), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp))
                Text("CATÉGORIES", fontSize = 11.sp, color = Color(0xFF8B90A3), modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp))
                LazyColumn(Modifier.weight(1f), state = hs.cats) {
                    item { CatRow("Toutes", hs.cat.isEmpty(), fs) { hs.cat = ""; hs.resetScroll() } }
                    items(d.cats[tab]) { c -> CatRow(c.name, hs.cat == c.id, fs) { hs.cat = c.id; hs.resetScroll() } }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val lu = hs.liveUrl
                if (tab == 0 && lu != null) {
                    val psh = RoundedCornerShape(8.dp)
                    Box(
                        Modifier.fillMaxWidth(if (tv) 0.4f else 1f).padding(8.dp).aspectRatio(16 / 9f).clip(psh).background(Color.Black)
                    ) {
                        AndroidView({
                            PlayerView(it).apply { player = ex; useController = false; isFocusable = false; keepScreenOn = true }
                        }, Modifier.fillMaxSize())
                        Box(Modifier.fillMaxSize().tv(psh).clickable { hs.fsLive = true; hs.fs = true })
                    }
                }
                OutlinedTextField(
                    hs.q, { hs.q = it; hs.resetScroll() }, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    placeholder = { Text("Rechercher…") }, singleLine = true
                )
                if (tab == 0) {
                    LazyColumn(Modifier.fillMaxSize(), state = hs.live, contentPadding = PaddingValues(8.dp)) {
                        items(list) { it ->
                            ChannelRow(it, it.u != null && it.u == hs.liveUrl, tv) { it.u?.let { u -> onLive(u) } }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        GridCells.Adaptive(if (tv) 150.dp else 90.dp), Modifier.fillMaxSize(), state = hs.grid,
                        contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(list) { it ->
                            Column(Modifier.tv().clickable {
                                if (it.u != null) onVod(it.u)
                                else it.sid?.let { s -> sc.launch { eps = try { episodes(d.cred!!, s) } catch (e: Exception) { emptyList() } } }
                            }) {
                                AsyncImage(
                                    model = it.i, contentDescription = null,
                                    modifier = Modifier.fillMaxWidth().aspectRatio(0.67f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF161A26)),
                                    contentScale = ContentScale.Crop
                                )
                                Text(it.n, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = if (tv) 15.sp else 11.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    eps?.let { e ->
        AlertDialog(
            onDismissRequest = { eps = null },
            confirmButton = { TextButton({ eps = null }) { Text("Fermer") } },
            title = { Text("Épisodes") },
            text = {
                if (e.isEmpty()) Text("Aucun épisode trouvé")
                else LazyColumn { items(e) { (t, u) -> Text(t, Modifier.fillMaxWidth().tv().clickable { eps = null; onVod(u) }.padding(12.dp), fontSize = 14.sp) } }
            }
        )
    }
}

@Composable
fun FullPlayer(ex: ExoPlayer, onBack: () -> Unit) {
    val ctx = LocalContext.current
    DisposableEffect(Unit) {
        val a = ctx as? Activity
        a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose { a?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    BackHandler(onBack = onBack)
    AndroidView({
        PlayerView(it).apply {
            player = ex; keepScreenOn = true
            isFocusable = true; isFocusableInTouchMode = true; requestFocus()
        }
    }, Modifier.fillMaxSize().background(Color.Black))
}
