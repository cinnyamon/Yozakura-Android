package dev.toyai.yozakura.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController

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
        Spacer(Modifier.height(30.dp))

        Step(1, "Run a local AI on your PC",
            "Install LM Studio or llama.cpp and load any open-weight instruct " +
                "model that supports tool calls, such as a Qwen model.")
        Step(2, "Start its server",
            "In LM Studio, open the Developer tab and press Start Server. With " +
                "llama.cpp, run llama-server --port 1234. Allow the port through " +
                "your firewall so your phone can reach it.")
        Step(3, "Point the app at your PC",
            "Open Setup, under Connectivity enter http://YOUR-PC-IP:1234/v1 " +
                "(Direct mode is already selected) and tap Test.")
        Step(4, "Pick your device",
            "Under Device in Setup, choose your toy family, allow Bluetooth, " +
                "and keep your phone relatively close to the toy when you play.")

        Spacer(Modifier.height(34.dp))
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

/** One numbered guide step: soft panel, pink numeral, quiet copy. */
@Composable
private fun Step(n: Int, title: String, body: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            "$n",
            color = MaterialTheme.colorScheme.primary, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.width(34.dp),
            textAlign = TextAlign.Center,
        )
        Column {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, lineHeight = 19.sp,
                 fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(body, color = MaterialTheme.colorScheme.muted, fontSize = 12.sp, lineHeight = 18.sp)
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