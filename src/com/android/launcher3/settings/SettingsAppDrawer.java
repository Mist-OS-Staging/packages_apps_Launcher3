package com.android.launcher3.settings;

import static android.provider.Settings.Global.DEVELOPMENT_SETTINGS_ENABLED;

import static androidx.preference.PreferenceFragmentCompat.ARG_PREFERENCE_ROOT;

import static com.android.launcher3.BuildConfig.IS_STUDIO_BUILD;
import static com.android.launcher3.InvariantDeviceProfile.TYPE_MULTI_DISPLAY;
import static com.android.launcher3.InvariantDeviceProfile.TYPE_TABLET;
import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.fragment.app.DialogFragment;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceFragmentCompat.OnPreferenceStartFragmentCallback;
import androidx.preference.PreferenceFragmentCompat.OnPreferenceStartScreenCallback;
import androidx.preference.PreferenceGroup;
import androidx.preference.PreferenceGroup.PreferencePositionCallback;
import androidx.preference.PreferenceScreen;
import androidx.preference.ListPreference;
import androidx.preference.TwoStatePreference;
import androidx.recyclerview.widget.RecyclerView;

import com.android.launcher3.BuildConfig;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.LauncherAppState;
import com.android.launcher3.LauncherFiles;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.settings.expressive.ExpressiveSettingsActivity;
import com.android.launcher3.settings.expressive.SettingsCategory;
import com.android.launcher3.display.LauncherDisplayInfo;
import com.android.launcher3.util.SafeCloseable;
import com.android.launcher3.search.universal.CalendarProvider;
import com.android.launcher3.search.universal.ContactProvider;
import com.android.launcher3.search.universal.MediaProvider;
import com.android.launcher3.search.universal.PhotoIndex;
import com.android.launcher3.search.universal.SearchHistory;
import com.android.launcher3.util.SettingsCache;

import com.android.settingslib.widget.SettingsBasePreferenceFragment;

