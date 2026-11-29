/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.quickstep.util;

import static android.os.Trace.TRACE_TAG_APP;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.WallpaperManager;
import android.content.Context;
import android.gui.EarlyWakeupInfo;
import android.os.Binder;
import android.os.IBinder;
import android.os.Trace;
import android.util.FloatProperty;
import android.util.Log;
import android.view.SurfaceControl;
import android.view.View;
import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.app.animation.Interpolators;
import com.android.launcher3.Flags;
import com.android.launcher3.LauncherPrefChangeListener;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.LauncherState;
import com.android.launcher3.Launcher;
import com.android.launcher3.Utilities;
import com.android.launcher3.anim.AnimatedFloat;
import com.android.launcher3.statehandlers.BaseDepthController;
import com.android.launcher3.statemanager.BaseState;
import com.android.launcher3.statemanager.StatefulContainer;
import com.android.launcher3.util.ListenableRef;
import com.android.launcher3.util.MultiPropertyFactory;
import com.android.launcher3.util.MultiPropertyFactory.MultiProperty;
import com.android.systemui.shared.system.BlurUtils;

/**
 * Utility class for applying depth effect.
 * @param <STATE> state associated with the container.
 * @param <CONTAINER> the StatefulContainer.
 */
public class BaseDepthControllerImpl<
        STATE extends BaseState<STATE>,
        CONTAINER extends Context & StatefulContainer<STATE>> implements BaseDepthController {

    // Includes both Wallpaper Zoom and Blur
    private static final FloatProperty<BaseDepthControllerImpl<?, ?>> DEPTH =
            new FloatProperty<>("depth") {
                @Override
                public void setValue(BaseDepthControllerImpl depthController, float depth) {
                    depthController.setDepth(depth);
                }

                @Override
                public Float get(BaseDepthControllerImpl depthController) {
                    return depthController.mDepth;
                }
            };

    private static final int DEPTH_INDEX_STATE_TRANSITION = 0;
    private static final int DEPTH_INDEX_WIDGET = 1;
    private static final int DEPTH_INDEX_COUNT = 2;

    private static final int ZOOM_INDEX_FOLDER = 0;
    private static final int ZOOM_INDEX_COUNT = 1;

    // b/291401432
    protected static final String TAG = "BaseDepthController";
    private static final boolean DEBUG = Log.isLoggable(TAG, Log.DEBUG);

    protected final CONTAINER mContainer;
    /** Property to set the depth for state transition. */
    public final MultiProperty stateDepth;
    /** Property to set the depth for widget picker. */
    public final MultiProperty widgetDepth;
    /** Property to set just the wallpaper zoom for folder expansion. */
    public final MultiProperty folderZoom;

    /**
     * Blur radius when completely zoomed out, in pixels.
     */
    protected int mMaxBlurRadius;
    protected final WallpaperManager mWallpaperManager;
    protected boolean mCrossWindowBlursEnabled;

    /** Set while a ColorOS style app transition drives the wallpaper on its own. */
    private float mAppWallpaperDepth = Float.NaN;
    @Nullable private ValueAnimator mAppWallpaperAnimator;
    private final boolean mCosWallpaperMotion;

    /**
     * Ratio from 0 to 1, where 0 is fully zoomed out, and 1 is zoomed in.
     *
     * @see android.service.wallpaper.WallpaperService.Engine#onZoomChanged(float)
     */
    private float mDepth;
    // Used just for animating wallpaper zoom without affecting blur.
    private final AnimatedFloat mWallpaperZoomOnly = new AnimatedFloat(this::applyDepthAndBlur);

    protected SurfaceControl mBaseSurface;
    protected SurfaceControl mBaseSurfaceOverride;
    // May be temporarily null while the container is being created, in which case all blur
    // requests will be applied immediately rather than synced to the RenderThread. This shouldn't
    // really happen in practice since we won't apply blur until the container is interactive.
    @Nullable protected SurfaceTransactionApplier mSurfaceTransactionApplier;

    // Hints that there is potentially content behind container and that we shouldn't optimize by
    // marking the container surface as opaque.  Only used in certain container states.
    private boolean mHasContentBehindContainer;

    /** Pause blur but allow transparent, can be used when launch something behind the container. */
    protected boolean mPauseBlurs;

    /**
     * Last blur value, in pixels, that was applied.
     */
    protected int mCurrentBlur;
    /**
     * If we requested early wake-up offsets to SurfaceFlinger.
     */
    protected boolean mInEarlyWakeUp;

    protected boolean mWaitingOnSurfaceValidity;

    /** Last zoom sent to the wallpaper, and the window it was sent for. */
    private float mLastWallpaperZoom = -1f;
    private float mLastWallpaperDepth = Float.NaN;
    private IBinder mLastWallpaperZoomToken;
    private boolean mDisposed;
    private boolean mWallpaperZoomSuppressed;
    @Nullable private ValueAnimator mWallpaperZoomHandoffAnimator;
    private float mWallpaperZoomHandoffStart;
    private float mWallpaperZoomHandoffTarget;
    private static final long WALLPAPER_ZOOM_HANDOFF_DURATION_MS = 700;
    private static final float WALLPAPER_ZOOM_MIN_DELTA = 0.0005f;
    private static final float DEPTH_QUANTIZATION = 1024f;

    private SurfaceControl mBlurSurface = null;

    private final LauncherPrefChangeListener mBlurDepthListener =
            new LauncherPrefChangeListener() {
                @Override
                public void onPrefChanged(String key) {
                    if (LauncherPrefs.BLUR_DEPTH.getSharedPrefKey().equals(key)) {
                        mMaxBlurRadius = getMaxBlurRadius(mContainer);
                        applyDepthAndBlur();
                    } else if (LauncherPrefs.APP_DRAWER_OPACITY.getSharedPrefKey().equals(key)
                            || LauncherPrefs.RECENTS_OPACITY.getSharedPrefKey().equals(key)) {
                        applyDepthAndBlur();
                    } else if (LauncherPrefs.ALLOW_WALLPAPER_ZOOMING.getSharedPrefKey().equals(key)
                            || LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING.getSharedPrefKey()
                                    .equals(key)) {
                        applyWallpaperZoom(/* force */ true);
                    }
                }
            };
    /**
     * Info for early wakeup requests to SurfaceFlinger.
     */
    private final EarlyWakeupInfo mEarlyWakeupInfo = new EarlyWakeupInfo();

    public BaseDepthControllerImpl(CONTAINER container, ListenableRef<Boolean> blurState) {
        mContainer = container;
        mCosWallpaperMotion = container instanceof Launcher
                && LauncherPrefs.COS_APP_ANIMATIONS.get(container);
        mCrossWindowBlursEnabled = blurState.getValue();
        mMaxBlurRadius = getMaxBlurRadius(container);
        mWallpaperManager = container.getSystemService(WallpaperManager.class);

        MultiPropertyFactory<BaseDepthControllerImpl<?, ?>> depthProperty =
                new MultiPropertyFactory<>(this, DEPTH, DEPTH_INDEX_COUNT, Float::max);
        stateDepth = depthProperty.get(DEPTH_INDEX_STATE_TRANSITION);
        widgetDepth = depthProperty.get(DEPTH_INDEX_WIDGET);

        if (Flags.enableExpressiveFolderExpansion()) {
            MultiPropertyFactory<AnimatedFloat> folderZoomFactory =
                    new MultiPropertyFactory<>(mWallpaperZoomOnly, AnimatedFloat.VALUE,
                            ZOOM_INDEX_COUNT, Float::max);
            folderZoom = folderZoomFactory.get(ZOOM_INDEX_FOLDER);
        } else {
            folderZoom = null;
        }

        mEarlyWakeupInfo.token = new Binder();
        mEarlyWakeupInfo.trace = BaseDepthControllerImpl.class.getName();

        LauncherPrefs.get(container).addListener(mBlurDepthListener, LauncherPrefs.BLUR_DEPTH,
                LauncherPrefs.APP_DRAWER_OPACITY, LauncherPrefs.RECENTS_OPACITY,
                LauncherPrefs.ALLOW_WALLPAPER_ZOOMING,
                LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING);
        mContainer.closeOnDestroy(() -> {
            mDisposed = true;
            onWallpaperWindowDetached();
            LauncherPrefs.get(container).removeListener(mBlurDepthListener,
                    LauncherPrefs.BLUR_DEPTH, LauncherPrefs.APP_DRAWER_OPACITY,
                    LauncherPrefs.RECENTS_OPACITY, LauncherPrefs.ALLOW_WALLPAPER_ZOOMING,
                    LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING);
        });

        mContainer.closeOnDestroy(blurState.forEach(mContainer.getUiExecutor(), blurEnabled -> {
            if (mCrossWindowBlursEnabled == blurEnabled) {
                return null;
            }
            if (DEBUG) {
                Log.d(TAG, "onBlurStateChanged - blurEnabled: " + blurEnabled);
            }
            mCrossWindowBlursEnabled = blurEnabled;
            applyDepthAndBlur();
            return null;
        }));
    }

    /**
     * Blur scale for a background opacity setting. The blur stays full down to 20% opacity and
     * fades out below it, so 0% leaves the background fully clear.
     */
    public static float getBlurScaleForOpacity(int opacity) {
        return Math.max(0f, Math.min(1f, opacity / 20f));
    }

    /** Scale applied to the blur radius, for the screen currently showing. */
    protected float getBlurScale() {
        return 1f;
    }

    /** Max blur radius in pixels, from the background blur depth setting (in dp). */
    public static int getMaxBlurRadius(Context context) {
        int depth = Math.max(0, LauncherPrefs.BLUR_DEPTH.get(context));
        return Utilities.dpToPx(depth, context);
    }

    @Override
    public MultiProperty getStateDepth() {
        return stateDepth;
    }

    @Override
    public MultiProperty getWidgetDepth() {
        return widgetDepth;
    }

    @Override
    public MultiProperty getFolderZoom() {
        return folderZoom;
    }

    /**
     * Sets the applier to use for syncing surface transactions to the RenderThread.
     *
     * @param surfaceTransactionApplier created in container to be in sync with the other Surface
     *                                  transactions e.g. in RecentsView.
     */
    public void setSurfaceTransactionApplier(
            @Nullable SurfaceTransactionApplier surfaceTransactionApplier) {
        mSurfaceTransactionApplier = surfaceTransactionApplier;
    }

    public void setHasContentBehindContainer(boolean hasContentBehindContainer) {
        mHasContentBehindContainer = hasContentBehindContainer;
    }

    public void pauseBlursOnWindows(boolean pause) {
        if (mDisposed || mPauseBlurs == pause) {
            return;
        }
        mPauseBlurs = pause;
        applyDepthAndBlur();
        if (mContainer instanceof Launcher launcher && launcher.getHotseat() != null) {
            launcher.getHotseat().postInvalidate();
        }
    }

    public boolean isBlursPaused() {
        return mPauseBlurs;
    }

    protected boolean shouldBlur() {
        boolean hasOpaqueBg = mContainer.getScrimView().isFullyOpaque();
        return mCrossWindowBlursEnabled && !hasOpaqueBg && !mPauseBlurs;
    }

    /** Returns the wallpaper depth that was last applied, or [fallback] if none was. */
    public float getCurrentWallpaperDepth(float fallback) {
        if (!Float.isNaN(mAppWallpaperDepth)) {
            return mAppWallpaperDepth;
        }
        if (!Float.isNaN(mLastWallpaperDepth)) {
            return mLastWallpaperDepth;
        }
        return fallback;
    }

    public Animator animateAppWallpaperDepth(float from, float to, long duration,
            Interpolator interpolator) {
        float startDepth = Float.isNaN(mAppWallpaperDepth) ? from : mAppWallpaperDepth;
        ValueAnimator animator = ValueAnimator.ofFloat(startDepth, to);
        animator.setDuration(duration);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(value -> {
            if (mAppWallpaperAnimator != animator) return;
            mAppWallpaperDepth = (Float) value.getAnimatedValue();
            applyWallpaperZoom(false);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animation) {
                float currentDepth = Float.isNaN(mAppWallpaperDepth)
                        ? startDepth : mAppWallpaperDepth;
                ValueAnimator previous = mAppWallpaperAnimator;
                mAppWallpaperAnimator = animator;
                mAppWallpaperDepth = currentDepth;
                if (previous != null && previous != animator) previous.cancel();
                animator.setFloatValues(currentDepth, to);
                applyWallpaperZoom(false);
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mAppWallpaperAnimator == animation) {
                    mAppWallpaperAnimator = null;
                    mAppWallpaperDepth = Float.NaN;
                    applyWallpaperZoom(false);
                }
            }
        });
        return animator;
    }

    protected void onInvalidSurface() { }

    protected void applyDepthAndBlur() {
        applyDepthAndBlur(null, /* applyImmediately */ false, /* skipSimilarBlur */ true);
    }

    /**
     * Applies depth and blur to the container.
     *
     * @param surfaceTransaction optional SurfaceTransaction to apply the blur to.
     * @param applyImmediately whether to apply the blur immediately or defer to the next frame.
     * @param skipSimilarBlur whether to skip applying blur if the change is minimal.
     */
    private void applyDepthAndBlur(@Nullable SurfaceTransaction surfaceTransaction,
            boolean applyImmediately, boolean skipSimilarBlur) {
        if (mDisposed) {
            return;
        }
        applyWallpaperZoom(/* force */ false);

        if (!BlurUtils.supportsBlursOnWindows()) {
            return;
        }
        if (mBaseSurface == null) {
            if (DEBUG) {
                Log.d(TAG, "mSurface is null and mCurrentBlur is: " + mCurrentBlur);
            }
            return;
        }
        if (!mBaseSurface.isValid()) {
            if (DEBUG) Log.d(TAG, "mSurface is not valid");
            mWaitingOnSurfaceValidity = true;
            onInvalidSurface();
            return;
        }
        mWaitingOnSurfaceValidity = false;
        boolean hasOpaqueBg = mContainer.getScrimView().isFullyOpaque();
        boolean isSurfaceOpaque = !mHasContentBehindContainer && hasOpaqueBg && !mPauseBlurs;
        // Only use depth for blur, not wallpaper zoom amount in case only zoom is applied.
        float blurAmount = mapDepthToBlur(mDepth);
        SurfaceControl blurSurface = mBlurSurface != null ? mBlurSurface : mBaseSurface;

        int previousBlur = mCurrentBlur;
        int newBlur = shouldBlur() ? (int) (blurAmount * mMaxBlurRadius * getBlurScale()) : 0;
        int delta = Math.abs(newBlur - previousBlur);
        if (skipSimilarBlur && delta < Utilities.dpToPx(2) && newBlur != 0 && previousBlur != 0
                && blurAmount != 1f) {
            if (DEBUG) {
                Log.v(TAG, "Skipping small blur delta. newBlur: " + newBlur + " previousBlur: "
                        + previousBlur + " delta: " + delta + " surface: " + blurSurface);
            }
            onBlurSkipped();
            return;
        }
        mCurrentBlur = newBlur;
        if (DEBUG) {
            Log.v(TAG, "Applying blur: " + mCurrentBlur + " to " + blurSurface + " applyImmediately: "
                    + applyImmediately);
        }

        if (surfaceTransaction == null) {
            surfaceTransaction = new SurfaceTransaction();
        }

        surfaceTransaction.forSurface(blurSurface)
                .setBackgroundBlurRadius(mCurrentBlur)
                .setOpaque(isSurfaceOpaque);
        // Set early wake-up flags when we know we're executing an expensive operation, this way
        // SurfaceFlinger will adjust its internal offsets to avoid jank.
        boolean wantsEarlyWakeUp = blurAmount > 0 && blurAmount < 1;
        if (wantsEarlyWakeUp && !mInEarlyWakeUp) {
            setEarlyWakeup(surfaceTransaction.getTransaction(), true);
        } else if (!wantsEarlyWakeUp && mInEarlyWakeUp) {
            setEarlyWakeup(surfaceTransaction.getTransaction(), false);
        }

        if (applyImmediately || mSurfaceTransactionApplier == null) {
            if (DEBUG) {
                Log.d(TAG, "Applying blur immediately, mSurfaceTransactionApplier is null? "
                        + (mSurfaceTransactionApplier == null));
            }
            surfaceTransaction.getTransaction().apply();
        } else {
            mSurfaceTransactionApplier.scheduleApply(surfaceTransaction);
        }

        onDepthAndBlurApplied();
    }

    /** Stops zooming the wallpaper while System UI owns it, such as on the lock screen. */
    public void setWallpaperZoomSuppressed(boolean suppressed) {
        if (mDisposed || mWallpaperZoomSuppressed == suppressed) {
            return;
        }
        mWallpaperZoomSuppressed = suppressed;
        if (suppressed) {
            cancelWallpaperZoomHandoff();
            return;
        }
        animateWallpaperZoomHandoff();
    }

    /** Forgets the zoom sent to a window that is going away. */
    protected void onWallpaperWindowDetached() {
        if (mAppWallpaperAnimator != null) mAppWallpaperAnimator.cancel();
        cancelWallpaperZoomHandoff();
        mLastWallpaperZoomToken = null;
        mLastWallpaperZoom = -1f;
        mLastWallpaperDepth = Float.NaN;
    }

    /** Whether the container owning this controller was destroyed. */
    protected final boolean isDisposed() {
        return mDisposed;
    }

    private void applyWallpaperZoom(boolean force) {
        if (mDisposed || mWallpaperZoomSuppressed) {
            return;
        }
        float rawDepth = getCurrentRawWallpaperDepth();
        float zoom = getWallpaperZoom(rawDepth);
        if (!force && mWallpaperZoomHandoffAnimator != null) {
            if (Float.compare(zoom, mWallpaperZoomHandoffTarget) == 0) {
                return;
            }
            if (mLastWallpaperZoom >= 0f
                    && isBetweenCurrentAndHandoffTarget(zoom, mLastWallpaperZoom)) {
                return;
            }
        }
        cancelWallpaperZoomHandoff();
        if (submitWallpaperZoom(zoom, force)) {
            mLastWallpaperDepth = rawDepth;
        }
    }

    private float getCurrentRawWallpaperDepth() {
        return Float.isNaN(mAppWallpaperDepth) ? mDepth : mAppWallpaperDepth;
    }

    private float getWallpaperZoom(float rawDepth) {
        if (mWallpaperZoomSuppressed) {
            return 0f;
        }
        if (!LauncherPrefs.ALLOW_WALLPAPER_ZOOMING.get(mContainer)) {
            return 1f;
        }
        float wallpaperZoom = rawDepth;
        if (mCosWallpaperMotion) {
            wallpaperZoom = Utilities.boundToRange(wallpaperZoom / Math.max(0.01f,
                    LauncherState.BACKGROUND_APP.getDepth((Launcher) mContainer)), 0f, 1f);
        }
        if (Flags.enableExpressiveFolderExpansion()) {
            wallpaperZoom = Math.max(wallpaperZoom, mWallpaperZoomOnly.value);
        }
        return LauncherPrefs.ALTERNATIVE_WALLPAPER_ZOOMING.get(mContainer)
                ? 1f - wallpaperZoom : wallpaperZoom;
    }

    private boolean submitWallpaperZoom(float zoom, boolean force) {
        if (mDisposed) {
            return false;
        }
        if (mContainer.getRootView() == null) {
            return false;
        }
        IBinder windowToken = mContainer.getRootView().getWindowToken();
        if (windowToken == null) {
            return false;
        }
        boolean atEndpoint = zoom == 0f || zoom == 1f
                || (Float.isNaN(mAppWallpaperDepth)
                        && (Float.compare(mDepth, getTargetStateDepth()) == 0
                                || Float.compare(mDepth, getBackgroundAppDepth()) == 0));
        if (force
                || (!Float.isNaN(mAppWallpaperDepth)
                        && Float.compare(mLastWallpaperZoom, zoom) != 0)
                || windowToken != mLastWallpaperZoomToken
                || Math.abs(mLastWallpaperZoom - zoom) >= WALLPAPER_ZOOM_MIN_DELTA
                || (atEndpoint && Float.compare(mLastWallpaperZoom, zoom) != 0)) {
            mWallpaperManager.setWallpaperZoomOut(windowToken, zoom);
            mLastWallpaperZoom = zoom;
            mLastWallpaperZoomToken = windowToken;
        }
        return true;
    }

    private float getTargetStateDepth() {
        return mContainer.getStateManager().getState().getDepth(mContainer);
    }

    private float getBackgroundAppDepth() {
        return mContainer instanceof Launcher launcher
                ? LauncherState.BACKGROUND_APP.getDepth(launcher) : Float.NaN;
    }

    private void animateWallpaperZoomHandoff() {
        cancelWallpaperZoomHandoff();

        float rawDepth = getCurrentRawWallpaperDepth();
        float targetZoom = getWallpaperZoom(rawDepth);
        float startZoom = mLastWallpaperZoom < 0f ? targetZoom : mLastWallpaperZoom;
        if (Float.compare(startZoom, targetZoom) == 0) {
            if (submitWallpaperZoom(targetZoom, /* force */ true) && !mWallpaperZoomSuppressed) {
                mLastWallpaperDepth = rawDepth;
            }
            return;
        }

        ValueAnimator animator = ValueAnimator.ofFloat(startZoom, targetZoom);
        mWallpaperZoomHandoffStart = startZoom;
        mWallpaperZoomHandoffTarget = targetZoom;
        mWallpaperZoomHandoffAnimator = animator;
        animator.setDuration(WALLPAPER_ZOOM_HANDOFF_DURATION_MS);
        animator.setInterpolator(Interpolators.EMPHASIZED_DECELERATE);
        animator.addUpdateListener(animation -> {
            if (mWallpaperZoomHandoffAnimator != animation) {
                return;
            }
            float animatedZoom = (Float) animation.getAnimatedValue();
            if (!mWallpaperZoomSuppressed) {
                float liveRawDepth = getCurrentRawWallpaperDepth();
                float liveTargetZoom = getWallpaperZoom(liveRawDepth);
                if (!isBetweenCurrentAndHandoffTarget(liveTargetZoom, animatedZoom)) {
                    cancelWallpaperZoomHandoff();
                    if (submitWallpaperZoom(liveTargetZoom, /* force */ false)) {
                        mLastWallpaperDepth = liveRawDepth;
                    }
                    return;
                }
            }
            submitWallpaperZoom(animatedZoom, /* force */ false);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (mWallpaperZoomHandoffAnimator == animation) {
                    mWallpaperZoomHandoffAnimator = null;
                    if (!mWallpaperZoomSuppressed) {
                        applyWallpaperZoom(/* force */ false);
                    }
                }
            }
        });
        animator.start();
    }

    private boolean isBetweenCurrentAndHandoffTarget(float targetZoom, float currentZoom) {
        if (mWallpaperZoomHandoffTarget > mWallpaperZoomHandoffStart) {
            return targetZoom > currentZoom && targetZoom <= mWallpaperZoomHandoffTarget;
        }
        if (mWallpaperZoomHandoffTarget < mWallpaperZoomHandoffStart) {
            return targetZoom < currentZoom && targetZoom >= mWallpaperZoomHandoffTarget;
        }
        return false;
    }

    private void cancelWallpaperZoomHandoff() {
        if (mWallpaperZoomHandoffAnimator != null) {
            ValueAnimator animator = mWallpaperZoomHandoffAnimator;
            mWallpaperZoomHandoffAnimator = null;
            animator.cancel();
        }
    }

    protected void onDepthAndBlurApplied() {}

    /** Called when the window blur is left as it is because it would barely change. */
    protected void onBlurSkipped() {}

    /**
     * Sets the early wakeup state.
     *
     * @param inEarlyWakeUp whether SurfaceFlinger's early wakeup timing should be active.
     */
    public void setEarlyWakeup(boolean inEarlyWakeUp) {
        if (mInEarlyWakeUp == inEarlyWakeUp) {
            return;
        }
        try (SurfaceControl.Transaction transaction = new SurfaceControl.Transaction()) {
            setEarlyWakeup(transaction, inEarlyWakeUp);
            transaction.apply();
        }
    }

    /**
     * Sets the early wakeup state.
     *
     * @param transaction transaction to apply to.
     * @param start whether to start or end the early wakeup.
     */
    protected void setEarlyWakeup(@NonNull SurfaceControl.Transaction transaction, boolean start) {
        if (mInEarlyWakeUp == start) {
            return;
        }
        if (DEBUG) Log.d(TAG, "setEarlyWakeup: " + start);
        if (start) {
            Trace.instantForTrack(TRACE_TAG_APP, TAG, "notifyRendererForGpuLoadUp");
            mContainer.getRootView().getViewRootImpl().notifyRendererForGpuLoadUp("applyBlur");
            mContainer.getRootView().getViewRootImpl().notifyRendererOfExpensiveFrame("applyBlur");
            transaction.setEarlyWakeupStart(mEarlyWakeupInfo);
        } else {
            transaction.setEarlyWakeupEnd(mEarlyWakeupInfo);
        }
        mInEarlyWakeUp = start;
    }

    private void setDepth(float depth) {
        depth = Utilities.boundToRange(depth, 0, 1);
        // Depth of the container state we are in or transitioning to.
        float targetStateDepth = mContainer.getStateManager().getState().getDepth(mContainer);

        float backgroundAppDepth = getBackgroundAppDepth();

        float depthF;
        if (depth == targetStateDepth || depth == backgroundAppDepth
                || depth == 0f || depth == 1f) {
            // Always apply exact target/endpoint depths without quantization drift.
            depthF = depth;
        } else {
            // Round to fine steps to dedupe float noise while keeping wallpaper zoom smooth at
            // high refresh rates.
            depthF = Math.round(depth * DEPTH_QUANTIZATION) / DEPTH_QUANTIZATION;
        }
        if (Float.compare(mDepth, depthF) == 0) {
            return;
        }
        mDepth = depthF;
        applyDepthAndBlur();
    }

    /**
     * Sets the lowest surface that should not be blurred.
     * <p>
     * Blur is applied to below {@link #mBaseSurfaceOverride}. When set to {@code null}, blur is
     * applied to below {@link #mBaseSurface}.
     * </p>
     */
    public void setBaseSurfaceOverride(@Nullable SurfaceControl baseSurfaceOverride,
            boolean applyOnDraw) {
        if (mBaseSurfaceOverride != baseSurfaceOverride) {
            boolean applyImmediately = mBaseSurfaceOverride != null && baseSurfaceOverride == null
                    && !applyOnDraw;
            mBaseSurfaceOverride = baseSurfaceOverride;
            if (DEBUG) {
                Log.d(TAG, "setBaseSurfaceOverride: applying blur behind leash " + baseSurfaceOverride);
            }
            SurfaceTransaction transaction = setupBlurSurface();
            applyDepthAndBlur(transaction, applyImmediately, /* skipSimilarBlur */ false);
        }
    }

    private @Nullable SurfaceTransaction setupBlurSurface() {
        SurfaceTransaction surfaceTransaction = null;

        if (mBaseSurface != null && mBaseSurface.isValid() && mBaseSurfaceOverride != null) {
            surfaceTransaction = new SurfaceTransaction();
            surfaceTransaction.forSurface(mBaseSurface).setBackgroundBlurRadius(0).setOpaque(false);
            if (mBlurSurface == null) {
                mBlurSurface = new SurfaceControl.Builder()
                        .setName("Overview Blur")
                        .setHidden(false)
                        .build();
                if (DEBUG) {
                    Log.d(TAG, "setupBlurSurface: creating Overview Blur surface " + mBlurSurface);
                }
                surfaceTransaction.forSurface(mBlurSurface).reparent(mBaseSurface);
                if (DEBUG) {
                    Log.d(TAG, "setupBlurSurface: reparenting " + mBlurSurface + " to " + mBaseSurface);
                }
            }
            surfaceTransaction.forSurface(mBlurSurface).setRelativeLayer(mBaseSurfaceOverride, -1);
            if (DEBUG) Log.d(TAG, "setupBlurSurface: relayering to leash " + mBaseSurfaceOverride);
        } else if (mBlurSurface != null) {
            if (DEBUG) Log.d(TAG, "setupBlurSurface: removing blur surface " + mBlurSurface);
            surfaceTransaction = new SurfaceTransaction();
            surfaceTransaction.forSurface(mBlurSurface).setRemove();
            mBlurSurface = null;
        }
        return surfaceTransaction;
    }

    /**
     * Sets the specified app target surface to apply the blur to.
     */
    protected void setBaseSurface(SurfaceControl baseSurface) {
        if (mBaseSurface != baseSurface || mWaitingOnSurfaceValidity) {
            mBaseSurface = baseSurface;
            if (DEBUG) {
                Log.d(TAG, "setSurface:\n\tmWaitingOnSurfaceValidity: " + mWaitingOnSurfaceValidity
                        + "\n\tmBaseSurface: " + mBaseSurface);
            }
            SurfaceTransaction transaction = setupBlurSurface();
            applyDepthAndBlur(transaction, /* applyImmediately */ false,
                    /* skipSimilarBlur */ false);
        }
    }

    /**
     * Maps depth values to blur amounts as a percentage of the max blur.
     * The blur percentage grows linearly with depth, and maxes out at 30% depth.
     */
    private static float mapDepthToBlur(float depth) {
        return Interpolators.STANDARD.getInterpolation(
                Interpolators.clampToProgress(depth, 0, 0.4f));
    }
}
