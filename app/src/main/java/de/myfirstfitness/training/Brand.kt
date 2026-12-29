package de.myfirstfitness.training

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import org.json.JSONObject

enum class Appearance(val title:String) { SYSTEM("System"), LIGHT("Hell"), DARK("Dunkel");
    fun dark(system:Boolean) = if(this==SYSTEM) system else this==DARK
}

internal data class Palette(
    val dark:Boolean, val background:Color, val surface:Color, val text:Color, val muted:Color,
    val accent:Color, val onAccent:Color, val line:Color, val swim:Color, val bike:Color, val run:Color,
    val strength:Color, val bouldering:Color,
    val success:Color, val warning:Color, val error:Color
) {
    fun sport(name:String) = when(name) {
        "Schwimmen" -> swim
        "Radfahren" -> bike
        "Laufen" -> run
        "Krafttraining" -> strength
        "Bouldern" -> bouldering
        else -> accent
    }
    fun tint(color:Color) = lerp(surface,color,if(dark) .17f else .10f)
    val picker get() = if(dark) R.style.PickerDark else R.style.PickerLight
    fun scheme():ColorScheme {
        val base=if(dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary=accent, onPrimary=onAccent, primaryContainer=tint(accent), onPrimaryContainer=accent,
            secondary=accent, onSecondary=onAccent, secondaryContainer=tint(accent), onSecondaryContainer=accent,
            tertiary=swim, onTertiary=onAccent, tertiaryContainer=tint(swim), onTertiaryContainer=swim,
            background=background, onBackground=text, surface=surface, onSurface=text,
            surfaceVariant=line, onSurfaceVariant=muted, surfaceTint=Color.Transparent,
            surfaceContainerLowest=background, surfaceContainerLow=surface, surfaceContainer=surface,
            surfaceContainerHigh=surface, surfaceContainerHighest=tint(muted),
            surfaceBright=surface, surfaceDim=background, outline=muted, outlineVariant=line,
            error=error, onError=onAccent, errorContainer=tint(error), onErrorContainer=error,
            inverseSurface=text, inverseOnSurface=background, inversePrimary=onAccent
        )
    }
}

internal val lightPalette=Palette(false,
    Color(0xFFF2F6F9),Color.White,Color(0xFF091B30),Color(0xFF486178),
    Color(0xFF006E65),Color.White,Color(0xFFCFDCE5),
    Color(0xFF1265AC),Color(0xFF6A48B8),Color(0xFFB53B23),
    Color(0xFF895A00),Color(0xFF477410),
    Color(0xFF197248),Color(0xFF8D5600),Color(0xFFB32342))
internal val darkPalette=Palette(true,
    Color(0xFF091B30),Color(0xFF122D46),Color.White,Color(0xFFB6CDDF),
    Color(0xFF26E5CE),Color(0xFF091B30),Color(0xFF33516B),
    Color(0xFF71C7FF),Color(0xFFC0ABFF),Color(0xFFFF987C),
    Color(0xFFFFCF57),Color(0xFFB4E96A),
    Color(0xFF73E3A7),Color(0xFFFFD078),Color(0xFFFF90A5))
internal val LocalBrand = staticCompositionLocalOf { lightPalette }
val CardShape=RoundedCornerShape(20.dp)
val ControlShape=RoundedCornerShape(12.dp)
private fun style(size:Int,line:Int,weight:FontWeight) = TextStyle(
    fontFamily=FontFamily.SansSerif,fontSize=size.sp,lineHeight=line.sp,fontWeight=weight,
    fontFeatureSettings="tnum",letterSpacing=0.sp)
private val type=Typography(
    displaySmall=style(40,48,FontWeight.Bold),
    headlineLarge=style(28,34,FontWeight.Bold),
    titleLarge=style(20,26,FontWeight.SemiBold),
    titleMedium=style(17,22,FontWeight.Bold),
    bodyLarge=style(16,24,FontWeight.Normal),
    bodyMedium=style(14,20,FontWeight.Normal),
    labelLarge=style(16,20,FontWeight.SemiBold),
    labelMedium=style(13,18,FontWeight.SemiBold),
    labelSmall=style(12,16,FontWeight.SemiBold)
)

