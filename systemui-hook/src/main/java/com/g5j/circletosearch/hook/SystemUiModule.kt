package com.g5j.circletosearch.hook

import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Method
import java.util.IdentityHashMap

class SystemUiModule : IXposedHookLoadPackage {
    companion object {
        private const val TAG = "[CTS-SystemUI-Probe]"
        private const val MAX_NODES = 180
        private const val TYPE_NAVIGATION_BAR = 2019
        private const val TYPE_NAVIGATION_BAR_PANEL = 2024
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui" &&
            lpparam.packageName != "com.miui.systemui"
        ) return

        XposedBridge.log(TAG + " loaded package=" + lpparam.packageName +
            " process=" + lpparam.processName)

        try {
            val rootClass = XposedHelpers.findClass(
                "android.view.ViewRootImpl",
                lpparam.classLoader
            )

            val candidates = rootClass.declaredMethods.filter { method ->
                method.name == "setView" &&
                    method.parameterTypes.size >= 2 &&
                    View::class.java.isAssignableFrom(method.parameterTypes[0]) &&
                    WindowManager.LayoutParams::class.java.isAssignableFrom(method.parameterTypes[1])
            }

            if (candidates.isEmpty()) {
                XposedBridge.log(TAG + " no ViewRootImpl.setView candidate found")
                return
            }

            candidates.forEach { method ->
                method.isAccessible = true
                XposedBridge.hookMethod(method, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val root = param.args.firstOrNull() as? View ?: return
                        val windowParams = param.args.getOrNull(1) as? WindowManager.LayoutParams
                            ?: return
                        val type = windowParams.type
                        if (type != TYPE_NAVIGATION_BAR && type != TYPE_NAVIGATION_BAR_PANEL) {
                            return
                        }
                        root.post {
                            dumpTree(root, method, type)
                        }
                    }
                })
                XposedBridge.log(TAG + " hooked " + method.toGenericString())
            }
        } catch (t: Throwable) {
            XposedBridge.log(TAG + " initialization failed: " + t)
        }
    }

    private fun dumpTree(root: View, hookedMethod: Method, windowType: Int) {
        val visited = IdentityHashMap<View, Boolean>()
        var count = 0
        XposedBridge.log(TAG + " ===== NAVIGATION WINDOW BEGIN type=" +
            windowType + " method=" + hookedMethod.name +
            " root=" + root.javaClass.name + " =====")

        fun visit(view: View, depth: Int) {
            if (count >= MAX_NODES || visited.put(view, true) != null) return
            count++

            val idName = if (view.id != View.NO_ID) {
                try {
                    view.resources.getResourceName(view.id)
                } catch (_: Throwable) {
                    "id=" + view.id
                }
            } else {
                "no-id"
            }

            val childCount = (view as? ViewGroup)?.childCount ?: 0
            val line = buildString {
                append("  ".repeat(depth.coerceAtMost(12)))
                append(view.javaClass.name)
                append(" id=").append(idName)
                append(" visibility=").append(view.visibility)
                append(" size=").append(view.width).append("x").append(view.height)
                append(" children=").append(childCount)
                append(" clickable=").append(view.isClickable)
            }
            XposedBridge.log(TAG + " " + line)

            val group = view as? ViewGroup ?: return
            for (index in 0 until group.childCount) {
                if (count >= MAX_NODES) break
                group.getChildAt(index)?.let { visit(it, depth + 1) }
            }
        }

        visit(root, 0)
        XposedBridge.log(TAG + " ===== NAVIGATION WINDOW END nodes=" + count + " =====")
    }
}
