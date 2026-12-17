package com.g5j.circletosearch.hook

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.view.WindowManager
import android.widget.ImageButton
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.Method

class SystemUiModule : IXposedHookLoadPackage {
    companion object {
        private const val TAG = "[CTS-SystemUI]"
        private const val TYPE_NAVIGATION_BAR = 2019
        private const val BUTTON_TAG = "g5j_circle_to_search_nav_button"
        private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"
        private val installedButtons = java.util.WeakHashMap<android.widget.FrameLayout, ImageButton>()
        private val imeButtons = java.util.WeakHashMap<View, ImageButton>()
        private val imeVisibility = java.util.WeakHashMap<ImageButton, Boolean>()
        @Volatile private var latestImeVisibility: Boolean? = null
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return

        XposedBridge.log("$TAG loaded process=${lpparam.processName}")
        hookNavigationBarHints(lpparam.classLoader)

        try {
            val rootClass = XposedHelpers.findClass("android.view.ViewRootImpl", lpparam.classLoader)
            val candidates = rootClass.declaredMethods.filter { method ->
                method.name == "setView" &&
                    method.parameterTypes.size >= 2 &&
                    View::class.java.isAssignableFrom(method.parameterTypes[0]) &&
                    WindowManager.LayoutParams::class.java.isAssignableFrom(method.parameterTypes[1])
            }

            if (candidates.isEmpty()) {
                XposedBridge.log("$TAG ViewRootImpl.setView not found")
                return
            }

            candidates.forEach { method ->
                method.isAccessible = true
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val root = param.args.firstOrNull() as? View ?: return
                        val params = param.args.getOrNull(1) as? WindowManager.LayoutParams ?: return
                        if (params.type != TYPE_NAVIGATION_BAR) return
                        root.post { installButton(root, method) }
                    }
                })
            }
            XposedBridge.log("$TAG hooked ${candidates.size} setView overload(s)")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG initialization failed: $t")
        }
    }

    private fun installButton(root: View, method: Method) {
        try {
            val context = root.context
            val resources = context.resources
            val packageName = context.packageName
            val endsId = resources.getIdentifier("ends_group", "id", packageName)
            val endsGroup = if (endsId != 0) root.findViewById<View>(endsId) as? ViewGroup else null
            val target = endsGroup ?: findEndsGroup(root)
            if (target == null) {
                XposedBridge.log("$TAG ends_group not found; root=${root.javaClass.name}")
                return
            }

            val anchor = (0 until target.childCount)
                .map { target.getChildAt(it) }
                .firstOrNull { it is android.widget.Space }
                ?: target.getChildAt(0)

            if (anchor == null) {
                XposedBridge.log("$TAG no anchor view found in ends_group")
                return
            }

            val host = findOverlayHost(target)
            if (host == null) {
                XposedBridge.log("$TAG FrameLayout overlay host not found")
                return
            }

            synchronized(installedButtons) {
                val existing = installedButtons[host]
                if (existing != null) {
                    positionButton(existing, anchor, host, context)
                    registerImeButton(root, existing)
                    return
                }

                val button = ImageButton(context).apply {
                    tag = BUTTON_TAG
                    contentDescription = "Circle to Search"
                    setImageDrawable(SearchIconDrawable())
                    background = null
                    scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                    isClickable = true
                    isFocusable = true
                    elevation = dp(context, 8).toFloat()
                    setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12))
                    setOnClickListener {
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                        if (isKeyboardVisible(this)) {
                            showKeyboardPicker(context, this)
                        } else {
                            val launched = triggerCircleToSearch()
                            XposedBridge.log("$TAG Circle to Search requested result=$launched")
                        }
                    }
                }

                val buttonSize = dp(context, 48)
                val layoutParams = android.widget.FrameLayout.LayoutParams(
                    buttonSize,
                    buttonSize,
                    Gravity.TOP or Gravity.LEFT
                )
                button.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(view: View) {
                        val visible = synchronized(imeVisibility) { imeVisibility[button] }
                            ?: latestImeVisibility
                        if (visible != null) renderImeState(button, visible)
                    }

                    override fun onViewDetachedFromWindow(view: View) = Unit
                })

                host.addView(button, layoutParams)
                installedButtons[host] = button
                registerImeButton(root, button)

                val reposition = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    positionButton(button, anchor, host, context)
                }
                anchor.addOnLayoutChangeListener(reposition)
                host.addOnLayoutChangeListener(reposition)

                host.post {
                    positionButton(button, anchor, host, context)
                    button.bringToFront()
                    button.invalidate()
                }

                XposedBridge.log("$TAG button overlaid on spacer slot; host=${host.javaClass.name}")
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG button insertion failed: $t")
        }
    }


    private fun hookNavigationBarHints(classLoader: ClassLoader) {
        try {
            val clazz = XposedHelpers.findClassIfExists(
                "com.android.systemui.navigationbar.NavigationBar",
                classLoader
            )
            if (clazz == null) {
                XposedBridge.log("$TAG NavigationBar class not found")
                return
            }

            val methods = clazz.declaredMethods.filter { method ->
                method.name == "setNavigationIconHints" &&
                    method.parameterTypes.size == 1 &&
                    method.parameterTypes[0] == Int::class.javaPrimitiveType
            }

            if (methods.isEmpty()) {
                XposedBridge.log("$TAG NavigationBar.setNavigationIconHints(int) not found")
                return
            }

            methods.forEach { method ->
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val hints = param.args.firstOrNull() as? Int ?: return
                        val imeVisible = (hints and 1) != 0
                        updateAllImeButtons(
                            imeVisible,
                            "NavigationBar.setNavigationIconHints hints=$hints"
                        )
                    }
                })
            }

            XposedBridge.log("$TAG hooked ${methods.size} NavigationBar.setNavigationIconHints(int) callback(s)")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG NavigationBar hints hook failed: $t")
        }
    }

    private fun registerImeButton(root: View, button: ImageButton) {
        synchronized(imeButtons) {
            imeButtons[root] = button
        }
        val visible = latestImeVisibility
        if (visible != null) updateImeState(button, visible, "button-registration")
    }

    private fun hookImeVisibilitySignals(classLoader: ClassLoader) {
        val candidates = listOf(
            "com.android.systemui.statusbar.phone.NavigationBarFragment",
            "com.android.systemui.statusbar.phone.PhoneStatusBar",
            "com.android.systemui.statusbar.phone.StatusBar"
        )
        var hooked = 0
        candidates.forEach { className ->
            try {
                val clazz = XposedHelpers.findClassIfExists(className, classLoader) ?: return@forEach
                val methods = clazz.declaredMethods.filter { method ->
                    method.name == "setImeWindowStatus" && method.parameterTypes.size >= 2 &&
                        method.parameterTypes[1] == Int::class.javaPrimitiveType
                }
                methods.forEach { method ->
                    XposedBridge.hookMethod(method, object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            val visibility = param.args.getOrNull(1) as? Int ?: return
                            val visible = (visibility and 1) != 0
                            updateAllImeButtons(visible, "setImeWindowStatus:" + className)
                        }
                    })
                    hooked++
                }
            } catch (t: Throwable) {
                XposedBridge.log("$TAG IME hook failed for $className: $t")
            }
        }
        XposedBridge.log("$TAG hooked $hooked SystemUI IME visibility callback(s)")
    }

    private fun hookInsetsControllerState(classLoader: ClassLoader) {
        try {
            val clazz = XposedHelpers.findClassIfExists("android.view.InsetsController", classLoader)
            if (clazz == null) {
                XposedBridge.log("$TAG InsetsController class not found")
                return
            }

            val methods = clazz.declaredMethods.filter { method ->
                method.name == "onStateChanged" &&
                    method.parameterTypes.size == 1 &&
                    method.parameterTypes[0].name == "android.view.InsetsState"
            }

            if (methods.isEmpty()) {
                XposedBridge.log("$TAG InsetsController.onStateChanged(InsetsState) not found")
                return
            }

            methods.forEach { method ->
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val state = param.args.firstOrNull() ?: return
                        XposedBridge.log("$TAG InsetsController.onStateChanged fired; state=" + state.javaClass.name)
                        val visible = readImeVisibilityFromInsetsState(state)
                        if (visible == null) {
                            XposedBridge.log("$TAG InsetsController state has no readable IME source")
                            return
                        }
                        XposedBridge.log("$TAG InsetsController IME state=" + visible)
                        updateAllImeButtons(visible, "InsetsController.onStateChanged")
                    }
                })
            }
            XposedBridge.log("$TAG hooked ${methods.size} InsetsController state callback(s)")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG InsetsController hook failed: $t")
        }
    }

    private fun readImeVisibilityFromInsetsState(state: Any): Boolean? {
        return try {
            val imeType = android.view.WindowInsets.Type.ime()
            var size = -1
            try {
                size = (XposedHelpers.callMethod(state, "sourceSize") as? Number)?.toInt() ?: -1
            } catch (_: Throwable) {
            }

            var sources: android.util.SparseArray<*>? = null
            var stateClass: Class<*>? = state.javaClass
            while (stateClass != null && sources == null) {
                try {
                    val field = stateClass.getDeclaredField("mSources")
                    field.isAccessible = true
                    sources = field.get(state) as? android.util.SparseArray<*>
                } catch (_: Throwable) {
                }
                stateClass = stateClass.superclass
            }

            val count = sources?.size() ?: size
            if (count <= 0) {
                XposedBridge.log("$TAG InsetsState diagnostics: sourceSize=$size mSourcesCount=${sources?.size() ?: -1} fields=" +
                    state.javaClass.declaredFields.joinToString(",") { it.name + ":" + it.type.simpleName })
                return null
            }

            var foundIme = false
            var visible = false
            for (index in 0 until count) {
                val source = if (sources != null) {
                    sources.valueAt(index)
                } else {
                    try { XposedHelpers.callMethod(state, "sourceAt", index) } catch (_: Throwable) { null }
                } ?: continue

                var type: Int? = try {
                    (XposedHelpers.callMethod(source, "getType") as? Number)?.toInt()
                } catch (_: Throwable) {
                    null
                }
                var sourceVisible: Boolean? = try {
                    XposedHelpers.callMethod(source, "isVisible") as? Boolean
                } catch (_: Throwable) {
                    null
                }

                val sourceId = try { sources?.keyAt(index) } catch (_: Throwable) { null }
                val rawType = type
                val rawVisible = sourceVisible
                val hierarchy = StringBuilder()
                var diagnosticClass: Class<*>? = source.javaClass
                while (diagnosticClass != null && diagnosticClass != Any::class.java) {
                    val fieldInfo = diagnosticClass.declaredFields.joinToString(";") { field ->
                        try {
                            field.isAccessible = true
                            val value = field.get(source)
                            val rendered = when (value) {
                                is Number, is Boolean, is String -> value.toString()
                                null -> "null"
                                else -> value.javaClass.simpleName
                            }
                            "${field.name}:${field.type.simpleName}=${rendered}"
                        } catch (t: Throwable) {
                            "${field.name}:${field.type.simpleName}=<${t.javaClass.simpleName}>"
                        }
                    }
                    hierarchy.append(diagnosticClass.name).append("{").append(fieldInfo).append("} ")
                    diagnosticClass = diagnosticClass.superclass
                }
                XposedBridge.log("$TAG InsetsSource diagnostic index=$index id=$sourceId class=${source.javaClass.name} getType=$rawType isVisible=$rawVisible text=$source fields=$hierarchy")

                var sourceClass: Class<*>? = source.javaClass
                while (sourceClass != null && (type == null || sourceVisible == null)) {
                    if (type == null) {
                        try {
                            val field = sourceClass.getDeclaredField("mType")
                            field.isAccessible = true
                            type = (field.get(source) as? Number)?.toInt()
                        } catch (_: Throwable) {
                        }
                    }
                    if (sourceVisible == null) {
                        try {
                            val field = sourceClass.getDeclaredField("mVisible")
                            field.isAccessible = true
                            sourceVisible = field.getBoolean(source)
                        } catch (_: Throwable) {
                        }
                    }
                    sourceClass = sourceClass.superclass
                }

                if (type != null && (type!! and imeType) != 0) {
                    foundIme = true
                    if (sourceVisible == true) visible = true
                    XposedBridge.log("$TAG InsetsState source: type=$type visible=$sourceVisible")
                }
            }

            if (foundIme) {
                visible
            } else {
                XposedBridge.log("$TAG InsetsState scanned $count source(s); no IME source; treating keyboard as hidden")
                false
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG reading IME InsetsState failed: $t")
            null
        }
    }

    private fun updateAllImeButtons(visible: Boolean, source: String) {
        latestImeVisibility = visible
        val buttons = synchronized(imeButtons) { imeButtons.values.toSet() }
        buttons.forEach { button -> updateImeState(button, visible, source) }
    }

    private fun updateImeState(button: ImageButton, visible: Boolean, source: String) {
        synchronized(imeVisibility) {
            imeVisibility[button] = visible
        }
        button.post {
            if (!button.isAttachedToWindow) return@post
            renderImeState(button, visible)
            XposedBridge.log("$TAG keyboard " + (if (visible) "visible" else "hidden") + "; source=$source")
        }
    }

    private fun renderImeState(button: ImageButton, visible: Boolean) {
        button.contentDescription = if (visible) "Switch keyboard" else "Circle to Search"
        button.setImageDrawable(if (visible) KeyboardIconDrawable() else SearchIconDrawable())
        button.invalidate()
    }

    private fun isKeyboardVisible(button: ImageButton): Boolean =
        synchronized(imeVisibility) { imeVisibility[button] == true }

    private fun showKeyboardPicker(context: Context, button: ImageButton) {
        try {
            val inputMethodManager = context.getSystemService(Context.INPUT_METHOD_SERVICE)
                as? InputMethodManager
            if (inputMethodManager == null) {
                XposedBridge.log("$TAG InputMethodManager unavailable")
                return
            }
            button.post {
                try {
                    try {
                        val picker = InputMethodManager::class.java.getMethod(
                            "showInputMethodPickerFromSystem",
                            Boolean::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType
                        )
                        picker.invoke(inputMethodManager, true, button.display?.displayId ?: 0)
                    } catch (_: NoSuchMethodException) {
                        inputMethodManager.showInputMethodPicker()
                    }
                    XposedBridge.log("$TAG system keyboard picker requested")
                } catch (t: Throwable) {
                    XposedBridge.log("$TAG keyboard picker failed: $t")
                }
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG keyboard picker setup failed: $t")
        }
    }

    private class SearchIconDrawable : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            alpha = 255
            style = Paint.Style.STROKE
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(canvas: Canvas) {
            val bounds = bounds
            if (bounds.width() <= 0 || bounds.height() <= 0) return
            val save = canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f)
            canvas.drawCircle(10.5f, 10.5f, 6.2f, paint)
            canvas.drawLine(15.1f, 15.1f, 21.0f, 21.0f, paint)
            canvas.restoreToCount(save)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Android graphics API")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private class KeyboardIconDrawable : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        override fun draw(canvas: Canvas) {
            val bounds = bounds
            if (bounds.width() <= 0 || bounds.height() <= 0) return
            val save = canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(bounds.width() / 24f, bounds.height() / 24f)

            canvas.drawRoundRect(RectF(2.2f, 4.5f, 21.8f, 19.5f), 2.2f, 2.2f, paint)
            val keyRows = arrayOf(
                floatArrayOf(5.0f, 9.0f, 13.0f, 17.0f),
                floatArrayOf(5.0f, 9.0f, 13.0f, 17.0f)
            )
            for (x in keyRows[0]) {
                canvas.drawLine(x, 8.0f, x + 1.2f, 8.0f, paint)
            }
            for (x in keyRows[1]) {
                canvas.drawLine(x, 12.0f, x + 1.2f, 12.0f, paint)
            }
            canvas.drawLine(7.0f, 16.0f, 17.0f, 16.0f, paint)
            canvas.restoreToCount(save)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            paint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Android graphics API")
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun findOverlayHost(target: View): android.widget.FrameLayout? {
        var current: android.view.ViewParent? = target.parent
        while (current is View) {
            if (current is android.widget.FrameLayout) return current
            current = (current as View).getParent()
        }
        return null
    }

    private fun positionButton(
        button: ImageButton,
        anchor: View,
        host: android.widget.FrameLayout,
        context: Context
    ) {
        if (anchor.width <= 0 || anchor.height <= 0 || host.width <= 0 || host.height <= 0) return

        val anchorLocation = IntArray(2)
        val hostLocation = IntArray(2)
        anchor.getLocationOnScreen(anchorLocation)
        host.getLocationOnScreen(hostLocation)

        val size = dp(context, 48)
        val left = anchorLocation[0] - hostLocation[0] + (anchor.width - size) / 2
        val top = anchorLocation[1] - hostLocation[1] + (anchor.height - size) / 2
        val params = button.layoutParams as? android.widget.FrameLayout.LayoutParams
            ?: android.widget.FrameLayout.LayoutParams(size, size)
        val gravity = Gravity.TOP or Gravity.LEFT
        if (params.width != size || params.height != size ||
            params.gravity != gravity || params.leftMargin != left || params.topMargin != top
        ) {
            params.width = size
            params.height = size
            params.gravity = gravity
            params.leftMargin = left
            params.topMargin = top
            button.layoutParams = params
        }
        button.bringToFront()
    }

    private fun findEndsGroup(view: View): ViewGroup? {
        if (view is ViewGroup) {
            val name = try {
                if (view.id == View.NO_ID) "" else view.resources.getResourceEntryName(view.id)
            } catch (_: Throwable) {
                ""
            }
            if (name == "ends_group") return view
            for (i in 0 until view.childCount) {
                val found = findEndsGroup(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    @SuppressLint("PrivateApi")
    private fun triggerCircleToSearch(): Boolean {
        return try {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "voiceinteraction") as? IBinder ?: return false

            val serviceClass = Class.forName(
                "com.android.internal.app.IVoiceInteractionManagerService"
            )
            val stubClass = Class.forName(
                "com.android.internal.app.IVoiceInteractionManagerService\$Stub"
            )
            val service = stubClass.getMethod("asInterface", IBinder::class.java)
                .invoke(null, binder)

            val args = Bundle().apply {
                putLong("invocation_time_ms", SystemClock.elapsedRealtime())
                putInt("omni.entry_point", 1)
            }

            val result = HiddenApiBypass.invoke(
                serviceClass,
                service,
                "showSessionFromSession",
                null,
                args,
                7,
                "circle_to_search"
            )
            result as? Boolean ?: false
        } catch (t: Throwable) {
            XposedBridge.log("$TAG trigger failed: $t")
            false
        }
    }
}
