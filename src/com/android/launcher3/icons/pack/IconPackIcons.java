/*
 * Copyright (C) 2020 Shade Launcher
 * Copyright (C) 2024-2026 Lunaris AOSP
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

package com.android.launcher3.icons.pack;

import static com.android.launcher3.icons.BaseIconFactory.CONFIG_HINT_NO_WRAP;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ComponentInfo;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.os.UserHandle;

import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.customization.IconDatabase;
import com.android.launcher3.graphics.ThemeManager;
import com.android.launcher3.icons.PackIconWrapper;
import com.android.launcher3.icons.clock.CustomClock;
import com.android.launcher3.util.ComponentKey;

/** Loads app icons from the icon pack selected for them. */
public final class IconPackIcons {

    private IconPackIcons() { }

    /**
     * Returns the icon pack icon of {@code info}, or {@code fallback} when no icon pack provides
     * one. The system clock and calendar keep their live icons unless the icon pack replaces them.
     */
    @SuppressLint("WrongConstant")
    public static Drawable getIcon(Context context, ComponentInfo info, int iconDpi,
            IconResolver.DefaultDrawableProvider fallback) {
        ComponentKey key = new ComponentKey(info.getComponentName(),
                UserHandle.getUserHandleForUid(info.applicationInfo.uid));
        IconPackManager manager = IconPackManager.get(context);
        IconResolver resolver = manager.resolve(key);
        boolean[] usedFallback = {false};
        Drawable icon = resolver == null ? null : resolver.getIcon(iconDpi, () -> {
            usedFallback[0] = true;
            return fallback.get();
        });
        if (icon != null && resolver.isClock()) {
            Drawable clock = CustomClock.getClock(icon, resolver.clockData());
            if (clock != null) icon = clock;
        }
        icon = manager.applyThemedColors(context, IconDatabase.getByComponent(context, key), icon);
        if (icon == null) {
            return fallback.get();
        }
        if (!(icon instanceof AdaptiveIconDrawable)) {
            if (!usedFallback[0]
                    && !IconDatabase.VALUE_DEFAULT.equals(IconDatabase.getByComponent(context, key))
                    && LauncherPrefs.get(context).get(ThemeManager.PREF_RESHAPE_PACK_ICONS)) {
                return PackIconWrapper.wrap(icon);
            }
            // Icon pack icons bring their own shape, do not wrap them in the theme shape.
            icon.setChangingConfigurations(icon.getChangingConfigurations() | CONFIG_HINT_NO_WRAP);
        }
        return icon;
    }
}
