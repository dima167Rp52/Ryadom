package app.ryadom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.location.Location
import android.location.LocationManager
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircle
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.util.Locale

private const val LANGUAGE_PREFS = "ryadom_settings"
private const val LANGUAGE_KEY = "app_language"
private const val LANGUAGE_SYSTEM = "system"

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val language = newBase.getSharedPreferences(LANGUAGE_PREFS, Context.MODE_PRIVATE)
            .getString(LANGUAGE_KEY, LANGUAGE_SYSTEM) ?: LANGUAGE_SYSTEM

        val localizedContext = if (language == LANGUAGE_SYSTEM) {
            Locale.setDefault(newBase.resources.configuration.locale ?: Locale.getDefault())
            newBase
        } else {
            val locale = Locale.forLanguageTag(language)
            Locale.setDefault(locale)
            val configuration = Configuration(newBase.resources.configuration)
            configuration.setLocale(locale)
            newBase.createConfigurationContext(configuration)
        }
        super.attachBaseContext(localizedContext)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            RyadomTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RyadomApp()
                }
            }
        }
    }
}

private enum class AppTab(val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.home, Icons.Outlined.Home),
    MAP(R.string.map, Icons.Outlined.Map),
    CREATE(R.string.create, Icons.Outlined.AddCircle),
    CHATS(R.string.chats, Icons.Outlined.ChatBubbleOutline),
    PROFILE(R.string.profile, Icons.Outlined.PersonOutline)
}

private data class DemoRequest(
    val titleRes: Int,
    val descriptionRes: Int,
    val distanceRes: Int,
    val icon: ImageVector
)

private val demoRequests = listOf(
    DemoRequest(R.string.sample_1_title, R.string.sample_1_description, R.string.distance_1, Icons.Outlined.FavoriteBorder),
    DemoRequest(R.string.sample_2_title, R.string.sample_2_description, R.string.distance_2, Icons.Outlined.Shield),
    DemoRequest(R.string.sample_3_title, R.string.sample_3_description, R.string.distance_3, Icons.Outlined.LocationOn)
)

@Composable
private fun RyadomApp() {
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableStateOf(AppTab.HOME) }
    var userLocation by remember { mutableStateOf<Location?>(null) }
    var selectedLanguage by rememberSaveable {
        mutableStateOf(
            context.getSharedPreferences(LANGUAGE_PREFS, Context.MODE_PRIVATE)
                .getString(LANGUAGE_KEY, LANGUAGE_SYSTEM) ?: LANGUAGE_SYSTEM
        )
    }

    val changeLanguage: (String) -> Unit = { language ->
        context.getSharedPreferences(LANGUAGE_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(LANGUAGE_KEY, language)
            .apply()
        selectedLanguage = language
        (context as? ComponentActivity)?.recreate()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allowed = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (allowed) {
            userLocation = getLastKnownLocation(context)
            if (userLocation == null) {
                Toast.makeText(context, R.string.location_unavailable, Toast.LENGTH_LONG).show()
            }
        }
    }

    val requestLocation = {
        val fineGranted = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        val coarseGranted = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

        if (fineGranted || coarseGranted) {
            userLocation = getLastKnownLocation(context)
            if (userLocation == null) {
                Toast.makeText(context, R.string.location_unavailable, Toast.LENGTH_LONG).show()
            }
        } else {
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 8.dp) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        icon = {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = stringResource(tab.labelRes),
                                modifier = Modifier.size(22.dp)
                            )
                        },
                        label = {
                            Text(stringResource(tab.labelRes), maxLines = 1, fontSize = 10.sp)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF159B62),
                            selectedTextColor = Color(0xFF159B62),
                            indicatorColor = Color(0xFFE5F5EC),
                            unselectedIconColor = Color(0xFF819187),
                            unselectedTextColor = Color(0xFF819187)
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (selectedTab) {
                AppTab.HOME -> HomeScreen(userLocation, requestLocation) {
                    selectedTab = AppTab.CREATE
                }
                AppTab.MAP -> MapScreen(userLocation, requestLocation)
                AppTab.CREATE -> CreateRequestScreen()
                AppTab.CHATS -> EmptyChatsScreen()
                AppTab.PROFILE -> ProfileScreen(userLocation, selectedLanguage, changeLanguage)
            }
        }
    }
}

@SuppressLint("MissingPermission")
private fun getLastKnownLocation(context: Context): Location? {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        ?: return null
    return manager.getProviders(true)
        .mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }
        .maxByOrNull { it.time }
}

