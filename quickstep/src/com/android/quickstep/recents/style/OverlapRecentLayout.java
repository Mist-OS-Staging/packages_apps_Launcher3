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
import androidx.annotation.Nullable;

import com.android.quickstep.views.RecentsView;
import com.android.quickstep.views.TaskView;

/**
 * Shared geometry for the overlapping card stacks: cards shrink as they leave the centre and
 * are pulled back towards it, so their neighbours overlap them.
 */
abstract class OverlapRecentLayout implements RecentLayoutHandler {

    private static final float VISIBLE_DISTANCE = 4f;

    /** Scale of a card one page away from the centre. */
    abstract float getSideScale();

    /**
     * Applies the stacking of one card on top of {@code outTransform}.
     *
     * @param offset signed distance of the card centre from the screen centre, in pixels
     */
    abstract void applyOverlap(float offset, float cardWidth, float density,
            @NonNull StyleTransform outTransform);

    @Nullable
    @Override
    public Boolean isTaskViewVisible(@NonNull RecentsView<?, ?> recentsView,
            @NonNull TaskView taskView) {
        if (recentsView.indexOfChild(taskView) < 0) return false;
        if (taskView.getWidth() <= 0 || recentsView.getWidth() <= 0
                || recentsView.getLastComputedTaskSize().width() <= 0) return true;
        return Math.abs(getCenterOffset(recentsView, taskView))
                / getPageSize(recentsView) < VISIBLE_DISTANCE;
    }

    @Override
    public void calculateTransform(@NonNull RecentsView<?, ?> recentsView,
            @NonNull TaskView taskView, int taskIndex, int taskCount, float scrollProgress,
            @NonNull StyleTransform outTransform) {
        outTransform.reset();

        int cardWidth = recentsView.getLastComputedTaskSize().width();
        if (cardWidth <= 0 || taskView.getWidth() <= 0 || recentsView.getWidth() <= 0) {
            return;
        }

        float offset = getCenterOffset(recentsView, taskView);
        float progress = Math.min(1f, Math.abs(offset) / getPageSize(recentsView));
        outTransform.scale = 1f - (1f - getSideScale()) * progress;
        applyOverlap(offset, cardWidth, recentsView.getResources().getDisplayMetrics().density,
                outTransform);
    }

    private static float getPageSize(@NonNull RecentsView<?, ?> recentsView) {
        return Math.max(1f,
                recentsView.getLastComputedTaskSize().width() + recentsView.getPageSpacing());
    }

    private static float getCenterOffset(@NonNull RecentsView<?, ?> recentsView,
            @NonNull TaskView taskView) {
        float parentScale = Math.max(0.01f, recentsView.getScaleX());
        float pivot = recentsView.getPivotX();
        float viewportCenter = (recentsView.getWidth() * 0.5f - pivot) / parentScale + pivot;
        float baseTranslation =
                taskView.getTranslationX() - taskView.getCustomStyleTranslationX();
        return (taskView.getLeft() + taskView.getWidth() * 0.5f + baseTranslation)
                - (recentsView.getScrollX() + viewportCenter);
    }
}
