package com.g5j.circletosearch.hook

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return

        XposedBridge.log("$TAG loaded process=${lpparam.processName}")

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

            for (i in 0 until target.childCount) {
                if (target.getChildAt(i)?.tag == BUTTON_TAG) return
            }

            val button = ImageButton(context).apply {
                tag = BUTTON_TAG
                contentDescription = "Circle to Search"
                setImageResource(android.R.drawable.ic_menu_search)
                setColorFilter(Color.WHITE)
                background = null
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                isClickable = true
                isFocusable = true
                setPadding(dp(context, 12), dp(context, 12), dp(context, 12), dp(context, 12))
                setOnClickListener {
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    val launched = triggerCircleToSearch()
                    XposedBridge.log("$TAG Circle to Search requested result=$launched")
                }
            }

            // Keep the original spacer's measured slot, but host the button inside it.
            // This preserves the navigation group's weighted layout without hiding the button.
            val spacerIndex = (0 until target.childCount)
                .firstOrNull { target.getChildAt(it) is android.widget.Space }

            if (spacerIndex != null) {
                val spacer = target.getChildAt(spacerIndex)
                val preservedLayoutParams = spacer.layoutParams
                val slot = android.widget.FrameLayout(context).apply {
                    layoutParams = preservedLayoutParams
                    clipChildren = false
                    clipToPadding = false
                    addView(
                        button,
                        android.widget.FrameLayout.LayoutParams(
                            dp(context, 48),
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            Gravity.CENTER
                        )
                    )
                }
                target.removeViewAt(spacerIndex)
                target.addView(slot, spacerIndex, preservedLayoutParams)
                XposedBridge.log("$TAG button placed inside spacer slot at index=$spacerIndex")
            } else {
                target.addView(
                    button,
                    0,
                    ViewGroup.LayoutParams(dp(context, 48), ViewGroup.LayoutParams.MATCH_PARENT)
                )
                XposedBridge.log("$TAG spacer not found; used fallback insertion")
            }

            target.requestLayout()
            target.invalidate()
            XposedBridge.log("$TAG button installed into ${target.javaClass.name} children=${target.childCount} method=${method.name}")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG button insertion failed: $t")
        }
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
