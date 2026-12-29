package dev.shisui.ledger

import androidx.compose.material3.*
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * This number is a device preference. Do not use an enum ordinal: old installations
 * already store 0 (system), 1 (light) or 2 (dark). No theme touches a ledger file.
 */
enum class Folio(
    val id:Int, val title:String, val dark:Boolean, val illustration:Int,
    val bg:Int, val sheet:Int, val text:Int, val secondary:Int,
    val accent:Int, val cover:Int, val titleInk:Int, val subtone:Int,
    val literary:Boolean=false
) {
    TIDE(2,"夜澜",true,R.drawable.folio_tide,
        0x090f1c,0x161f31,0xf1f5ff,0xa7b5ce,0x9bbfff,0x213453,0xf8faff,0xcad9f4),
    LUNA(4,"望月",true,R.drawable.folio_luna,
        0x070f20,0x122139,0xf5f6fc,0xa6bad7,0xf4d5a6,0x041230,0xfff8eb,0xc2cee5,true),
    PINE(6,"松雪",true,R.drawable.folio_pine,
        0x061715,0x132c29,0xedfaf4,0xa4c1ba,0x83e0bf,0x032c29,0xebfff6,0xb4dbd3),
    GILD(8,"玄金",true,R.drawable.folio_gild,
        0x11100f,0x22201f,0xf8f4ec,0xc0b5a6,0xebc385,0x292422,0xffeccd,0xd2c2ad,true),
    COSMOS(10,"星河",true,R.drawable.folio_cosmos,
        0x120f20,0x211e35,0xf6f3ff,0xbcb0d3,0xc0aeff,0x2b2341,0xfff7ff,0xd5c9ec),
    CARBON(12,"黑胶",true,R.drawable.folio_carbon,
        0x030304,0x161618,0xf6f6f7,0xb0b0b7,0xe4e5e9,0x1e1e1f,0xffffff,0xc9c9cf),
    CLOUD(1,"云笺",false,R.drawable.folio_cloud,
        0xf1f5fb,0xffffff,0x132341,0x55667e,0x2558b6,0xe2ecfc,0x102c52,0x395579),
    SHAN(3,"青山",false,R.drawable.folio_shan,
        0xf2f3ec,0xfffef8,0x192e29,0x576963,0x1c6957,0xf4ead5,0x183b31,0x475e53,true),
    BLOOM(5,"花信",false,R.drawable.folio_bloom,
        0xfaf2f3,0xfffdfc,0x3b2128,0x785c66,0xa6365c,0xfde4e5,0x481f30,0x744454,true),
    AQUA(7,"涟漪",false,R.drawable.folio_aqua,
        0xecf6f6,0xfeffff,0x0a3338,0x48686f,0x006a71,0xe2f9f5,0x043e45,0x346369),
    OAT(9,"杏茶",false,R.drawable.folio_oat,
        0xf8f3ec,0xfffdfa,0x3b2b1e,0x726155,0x945126,0xffefdd,0x482e1e,0x725540,true),
    LINEN(11,"白瓷",false,R.drawable.folio_linen,
        0xf3f3f2,0xffffff,0x18181a,0x606065,0x29292d,0xf3f3f2,0x161618,0x58585d);
    companion object {
        fun resolve(id:Int, systemDark:Boolean)=entries.firstOrNull { it.id==id } ?: if(systemDark)TIDE else CLOUD
    }
}

internal fun rgb(hex: Int) = Color(0xff000000L or hex.toLong())

@Immutable class Ink(val folio:Folio) {
    val dark=folio.dark
    val background=rgb(folio.bg)
    val paper=rgb(folio.sheet)
    val text=rgb(folio.text)
    val faint=rgb(folio.secondary)
    val primary=rgb(folio.accent)
    val art=rgb(folio.cover)
    val title=rgb(folio.titleInk)
    val caption=rgb(folio.subtone)
    val monochrome=folio==Folio.CARBON || folio==Folio.LINEN
    val onPrimary=if(dark)background else Color.White
    val line=lerp(paper,text,if(dark)0.105f else 0.095f)
    val pale=lerp(paper,if(dark)primary else text,if(dark)0.093f else 0.06f)
    val soft=lerp(paper,primary,if(dark)0.155f else 0.10f)
    val border=text.copy(alpha=if(dark)0.135f else 0.088f)
    val gold=if(dark)rgb(0xffd194) else rgb(0x875108)
    val butter=lerp(paper,if(dark)gold else rgb(0xf09c26),0.105f)
    val red=if(dark)rgb(0xff8e85) else rgb(0xb53c36)
    val rose=lerp(paper,red,0.098f)
    val gain=if(dark)rgb(0x60dbb3) else rgb(0x027458)
    val teal=if(dark)rgb(0x81d3f1) else rgb(0x146786)
    val expense=when(folio) {
        Folio.GILD,Folio.LUNA -> rgb(0xfaa69b)
        Folio.OAT,Folio.SHAN -> rgb(0xab4434)
        Folio.BLOOM -> rgb(0xaa3656)
        else->red
    }
    val flowOut=if(dark)rgb(0xf7ae84) else rgb(0xc66334)
    val flowIn=when(folio) {
        Folio.GILD,Folio.LUNA,Folio.OAT->if(dark)rgb(0x8dd7db) else rgb(0x117884)
        Folio.BLOOM -> rgb(0x398285)
        else->primary
    }
    val chart=(if(dark)listOf(0x90afff,0xffbd7a,0x7bc9ff,0xff939d,0xc7a6ff,0x6addbd,0xb1bacf,0xf4a1cc)
        else listOf(0x3f68cc,0xad580e,0x126db9,0xbf414b,0x7750ba,0x058268,0x526687,0xac4075))
        .mapIndexed { index,i-> if(index==0)primary else lerp(rgb(i),primary,if(monochrome)0.33f else 0.06f) }
    fun color(kind:Kind)=when(kind) { Kind.OUT->expense; Kind.IN->gain; Kind.REFUND->teal }

    fun scheme():ColorScheme=(if(dark)darkColorScheme() else lightColorScheme()).copy(
        primary=primary,onPrimary=onPrimary,primaryContainer=soft,onPrimaryContainer=text,
        secondary=primary,onSecondary=onPrimary,secondaryContainer=soft,onSecondaryContainer=text,
        tertiary=teal,onTertiary=onPrimary,tertiaryContainer=pale,onTertiaryContainer=text,
        background=background,onBackground=text,surface=paper,onSurface=text,surfaceDim=background,
        surfaceVariant=pale,onSurfaceVariant=faint,surfaceTint=primary,surfaceBright=paper,
        surfaceContainer=paper,surfaceContainerLowest=background,surfaceContainerLow=paper,
        surfaceContainerHigh=pale,surfaceContainerHighest=soft,
        inverseSurface=text,inverseOnSurface=background,inversePrimary=onPrimary,
        outline=faint,outlineVariant=line,error=red,onError=onPrimary,errorContainer=rose,onErrorContainer=red
    )
}
