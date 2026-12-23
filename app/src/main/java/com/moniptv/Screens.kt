package com.moniptv

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.*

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
        DetailScreen(
            dt, hs.info, tv, notes, res,
            onPlay = { u -> hs.curTitle = dt.n; hs.curImg = dt.i ?: ""; onVod(u) },
            onEpisode = { l, i -> hs.epImage = dt.i ?: ""; onEpisode(l, i, dt.n) },
            onBack = { hs.detail = null; hs.info = null }
        )
    } else if (!hs.inSection) {
        val fr = remember { FocusRequester() }
        LaunchedEffect(Unit) { try { fr.requestFocus() } catch (e: Exception) { } }
        val card: @Composable (Int) -> Unit = { i ->
            MenuCard(labels[i], tv, if (i == 0) Modifier.focusRequester(fr) else Modifier) {
                hs.tab = i; hs.cat = ""; hs.q = ""; hs.sort = 0; hs.resetScroll(); hs.cats = LazyListState(); hs.inSection = true
            }
        }
        Column(
            Modifier.fillMaxSize().padding(horizontal = if (tv) 0.dp else 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mon", fontSize = 44.sp, fontWeight = FontWeight.Bold)
                Text("IPTV", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                if (castOk) { Spacer(Modifier.width(12.dp)); CastButton() }
            }
            if (hs.castName.isNotEmpty()) Text("Diffusion vers ${hs.castName}", fontSize = 13.sp, color = gold)
            Spacer(Modifier.height(24.dp))
            if (tv) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { for (i in 0..3) card(i) }
            else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { for (i in 0..3) card(i) }
            Spacer(Modifier.height(16.dp))
            TextButton(out, Modifier.tv(pill)) { Text("Quitter") }
        }
    } else if (tab == 3) {
        val hist = remember(histTick) { loadHist(histPrefs) }
        Recents(
            hist, res, tv,
            onOpen = { e ->
                if (e.type == "movie") {
                    hs.curTitle = e.title; hs.curImg = e.img; onVod(e.url)
                } else {
                    sc.launch {
                        val s = d.items[2].firstOrNull { it.n == e.title }
                        val eps = if (s != null) try { loadInfo(d.cred, s).eps } catch (x: Exception) { emptyList() } else emptyList()
                        val idx = eps.indexOfFirst { it.url == e.url }
                        if (idx >= 0) { hs.epImage = e.img; onEpisode(eps, idx, e.title) }
                        else { hs.curTitle = e.title; hs.curImg = e.img; onVod(e.url) }
                    }
                }
            },
            onClear = { histPrefs.edit().clear().apply(); histTick++ },
            onBack = { leave() }
        )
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
                        AndroidView(
                            { PlayerView(it).apply { player = ex; useController = false; isFocusable = false; keepScreenOn = true } },
                            Modifier.fillMaxSize(),
                            update = { it.player = ex }
                        )
                        if (hs.castName.isNotEmpty()) Text(
                            "Lecture sur ${hs.castName}", color = Color.White, fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.Center).padding(8.dp)
                        )
                        if (hs.err.isNotEmpty()) Text(
                            hs.err, color = Color(0xFFFF6B6B), fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.Center).padding(8.dp)
                        )
                        Box(Modifier.fillMaxSize().tv(psh).clickable { if (hs.err.isNotEmpty()) onLive(lu) else { hs.fsLive = true; hs.fs = true } })
                    }
                }
                OutlinedTextField(
                    hs.q, { hs.q = it; hs.resetScroll() }, Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    placeholder = { Text("Rechercher…") }, singleLine = true
                )
                if (tab != 0) {
                    TextButton(
                        onClick = { hs.sort = (hs.sort + 1) % 4; hs.resetScroll() },
                        modifier = Modifier.padding(horizontal = 4.dp).tv(pill)
                    ) { Text("Tri : ${sortNames[hs.sort]} ▾", fontSize = if (tv) 15.sp else 13.sp) }
                }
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
                            val my = notes.getInt("n:" + it.n, 0)
                            Column(Modifier.tv().clickable {
                                hs.detail = it; hs.info = null
                                sc.launch { hs.info = try { loadInfo(d.cred, it) } catch (e: Exception) { Info("", "", "", emptyList()) } }
                            }) {
                                Box {
                                    AsyncImage(
                                        model = it.i, contentDescription = null,
                                        modifier = Modifier.fillMaxWidth().aspectRatio(0.67f).clip(RoundedCornerShape(10.dp)).background(Color(0xFF161A26)),
                                        contentScale = ContentScale.Crop
                                    )
                                    if (it.rating > 0) Text(
                                        "★ " + "%.1f".format(it.rating), color = gold, fontSize = if (tv) 13.sp else 11.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                                            .background(Color(0xCC000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                    if (my > 0) Text(
                                        "Moi ★$my", color = Color.White, fontSize = if (tv) 12.sp else 10.sp, fontWeight = FontWeight.Bold,
                                        modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                                            .background(Color(0xCCE50914), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    it.n, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    fontSize = if (tv) 15.sp else 11.sp, modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
