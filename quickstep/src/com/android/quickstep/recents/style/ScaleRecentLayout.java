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

/** A plain carousel where the cards shrink as they leave the centre. */
public final class ScaleRecentLayout extends OverlapRecentLayout {

    @NonNull
    @Override
    public RecentStyle getStyle() {
        return RecentStyle.SCALE;
    }

    @Override
    float getSideScale() {
        return 0.85f;
    }

    @Override
    void applyOverlap(float offset, float cardWidth, float density,
            @NonNull StyleTransform outTransform) {
        // No overlap, only the shared scaling applies.
    }
}
