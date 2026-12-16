package com.bykite.mortisespace.ui.panels

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bykite.mortisespace.state.MortiseStudioStore as Studio
import com.bykite.mortisespace.state.MortiseStudioUiState
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.Slider
import com.pico.spatial.ui.design.SliderDefaults
import java.util.Locale

private val Ivory = Color(0xFFFFF3DB)
private val Sand = Color(0xFFE9C287)
private val Ash = Color(0xFFCDC9BE)
private val Mint = Color(0xFF98DEC5)
private val Red = Color(0xFFF68860)
private val Panel = Color(0xF118211F)
private val Line = Color(0x35EBDAC1)

private fun mm(value: Float) = String.format(Locale.US, "%.1f", value)

@Composable
private fun Item(label: String, modifier: Modifier = Modifier, active: Boolean = false, action: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.height(50.dp).clip(shape).background(if (active) Sand else Color(0x13FFFFFF))
        .border(1.dp, if (active) Sand else Line, shape).clickable(onClick = action)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Text(label, color = if (active) Panel else Ivory, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun TrialPanel(modifier: Modifier, state: MortiseStudioUiState, lesson: Boolean) {
    val t = state.trial ?: return
    val p = t.pose
    val width = state.params.beamWidthMm.toInt()
    val test = width != 36
    val reveal = !test || t.inspected
    val ink = if (t.cleared && !t.returning) Mint else Red
    val shape = RoundedCornerShape(26.dp)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.width(384.dp).clip(shape).background(Panel).border(1.dp, Line, shape)
            .verticalScroll(rememberScrollState()).padding(25.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFFB9472D)), contentAlignment = Alignment.Center) {
                    Text(if (lesson) "榫" else "卯", color = Ivory, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Text(if (lesson) "榫卯工坊    /    识构" else "榫肩剖面    /    试装", color = Sand, fontSize = 18.sp)
            }
            if (lesson) {
                Text("靠墙的案角", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Ivory)
                Text("纵枨只能退 ${p.limit.toInt()} mm。\n不挪动案角，能抽出横枨吗？", color = Ivory, fontSize = 21.sp)
                Text("料宽     /     mm", color = Ash, fontSize = 16.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    for (w in listOf(36, 42, 48)) {
                        Item("$w", Modifier.weight(1f), w == width) { Studio.startTrial(w.toFloat(), p.limit) }
                    }
                }
                if (test && !t.inspected && t.prediction == null) {
                    Text("先猜一猜，再动手。", color = Sand, fontSize = 19.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Item("能抽出", Modifier.weight(1f)) { Studio.predict(true) }
                        Item("会被卡住", Modifier.weight(1f)) { Studio.predict(false) }
                    }
                } else {
                    val result = t.prediction?.let { if (t.atStop || t.solved) {
                        if (it == t.cleared) "判断正确。 " else "再看挡面。 "
                    } else "" }.orEmpty()
                    Text(result + when {
                        t.returning -> if (t.jam?.partId == "rail_x") "先拉开浅色纵枨，再推回横枨。" else "先推回红棕色横枨，再收回纵枨。"
                        t.solved -> "试拉成功。换一种料宽，再试一次。"
                        t.cleared -> "挡面已让开。向外抽红棕色横枨。"
                        t.atStop -> "纵枨已经抵墙。增加余量，再试一次。"
                        t.inspected -> "向外拉浅色纵枨，观察挡面缩小。"
                        else -> "先试着拉动红棕色横枨。"
                    }, color = if (t.returning) Red else if (t.cleared) Mint else Sand, fontSize = 19.sp)
                }
                Item(if (p.limit == 12f) "移开止挡至 18 mm" else "还原 12 mm 止挡", Modifier.fillMaxWidth()) {
                    Studio.startTrial(width.toFloat(), if (p.limit == 12f) 18f else 12f)
                }
                Spacer(Modifier.height(1.dp).fillMaxWidth().background(Line))
                Text("三向互锁教具    ·    粽角榫原理", color = Ash, fontSize = 16.sp)
                Item("进入工坊    /    七款木构", Modifier.fillMaxWidth()) { Studio.leaveTrial() }
            } else {
                val area = t.hit.contactPatch?.areaMm2 ?: 0f
                val side = state.assembly.minWallThicknessMm
                val remaining = (area / side).coerceAtLeast(0f)
                Text(when {
                    !reveal -> "等待试拉"
                    t.returning -> "回推受阻"
                    t.cleared -> "横枨可通过"
                    else -> "仍有 ${mm(remaining)} mm 咬合"
                }, color = if (reveal) ink else Ivory, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                // Side view of the two opposing shoulders. The hatched strip is their measured overlap.
                Canvas(Modifier.fillMaxWidth().height(112.dp).semantics { contentDescription = "榫肩咬合示意" }) {
                    val u = size.width / 100
                    val h = size.height
                    val overlap = if (reveal) (remaining / side).coerceIn(0f, 1f) * 28 else 0f
                    val x = 58 - overlap
                    drawRect(Color(0xFFB96642), Offset(3*u, .12f*h), Size(55*u, .52f*h))
                    drawRect(Sand, Offset(x*u, .37f*h), Size((97-x)*u, .52f*h))
                    if (reveal && overlap > .01f) {
                        drawRect(Color(0xFFB63824), Offset(x*u, .37f*h), Size(overlap*u, .27f*h))
                        var i = x
                        while (i + 3 < 58) {
                            drawLine(Ivory, Offset(i*u,.64f*h), Offset((i+3)*u,.37f*h), 1.4.dp.toPx())
                            i += 4
                        }
                    }
                    for (i in 0..20) drawLine(Ash, Offset(i*5*u, h), Offset(i*5*u, h - (if (i%5==0) 9 else 4).dp.toPx()))
                }
                Text(if (reveal) "横枨外抽挡面     ${mm(area)} mm²" else "先试拉木件，揭示阻挡面积", color = Ash, fontSize = 17.sp)
                Spacer(Modifier.height(1.dp).fillMaxWidth().background(Line))
                for (x in listOf(false, true)) {
                    val id = if (x) "rail_x" else "rail_z"
                    val value = if (x) p.x else p.z
                    val max = if (x) 45f else p.limit
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (x) "横枨   /   花梨" else "纵枨   /   枫木", color = Ivory, fontSize = 18.sp)
                        Text("${mm(value)} mm", color = if (x) Red else Sand, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Slider(value = value, onValueChange = { Studio.moveTrial(id, it) }, valueRange = 0f..max,
                        colors = SliderDefaults.sliderColors(trackColor = Line, progressColor = if (x) Red else Sand,
                            progressHighColor = Ivory, thumbColor = Ivory, thumbHighColor = Sand, segmentDotColor = Ash),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "trial_$id" })
                }
                Text("松手即停。铜尺每格 3 mm。\n模型尺寸   ·   展示约 ${mm(com.bykite.mortisespace.render.MortiseMeshBridge.displayScaleFor(state.assembly.boundsMm, state.userScale)*1000f)} 倍", color = Ash, fontSize = 16.sp)
            }
        }
    }
}
