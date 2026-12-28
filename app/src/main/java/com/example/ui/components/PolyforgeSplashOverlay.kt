package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay

/**
 * Official POLYFORGE startup splash screen:
 * Pure black (#000000) background, official cyan geometric cube logo centered,
 * subtle fade-in + micro-scale animation, crisp POLYFORGE wordmark below.
 */
@Composable
fun PolyforgeSplashOverlay(
  onFinished: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var started by remember { mutableStateOf(false) }
  var visible by remember { mutableStateOf(true) }

  val alpha by animateFloatAsState(
    targetValue = if (started) 1f else 0f,
    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
    label = "splash_alpha",
  )
  val scale by animateFloatAsState(
    targetValue = if (started) 1f else 0.90f,
    animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing),
    label = "splash_scale",
  )

  LaunchedEffect(Unit) {
    started = true
    delay(1050L)
    visible = false
    delay(320L)
    onFinished()
  }

  AnimatedVisibility(
    visible = visible,
    exit = fadeOut(animationSpec = tween(durationMillis = 300)),
    modifier = modifier,
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black)
        .testTag("polyforge_splash_screen"),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.graphicsLayer {
          this.alpha = alpha
          scaleX = scale
          scaleY = scale
        },
      ) {
        Image(
          painter = painterResource(id = R.drawable.ic_polyforge_logo),
          contentDescription = "POLYFORGE official logo",
          contentScale = ContentScale.Fit,
          modifier = Modifier.size(164.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
          text = "POLYFORGE",
          color = Color(0xFF00FFFF),
          fontSize = 22.sp,
          fontWeight = FontWeight.SemiBold,
          letterSpacing = 5.sp,
        )
      }
    }
  }
}
