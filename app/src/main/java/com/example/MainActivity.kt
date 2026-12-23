package com.example

import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.game.ExternalInputType
import com.example.game.GameViewModel
import com.example.ui.GameScreen
import com.example.ui.theme.SuperMarioBrosTheme
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private val gameViewModel: GameViewModel by viewModels()
    private var triggerRunHeld = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()
        setContent {
            SuperMarioBrosTheme {
                GameScreen(viewModel = gameViewModel)
            }
        }
    }

    fun applyLowLatencyMode(enabled: Boolean) {
        runCatching {
            val dm = getSystemService(DisplayManager::class.java)
            val disp = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            val attrs = window.attributes
            attrs.preferredDisplayModeId = if (enabled) {
                disp?.supportedModes?.maxByOrNull { it.refreshRate }?.modeId ?: 0
            } else {
                0
            }
            window.attributes = attrs
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        gameViewModel.onAppResume()
    }

    override fun onPause() {
        gameViewModel.onAppPause()
        super.onPause()
    }

    private fun isGamepadEvent(source: Int): Boolean {
        return (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (handleKeyEvent(keyCode, event, isDown = true)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (handleKeyEvent(keyCode, event, isDown = false)) return true
        return super.onKeyUp(keyCode, event)
    }

    private fun handleKeyEvent(keyCode: Int, event: KeyEvent, isDown: Boolean): Boolean {
        if (event.repeatCount > 0) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D,
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S,
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W,
                KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_K,
                KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
                KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
                KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_J -> true
                else -> false
            }
        }

        val inputType = if (isGamepadEvent(event.source)) {
            ExternalInputType.GAMEPAD
        } else {
            ExternalInputType.KEYBOARD
        }

        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_A -> {
                gameViewModel.markExternalInput(inputType)
                gameViewModel.extLeft = isDown
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_D -> {
                gameViewModel.markExternalInput(inputType)
                gameViewModel.extRight = isDown
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> {
                gameViewModel.markExternalInput(inputType)
                gameViewModel.extDown = isDown
                true
            }
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> {
                gameViewModel.markExternalInput(inputType)
                gameViewModel.extUp = isDown
                if (inputType == ExternalInputType.KEYBOARD) {
                    if (isDown) gameViewModel.onExtJumpDown() else gameViewModel.onExtJumpUp()
                }
                true
            }
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_K,
            KeyEvent.KEYCODE_BUTTON_A -> {
                gameViewModel.markExternalInput(inputType)
                if (isDown) gameViewModel.onExtJumpDown() else gameViewModel.onExtJumpUp()
                true
            }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_J,
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_R1 -> {
                gameViewModel.markExternalInput(inputType)
                if (isDown) gameViewModel.onExtRunDown() else gameViewModel.onExtRunUp()
                true
            }
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE -> {
                if (isDown) {
                    gameViewModel.markExternalInput(inputType)
                    gameViewModel.togglePause()
                }
                true
            }
            KeyEvent.KEYCODE_M -> {
                if (isDown) {
                    gameViewModel.markExternalInput(inputType)
                    gameViewModel.toggleQuickMute()
                }
                true
            }
            else -> false
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (isGamepadEvent(event.source) && event.action == MotionEvent.ACTION_MOVE) {
            val axisX = event.getAxisValue(MotionEvent.AXIS_X)
            val axisY = event.getAxisValue(MotionEvent.AXIS_Y)
            val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
            val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)

            val deadZone = 0.28f
            val finalX = if (abs(hatX) > 0.1f) hatX else axisX
            val finalY = if (abs(hatY) > 0.1f) hatY else axisY

            if (abs(finalX) > deadZone || abs(finalY) > deadZone) {
                gameViewModel.markExternalInput(ExternalInputType.GAMEPAD)
            }
            gameViewModel.extLeft = finalX < -deadZone
            gameViewModel.extRight = finalX > deadZone
            gameViewModel.extDown = finalY > deadZone
            gameViewModel.extUp = finalY < -deadZone

            val rt = event.getAxisValue(MotionEvent.AXIS_RTRIGGER)
            val lt = event.getAxisValue(MotionEvent.AXIS_LTRIGGER)
            val triggerActive = rt > 0.4f || lt > 0.4f
            if (triggerActive && !triggerRunHeld) {
                triggerRunHeld = true
                gameViewModel.markExternalInput(ExternalInputType.GAMEPAD)
                gameViewModel.onExtRunDown()
            } else if (!triggerActive && triggerRunHeld) {
                triggerRunHeld = false
                gameViewModel.onExtRunUp()
            }
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