@Composable
private fun HomeScreen(location: Location?, onLocate: () -> Unit, onCreateRequest: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(Color(0xFFE5F5EC), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.FavoriteBorder, null, tint = Color(0xFF159B62), modifier = Modifier.size(25.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column {
                Text("Ryadom", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Color(0xFF18392B))
                Text(stringResource(R.string.tagline), fontSize = 12.sp, color = Color(0xFF7C8C83))
            }
        }

        Spacer(Modifier.height(22.dp))
        Text(
            stringResource(R.string.greeting),
            fontSize = 25.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF18392B)
        )
        Spacer(Modifier.height(7.dp))
        Text(stringResource(R.string.nearby_title), fontSize = 15.sp, color = Color(0xFF718077))
        Spacer(Modifier.height(16.dp))

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFE8F6EE))
        ) {
            Column(Modifier.padding(17.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.LocationOn, null, tint = Color(0xFF168B58))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.radius_15), color = Color(0xFF176B49), fontWeight = FontWeight.SemiBold)
                    }
                    Icon(Icons.Outlined.MyLocation, null, tint = Color(0xFF168B58))
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    if (location == null) stringResource(R.string.location_title) else stringResource(R.string.location_ready),
                    color = Color(0xFF244B38),
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    stringResource(R.string.location_description),
                    color = Color(0xFF587466),
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(13.dp))
                Button(
                    onClick = onLocate,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF159B62), contentColor = Color.White),
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.MyLocation, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.allow_location))
                }
            }
        }

        Spacer(Modifier.height(23.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(stringResource(R.string.nearby_title), color = Color(0xFF18392B), fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Box(
                Modifier.background(Color(0xFFFFF2D9), RoundedCornerShape(20.dp)).padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(stringResource(R.string.sample_badge), color = Color(0xFF94651B), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(11.dp))
        demoRequests.forEach { request ->
            DemoRequestCard(request)
            Spacer(Modifier.height(10.dp))
        }
        Button(
            onClick = onCreateRequest,
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF159B62)),
            shape = RoundedCornerShape(15.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 22.dp)
        ) {
            Icon(Icons.Outlined.AddCircle, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.create_title))
        }
    }
}

@Composable
private fun DemoRequestCard(request: DemoRequest) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(15.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                Modifier.size(43.dp).background(Color(0xFFEAF6EF), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(request.icon, null, tint = Color(0xFF159B62))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(request.titleRes), color = Color(0xFF203D2F), fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(stringResource(request.descriptionRes), color = Color(0xFF738178), fontSize = 12.sp, lineHeight = 17.sp)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(request.distanceRes), color = Color(0xFF159B62), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun MapScreen(location: Location?, onLocate: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(stringResource(R.string.map), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF18392B))
        Spacer(Modifier.height(5.dp))
        Text(stringResource(R.string.map_note), fontSize = 12.sp, lineHeight = 17.sp, color = Color(0xFF718077))
        Spacer(Modifier.height(12.dp))
        MapView(location, Modifier.weight(1f))
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onLocate,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF159B62))
        ) {
            Icon(Icons.Outlined.MyLocation, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.allow_location))
        }
    }
}

@Composable
private fun MapView(location: Location?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.loadsImagesAutomatically = true
            settings.blockNetworkLoads = false
            settings.userAgentString = settings.userAgentString + " Ryadom/0.1 (+https://github.com/dima167Rp52/Ryadom)"
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            webViewClient = WebViewClient()
            loadUrl("file:///android_asset/map.html")
        }
    }
    AndroidView(
        factory = { webView },
        modifier = modifier.fillMaxWidth().background(Color(0xFFEAF1EC), RoundedCornerShape(18.dp))
    )
    LaunchedEffect(location?.latitude, location?.longitude) {
        if (location != null) {
            val script = "if (window.ryadomMapReady && window.ryadomSetUserLocation) { window.ryadomSetUserLocation(" +
                location.latitude + "," + location.longitude +
                "); } else { window.ryadomPendingLocation = [" + location.latitude + "," +
                location.longitude + "]; }"
            webView.evaluateJavascript(script, null)
        }
    }
    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }
}

