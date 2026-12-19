package com.moniptv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

fun isTv(c: Context): Boolean {
    val pm = c.packageManager
    val ui = (c.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType
    return ui == Configuration.UI_MODE_TYPE_TELEVISION ||
        pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        pm.hasSystemFeature(PackageManager.FEATURE_TELEVISION) ||
        !pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) ||
        c.resources.configuration.smallestScreenWidthDp >= 480
}

fun Modifier.tv(shape: Shape = RoundedCornerShape(10.dp)): Modifier = composed {
    var f by remember { mutableStateOf(false) }
    this.onFocusChanged { f = it.hasFocus }
        .then(if (f) Modifier.border(3.dp, Color.White, shape) else Modifier)
}
