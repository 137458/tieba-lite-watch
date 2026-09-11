package com.tiebalite.watch

import android.os.Bundle
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.tiebalite.watch.haptics.CrownEventRouter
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
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        lifecycleScope.launch(Dispatchers.Default) {
            RotaryHapticManager.prewarm(applicationContext)
        }
        setContent {
            MaterialTheme(colors = watchColors) {
                val navController = rememberSwipeDismissableNavController()
                val message by viewModel.message.collectAsStateWithLifecycle()
                LaunchedEffect(message) {
                    message?.let {
                        Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                        viewModel.clearMessage()
                    }
                }
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    SwipeDismissableNavHost(navController = navController, startDestination = "home") {
                        composable("home") {
                            HomeScreen(viewModel, onForums = { navController.navigate("forums") }, onSettings = { navController.navigate("settings") }, onThread = { navController.navigate("thread/$it") }, onImage = { viewModel.showImage(it); navController.navigate("image") })
                        }
                        composable("forums") { ForumsScreen(viewModel, onForum = { navController.navigate("forum/${encode(it)}") }) }
                        composable("settings") { SettingsScreen(viewModel) }
                        composable("forum/{name}") { entry ->
                            ForumScreen(viewModel, decode(entry.arguments?.getString("name").orEmpty()), onThread = { navController.navigate("thread/$it") }, onImage = { viewModel.showImage(it); navController.navigate("image") })
                        }
                        composable("thread/{tid}") { entry ->
                            val tid = entry.arguments?.getString("tid")?.toLongOrNull() ?: 0L
                            ThreadScreen(viewModel, tid, onFloor = { pid -> navController.navigate("floor/$tid/$pid") }, onImage = { viewModel.showImage(it); navController.navigate("image") })
                        }
                        composable("floor/{tid}/{pid}") { entry ->
                            FloorScreen(viewModel, entry.arguments?.getString("tid")?.toLongOrNull() ?: 0, entry.arguments?.getString("pid")?.toLongOrNull() ?: 0)
                        }
                        composable("image") { ImageViewerScreen(viewModel) }
                    }
                }
            }
        }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (CrownEventRouter.isCrown(event)) {
            val rawDelta = CrownEventRouter.rawDelta(event)
            val pixels = CrownScrollHelper.rawDetentsToPixels(this, rawDelta)
            if (abs(pixels) > 0.001f && CrownEventRouter.dispatch(pixels)) return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> CrownEventRouter.setTouching(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> CrownEventRouter.setTouching(false)
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onPause() {
        // A lost window may never deliver the terminal touch event.
        CrownEventRouter.setTouching(false)
        super.onPause()
    }

    private fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
    private fun decode(value: String) = URLDecoder.decode(value, StandardCharsets.UTF_8.name())
}

private val watchColors = Colors(
    primary = Color(0xFF68A9FF), primaryVariant = Color(0xFF2D7DE0), secondary = Color(0xFF5CE1B9),
    background = Color.Black, surface = Color(0xFF111318), error = Color(0xFFFF6B6B),
    onPrimary = Color.Black, onSecondary = Color.Black, onBackground = Color.White, onSurface = Color.White, onError = Color.Black,
)
