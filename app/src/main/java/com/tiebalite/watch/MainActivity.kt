package com.tiebalite.watch

import android.os.Bundle
import android.view.MotionEvent
import android.view.ViewGroup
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
import com.tiebalite.watch.haptics.CrownScrollTargetRegistry
import com.tiebalite.watch.haptics.RotaryHapticManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.tiebalite.watch.ui.FloorScreen
import com.tiebalite.watch.ui.ForumScreen
import com.tiebalite.watch.ui.ForumsScreen
import com.tiebalite.watch.ui.HomeScreen
import com.tiebalite.watch.ui.ImageViewerScreen
import com.tiebalite.watch.ui.SettingsScreen
import com.tiebalite.watch.ui.ThreadScreen

import com.tiebalite.watch.ui.TiebaColors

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
        @Suppress("DEPRECATION")
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        lifecycleScope.launch(Dispatchers.Default) {
            RotaryHapticManager.initOplusLinearmotor(applicationContext)
        }

        // 读取系统表冠滚动系数（与 HeyLauncher 同源），保证灵敏度与系统应用一致
        CrownScrollHelper.ensureSystemScrollFactor(applicationContext)
        setContent {
            MaterialTheme(colors = TiebaColors.wearColors) {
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

                androidx.wear.compose.material.SwipeToDismissBox(
                    onDismissed = {
                        if (backStack.size > 1) {
                            backStack.removeAt(backStack.lastIndex)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                    hasBackground = backStack.size > 1,
                    backgroundKey = if (backStack.size > 1) backStack[backStack.size - 2] else "base",
                    contentKey = currentScreen,
                ) { isBackground: Boolean ->
                    val isActive = !isBackground
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.tiebalite.watch.ui.LocalIsActiveScreen provides isActive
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

    /**
     * 顶层分发事件：优先处理页面注册的表冠滚动目标，再分发给原生 View 树
     */
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (CrownScrollHelper.isCrownScrollEvent(event)) {
            val delta = CrownScrollHelper.extractCrownDelta(event)
            if (abs(delta) > 0.001f) {
                // 转动方向偏好（设置页可切换）：全应用唯一反相点，避免各页面各自处理造成双重取反
                val effectiveDelta = if (viewModel.crownInverted.value) -delta else delta
                if (CrownScrollTargetRegistry.active?.onCrownDelta(effectiveDelta) == true) {
                    return true
                }
            }
        }
        if (super.dispatchGenericMotionEvent(event)) {
            return true
        }
        val focus = currentFocus
        if (focus != null && focus.dispatchGenericMotionEvent(event)) {
            return true
        }
        // 表冠焦点防死锁兜底路由：当 Compose 悬浮组件夺走焦点导致原生 View 失去焦点时，直接寻址并向内部活跃列表下发
        if (CrownScrollHelper.isCrownScrollEvent(event)) {
            val root = window.decorView as? ViewGroup
            if (root != null && dispatchRotaryToActiveScrollView(root, event)) {
                return true
            }
        }
        return false
    }

    private fun dispatchRotaryToActiveScrollView(viewGroup: ViewGroup, event: MotionEvent): Boolean {
        for (i in 0 until viewGroup.childCount) {
            val child = viewGroup.getChildAt(i)
            if (child.isShown && (child is android.widget.ScrollView || child is android.widget.ListView)) {
                if (child.dispatchGenericMotionEvent(event)) {
                    return true
                }
            }
            if (child is ViewGroup && child.isShown) {
                if (dispatchRotaryToActiveScrollView(child, event)) {
                    return true
                }
            }
        }
        return false
    }
}

