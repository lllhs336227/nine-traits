package app.ninetraits.offline

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

private val portraits = LruCache<String, ImageBitmap>(96)

@Composable
internal fun HeroPortrait(hero: Hero, size: Dp) {
    val assets = LocalContext.current.applicationContext.assets
    val portrait by key(hero.id) {
        produceState(initialValue = portraits.get(hero.id)) {
            if (value == null) value = withContext(Dispatchers.IO) {
                try {
                    assets.open("portraits/${hero.id}.webp").use(BitmapFactory::decodeStream)
                        ?.asImageBitmap()?.also { portraits.put(hero.id, it) }
                } catch (_: IOException) {
                    null
                }
            }
        }
    }
    val shape = RoundedCornerShape(6.dp)
    val color = feeColor(hero.cost)
    val frame = Modifier.size(size).clip(shape).background(Raised).border(1.dp, color, shape)
    val image = portrait
    if (image != null) {
        Image(image, contentDescription = null, modifier = frame.testTag("portrait-${hero.id}"), contentScale = ContentScale.Crop)
    } else {
        Box(frame, contentAlignment = Alignment.Center) {
            Text(hero.names[LocalLanguage.current].take(1), color = color, fontSize = 12.sp)
        }
    }
}

@Composable
internal fun HeroLabel(
    hero: Hero,
    text: String = hero.names[LocalLanguage.current],
    color: Color = feeColor(hero.cost),
    action: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(9.dp)
    val interaction = if (action == null) Modifier else Modifier.clickable(role = Role.Button, onClick = action)
    Row(
        modifier = Modifier.clip(shape).background(color.copy(alpha = .12f)).then(interaction)
            .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HeroPortrait(hero, 25.dp)
        Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
