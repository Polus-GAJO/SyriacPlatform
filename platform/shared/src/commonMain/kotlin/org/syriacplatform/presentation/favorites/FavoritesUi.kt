package org.syriacplatform.presentation.favorites

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.syriacplatform.presentation.locale.LocalAppLocale
import org.syriacplatform.user.models.FavoriteEntry
import org.syriacplatform.user.models.FavoriteTarget
import org.syriacplatform.presentation.theme.LiturgicalFontFamilies
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp

@Composable
private fun FavoriteLabel(value: String, secondary: Boolean = false) {
    val syriac = LiturgicalFontFamilies.syriac()
    val arabic = LiturgicalFontFamilies.arabic()
    val latin = LiturgicalFontFamilies.latin()
    val annotated = buildAnnotatedString {
        val runs = Regex("[\\u0700-\\u074F\\u0860-\\u086F]+|[\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]+|[^\\u0700-\\u074F\\u0860-\\u086F\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF]+")
        runs.findAll(value).forEach { run ->
            val first = run.value.first()
            val family = when (first) {
                in '\u0700'..'\u074F', in '\u0860'..'\u086F' -> syriac
                in '\u0600'..'\u06FF', in '\u0750'..'\u077F', in '\u08A0'..'\u08FF' -> arabic
                else -> latin
            }
            withStyle(SpanStyle(fontFamily = family)) { append(run.value) }
        }
    }
    Text(annotated,
        style = (if (secondary) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyLarge)
            .copy(textDirection = TextDirection.Content, fontSize = if (secondary) 16.sp else 24.sp),
        color = if (secondary) {
            if (isSystemInDarkTheme()) Color(0xFFAAAAAA) else Color(0xFF777777)
        } else Color.Unspecified)
}


@Composable
private fun words(ar: String, en: String, fr: String, de: String): String =
    when (LocalAppLocale.current) { "ar" -> ar; "fr" -> fr; "de" -> de; else -> en }

