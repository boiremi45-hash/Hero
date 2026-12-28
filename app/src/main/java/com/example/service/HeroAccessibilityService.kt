package com.example.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.HeroApplication
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.ArrayDeque

data class NodeMatchResult(
    val label: String,
    val bounds: Rect,
    val clickedViaNode: Boolean,
    val clickedAncestorDepth: Int,
    val usedNode: AccessibilityNodeInfo
)

/**
 * Accessibility Service used strictly for HERO Anti-Theft Trap Auto Wipe / Auto Uninstall automation.
 * Scans interactive windows list (not just rootInActiveWindow) so Settings works reliably
 * underneath the touch-blocking Freeze Overlay.
 *
 * Does NOT read passwords or collect personal data.
 */
class HeroAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        _isConnected.value = true

        // Auto-resume any persisted TrapPending immediately on Accessibility reconnect!
        val app = application as? HeroApplication ?: return
        if (app.repository.prefs.isTrapPending()) {
            TrapWipeExecutor.resumePendingTrap(
                context = this,
                repository = app.repository,
                reason = "Accessibility reconnected"
            )
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val app = application as? HeroApplication
        val pending = app?.repository?.prefs?.isTrapPending() == true
        if ((TrapWipeExecutor.isWipeInProgress || pending) &&
            event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        ) {
            TrapWipeExecutor.onForegroundPackageObserved(event.packageName?.toString())
        }
        // Intentionally never inspect text fields, passwords, or personal content.
    }

    override fun onInterrupt() {
        // No continuous speech or overlay state to interrupt
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        _isConnected.value = false
        // Keep TrapPending persisted! Only stop the active in-memory timer; overlay clears safely on disconnect.
        TrapWipeExecutor.pauseForServiceDisconnect()
        super.onDestroy()
    }

    fun getCurrentRoot(): AccessibilityNodeInfo? {
        return runCatching { rootInActiveWindow }.getOrNull()
    }

    /**
     * Scans accessibilityService.windows FIRST to find the Settings / PackageInstaller window
     * even while HERO's Freeze Overlay is sitting on top of the screen.
     * Falls back to rootInActiveWindow if no matching interactive window is found.
     * Returns Pair(rootNode, scannedPackageName).
     */
    fun getBestSettingsRoot(knownSettingsPkg: String?): Pair<AccessibilityNodeInfo, String>? {
        val windowList = runCatching { windows }.getOrNull().orEmpty()
        var bestFallback: Pair<AccessibilityNodeInfo, String>? = null

        for (window in windowList) {
            val root = runCatching { window.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg.isEmpty() || pkg == packageName || pkg.equals("com.android.systemui", ignoreCase = true)) {
                continue
            }
            val lower = pkg.lowercase()
            val isSettings = (knownSettingsPkg != null && pkg == knownSettingsPkg) ||
                lower.contains("settings") ||
                lower.contains("packageinstaller") ||
                lower == "com.miui.securitycenter" ||
                lower == "com.transsion.phonemanager" ||
                lower == "com.coloros.safecenter" ||
                lower == "com.oppo.safe" ||
                lower == "com.vivo.permissionmanager"

            // Prefer Settings dialog / topmost matching window immediately
            if (isSettings) {
                return root to pkg
            }
            if (bestFallback == null) {
                bestFallback = root to pkg
            }
        }

        val activeRoot = getCurrentRoot()
        if (activeRoot != null) {
            val activePkg = activeRoot.packageName?.toString().orEmpty()
            if (activePkg.isNotEmpty() && activePkg != packageName && !activePkg.equals("com.android.systemui", ignoreCase = true)) {
                return activeRoot to activePkg
            }
        }
        return bestFallback
    }

    /**
     * Recursively searches the active window tree for a node matching any candidate phrase:
     * Priority 1: Exact text match (case-insensitive)
     * Priority 2: Exact content-description match (case-insensitive)
     * Priority 3: Text contains match (case-insensitive)
     * Priority 4: Content-description contains match (case-insensitive)
     */
    fun findMatchingNode(
        root: AccessibilityNodeInfo,
        candidates: List<String>,
        excludePhrases: List<String> = emptyList()
    ): Pair<AccessibilityNodeInfo, String>? {
        val allNodes = ArrayList<AccessibilityNodeInfo>(128)
        collectNodesRecursive(root, allNodes)

        val lowerCandidates = candidates.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val lowerExcludes = excludePhrases.map { it.trim().lowercase() }.filter { it.isNotEmpty() }

        fun isExcluded(raw: String): Boolean {
            val l = raw.lowercase()
            return lowerExcludes.any { l.contains(it) }
        }

        // Priority 1: Exact text
        for (candidate in lowerCandidates) {
            for (node in allNodes) {
                if (node.isPassword) continue
                val text = node.text?.toString()?.trim().orEmpty()
                if (text.isNotEmpty() && !isExcluded(text) && text.equals(candidate, ignoreCase = true)) {
                    return node to text
                }
            }
        }

        // Priority 2: Exact content description
        for (candidate in lowerCandidates) {
            for (node in allNodes) {
                if (node.isPassword) continue
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (desc.isNotEmpty() && !isExcluded(desc) && desc.equals(candidate, ignoreCase = true)) {
                    return node to desc
                }
            }
        }

        // Priority 3: Contains text
        for (candidate in lowerCandidates) {
            for (node in allNodes) {
                if (node.isPassword) continue
                val text = node.text?.toString()?.trim().orEmpty()
                if (text.isNotEmpty() && !isExcluded(text) && text.lowercase().contains(candidate)) {
                    return node to text
                }
            }
        }

        // Priority 4: Contains content description
        for (candidate in lowerCandidates) {
            for (node in allNodes) {
                if (node.isPassword) continue
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (desc.isNotEmpty() && !isExcluded(desc) && desc.lowercase().contains(candidate)) {
                    return node to desc
                }
            }
        }

        return null
    }

    /**
     * Clicks the node directly if clickable & enabled, or walks up parent/grandparent/etc.
     * until a clickable ancestor is found (critical on Transsion/Infinix/Tecno Settings).
     * Returns pair of (success, ancestorDepthUsed).
     */
    fun clickNodeOrClickableAncestor(node: AccessibilityNodeInfo): Pair<Boolean, Int> {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth <= 8) {
            if (current.isClickable && current.isEnabled) {
                val clicked = runCatching {
                    current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }.getOrDefault(false)
                if (clicked) {
                    return true to depth
                }
            }
            current = runCatching { current.parent }.getOrNull()
            depth += 1
        }
        // Final fallback: attempt direct click even if isClickable reported false
        val directFallback = runCatching {
            node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }.getOrDefault(false)
        return directFallback to 0
    }

    /** Returns the visible screen bounds of the node (or its first non-empty ancestor). */
    fun getNodeBounds(node: AccessibilityNodeInfo): Rect? {
        val rect = Rect()
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth <= 4) {
            current.getBoundsInScreen(rect)
            if (rect.width() > 4 && rect.height() > 4 && rect.centerX() > 0 && rect.centerY() > 0) {
                return rect
            }
            current = runCatching { current.parent }.getOrNull()
            depth += 1
        }
        return null
    }

    /** Coordinate-based gesture tap fallback using dispatchGesture. */
    fun dispatchTapGesture(
        x: Float,
        y: Float,
        onComplete: (Boolean) -> Unit = {}
    ): Boolean {
        val safeX = x.coerceAtLeast(1f)
        val safeY = y.coerceAtLeast(1f)
        val path = Path().apply { moveTo(safeX, safeY) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 90L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatching {
            dispatchGesture(
                gesture,
                object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        onComplete(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        onComplete(false)
                    }
                },
                null
            )
        }.getOrDefault(false)
    }

    /** Attempts to scroll forward on the first scrollable container in the active window. */
    fun tryScrollForward(root: AccessibilityNodeInfo): Boolean {
        val allNodes = ArrayList<AccessibilityNodeInfo>(128)
        collectNodesRecursive(root, allNodes)
        for (node in allNodes) {
            if (node.isScrollable) {
                val scrolled = runCatching {
                    node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                }.getOrDefault(false)
                if (scrolled) return true
            }
        }
        return false
    }

    fun goHome(): Boolean {
        return runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)
    }

    /** Collects a brief sample of visible non-password text labels for failure diagnostics. */
    fun collectVisibleLabels(root: AccessibilityNodeInfo, limit: Int = 10): List<String> {
        val allNodes = ArrayList<AccessibilityNodeInfo>(128)
        collectNodesRecursive(root, allNodes)
        val labels = LinkedHashSet<String>()
        for (node in allNodes) {
            if (node.isPassword) continue
            val t = node.text?.toString()?.trim()
            if (!t.isNullOrEmpty() && t.length <= 36) {
                labels.add(t)
                if (labels.size >= limit) break
            }
        }
        return labels.toList()
    }

    private fun collectNodesRecursive(root: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 400) {
            val current = queue.removeFirst()
            visited += 1
            out.add(current)
            val count = current.childCount
            for (i in 0 until count) {
                val child = runCatching { current.getChild(i) }.getOrNull()
                if (child != null) queue.add(child)
            }
        }
    }

    companion object {
        @Volatile
        var instance: HeroAccessibilityService? = null
            private set

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
