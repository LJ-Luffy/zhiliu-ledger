package dev.shisui.ledger

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The app holds at most three full-size scenes. Gallery miniatures decode at 1/16 area.
// Everything comes from this APK, including offline previews and the fallback colour.
private object Pictures {
    private val full=LruCache<Int,ImageBitmap>(3)
    private val small=LruCache<Int,ImageBitmap>(Folio.entries.size)
    @Volatile private var generation=0L
    @Synchronized fun release() {
        generation++
        full.evictAll()
        small.evictAll()
    }
    private fun cache(preview:Boolean)=if(preview)small else full
    fun cached(id:Int,preview:Boolean)=cache(preview).get(id)
    suspend fun load(resources:Resources,id:Int,preview:Boolean):ImageBitmap=withContext(Dispatchers.IO) {
        val requested=generation
        cached(id,preview) ?: BitmapFactory.decodeResource(resources,id,BitmapFactory.Options().apply {
            inSampleSize=if(preview)4 else 1
            inScaled=false
        }).asImageBitmap().also {
            it.prepareToDraw()
            synchronized(this@Pictures) {
                if(requested==generation)cache(preview).put(id,it)
            }
        }
    }
}

// Drop cache references only. Compose may still be drawing the selected
// cover, so never recycle a bitmap or clear UI state from the listener.
internal fun releaseGalleryCache()=Pictures.release()

@Composable private fun scene(folio:Folio,preview:Boolean): ImageBitmap? {
    val resources=LocalResources.current
    val id=folio.illustration
    var bitmap by remember(id,preview){ mutableStateOf(Pictures.cached(id,preview)) }
    if(bitmap==null)LaunchedEffect(id,preview){bitmap=Pictures.load(resources,id,preview)}
    return bitmap ?: Pictures.cached(id,true)
}

@Composable internal fun Thumbnail(folio:Folio,modifier:Modifier) {
    if (folio.lake) {
        Box(modifier.lake(folio, miniature = true))
        return
    }
    Box(modifier.background(rgb(folio.cover))) {
        scene(folio,true)?.let {
            Image(it,null,Modifier.matchParentSize(),contentScale=ContentScale.Crop,alignment=Alignment.CenterEnd)
        }
    }
}

/** Protect the totals at the lower edge. Keep the right-hand motif circular, including at 2x font scale. */
@Composable internal fun Cover(modifier:Modifier,extended:Boolean=false,drift:()->Float={0f},content:@Composable BoxScope.()->Unit) {
    val colors=ink
    val folio=colors.folio
    val base=colors.art
    val shape=RoundedCornerShape(26.dp)
    val rim=remember(colors) {
        Brush.linearGradient(listOf(Color.White.copy(alpha=if(colors.dark).30f else .83f),
            colors.border.copy(alpha=.08f),colors.border.copy(alpha=.13f)))
    }
    Box(modifier.shadow(if(colors.dark)6.dp else 4.dp,shape,clip=false,
        ambientColor=colors.text.copy(alpha=.22f),spotColor=Color.Black.copy(alpha=if(colors.dark).55f else .16f))
        .clip(shape).background(base).border(.8.dp,rim,shape)) {
        if (folio.lake) Box(Modifier.matchParentSize().lake(folio,extended,drift=drift))
        val bitmap=if(folio.lake)null else scene(folio,false)
        if(bitmap!=null) Image(bitmap,null,Modifier.matchParentSize().drawWithCache {
            val w=size.width
            val h=size.height
            val scrim=if(extended)Brush.horizontalGradient(
                0f to base.copy(alpha=.06f), .42f to base.copy(alpha=.15f),
                .65f to base.copy(alpha=.88f),1f to base.copy(alpha=.84f),endX=w
            ) else Brush.horizontalGradient(
                0f to base.copy(alpha=.02f),.39f to base.copy(alpha=.04f),
                .58f to base.copy(alpha=.78f),.65f to base.copy(alpha=.64f),.754f to base.copy(alpha=0f),endX=w
            )
            val foot=Brush.verticalGradient(
                .48f to base.copy(alpha=0f),.64f to base.copy(alpha=.13f),
                .79f to base.copy(alpha=.66f),1f to base.copy(alpha=.9f),endY=h)
            val tall=h>w*.57f
            val fade=if(tall) Brush.verticalGradient(listOf(base.copy(alpha=0f),base),
                startY=w*.46f,endY=w*.56f) else null
            onDrawWithContent {
                drawContent()
                drawRect(scrim)
                drawRect(foot)
                if(fade!=null)drawRect(fade)
            }
        },contentScale=ContentScale.FillWidth,alignment=Alignment.TopEnd)
        content()
    }
}

/** The print fades out before the perforated edge. All text stays native and selectable by accessibility. */
@Composable internal fun BoxScope.ReceiptScene(quiet:Boolean) {
    val palette=ink
    val bitmap=if (palette.folio.lake)null else scene(palette.folio,false)
    val base=palette.art
    val paper=palette.paper
    Box(Modifier.matchParentSize().clipToBounds().background(base)) {
        if(bitmap!=null)Image(bitmap,null,Modifier.matchParentSize().drawWithCache {
            val veil=Brush.horizontalGradient(
                0f to base.copy(alpha=.02f),
                .45f to base.copy(alpha=.18f),
                .64f to base.copy(alpha=if(quiet).93f else .74f),
                1f to base.copy(alpha=if(quiet).77f else .04f))
            val foot=Brush.verticalGradient(
                .35f to paper.copy(alpha=0f),.87f to paper.copy(alpha=.90f),1f to paper)
            onDrawWithContent {drawContent();drawRect(veil);drawRect(foot)}
        },contentScale=ContentScale.FillWidth,alignment=Alignment.TopEnd)
        else Box(Modifier.matchParentSize().then(if(palette.folio.lake)Modifier.lake(palette.folio,quiet) else Modifier)
            .background(Brush.verticalGradient(.22f to base.copy(alpha=0f),.90f to paper)))
    }
}

@Composable fun Modifier.glass(radius:Int=20,base:Color=ink.paper): Modifier {
    val shape=RoundedCornerShape(radius.dp)
    val palette=ink
    val warm=palette.dark
    return this.clip(shape).background(base).drawWithCache {
        val top=Brush.linearGradient(listOf(Color.White.copy(alpha=if(warm).037f else 0f),
            Color.White.copy(alpha=0f)),end=Offset(size.width*.58f,minOf(size.width*.58f,size.height)))
        onDrawBehind {drawRect(top)}
    }.border(.62.dp,palette.text.copy(alpha=if(warm).078f else .055f),shape)
}

@Composable fun Modifier.ambient():Modifier {
    val palette=ink
    return background(palette.background).drawWithCache {
        val value=if(palette.dark).105f else .068f
        val tint=palette.primary
        val halo=Brush.radialGradient(listOf(tint.copy(alpha=value),tint.copy(alpha=0f)),
            center=Offset(size.width*.83f,0f),radius=size.width*1.02f)
        onDrawBehind {drawRect(halo)}
    }
}
