package com.tiebalite.watch

import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import com.tiebalite.watch.haptics.CrownScrollHelper
import com.tiebalite.watch.haptics.RotaryHapticManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.tiebalite.watch.ui.FloorScreen
import com.tiebalite.watch.ui.ForumScreen
import com.tiebalite.watch.ui.ForumsScreen
import com.tiebalite.watch.ui.HomeScreen
import com.tiebalite.watch.ui.ImageViewerScreen
import com.tiebalite.watch.ui.SettingsScreen
import com.tiebalite.watch.ui.ThreadScreen

sealed class AppScreen {
    object Home : AppScreen()
    object Forums : AppScreen()
    object Settings : AppScreen()
    data class Forum(val name: String) : AppScreen()
    data class Thread(val tid: Long) : AppScreen()
    data class Floor(val tid: Long, val pid: Long) : AppScreen()
    object ImageViewer : AppScreen()
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            window.insetsController?.let { controller ->
                controller.hide(android.view.WindowInsets.Type.statusBars())
                controller.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
        lifecycleScope.launch(Dispatchers.Default) {
            RotaryHapticManager.initOplusLinearmotor(applicationContext)
        }
        setContent {
            MaterialTheme(colors = watchColors) {
                val backStack = remember { mutableStateListOf<AppScreen>(AppScreen.Home) }
                val currentScreen = backStack.lastOrNull() ?: AppScreen.Home

                BackHandler(enabled = backStack.size > 1) {
                    backStack.removeAt(backStack.lastIndex)
                }

                val message by viewModel.message.collectAsStateWithLifecycle()
                LaunchedEffect(message) {
                    message?.let {
                        Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                        viewModel.clearMessage()
                    }
                }

                val crownInverted by viewModel.crownInverted.collectAsStateWithLifecycle()

                androidx.wear.compose.material.SwipeToDismissBox(
                    onDismissed = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                    },
                    modifier = Modifier.fillMaxSize().background(Color.Black),
                    hasBackground = backStack.size > 1,
                    backgroundKey = if (backStack.size > 1) backStack[backStack.size - 2] else "base",
                    contentKey = currentScreen,
                ) { isBackground: Boolean ->
                    val isActive = !isBackground
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.tiebalite.watch.ui.LocalIsActiveScreen provides isActive,
                        com.tiebalite.watch.ui.LocalCrownInverted provides crownInverted
                    ) {
                        val screenToRender = if (isBackground && backStack.size > 1) {
                            backStack[backStack.size - 2]
                        } else {
                            currentScreen
                        }

                        when (val screen = screenToRender) {
                            is AppScreen.Home -> HomeScreen(
                                vm = viewModel,
                                onForums = { backStack.add(AppScreen.Forums) },
                                onSettings = { backStack.add(AppScreen.Settings) },
                                onThread = { backStack.add(AppScreen.Thread(it)) },
                                onImage = {
                                    viewModel.showImage(it)
                                    backStack.add(AppScreen.ImageViewer)
                                }
                            )
                            is AppScreen.Forums -> ForumsScreen(
                                vm = viewModel,
                                onForum = { backStack.add(AppScreen.Forum(it)) }
                            )
                            is AppScreen.Settings -> SettingsScreen(vm = viewModel)
                            is AppScreen.Forum -> ForumScreen(
                                vm = viewModel,
                                name = screen.name,
                                onThread = { backStack.add(AppScreen.Thread(it)) },
                                onImage = {
                                    viewModel.showImage(it)
                                    backStack.add(AppScreen.ImageViewer)
                                }
                            )
                            is AppScreen.Thread -> ThreadScreen(
                                vm = viewModel,
                                tid = screen.tid,
                                onFloor = { pid -> backStack.add(AppScreen.Floor(screen.tid, pid)) },
                                onImage = {
                                    viewModel.showImage(it)
                                    backStack.add(AppScreen.ImageViewer)
                                }
                            )
                            is AppScreen.Floor -> FloorScreen(
                                vm = viewModel,
                                tid = screen.tid,
                                pid = screen.pid
                            )
                            is AppScreen.ImageViewer -> ImageViewerScreen(
                                vm = viewModel,
                                onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (CrownScrollHelper.isCrownScrollEvent(event)) {
            val delta = CrownScrollHelper.extractCrownDelta(event)
            if (delta != 0f && com.tiebalite.watch.haptics.RotaryBus.dispatch(delta)) {
                return true
            }
        }
        if (super.dispatchGenericMotionEvent(event)) {
            return true
        }
        val focus = currentFocus
        if (focus != null && focus.dispatchGenericMotionEvent(event)) {
            return true
        }
        return false
    }
}

private val watchColors = Colors(
    primary = Color(0xFF68A9FF), primaryVariant = Color(0xFF2D7DE0), secondary = Color(0xFF5CE1B9),
    background = Color.Black, surface = Color(0xFF111318), error = Color(0xFFFF6B6B),
    onPrimary = Color.Black, onSecondary = Color.Black, onBackground = Color.White, onSurface = Color.White, onError = Color.Black,
)