@Composable fun MainActivity.TrainerTheme() {
    val preferences=remember { getSharedPreferences("appearance",Context.MODE_PRIVATE) }
    val records by training().data.collectAsState()
    val saved=records["appearance"]?.str("mode") ?: preferences.getString("mode",null)
    val mode=Appearance.entries.find { it.name==saved } ?: Appearance.SYSTEM
    val dark=mode.dark(isSystemInDarkTheme())
    val palette=if(dark) darkPalette else lightPalette
    SideEffect {
        WindowCompat.getInsetsController(window,window.decorView).apply {
            isAppearanceLightStatusBars=!dark
            isAppearanceLightNavigationBars=!dark
        }
    }
    CompositionLocalProvider(LocalBrand provides palette,LocalHeart provides records.heart()) {
        MaterialTheme(colorScheme=remember(palette){palette.scheme()},typography=type,
            shapes=Shapes(small=ControlShape,medium=ControlShape,large=CardShape,extraLarge=CardShape)) {
            TrainingHome(mode) { choice ->
                training().put("appearance",JSONObject().put("mode",choice.name))
            }
        }
    }
}

@Composable fun BrandHeader(settings:()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        Image(painterResource(if(LocalBrand.current.dark) R.drawable.logo_dark else R.drawable.logo_light),
            contentDescription="My TrAIner",modifier=Modifier.width(149.dp).height(32.dp))
        Spacer(Modifier.weight(1f))
        IconButton(onClick=settings) {
            Icon(Icons.Rounded.Settings,"Einstellungen",tint=LocalBrand.current.muted)
        }
    }
}

@Composable internal fun Settings(mode:Appearance,open:(String)->Unit) {
    PageTitle("Einstellungen")
    Block {
        SettingsRow(Icons.Rounded.Notifications,"Morgenbericht","Montag bis Freitag und Wochenende") { open("Erinnerungen") }
        HorizontalDivider(color=LocalBrand.current.line)
        SettingsRow(Icons.Rounded.Favorite,"Puls und Sensor","HFmax, Anzeige, Bluetooth und Sprachhinweise") { open("Pulse") }
        HorizontalDivider(color=LocalBrand.current.line)
        SettingsRow(Icons.Rounded.Map,"Karte","MapTiler Outdoor · API-Schlüssel") { open("Karte") }
        HorizontalDivider(color=LocalBrand.current.line)
        SettingsRow(Icons.Rounded.AutoAwesome,"ChatGPT-Projekt","Projektlink für die Trainingsplanung") { open("ChatGPT-Projekt") }
        HorizontalDivider(color=LocalBrand.current.line)
        SettingsRow(Icons.Rounded.Watch,"Garmin Connect","Automatischer Import und übersprungene Aktivitäten") { open("Garmin") }
        HorizontalDivider(color=LocalBrand.current.line)
        SettingsRow(Icons.Rounded.CloudSync,"Google Drive","Verbindung, Abgleich und letzte Planänderung") { open("Google Drive") }
        HorizontalDivider(color=LocalBrand.current.line)
        SettingsRow(Icons.Rounded.Storage,"Datensicherung","Sichern und wiederherstellen") { open("Backup") }
        HorizontalDivider(color=LocalBrand.current.line)
        SettingsRow(Icons.Rounded.Palette,"Darstellung",mode.title) { open("Darstellung") }
    }
    Box(Modifier.fillMaxWidth().padding(vertical=8.dp),contentAlignment=Alignment.Center) {
        InstalledVersion()
    }
}

@Composable internal fun AppearanceSettings(mode:Appearance,select:(Appearance)->Unit) {
    PageTitle("Darstellung")
    Block {
        Head("Farbschema")
        Appearance.entries.forEach { option ->
            Surface(onClick={select(option)},shape=ControlShape,modifier=Modifier.fillMaxWidth()) {
                Row(Modifier.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected=mode==option,onClick=null)
                    Spacer(Modifier.width(12.dp))
                    Text(option.title)
                }
            }
        }
        Note("Mit „System“ übernimmt die App das helle oder dunkle Design deines Handys.")
    }
}

@Composable internal fun InstalledVersion() {
    val app=LocalContext.current.applicationContext
    val version=remember(app) { app.packageManager.getPackageInfo(app.packageName,0).versionName }
    Note("Installierte App-Version · ${version ?: "unbekannt"}")
}

@Composable private fun SettingsRow(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,
                                   subtitle:String,click:()->Unit) {
    Surface(onClick=click,shape=ControlShape,modifier=Modifier.fillMaxWidth()) {
        Row(Modifier.padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Icon(icon,null,tint=LocalBrand.current.accent)
            Column(Modifier.weight(1f)) {
                Text(title,style=MaterialTheme.typography.titleMedium)
                Note(subtitle)
            }
            Icon(Icons.Rounded.ChevronRight,null,tint=LocalBrand.current.muted)
        }
    }
}
