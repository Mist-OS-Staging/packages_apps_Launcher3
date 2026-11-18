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

import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.util.SparseArray;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** An installed icon pack and its lazily parsed appfilter. */
public class IconPack {
    private final ApplicationInfo mAi;
    private final CharSequence mPackageLabel;
    private Data mData;
    private Resources mRes;
    private List<IconEntry> mAllEntries;
    private Boolean mIsThemed;
    private final Map<String, Boolean> mThemedDrawables = new HashMap<>();

    IconPack(ApplicationInfo ai, CharSequence label) {
        mAi = ai;
        mPackageLabel = label;
    }

    ApplicationInfo getAi() {
        return mAi;
    }

    String getPackage() {
        return mAi.packageName;
    }

    CharSequence getTitle() {
        return mPackageLabel;
    }

    synchronized Data getData(PackageManager pm)
            throws PackageManager.NameNotFoundException, XmlPullParserException, IOException {
        if (mData == null) {
            mData = IconPackParser.parsePackage(pm, getResources(pm), getPackage());
        }
        return mData;
    }

    int getDrawableId(PackageManager pm, ComponentName name)
            throws PackageManager.NameNotFoundException, IOException, XmlPullParserException {
        Data data = getData(pm);
        Resources res = getResources(pm);
        String pkg = getPackage();
        return res.getIdentifier(data.drawables.get(name), "drawable", pkg);
    }

    int getDrawableId(PackageManager pm, String name)
            throws PackageManager.NameNotFoundException {
        return name == null ? 0 : getResources(pm).getIdentifier(name, "drawable", getPackage());
    }

    /** Returns every icon the pack offers, for the custom icon picker. */
    public synchronized List<IconEntry> getAllIconEntries(PackageManager pm)
            throws PackageManager.NameNotFoundException, XmlPullParserException, IOException {
        if (mAllEntries == null) {
            mAllEntries = IconPackParser.parseAllEntries(pm, getResources(pm), getPackage());
        }
        return mAllEntries;
    }

    synchronized boolean isThemed(PackageManager pm) throws PackageManager.NameNotFoundException {
        if (mIsThemed == null) {
            mIsThemed = getResources(pm).getIdentifier(
                    "grayscale_icon_map", "xml", getPackage()) != 0;
        }
        return mIsThemed;
    }

    synchronized boolean isThemedDrawable(PackageManager pm, String drawableName)
            throws PackageManager.NameNotFoundException {
        if (drawableName == null) return false;
        Boolean themed = mThemedDrawables.get(drawableName);
        if (themed == null) {
            Resources res = getResources(pm);
            int id = res.getIdentifier(drawableName, "drawable", getPackage());
            themed = false;
            if (id != 0) {
                try {
                    Drawable icon = res.getDrawable(id, null);
                    themed = icon instanceof AdaptiveIconDrawable
                            && ((AdaptiveIconDrawable) icon).getMonochrome() != null;
                } catch (Resources.NotFoundException ignored) {
                }
            }
            mThemedDrawables.put(drawableName, themed);
        }
        return themed;
    }

    synchronized Resources getResources(PackageManager pm)
            throws PackageManager.NameNotFoundException {
        if (mRes == null) {
            mRes = pm.getResourcesForApplication(getPackage());
        }
        return mRes;
    }

    public static class IconEntry {
        public final String drawableName;
        public final int resId;

        IconEntry(String drawableName, int resId) {
            this.drawableName = drawableName;
            this.resId = resId;
        }
    }

    static class Data {
        final Map<ComponentName, String> drawables = new HashMap<>();
        final Map<ComponentName, String> calendarPrefix = new HashMap<>();
        final SparseArray<Clock> clockMetadata = new SparseArray<>();
        final List<Integer> iconBacks = new ArrayList<>();
        final List<Integer> iconMasks = new ArrayList<>();
        final List<Integer> iconUpons = new ArrayList<>();
        float scale = 1f;

        boolean hasMasking() {
            return !iconBacks.isEmpty() || !iconMasks.isEmpty() || !iconUpons.isEmpty();
        }
    }

    static class Clock {
        final int hourLayerIndex;
        final int minuteLayerIndex;
        final int secondLayerIndex;
        final int defaultHour;
        final int defaultMinute;
        final int defaultSecond;

        Clock(int hourLayerIndex, int minuteLayerIndex, int secondLayerIndex,
              int defaultHour, int defaultMinute, int defaultSecond) {
            this.hourLayerIndex = hourLayerIndex;
            this.minuteLayerIndex = minuteLayerIndex;
            this.secondLayerIndex = secondLayerIndex;
            this.defaultHour = defaultHour;
            this.defaultMinute = defaultMinute;
            this.defaultSecond = defaultSecond;
        }
    }
}
