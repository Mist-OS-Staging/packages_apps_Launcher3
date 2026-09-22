/*
 * Copyright (C) 2026 MistOS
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

package com.android.quickstep.recents.style;

import androidx.annotation.NonNull;

/** Cards already passed stack up behind the focused one, the rest scroll as usual. */
public final class OxygenRecentLayout extends OverlapRecentLayout {

    @NonNull
    @Override
    public RecentStyle getStyle() {
        return RecentStyle.OXYGEN;
    }

    @Override
    float getSideScale() {
        return 0.92f;
    }

    @Override
    void applyOverlap(float offset, float cardWidth, float density,
            @NonNull StyleTransform outTransform) {
        float excess = Math.max(0f, -offset);
        outTransform.elevation = Math.max(0f, 16f - (excess / cardWidth) * 12f) * density;
        if (excess <= 0f) {
            return;
        }

        // Cards bend into the stack gradually instead of snapping to it.
        float bend = cardWidth * 0.02f;
        float visualDistance = 2f * excess / ((float) Math.sqrt(1f + excess / bend) + 1f);
        outTransform.translationX = excess - visualDistance;
        outTransform.scale *= Math.max(0.85f, 1f - (excess / (cardWidth * 3f)) * 0.1f);
    }
}
