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

/** Cards on both sides pile up tightly behind the focused one. */
public final class KamiRecentLayout extends OverlapRecentLayout {

    @NonNull
    @Override
    public RecentStyle getStyle() {
        return RecentStyle.KAMI;
    }

    @Override
    float getSideScale() {
        return 0.85f;
    }

    @Override
    void applyOverlap(float offset, float cardWidth, float density,
            @NonNull StyleTransform outTransform) {
        float distance = Math.abs(offset);
        float stapleDistance = cardWidth * 0.60f;
        float excess = Math.max(0f, distance - stapleDistance);
        outTransform.elevation = Math.max(0f, 24f - (excess / cardWidth) * 20f) * density;
        if (excess <= 0f) {
            return;
        }

        // Never push a card further out than it already is, or it jumps when entering recents.
        float squish = Math.min(excess, (float) (Math.log10(1 + excess) * 12f));
        float pullBack = distance - (stapleDistance + squish);
        outTransform.translationX = offset > 0 ? -pullBack : pullBack;
        outTransform.scale *= Math.max(0.75f, 1f - (excess / (cardWidth * 2.5f)) * 0.15f);
    }
}
