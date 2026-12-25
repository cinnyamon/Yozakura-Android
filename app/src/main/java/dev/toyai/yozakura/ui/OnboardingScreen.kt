package dev.toyai.yozakura.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide

/**
 * First-launch walkthrough: a drawn night-sakura hero, then the short path
 * from a fresh install to a working local AI. Shown once; the flag lives in
 * local prefs, so reinstalling shows it again.
 */
@Composable
fun OnboardingScreen(nav: NavHostController, vm: ChatViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        SakuraHero(Modifier.size(150.dp))
        Spacer(Modifier.height(18.dp))
        Text(
            "Yozakura",
            fontFamily = FontFamily.Serif,
            fontSize = 34.sp, fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Talk to your personal Waifu in a lewd way.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center,
            lineHeight = 20.sp,
        )
        Spacer(Modifier.height(26.dp))

        // The steps live in cards that start closed, so the first screen is
        // just the hero and four titles. One card open at a time keeps the
        // page short no matter which one is being read.
        var openStep by rememberSaveable { mutableStateOf<Int?>(null) }
        fun toggle(n: Int) { openStep = if (openStep == n) null else n }

        StepCard(1, "Run a local AI on your PC",
            "Install LM Studio or llama.cpp on the PC you want to talk to, then " +
                "load any open-weight instruct model that supports tool calls. " +
                "A Qwen model is a safe pick.",
            open = openStep == 1, onToggle = { toggle(1) })
        StepCard(2, "Start its server",
            "In LM Studio, open the Developer tab and press Start Server. With " +
                "llama.cpp, run llama-server, its default port is 8080. Either " +
                "way, allow the port through your firewall and keep the phone " +
                "and the PC on the same network.",
            open = openStep == 2, onToggle = { toggle(2) })
        StepCard(3, "Point the app at your PC",
            "Open Setup, then Connectivity. Direct is the right mode for a " +
                "local setup. Pick LM Studio or llama.cpp and the app fills in " +
                "the usual address for you, or pick Custom and type " +
                "http://YOUR-PC-IP:PORT/v1 yourself. Tap Test until it says " +
                "Connected.",
            open = openStep == 3, onToggle = { toggle(3) })
        StepCard(4, "Pick your device",
            "Open Setup, then Device, and choose your toy family. If your toy " +
                "is in the catalog, search for it and pick it, the app already " +
                "knows how it works. Allow Bluetooth when the app asks, and " +
                "keep your phone close to the toy when you play.",
            open = openStep == 4, onToggle = { toggle(4) })

        Spacer(Modifier.height(30.dp))
        Button(
            onClick = {
                vm.settings.onboarded = true
                // The walkthrough is about the direct setup, so make it the
                // active mode even before the address is typed in.
                vm.setConnectionMode("direct")
                // "root" is the empty base of the detail NavHost; the tab
                // pager underneath becomes visible once this pops away.
                nav.navigate("root") {
                    popUpTo("onboarding") { inclusive = true }
                }
            },
            colors = primaryButtonColors(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text("Get started", fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 21.sp)
        }
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * One guide step as a collapsible card in the same surface and corner shape
 * as the Setup page cards. The chevron turns as it opens, and the body
 * grows down from the header instead of the page jumping.
 */
@Composable
private fun StepCard(n: Int, title: String, body: String, open: Boolean, onToggle: () -> Unit) {
    val chevron by animateFloatAsState(
        targetValue = if (open) 90f else 0f,
        animationSpec = tween(240, easing = FastOutSlowInEasing),
        label = "chevron$n",
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onToggle)
            .animateContentSize(tween(280, easing = FastOutSlowInEasing))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "$n",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.width(30.dp),
            )
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Icon(
                Lucide.ChevronDown, contentDescription = null,
                tint = MaterialTheme.colorScheme.muted,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = chevron },
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                expandVertically(tween(280, easing = FastOutSlowInEasing), expandFrom = Alignment.Top),
            exit = fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                shrinkVertically(tween(220, easing = FastOutSlowInEasing), shrinkTowards = Alignment.Top),
        ) {
            Text(
                body,
                color = MaterialTheme.colorScheme.muted,
                fontSize = 12.sp, lineHeight = 18.sp,
                modifier = Modifier.padding(start = 30.dp, top = 8.dp),
            )
        }
    }
}

/**
 * The hero: five soft petals around a warm core on the dark plum ground,
 * drawn rather than shipped as an asset, so it stays crisp at any size.
 */
@Composable
private fun SakuraHero(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.28f
        // faint halo
        drawCircle(
            color = Yozakura.Blossom.copy(alpha = 0.10f),
            radius = size.minDimension * 0.48f, center = c,
        )
        // five petals, each an ellipse swung out from the core
        rotate(-18f, c) {
            repeat(5) { i ->
                rotate(i * 72f, c) {
                    drawOval(
                        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Yozakura.Blush, Yozakura.Blossom.copy(alpha = 0.55f)),
                        ),
                        topLeft = Offset(c.x - r * 0.42f, c.y - r * 1.55f),
                        size = androidx.compose.ui.geometry.Size(r * 0.84f, r * 1.35f),
                        alpha = 0.85f,
                    )
                }
            }
        }
        // warm core with a tiny spark
        drawCircle(Yozakura.Lantern, radius = r * 0.34f, center = c)
        drawCircle(Color.White.copy(alpha = 0.85f), radius = r * 0.12f, center = c)
    }
}