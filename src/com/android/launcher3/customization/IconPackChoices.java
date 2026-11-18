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

package com.android.launcher3.customization;

import android.content.Context;

import androidx.annotation.WorkerThread;

import com.android.launcher3.R;
import com.android.launcher3.icons.pack.IconPackManager;
import com.android.launcher3.util.AppReloader;
import com.android.launcher3.util.ComponentKey;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The icon styles and icon packs that can provide the icon of one app, for the per app picker. */
final class IconPackChoices {
    final CharSequence[] labels;
    final String[] values;
    final int checkedIndex;

    private IconPackChoices(CharSequence[] labels, String[] values, int checkedIndex) {
        this.labels = labels;
        this.values = values;
        this.checkedIndex = checkedIndex;
    }

    /**
     * Lists the launcher setting, the system and the themed icon of the app, then the icon packs
     * with an icon for {@code key}.
     */
    @WorkerThread
    static IconPackChoices load(Context context, ComponentKey key) {
        IconPackManager ipm = IconPackManager.get(context);
        String current = IconDatabase.getSelectionForComponent(context, key);
        Map<String, CharSequence> packs = ipm.getProviderNames();
        packs.keySet().removeIf(pkg -> !pkg.equals(current)
                && !ipm.packContainsActivity(pkg, key.componentName));

        List<Map.Entry<String, CharSequence>> sorted = new ArrayList<>(packs.entrySet());
        sorted.sort((a, b) -> a.getValue().toString().compareToIgnoreCase(
                b.getValue().toString()));

        CharSequence[] labels = new CharSequence[sorted.size() + 3];
        String[] values = new String[labels.length];
        labels[0] = context.getString(R.string.app_info_icon_style_global);
        values[0] = IconDatabase.VALUE_GLOBAL;
        labels[1] = context.getString(R.string.icon_pack_default_label);
        values[1] = IconDatabase.VALUE_DEFAULT;
        labels[2] = context.getString(R.string.app_info_icon_style_themed);
        values[2] = IconDatabase.VALUE_THEMED;
        for (int i = 0; i < sorted.size(); i++) {
            labels[i + 3] = sorted.get(i).getValue();
            values[i + 3] = sorted.get(i).getKey();
        }

        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                checked = i;
                break;
            }
        }
        return new IconPackChoices(labels, values, checked);
    }

    /** Applies the choice at {@code index} to {@code key} and reloads its icon. */
    void apply(Context context, ComponentKey key, int index) {
        IconDatabase.setForComponent(context, key, values[index]);
        AppReloader.get(context).reload(key);
    }

    /** Returns the label of the icon style or icon pack currently selected for {@code key}. */
    @WorkerThread
    static CharSequence currentLabel(Context context, ComponentKey key) {
        String selection = IconDatabase.getSelectionForComponent(context, key);
        if (IconDatabase.VALUE_GLOBAL.equals(selection)) {
            return context.getString(R.string.app_info_icon_style_global);
        }
        if (IconDatabase.VALUE_THEMED.equals(selection)) {
            return context.getString(R.string.app_info_icon_style_themed);
        }
        CharSequence label = selection.isEmpty()
                ? null : IconPackManager.get(context).getProviderNames().get(selection);
        return label != null ? label : context.getString(R.string.icon_pack_default_label);
    }
}
