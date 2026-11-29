package com.ipopulse.app

import android.Manifest
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ipopulse.app.data.MIN
import com.ipopulse.app.data.Prefs
import com.ipopulse.app.data.Repo
import com.ipopulse.app.ui.isDarkMode
import com.ipopulse.app.ui.AllotmentScreen
import com.ipopulse.app.ui.CheckScreen
import com.ipopulse.app.ui.DetailScreen
import com.ipopulse.app.ui.HomeScreen
import com.ipopulse.app.ui.IpoTheme
import com.ipopulse.app.ui.PanScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val navRequest = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        applyBarStyle(Prefs.themeMode)
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            IpoTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    AppRoot(navRequest) { navRequest.value = null }
                }
            }
        }
        // Status-bar icons follow the app's own light/dark choice.
        lifecycleScope.launch { Prefs.theme.collect { applyBarStyle(it) } }
        // Keep data fresh while the app is on screen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    Repo.refreshIfStale(5 * MIN)
                    delay(60_000L)
                }
            }
        }
    }

    private fun applyBarStyle(mode: String) {
        val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val t = android.graphics.Color.TRANSPARENT
        val style = if (isDarkMode(mode, systemDark)) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_ALLOT, false) == true) {
            navRequest.value = i.getStringExtra(EXTRA_IPO) ?: "allotment"
        }
    }

    companion object {
        const val EXTRA_IPO = "ipoId"
        const val EXTRA_ALLOT = "openAllotment"
    }
}

private sealed interface Screen {
    data class Detail(val id: String) : Screen
    data class Check(val ipoId: String) : Screen
}

private data class TabItem(val label: String, val icon: ImageVector)

@Composable
private fun AppRoot(navRequest: StateFlow<String?>, onNavConsumed: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val stack = remember { mutableStateListOf<Screen>() }
    val ctx = LocalContext.current

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val nav by navRequest.collectAsState()
    LaunchedEffect(nav) {
        if (nav != null) {
            stack.clear()
            tab = 1
            onNavConsumed()
        }
    }

    val top = stack.lastOrNull()
    BackHandler(enabled = top != null) { stack.removeAt(stack.lastIndex) }

    val pop: () -> Unit = { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    val openDetail: (String) -> Unit = { stack.add(Screen.Detail(it)) }
    val openCheck: (String) -> Unit = { stack.add(Screen.Check(it)) }

    when (top) {
        is Screen.Detail -> DetailScreen(top.id, onBack = pop, onCheck = openCheck)
        is Screen.Check -> CheckScreen(top.ipoId, onBack = pop)
        null -> {
            val tabs = listOf(
                TabItem("IPOs", Icons.AutoMirrored.Outlined.List),
                TabItem("Allotment", Icons.Outlined.CheckCircle),
                TabItem("Account", Icons.Outlined.Person),
            )
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    androidx.compose.foundation.layout.Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                            tabs.forEachIndexed { i, t ->
                                NavigationBarItem(
                                    selected = tab == i,
                                    onClick = { tab = i },
                                    icon = { Icon(t.icon, null, Modifier.size(24.dp)) },
                                    label = { Text(t.label, style = MaterialTheme.typography.labelMedium) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        }
                    
                    }
                },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    when (tab) {
                        0 -> HomeScreen(onOpen = openDetail, onGoAccount = { tab = 2 })
                        1 -> AllotmentScreen(onCheck = openCheck, onOpen = openDetail, onGoPans = { tab = 2 })
                        else -> PanScreen()
                    }
                }
            }
        }
    }
}
