/*
 * Copyright (C) 2025 AxionOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.quickstep.util

import android.app.AppGlobals
import android.app.AxSandboxManager
import android.util.Log
import com.android.internal.app.IAppLockStateListener
import java.util.concurrent.ConcurrentHashMap

class AxAppLockerHelper private constructor() {

    companion object {
        private const val TAG = "AxAppLockerHelper"

        @Volatile
        private var instance: AxAppLockerHelper? = null

        @JvmStatic
        fun get(): AxAppLockerHelper {
            return instance ?: synchronized(this) {
                instance ?: AxAppLockerHelper().also { instance = it }
            }
        }
    }

    private val appLockCache = ConcurrentHashMap<String, Boolean>()
    private var listenerRegistered = false

    private val listener = object : IAppLockStateListener.Stub() {
        override fun onAppLockStateChanged(packageName: String, locked: Boolean) {
            if (packageName.isBlank()) return
            appLockCache[packageName] = locked
        }
    }

    private val sandboxManager: AxSandboxManager? by lazy {
        AppGlobals.getInitialApplication()?.getSystemService(AxSandboxManager::class.java)
    }

    @Synchronized
    private fun registerListener(manager: AxSandboxManager) {
        if (!listenerRegistered) {
            manager.registerAppLockStateListener(listener)
            listenerRegistered = true
        }
    }

    fun isAppLocked(packageName: String): Boolean {
        if (packageName.isBlank()) return false

        val cached = appLockCache[packageName]
        if (cached != null) return cached

        val manager = sandboxManager ?: return false
        return try {
            registerListener(manager)
            val locked = manager.getAppLockState(packageName).hasAppLock()
            appLockCache[packageName] = locked
            locked
        } catch (e: RuntimeException) {
            Log.w(TAG, "Unable to read the app lock state", e)
            false
        }
    }
}