public class SettingsAppDrawer extends ExpressiveSettingsActivity
        implements OnPreferenceStartFragmentCallback, OnPreferenceStartScreenCallback,
        SharedPreferences.OnSharedPreferenceChangeListener {

    @VisibleForTesting
    static final String DEVELOPER_OPTIONS_KEY = "pref_developer_options";

    public static final String FIXED_LANDSCAPE_MODE = "pref_fixed_landscape_mode";

    private static final String NOTIFICATION_DOTS_PREFERENCE_KEY = "pref_icon_badging";

    public static final String EXTRA_FRAGMENT_ARGS = ":settings:fragment_args";
    public static final String EXTRA_FRAGMENT_HIGHLIGHT_KEY = ":settings:fragment_args_key";
    public static final String EXTRA_FRAGMENT_ROOT_KEY = ARG_PREFERENCE_ROOT;

    private static final int DELAY_HIGHLIGHT_DURATION_MILLIS = 600;
    public static final String SAVE_HIGHLIGHTED_KEY = "android:preference_highlighted";

    @Override
    protected SettingsCategory getSettingsCategory() {
        return SettingsCategory.APP_DRAWER;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);


        Intent intent = getIntent();

        if (savedInstanceState == null) {
            Bundle args = intent.getBundleExtra(EXTRA_FRAGMENT_ARGS);
            if (args == null) {
                args = new Bundle();
            }

            String highlight = intent.getStringExtra(EXTRA_FRAGMENT_HIGHLIGHT_KEY);
            if (!TextUtils.isEmpty(highlight)) {
                args.putString(EXTRA_FRAGMENT_HIGHLIGHT_KEY, highlight);
            }
            String root = intent.getStringExtra(EXTRA_FRAGMENT_ROOT_KEY);
            if (!TextUtils.isEmpty(root)) {
                args.putString(EXTRA_FRAGMENT_ROOT_KEY, root);
            }

            final FragmentManager fm = getSupportFragmentManager();
            final Fragment f = fm.getFragmentFactory().instantiate(getClassLoader(),
                    getString(R.string.app_drawer_settings_fragment_name));
            f.setArguments(args);
            fm.beginTransaction().replace(CONTENT_ID, f).commit();
        }
        LauncherPrefs.getPrefs(this).registerOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        LauncherPrefs.getPrefs(this).unregisterOnSharedPreferenceChangeListener(this);
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (LauncherPrefs.SEARCH_PHOTOS.getSharedPrefKey().equals(key)
                && !LauncherPrefs.SEARCH_PHOTOS.get(this)) {
            PhotoIndex.cancel(this);
        }
        if (LauncherPrefs.DRAWER_SEARCH.getSharedPrefKey().equals(key) ||
                  LauncherPrefs.ALL_APPS_DARK_TEXT.getSharedPrefKey().equals(key) ||
                LauncherPrefs.APP_DRAWER_CUSTOM_COLOR_ENABLED.getSharedPrefKey().equals(key) ||
                LauncherPrefs.APP_DRAWER_CUSTOM_COLOR_LIGHT.getSharedPrefKey().equals(key) ||
                LauncherPrefs.APP_DRAWER_CUSTOM_COLOR_DARK.getSharedPrefKey().equals(key) ||
                LauncherPrefs.APP_DRAWER_SORT_MODE.getSharedPrefKey().equals(key) ||
                LauncherPrefs.APP_DRAWER_STYLE.getSharedPrefKey().equals(key) ||
                LauncherPrefs.DRAWER_SCROLLBAR.getSharedPrefKey().equals(key)) {
            LauncherAppState.INSTANCE.executeIfCreated(app -> app.setNeedsRestart());
        }

        if (LauncherPrefs.DRAWER_LIST.getSharedPrefKey().equals(key)) {
            // Rebinding recategorizes the apps without a restart.
            try {
                LauncherAppState.getInstance(this).getModel().rebindCallbacks("drawerList");
            } catch (Exception e) {
                LauncherAppState.INSTANCE.get(this).setNeedsRestart();
            }
        }
    }

    private boolean startPreference(String fragment, Bundle args, String key) {
        if (getSupportFragmentManager().isStateSaved()) {
            return false;
        }
        final FragmentManager fm = getSupportFragmentManager();
        final Fragment f = fm.getFragmentFactory().instantiate(getClassLoader(), fragment);
        if (f instanceof DialogFragment) {
            f.setArguments(args);
            ((DialogFragment) f).show(fm, key);
        } else {
            startActivity(new Intent(this, SettingsAppDrawer.class)
                    .putExtra(EXTRA_FRAGMENT_ARGS, args));
        }
        return true;
    }

    @Override
    public boolean onPreferenceStartFragment(
            PreferenceFragmentCompat preferenceFragment, Preference pref) {
        return startPreference(pref.getFragment(), pref.getExtras(), pref.getKey());
    }

    @Override
    public boolean onPreferenceStartScreen(PreferenceFragmentCompat caller, PreferenceScreen pref) {
        Bundle args = new Bundle();
        args.putString(ARG_PREFERENCE_ROOT, pref.getKey());
        return startPreference(getString(R.string.app_drawer_settings_fragment_name), args, pref.getKey());
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public static class AppDrawerSettingsFragment extends SettingsBasePreferenceFragment {

        private @Nullable SafeCloseable mSettingCacheSafeCloseable;

        protected boolean mDeveloperOptionsEnabled = false;

        private static final int REQUEST_READ_CONTACTS = 40;
        private static final int REQUEST_READ_CALENDAR = 41;
        private static final int REQUEST_READ_MEDIA = 42;
        private static final int REQUEST_READ_MEDIA_PHOTOS = 43;
        private static final int REQUEST_READ_SCREENSHOTS = 44;
        private static final int REQUEST_READ_DOWNLOADS = 45;

        private boolean mRestartOnResume = false;

        private String mHighLightKey;

        private boolean mPreferenceHighlighted = false;

        @Override
        public void onCreate(@Nullable Bundle savedInstanceState) {
            if (BuildConfig.IS_DEBUG_DEVICE) {
                Uri devUri = Settings.Global.getUriFor(DEVELOPMENT_SETTINGS_ENABLED);
                SettingsCache settingsCache = SettingsCache.INSTANCE.get(getContext());
                mDeveloperOptionsEnabled = settingsCache.getValue(devUri);
                mSettingCacheSafeCloseable = settingsCache.getListenableRef(devUri).forEach(
                        MAIN_EXECUTOR, (v) -> {
                            if (v != mDeveloperOptionsEnabled) {
                                tryRecreateActivity();
                            }
                            return null;
                        });
            }
            super.onCreate(savedInstanceState);
        }

        @Override
        public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
            final Bundle args = getArguments();
            mHighLightKey = args == null ? null : args.getString(EXTRA_FRAGMENT_HIGHLIGHT_KEY);

            if (savedInstanceState != null) {
                mPreferenceHighlighted = savedInstanceState.getBoolean(SAVE_HIGHLIGHTED_KEY);
            }

            getPreferenceManager().setSharedPreferencesName(LauncherFiles.SHARED_PREFERENCES_KEY);
            setPreferencesFromResource(R.xml.launcher_app_drawer_preferences, rootKey);

            PreferenceScreen screen = getPreferenceScreen();
            initPreferences(screen);
            wireSearchPreferences(screen);

            if (mHighLightKey != null
                    && !isKeyInPreferenceGroup(mHighLightKey, screen)) {
                final PreferenceScreen parentPreferenceScreen =
                        findParentPreference(screen, mHighLightKey);
                if (parentPreferenceScreen != null && getActivity() != null) {
                    if (!TextUtils.isEmpty(parentPreferenceScreen.getTitle())) {
                        getActivity().setTitle(parentPreferenceScreen.getTitle());
                    }
                    setPreferenceScreen(parentPreferenceScreen);
                    return;
                }
            }

            if (getActivity() != null && !TextUtils.isEmpty(getPreferenceScreen().getTitle())) {
                getActivity().setTitle(getPreferenceScreen().getTitle());
            }
        }

        private void initPreferences(PreferenceGroup group) {
            for (int i = group.getPreferenceCount() - 1; i >= 0; i--) {
                Preference preference = group.getPreference(i);
                if (!initPreference(preference)) {
                    group.removePreference(preference);
                } else if (preference instanceof PreferenceGroup) {
                    initPreferences((PreferenceGroup) preference);
                }
            }
        }

        private void wireSearchPreferences(PreferenceScreen screen) {
            if (screen == null) {
                return;
            }
            Preference suggestions = screen.findPreference(
                    LauncherPrefs.SEARCH_WEB_SUGGESTIONS.getSharedPrefKey());
            Preference engine = screen.findPreference(
                    LauncherPrefs.SEARCH_ENGINE.getSharedPrefKey());
            if (suggestions != null) {
                suggestions.setEnabled(!"default".equals(
                        LauncherPrefs.SEARCH_ENGINE.get(requireContext())));
                if (engine != null) {
                    engine.setOnPreferenceChangeListener((preference, value) -> {
                        suggestions.setEnabled(!"default".equals(value));
                        return true;
                    });
                }
            }
            wirePermissionToggle(screen, LauncherPrefs.SEARCH_CONTACTS.getSharedPrefKey(),
                    REQUEST_READ_CONTACTS, new String[]{android.Manifest.permission.READ_CONTACTS},
                    () -> ContactProvider.hasPermission(requireContext()));
            wirePermissionToggle(screen, LauncherPrefs.SEARCH_EVENTS.getSharedPrefKey(),
                    REQUEST_READ_CALENDAR, new String[]{android.Manifest.permission.READ_CALENDAR},
                    () -> CalendarProvider.hasPermission(requireContext()));
            wirePermissionToggle(screen, LauncherPrefs.SEARCH_FILES.getSharedPrefKey(),
                    REQUEST_READ_MEDIA, MediaProvider.PERMISSIONS,
                    () -> MediaProvider.hasPermission(requireContext()));
            wirePermissionToggle(screen, LauncherPrefs.SEARCH_PHOTOS.getSharedPrefKey(),
                    REQUEST_READ_MEDIA_PHOTOS, MediaProvider.IMAGE_PERMISSIONS,
                    () -> MediaProvider.hasImagePermission(requireContext()));
            wirePermissionToggle(screen, LauncherPrefs.SEARCH_RECENT_SCREENSHOTS.getSharedPrefKey(),
                    REQUEST_READ_SCREENSHOTS, MediaProvider.IMAGE_PERMISSIONS,
                    () -> MediaProvider.hasImagePermission(requireContext()));
            wirePermissionToggle(screen, LauncherPrefs.SEARCH_RECENT_DOWNLOADS.getSharedPrefKey(),
                    REQUEST_READ_DOWNLOADS, MediaProvider.PERMISSIONS,
                    () -> MediaProvider.hasPermission(requireContext()));
            Preference clear = screen.findPreference("pref_search_clear_history");
            if (clear != null) {
                clear.setOnPreferenceClickListener(preference -> {
                    SearchHistory.clear(requireContext());
                    return true;
                });
            }
        }

        private void wirePermissionToggle(PreferenceScreen screen, String key, int requestCode,
                String[] permissions, java.util.function.BooleanSupplier hasPermission) {
            Preference pref = screen.findPreference(key);
            if (!(pref instanceof TwoStatePreference toggle)) {
                return;
            }
            if (toggle.isChecked() && !hasPermission.getAsBoolean()) {
                toggle.setChecked(false);
            }
            toggle.setOnPreferenceChangeListener((preference, value) -> {
                if (!((Boolean) value) || hasPermission.getAsBoolean()) {
                    return true;
                }
                requestPermissions(permissions, requestCode);
                return false;
            });
        }

        @Override
        public void onRequestPermissionsResult(int requestCode, String[] permissions,
                int[] grantResults) {
            super.onRequestPermissionsResult(requestCode, permissions, grantResults);
            if (getPreferenceScreen() == null || !isAdded()) {
                return;
            }
            String key;
            boolean granted;
            if (requestCode == REQUEST_READ_CONTACTS) {
                key = LauncherPrefs.SEARCH_CONTACTS.getSharedPrefKey();
                granted = ContactProvider.hasPermission(requireContext());
            } else if (requestCode == REQUEST_READ_CALENDAR) {
                key = LauncherPrefs.SEARCH_EVENTS.getSharedPrefKey();
                granted = CalendarProvider.hasPermission(requireContext());
            } else if (requestCode == REQUEST_READ_MEDIA) {
                key = LauncherPrefs.SEARCH_FILES.getSharedPrefKey();
                granted = MediaProvider.hasPermission(requireContext());
            } else if (requestCode == REQUEST_READ_MEDIA_PHOTOS) {
                key = LauncherPrefs.SEARCH_PHOTOS.getSharedPrefKey();
                granted = MediaProvider.hasImagePermission(requireContext());
            } else if (requestCode == REQUEST_READ_SCREENSHOTS) {
                key = LauncherPrefs.SEARCH_RECENT_SCREENSHOTS.getSharedPrefKey();
                granted = MediaProvider.hasImagePermission(requireContext());
            } else if (requestCode == REQUEST_READ_DOWNLOADS) {
                key = LauncherPrefs.SEARCH_RECENT_DOWNLOADS.getSharedPrefKey();
                granted = MediaProvider.hasPermission(requireContext());
            } else {
                return;
            }
            Preference pref = getPreferenceScreen().findPreference(key);
            if (pref instanceof TwoStatePreference toggle) {
                toggle.setChecked(granted);
            }
        }

        private boolean isKeyInPreferenceGroup(String targetKey, PreferenceGroup parent) {
            for (int i = 0; i < parent.getPreferenceCount(); i++) {
                Preference pref = parent.getPreference(i);
                if (pref.getKey() != null && pref.getKey().equals(targetKey)) {
                    return true;
                }
                if (pref instanceof PreferenceGroup && !(pref instanceof PreferenceScreen)
                        && isKeyInPreferenceGroup(targetKey, (PreferenceGroup) pref)) {
                    return true;
                }
            }
            return false;
        }

        @Nullable
        private PreferenceScreen findParentPreference(PreferenceScreen parent, String targetKey) {
            if (isKeyInPreferenceGroup(targetKey, parent)) {
                return parent;
            }
            for (int i = 0; i < parent.getPreferenceCount(); i++) {
                Preference pref = parent.getPreference(i);
                if (pref instanceof PreferenceScreen) {
                    PreferenceScreen foundKey = findParentPreference((PreferenceScreen) pref,
                            targetKey);
                    if (foundKey != null) {
                        return foundKey;
                    }
                } else if (pref.getKey() != null && pref.getKey().equals(targetKey)) {
                    return parent;
                }
            }
            return null;
        }

        @Override
        public void onViewCreated(View view, Bundle savedInstanceState) {
            super.onViewCreated(view, savedInstanceState);
            View listView = getListView();
            final int bottomPadding = listView.getPaddingBottom();
            listView.setOnApplyWindowInsetsListener((v, insets) -> {
                v.setPadding(
                        v.getPaddingLeft(),
                        v.getPaddingTop(),
                        v.getPaddingRight(),
                        bottomPadding + insets.getSystemWindowInsetBottom());
                return insets.consumeSystemWindowInsets();
            });

            view.setTextDirection(View.TEXT_DIRECTION_LOCALE);
        }

        @Override
        public void onSaveInstanceState(Bundle outState) {
            super.onSaveInstanceState(outState);
            outState.putBoolean(SAVE_HIGHLIGHTED_KEY, mPreferenceHighlighted);
        }

        protected boolean initPreference(Preference preference) {
            return true;
        }

        @Override
        public void onResume() {
            super.onResume();
            wireSearchPreferences(getPreferenceScreen());

            if (isAdded() && !mPreferenceHighlighted) {
                PreferenceHighlighter highlighter = createHighlighter();
                if (highlighter != null) {
                    getView().postDelayed(highlighter, DELAY_HIGHLIGHT_DURATION_MILLIS);
                    mPreferenceHighlighted = true;
                }
            }

            if (mRestartOnResume) {
                recreateActivityNow();
            }
        }

        @Override
        public void onDestroy() {
            super.onDestroy();
            if (mSettingCacheSafeCloseable != null) {
                mSettingCacheSafeCloseable.close();
                mSettingCacheSafeCloseable = null;
            }
        }

        protected void tryRecreateActivity() {
            if (isResumed()) {
                recreateActivityNow();
            } else {
                mRestartOnResume = true;
            }
        }

        private void recreateActivityNow() {
            Activity activity = getActivity();
            if (activity != null) {
                activity.recreate();
            }
        }

        private PreferenceHighlighter createHighlighter() {
            if (TextUtils.isEmpty(mHighLightKey)) {
                return null;
            }

            PreferenceScreen screen = getPreferenceScreen();
            if (screen == null) {
                return null;
            }

            RecyclerView list = getListView();
            PreferencePositionCallback callback = (PreferencePositionCallback) list.getAdapter();
            int position = callback.getPreferenceAdapterPosition(mHighLightKey);
            return position >= 0 ? new PreferenceHighlighter(
                    list, position, screen.findPreference(mHighLightKey))
                    : null;
        }
    }
}