@Composable
private fun CreateRequestScreen() {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("daily") }
    var placeHint by rememberSaveable { mutableStateOf("") }
    var showSavedDialog by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        Text(stringResource(R.string.create_title), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF18392B))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.server_status), color = Color(0xFF8B6C2F), fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.field_title)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            singleLine = true
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text(stringResource(R.string.field_description)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 4,
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.field_category), color = Color(0xFF53665B), fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            CategoryChip(stringResource(R.string.category_daily), category == "daily") { category = "daily" }
            CategoryChip(stringResource(R.string.category_tech), category == "tech") { category = "tech" }
            CategoryChip(stringResource(R.string.category_move), category == "move") { category = "move" }
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = placeHint,
            onValueChange = { placeHint = it },
            label = { Text(stringResource(R.string.field_place)) },
            placeholder = { Text(stringResource(R.string.place_hint)) },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.privacy_text), color = Color(0xFF748179), fontSize = 12.sp, lineHeight = 17.sp)
        Spacer(Modifier.height(18.dp))
        Button(
            onClick = {
                if (title.isBlank() || description.isBlank()) {
                    Toast.makeText(context, R.string.field_title, Toast.LENGTH_SHORT).show()
                } else {
                    showSavedDialog = true
                }
            },
            enabled = title.isNotBlank() && description.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF159B62))
        ) {
            Text(stringResource(R.string.save_draft))
        }
    }

    if (showSavedDialog) {
        AlertDialog(
            onDismissRequest = { showSavedDialog = false },
            title = { Text(stringResource(R.string.draft_title)) },
            text = { Text(stringResource(R.string.draft_saved)) },
            confirmButton = {
                TextButton(onClick = { showSavedDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }
}

@Composable
private fun CategoryChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(30.dp),
        color = if (selected) Color(0xFFE4F5EB) else Color.White,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) Color(0xFF159B62) else Color(0xFFDCE8E0)
        )
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            color = if (selected) Color(0xFF16784E) else Color(0xFF65746B),
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
private fun EmptyChatsScreen() {
    Column(
        Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(76.dp).background(Color(0xFFE5F5EC), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.ChatBubbleOutline, null, tint = Color(0xFF159B62), modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.chats), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF18392B))
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.chat_empty), color = Color(0xFF718077), fontSize = 14.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun ProfileScreen(location: Location?, selectedLanguage: String, onLanguageSelected: (String) -> Unit) {
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    val selectedLanguageLabel = when (selectedLanguage) {
        "ru" -> stringResource(R.string.language_russian)
        "en" -> stringResource(R.string.language_english)
        "tr" -> stringResource(R.string.language_turkish)
        else -> stringResource(R.string.language_system)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text(stringResource(R.string.profile_title), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color(0xFF18392B))
        Spacer(Modifier.height(18.dp))
        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(52.dp).background(Color(0xFFE5F5EC), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.PersonOutline, null, tint = Color(0xFF159B62), modifier = Modifier.size(29.dp))
                }
                Spacer(Modifier.width(13.dp))
                Column {
                    Text(stringResource(R.string.profile_guest), color = Color(0xFF203D2F), fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.server_status), color = Color(0xFF7A8980), fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(13.dp))
        InfoCard(
            stringResource(R.string.radius_15),
            if (location == null) stringResource(R.string.location_title) else stringResource(R.string.location_ready),
            Icons.Outlined.LocationOn
        )
        Spacer(Modifier.height(12.dp))
        InfoCard(stringResource(R.string.privacy_title), stringResource(R.string.privacy_text), Icons.Outlined.Shield)
        Spacer(Modifier.height(12.dp))
        Surface(
            onClick = { showLanguageDialog = true },
            shape = RoundedCornerShape(18.dp),
            color = Color.White
        ) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🌐", fontSize = 23.sp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.language_title), color = Color(0xFF203D2F), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(selectedLanguageLabel, color = Color(0xFF718077), fontSize = 12.sp)
                }
                Text("›", color = Color(0xFF159B62), fontSize = 26.sp)
            }
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.language_title)) },
            text = {
                Column {
                    LanguageOptionRow(R.string.language_system, selectedLanguage == LANGUAGE_SYSTEM) {
                        showLanguageDialog = false
                        onLanguageSelected(LANGUAGE_SYSTEM)
                    }
                    LanguageOptionRow(R.string.language_russian, selectedLanguage == "ru") {
                        showLanguageDialog = false
                        onLanguageSelected("ru")
                    }
                    LanguageOptionRow(R.string.language_english, selectedLanguage == "en") {
                        showLanguageDialog = false
                        onLanguageSelected("en")
                    }
                    LanguageOptionRow(R.string.language_turkish, selectedLanguage == "tr") {
                        showLanguageDialog = false
                        onLanguageSelected("tr")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
    }
}

@Composable
private fun LanguageOptionRow(labelRes: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(stringResource(labelRes), modifier = Modifier.padding(start = 8.dp), color = Color(0xFF203D2F))
    }
}

@Composable
private fun InfoCard(title: String, body: String, icon: ImageVector) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(icon, null, tint = Color(0xFF159B62))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, color = Color(0xFF203D2F), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(body, color = Color(0xFF718077), fontSize = 12.sp, lineHeight = 17.sp)
            }
        }
    }
}
