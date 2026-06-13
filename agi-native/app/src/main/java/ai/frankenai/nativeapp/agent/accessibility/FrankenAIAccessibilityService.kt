package ai.frankenai.nativeapp.agent.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class FrankenAIAccessibilityService : AccessibilityService() {

    private val _screenState = MutableStateFlow<ScreenState?>(null)
    val screenState: StateFlow<ScreenState?> = _screenState.asStateFlow()

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                captureScreen()
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility service interrupted")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "frankenAI Accessibility Service connected")
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
    }

    private fun captureScreen() {
        val rootNode = rootInActiveWindow ?: return
        try {
            val elements = mutableListOf<UIElement>()
            traverseNode(rootNode, elements)
            _screenState.value = ScreenState(
                packageName = rootNode.packageName?.toString() ?: "",
                className = rootNode.className?.toString() ?: "",
                elements = elements
            )
        } finally {
            rootNode.recycle()
        }
    }

    private fun traverseNode(node: AccessibilityNodeInfo, elements: MutableList<UIElement>) {
        if (node == null) return

        val bounds = android.graphics.Rect()
        node.getBoundsInScreen(bounds)

        val element = UIElement(
            text = node.text?.toString() ?: "",
            contentDescription = node.contentDescription?.toString() ?: "",
            className = node.className?.toString() ?: "",
            packageName = node.packageName?.toString() ?: "",
            bounds = Bounds(
                left = bounds.left,
                top = bounds.top,
                right = bounds.right,
                bottom = bounds.bottom
            ),
            isClickable = node.isClickable,
            isScrollable = node.isScrollable,
            isEditable = node.isEditable,
            isCheckable = node.isCheckable,
            isChecked = node.isChecked,
            isEnabled = node.isEnabled,
            viewIdResourceName = node.viewIdResourceName ?: ""
        )
        elements.add(element)

        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                traverseNode(child, elements)
                child.recycle()
            }
        }
    }

    fun performClick(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 100))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun performSwipe(
        startX: Float, startY: Float,
        endX: Float, endY: Float,
        duration: Long = 300
    ): Boolean {
        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun performLongClick(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 500))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun performTypeText(node: AccessibilityNodeInfo, text: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun findNodeByText(text: String): AccessibilityNodeInfo? {
        val rootNode = rootInActiveWindow ?: return null
        return findNodeByTextRecursive(rootNode, text)
    }

    private fun findNodeByTextRecursive(node: AccessibilityNodeInfo, text: String): AccessibilityNodeInfo? {
        if (node.text?.toString()?.contains(text, ignoreCase = true) == true) {
            return AccessibilityNodeInfo.obtain(node)
        }
        if (node.contentDescription?.toString()?.contains(text, ignoreCase = true) == true) {
            return AccessibilityNodeInfo.obtain(node)
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                val found = findNodeByTextRecursive(child, text)
                if (found != null) return found
                child.recycle()
            }
        }
        return null
    }

    fun clickOnText(text: String): Boolean {
        val node = findNodeByText(text) ?: return false
        return try {
            val clickable = findClickableParent(node)
            clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
        } finally {
            node.recycle()
        }
    }

    private fun findClickableParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current = AccessibilityNodeInfo.obtain(node)
        while (current != null) {
            if (current.isClickable) return current
            val parent = current.parent
            current.recycle()
            current = parent
        }
        return null
    }

    companion object {
        private const val TAG = "FrankenAIAccessibility"

        @Volatile
        var instance: FrankenAIAccessibilityService? = null
            private set
    }
}

data class ScreenState(
    val packageName: String,
    val className: String,
    val elements: List<UIElement>
)

data class UIElement(
    val text: String,
    val contentDescription: String,
    val className: String,
    val packageName: String,
    val bounds: Bounds,
    val isClickable: Boolean,
    val isScrollable: Boolean,
    val isEditable: Boolean,
    val isCheckable: Boolean,
    val isChecked: Boolean,
    val isEnabled: Boolean,
    val viewIdResourceName: String
)

data class Bounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}
