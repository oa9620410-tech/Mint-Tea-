package com.anterago.minttea

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anterago.minttea.feature.blocking.BlockingScreen
import com.anterago.minttea.feature.calendar.CalendarScreen
import com.anterago.minttea.feature.focus.FocusScreen
import com.anterago.minttea.feature.habits.HabitsScreen
import com.anterago.minttea.feature.inbox.InboxScreen
import com.anterago.minttea.feature.more.MoreScreen
import com.anterago.minttea.feature.more.Overlay
import com.anterago.minttea.feature.more.SettingsScreen
import com.anterago.minttea.feature.status.StatusScreen
import com.anterago.minttea.feature.tasks.TasksScreen
import com.anterago.minttea.feature.today.TodayScreen
import com.anterago.minttea.feature.usage.UsageScreen
import com.anterago.minttea.ui.MintGreen
import com.anterago.minttea.ui.MintTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MintTheme { App() } }
    }
}

private data class MainTab(val label: String, val icon: @Composable () -> Unit)

@Composable
private fun App() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var overlay by rememberSaveable { mutableStateOf<String?>(null) }
    val tabs = listOf(
        MainTab("اليوم") { Icon(Icons.Default.Home, contentDescription = null) },
        MainTab("المهام") { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
        MainTab("التقويم") { Icon(Icons.Default.DateRange, contentDescription = null) },
        MainTab("العادات") { Icon(Icons.Default.Star, contentDescription = null) },
        MainTab("المزيد") { Icon(Icons.Default.Menu, contentDescription = null) },
    )
    BackHandler(enabled = overlay != null) { overlay = null }

    Scaffold(
        bottomBar = {
            if (overlay == null) {
                NavigationBar {
                    tabs.forEachIndexed { i, item ->
                        NavigationBarItem(
                            modifier = Modifier.testTag("tab_$i"),
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = item.icon,
                            label = { Text(item.label) },
                        )
                    }
                }
            }
        }
    ) { padding ->
        val m = Modifier.padding(padding)
        if (overlay != null) {
            val current = Overlay.entries.firstOrNull { it.name == overlay }
            if (current == null) {
                overlay = null
            } else {
                OverlayHost(current, onBack = { overlay = null }, modifier = m)
            }
        } else {
            when (tab) {
                0 -> TodayScreen(m, onOpenTasks = { tab = 1 }, onOpenInbox = { overlay = Overlay.INBOX.name })
                1 -> TasksScreen(m)
                2 -> CalendarScreen(m)
                3 -> HabitsScreen(m)
                else -> MoreScreen(m, onOpen = { overlay = it.name })
            }
        }
    }
}

@Composable
private fun OverlayHost(overlay: Overlay, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onBack) { Text("‹ رجوع") }
            Text(
                overlay.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MintGreen,
            )
        }
        val m = Modifier.weight(1f).fillMaxWidth()
        when (overlay) {
            Overlay.INBOX -> InboxScreen(m)
            Overlay.FOCUS -> FocusScreen(m)
            Overlay.BLOCKING -> BlockingScreen(m)
            Overlay.USAGE -> UsageScreen(m)
            Overlay.STATUS -> StatusScreen(m)
            Overlay.SETTINGS -> SettingsScreen(m)
        }
    }
}
