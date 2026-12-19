package com.moniptv

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun Intro(content: @Composable () -> Unit) {
    var done by rememberSaveable { mutableStateOf(false) }
    if (done) content() else Splash { done = true }
}

@Composable
fun Splash(onEnd: () -> Unit) {
    val logo = remember { Animatable(0f) }
    val txt = remember { Animatable(0f) }
    val out = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        logo.animateTo(1f, tween(900, easing = FastOutSlowInEasing))
        txt.animateTo(1f, tween(600))
        delay(700)
        out.animateTo(0f, tween(400))
        onEnd()
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF0B0D14)).alpha(out.value),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(120.dp).scale(0.4f + 0.6f * logo.value).alpha(logo.value)) {
                drawRoundRect(Color(0xFFE50914), cornerRadius = CornerRadius(size.width * 0.2f))
                val p = Path().apply {
                    moveTo(size.width * 0.38f, size.height * 0.28f)
                    lineTo(size.width * 0.38f, size.height * 0.72f)
                    lineTo(size.width * 0.74f, size.height * 0.5f)
                    close()
                }
                drawPath(p, Color.White)
            }
            Spacer(Modifier.height(24.dp))
            Row(Modifier.alpha(txt.value).offset(y = ((1f - txt.value) * 20f).dp)) {
                Text("Mon", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("IPTV", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
            Text("Direct · Films · Séries", fontSize = 14.sp, color = Color(0xFF8B90A3), modifier = Modifier.alpha(txt.value).padding(top = 6.dp))
        }
    }
}