@Composable
fun FavoriteStar(saved: Boolean, onClick: () -> Unit) {
    val description = if (saved) words("إزالة من المفضلة", "Remove favorite", "Retirer des favoris", "Favorit entfernen")
        else words("إضافة إلى المفضلة", "Add favorite", "Ajouter aux favoris", "Favorit hinzufügen")
    IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = description }) {
        Text(if (saved) "★" else "☆", style = MaterialTheme.typography.headlineSmall,
            color = if (saved) Color(0xFFB88B2D) else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun FavoritesEntryButton(onClick: () -> Unit) {
    TextButton(onClick = onClick) { Text(words("المفضلة", "Favorites", "Favoris", "Favoriten")) }
}

@Composable
fun FavoritesDialog(entries: List<FavoriteEntry>, onOpen: (FavoriteEntry) -> Unit,
                    onRemove: (FavoriteEntry) -> Unit, onDismiss: () -> Unit) {
    FavoritesDialog(entries, onOpen, onRemove, onDismiss, emptySet(), false)
}

/** Library list adds unavailable-target feedback without changing the original dialog contract. */
@Composable
fun FavoritesDialog(entries: List<FavoriteEntry>, onOpen: (FavoriteEntry) -> Unit,
                    onRemove: (FavoriteEntry) -> Unit, onDismiss: () -> Unit,
                    unavailableTargets: Set<FavoriteTarget>, busy: Boolean) {
    Dialog(onDismissRequest = { if (!busy) onDismiss() }) {
        Surface(shape = MaterialTheme.shapes.large,
            color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else Color(0xFFF6F0E2),
            contentColor = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.onSurface else Color(0xFF30291E)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(16.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(words("المفضلة", "Favorites", "Favoris", "Favoriten"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    UserActionIcon("close", words("إغلاق", "Close", "Fermer", "Schließen"), !busy, onDismiss)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (entries.isEmpty()) Text(words("لا توجد مفضلات", "No favorites", "Aucun favori", "Keine Favoriten"))
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    items(entries, key = { it.target.toString() }) { entry ->
                        val unavailable = entry.target in unavailableTargets
                        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable(enabled = !busy && !unavailable) { onOpen(entry) }
                                .padding(vertical = 12.dp)) {
                                FavoriteLabel(entry.displaySnapshot.title)
                                FavoriteLabel(entry.displaySnapshot.path, secondary = true)
                                if (unavailable) Text(words(
                                    "غير متاح حالياً", "Currently unavailable", "Indisponible actuellement",
                                    "Derzeit nicht verfügbar"), color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            UserActionIcon("trash", words("حذف", "Remove", "Retirer", "Entfernen"), !busy) { onRemove(entry) }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun FavoritesErrorDialog(onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(words("المفضلة", "Favorites", "Favoris", "Favoriten")) },
        text = { Text(words("تعذر إتمام العملية. قد يكون التواجد غير متاح أو تعذر الوصول إلى التخزين.",
            "The operation could not be completed. The item or storage may be unavailable.",
            "Impossible de terminer l’opération. Le contenu ou le stockage peut être indisponible.",
            "Der Vorgang konnte nicht abgeschlossen werden. Inhalt oder Speicher sind möglicherweise nicht verfügbar.")) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(words("إغلاق", "Close", "Fermer", "Schließen")) } })
}

@Composable
private fun UserActionIcon(kind: String, description: String, onClick: () -> Unit) {
    UserActionIcon(kind, description, true, onClick)
}

@Composable
private fun UserActionIcon(kind: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    val color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = description }) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.width / 24f
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                drawLine(color, Offset(x1*u,y1*u), Offset(x2*u,y2*u), 1.8f*u, StrokeCap.Round)
            when (kind) {
                "trash" -> {
                    line(3f,6f,21f,6f); line(9f,3f,15f,3f)
                    line(9f,3f,9f,6f); line(15f,3f,15f,6f)
                    drawRect(color, Offset(6f*u,6f*u), Size(12f*u,15f*u), style = Stroke(1.8f*u))
                    line(10f,10f,10f,17f); line(14f,10f,14f,17f)
                }
                "menu" -> { line(3f,5f,21f,5f); line(3f,12f,21f,12f); line(3f,19f,21f,19f) }
                else -> { line(6f,6f,18f,18f); line(18f,6f,6f,18f) }
            }
        }
    }
}

@Composable
fun UserServiceMenuButton(onClick: () -> Unit) {
    UserActionIcon("menu", words("القائمة", "Menu", "Menu", "Menü"), onClick)
}

@Composable
fun UserServiceMenu(onFavorites: () -> Unit, onSettings: () -> Unit, onDismiss: () -> Unit,
                    appName: String = "SyriacPlatform", appVersion: String? = null,
                    onManageLibrary: (() -> Unit)? = null) {
    var page by remember { mutableStateOf("menu") }
    val uri = LocalUriHandler.current
    var linkFailed by remember { mutableStateOf(false) }
    val close = words("إغلاق", "Close", "Fermer", "Schließen")
    val title = when (page) {
        "contact" -> words("اتصل بنا", "Contact us", "Contact", "Kontakt")
        "about" -> words("حول التطبيق", "About", "À propos", "Über die App")
        else -> words("القائمة", "Menu", "Menu", "Menü")
    }
    Dialog(onDismissRequest = { if (page == "menu") onDismiss() else page = "menu" }) {
        Surface(shape = MaterialTheme.shapes.large,
            color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface else Color(0xFFF6F0E2),
            contentColor = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.onSurface else Color(0xFF30291E)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    if (page != "menu") org.syriacplatform.presentation.navigation.BackNavigationButton { page = "menu" }
                    FavoriteLabel(title)
                    Spacer(Modifier.weight(1f))
                    UserActionIcon("close", close, onDismiss)
                }
                HorizontalDivider()
                if (page == "menu") {
                    onManageLibrary?.let { ServiceMenuRow("library", words("إدارة المكتبة", "Manage library",
                        "Gérer la bibliothèque", "Bibliothek verwalten"), it) }
                    ServiceMenuRow("star", words("المفضلة", "Favorites", "Favoris", "Favoriten"), onFavorites)
                    ServiceMenuRow("settings", words("الإعدادات", "Settings", "Paramètres", "Einstellungen"), onSettings)
                    ServiceMenuRow("mail", words("اتصل بنا", "Contact us", "Contact", "Kontakt")) { page = "contact" }
                    ServiceMenuRow("info", words("حول التطبيق", "About", "À propos", "Über die App")) { page = "about" }
                } else {
                    Spacer(Modifier.height(12.dp))
                    if (page == "about") {
                        FavoriteLabel(appName)
                        appVersion?.let { Text(it) }
                        FavoriteLabel(words("منصة للتراث السرياني والنصوص والألحان الليتورجية.",
                            "A platform for Syriac heritage, liturgical texts and chants.",
                            "Une plateforme pour le patrimoine syriaque, les textes et chants liturgiques.",
                            "Eine Plattform für das syrische Erbe, liturgische Texte und Gesänge."), true)
                    } else {
                        FavoriteLabel(words("للتواصل والاستفسارات، يرجى زيارة موقعنا واستخدام قسم الاتصال.",
                            "For questions and feedback, visit the contact section of our website.",
                            "Pour vos questions et remarques, consultez la rubrique Contact de notre site.",
                            "Für Fragen und Rückmeldungen besuchen Sie den Kontaktbereich unserer Website."), true)
                    }
                    TextButton(onClick = {
                        try { uri.openUri("https://polusgajo.com") } catch (_: Exception) { linkFailed = true }
                    }) { Text("polusgajo.com") }
                    if (linkFailed) FavoriteLabel(words("تعذر فتح الموقع", "Unable to open website", "Impossible d’ouvrir le site", "Website konnte nicht geöffnet werden"), true)
                }
            }
        }
    }
}

@Composable
private fun ServiceMenuRow(kind: String, label: String, onClick: () -> Unit) {
    val color = if (kind == "star") Color(0xFFB88B2D) else LocalContentColor.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Canvas(Modifier.size(24.dp)) {
            val u = size.width / 24f
            fun line(x1: Float,y1: Float,x2: Float,y2: Float) =
                drawLine(color,Offset(x1*u,y1*u),Offset(x2*u,y2*u),1.8f*u,StrokeCap.Round)
            when(kind) {
                "star" -> {
                    val path = androidx.compose.ui.graphics.Path()
                    repeat(10) { i ->
                        val angle = -kotlin.math.PI / 2 + i * kotlin.math.PI / 5
                        val radius = if (i % 2 == 0) 10f else 4.5f
                        val x = (12f + radius * kotlin.math.cos(angle).toFloat()) * u
                        val y = (12f + radius * kotlin.math.sin(angle).toFloat()) * u
                        if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                    }
                    path.close(); drawPath(path,color)
                }
                "settings" -> {
                    drawCircle(color,7f*u,style=Stroke(2f*u))
                    drawCircle(color,2.5f*u,style=Stroke(1.8f*u))
                    repeat(8) { i ->
                        val a = i*kotlin.math.PI/4
                        val x = kotlin.math.cos(a).toFloat()
                        val y = kotlin.math.sin(a).toFloat()
                        line(12+7*x,12+7*y,12+10*x,12+10*y)
                    }
                }
                "library" -> {
                    line(3f,4f,9f,4f); line(3f,4f,3f,20f); line(3f,20f,9f,20f); line(9f,4f,9f,20f)
                    line(12f,4f,17f,4f); line(12f,4f,12f,20f); line(17f,4f,17f,20f)
                    line(12f,20f,17f,20f); line(19f,5f,22f,20f)
                }
                "mail" -> {
                    drawRect(color,Offset(3f*u,5f*u),Size(18f*u,14f*u),style=Stroke(1.8f*u))
                    line(3f,5f,12f,12f);line(12f,12f,21f,5f)
                }
                else -> {
                    drawCircle(color,10f*u,style=Stroke(1.8f*u))
                    drawCircle(color,1f*u,Offset(12f*u,7f*u))
                    line(12f,11f,12f,17f)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) { FavoriteLabel(label, true) }
        Canvas(Modifier.size(18.dp)) {
            val u = size.width / 18f
            val tip = if (rtl) 6f else 12f
            val tail = if (rtl) 12f else 6f
            drawLine(color,Offset(tail*u,3*u),Offset(tip*u,9*u),1.5f*u,StrokeCap.Round)
            drawLine(color,Offset(tip*u,9*u),Offset(tail*u,15*u),1.5f*u,StrokeCap.Round)
        }
    }
    HorizontalDivider()
}

@Composable
fun UserSettingsDialog(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(words("الإعدادات", "Settings", "Paramètres", "Einstellungen"), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    UserActionIcon("close", words("إغلاق", "Close", "Fermer", "Schließen"), onDismiss)
                }
                content()
            }
        }
    }
}

/** Settings failures are reported without mislabeling them as a favorites error. */
@Composable
fun UserSettingsErrorDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(words("الإعدادات", "Settings", "Paramètres", "Einstellungen")) },
        text = { Text(words("تعذر حفظ الإعدادات، يرجى المحاولة مرة أخرى.",
            "Settings could not be saved. Please try again.",
            "Impossible d’enregistrer les paramètres. Veuillez réessayer.",
            "Die Einstellungen konnten nicht gespeichert werden. Bitte erneut versuchen.")) },
        confirmButton = { TextButton(onClick = onDismiss) {
            Text(words("إغلاق", "Close", "Fermer", "Schließen"))
        } }
    )
}
