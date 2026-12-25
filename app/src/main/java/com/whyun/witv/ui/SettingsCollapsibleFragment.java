package com.whyun.witv.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.app.Activity;
import android.view.FocusFinder;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.whyun.witv.BuildConfig;
import com.whyun.witv.R;
import com.whyun.witv.data.AppLanguage;
import com.whyun.witv.data.AppTheme;
import com.whyun.witv.data.PreferenceManager;
import com.whyun.witv.player.PlaybackDecoderMode;
import com.whyun.witv.server.DeviceIpUtil;
import com.whyun.witv.server.WebServer;

import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.FfmpegLibrary;
import com.whyun.witv.data.db.AppDatabase;
import com.whyun.witv.data.db.entity.ChannelSource;
import com.whyun.witv.data.db.entity.M3USource;
import com.whyun.witv.data.repository.ChannelRepository;
import com.whyun.witv.data.repository.EpgRepository;
import com.whyun.witv.player.PlayerManager;

import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class SettingsCollapsibleFragment extends Fragment
        implements SettingsPanelAdapter.Listener, SettingsMainMenuAdapter.Listener {

    public static final int CAT_ADDRESS = 1;
    public static final int CAT_SWITCH = 2;
    public static final int CAT_EPG = 3;
    public static final int CAT_PLAYBACK = 4;
    public static final int CAT_HELP = 5;
    public static final int CAT_SOURCE_TIMEOUT = 6;
    public static final int CAT_MULTICAST = 7;
    public static final int CAT_DECODER = 8;
    public static final int CAT_LANGUAGE = 9;
    public static final int CAT_THEME = 10;

    private SettingsPanelHost host;

    private LinearLayout menuRow;
    private FrameLayout submenuContainer;
    private RecyclerView submenuRecycler;
    private RecyclerView mainMenuRecycler;
    private SettingsPanelAdapter submenuAdapter;
    private SettingsMainMenuAdapter mainMenuAdapter;

    private ExecutorService executor;
    private PreferenceManager preferenceManager;
    private ChannelRepository channelRepository;
    private EpgRepository epgRepository;
    private AppDatabase db;

    private List<M3USource> m3uCache = new ArrayList<>();
    private List<ChannelSource> channelStreamCache = new ArrayList<>();
    private String cachedEpgUrl = "";

    /** 0 = 子菜单未打开；否则为 {@link #CAT_ADDRESS}… */
    private int openCategory = 0;
    private int lastOpenedCategory = CAT_ADDRESS;

    private final Handler focusHandler = new Handler(Looper.getMainLooper());
    private Runnable pendingSubmenuOpen;
    private static final long SUBMENU_OPEN_DEBOUNCE_MS = 150;

    @Override
    public void onAttach(@NonNull Context context) {
        super.onAttach(context);
        if (context instanceof SettingsPanelHost) {
            host = (SettingsPanelHost) context;
        } else {
            throw new IllegalStateException("Activity must implement SettingsPanelHost");
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_collapsible, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        menuRow = view.findViewById(R.id.settings_menu_row);
        submenuContainer = view.findViewById(R.id.settings_submenu_container);
        submenuRecycler = view.findViewById(R.id.settings_submenu_recycler);
        mainMenuRecycler = view.findViewById(R.id.settings_main_menu);

        submenuRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        submenuAdapter = new SettingsPanelAdapter(this);
        submenuRecycler.setAdapter(submenuAdapter);

        mainMenuRecycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        mainMenuAdapter = new SettingsMainMenuAdapter(this);
        mainMenuRecycler.setAdapter(mainMenuAdapter);

        preferenceManager = new PreferenceManager(requireContext());
        channelRepository = new ChannelRepository(requireContext());
        epgRepository = new EpgRepository(requireContext());
        db = AppDatabase.getInstance(requireContext());
        executor = Executors.newSingleThreadExecutor();

        if (savedInstanceState != null) {
            openCategory = savedInstanceState.getInt("open_category", 0);
            lastOpenedCategory = savedInstanceState.getInt("last_open_category", CAT_ADDRESS);
        }

        refreshMainMenuItems();
        if (openCategory != 0) {
            applyMainMenuLayoutParams(true);
            submenuContainer.setVisibility(View.VISIBLE);
            submenuAdapter.setRows(buildSubmenuRows(openCategory));
        } else {
            applyMainMenuLayoutParams(false);
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("open_category", openCategory);
        outState.putInt("last_open_category", lastOpenedCategory);
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshDataFromDb();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        focusHandler.removeCallbacksAndMessages(null);
        pendingSubmenuOpen = null;
        executor.shutdown();
    }

    /**
     * 子菜单打开时先收子菜单，再关整抽屉。
     *
     * @return true 表示已消费（仅收了子菜单）
     */
    public boolean handleBack() {
        if (openCategory != 0 && submenuContainer.getVisibility() == View.VISIBLE) {
            closeSubmenu();
            return true;
        }
        return false;
    }

    /**
     * 设置抽屉打开时由 {@link PlayerActivity} 转发方向键与确认键，避免仍触发换台、打开频道列表等。
     */
    public void dispatchDrawerKey(int keyCode, KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) {
            return;
        }
        Activity act = getActivity();
        if (act == null || !isAdded()) {
            return;
        }
        View panel = act.findViewById(R.id.settings_panel_content);
        View fragmentRoot = getView();
        if (panel == null || fragmentRoot == null) {
            return;
        }

        View focused = act.getCurrentFocus();
        if (!isDescendant(panel, focused)) {
            refreshAndFocus();
            return;
        }

        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            focused.dispatchKeyEvent(event);
            KeyEvent upEvent = new KeyEvent(KeyEvent.ACTION_UP, keyCode);
            focused.dispatchKeyEvent(upEvent);
            return;
        }

        // 左侧子菜单在 RecyclerView 刷新后 FocusFinder 往往找不到右侧主菜单；显式把焦点交给父级菜单
        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                && openCategory != 0
                && submenuContainer != null
                && submenuContainer.getVisibility() == View.VISIBLE
                && isDescendant(submenuContainer, focused)) {
            focusMainMenuAtCategory(lastOpenedCategory);
            return;
        }

        // 右侧主菜单按左键：显式打开/进入当前分类的子菜单
        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                && mainMenuAdapter != null
                && isDescendant(mainMenuRecycler, focused)) {
            View menuItem = findDirectChildOf(mainMenuRecycler, focused);
            int categoryId = mainMenuAdapter.categoryIdAtPosition(
                    menuItem != null ? mainMenuRecycler.getChildAdapterPosition(menuItem)
                            : RecyclerView.NO_POSITION);
            if (categoryId != 0) {
                onMainMenuItemClick(categoryId);
            }
            return;
        }

        int direction = keyCodeToFocusDirection(keyCode);
        if (direction == 0) {
            return;
        }
        View next = FocusFinder.getInstance().findNextFocus((ViewGroup) panel, focused, direction);
        if (next != null) {
            next.requestFocus();
        }
    }

    private void focusSubmenuFirstItem() {
        if (submenuRecycler == null) {
            return;
        }
        submenuRecycler.post(() -> {
            if (!requestFirstFocusableChild(submenuRecycler)) {
                submenuRecycler.requestFocus();
            }
        });
    }

    private static boolean requestFirstFocusableChild(ViewGroup parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View focusable = findFirstFocusable(parent.getChildAt(i));
            if (focusable != null) {
                focusable.requestFocus();
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static View findFirstFocusable(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE || !view.isEnabled()) {
            return null;
        }
        if (view.isFocusable()) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View focusable = findFirstFocusable(group.getChildAt(i));
                if (focusable != null) {
                    return focusable;
                }
            }
        }
        return null;
    }

    private static int keyCodeToFocusDirection(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
                return View.FOCUS_UP;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                return View.FOCUS_DOWN;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return View.FOCUS_LEFT;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return View.FOCUS_RIGHT;
            default:
                return 0;
        }
    }

    private static boolean isDescendant(View ancestor, View descendant) {
        if (ancestor == null || descendant == null) {
            return false;
        }
        View v = descendant;
        while (v != null) {
            if (v == ancestor) {
                return true;
            }
            Object parent = v.getParent();
            if (!(parent instanceof View)) {
                break;
            }
            v = (View) parent;
        }
        return false;
    }

    @Nullable
    private static View findDirectChildOf(ViewGroup ancestor, View descendant) {
        if (ancestor == null || descendant == null) {
            return null;
        }
        View current = descendant;
        while (current != null) {
            Object parent = current.getParent();
            if (parent == ancestor) {
                return current;
            }
            if (!(parent instanceof View)) {
                return null;
            }
            current = (View) parent;
        }
        return null;
    }

    private void runOnUiThreadIfAdded(Runnable action) {
        focusHandler.post(() -> {
            if (!isAdded()) {
                return;
            }
            action.run();
        });
    }

    /** 关闭整条设置抽屉时收起左侧子菜单，避免下次打开仍停在子层 */
    public void onSettingsDrawerDismiss() {
        cancelPendingSubmenuOpen();
        openCategory = 0;
        if (submenuContainer != null && mainMenuRecycler != null && menuRow != null) {
            submenuContainer.setVisibility(View.GONE);
            applyMainMenuLayoutParams(false);
        }
    }

    public void refreshAndFocus() {
        refreshDataFromDb();
        mainMenuRecycler.post(() -> {
            if (openCategory != 0 && submenuContainer.getVisibility() == View.VISIBLE) {
                submenuRecycler.scrollToPosition(0);
                focusSubmenuFirstItem();
            } else {
                int pos = mainMenuAdapter.positionOfCategory(lastOpenedCategory);
                mainMenuRecycler.scrollToPosition(pos);
                mainMenuRecycler.post(() -> {
                    RecyclerView.ViewHolder vh = mainMenuRecycler.findViewHolderForAdapterPosition(pos);
                    if (vh != null) {
                        vh.itemView.requestFocus();
                    } else {
                        mainMenuRecycler.requestFocus();
                    }
                });
            }
        });
    }

    public void refreshDataFromDb() {
        executor.execute(() -> {
            List<M3USource> sources = db.m3uSourceDao().getAll();
            M3USource active = db.m3uSourceDao().getActive();
            String epg = "";
            if (active != null && active.epgUrl != null) {
                epg = active.epgUrl;
            }

            List<ChannelSource> streams = new ArrayList<>();
            Activity activity = getActivity();
            if (host.shouldShowStreamSwitchGroup() && activity instanceof PlayerActivity) {
                long cid = ((PlayerActivity) activity).getCurrentChannelIdForPanel();
                if (cid > 0) {
                    streams = channelRepository.getChannelSources(cid);
                }
            }

            List<M3USource> sourcesCopy = new ArrayList<>(sources);
            List<ChannelSource> streamsCopy = new ArrayList<>(streams);
            String epgFinal = epg;
            runOnUiThreadIfAdded(() -> {
                m3uCache = sourcesCopy;
                channelStreamCache = streamsCopy;
                cachedEpgUrl = epgFinal;
                refreshMainMenuItems();
                rebuildSubmenuIfOpen();
            });
        });
    }

    private void refreshMainMenuItems() {
        if (mainMenuAdapter == null || !isAdded()) {
            return;
        }
        Context ctx = requireContext();
        List<SettingsMainMenuAdapter.Item> items = new ArrayList<>();
        items.add(new SettingsMainMenuAdapter.Item(CAT_ADDRESS,
                ctx.getString(R.string.settings_group_address)));
        if (host.shouldShowStreamSwitchGroup()) {
            items.add(new SettingsMainMenuAdapter.Item(CAT_SWITCH,
                    ctx.getString(R.string.settings_group_switch_stream)));
        }
        if (host.shouldShowSourceTimeoutGroup()) {
            items.add(new SettingsMainMenuAdapter.Item(CAT_SOURCE_TIMEOUT,
                    ctx.getString(R.string.settings_group_source_timeout)));
        }
        items.add(new SettingsMainMenuAdapter.Item(CAT_EPG,
                ctx.getString(R.string.settings_group_epg)));
        items.add(new SettingsMainMenuAdapter.Item(CAT_PLAYBACK,
                ctx.getString(R.string.settings_group_playback)));
        items.add(new SettingsMainMenuAdapter.Item(CAT_MULTICAST,
                ctx.getString(R.string.settings_group_multicast)));
        items.add(new SettingsMainMenuAdapter.Item(CAT_DECODER,
                ctx.getString(R.string.settings_group_decoder)));
        items.add(new SettingsMainMenuAdapter.Item(CAT_THEME,
                ctx.getString(R.string.settings_group_theme)));
        items.add(new SettingsMainMenuAdapter.Item(CAT_LANGUAGE,
                ctx.getString(R.string.settings_group_language)));
        items.add(new SettingsMainMenuAdapter.Item(CAT_HELP,
                ctx.getString(R.string.settings_help_title)));
        mainMenuAdapter.setItems(items);
    }

    private void rebuildSubmenuIfOpen() {
        if (openCategory != 0 && submenuAdapter != null) {
            submenuAdapter.setRows(buildSubmenuRows(openCategory));
        }
    }

    /**
     * @param moveFocusToFirstSubItem true：确认键进入子菜单时把焦点移到左侧首项；false：仅焦点路过父项时展开，焦点留在右侧父菜单
     */
    private void openSubmenu(int category, boolean moveFocusToFirstSubItem) {
        lastOpenedCategory = category;
        openCategory = category;
        submenuContainer.setVisibility(View.VISIBLE);
        applyMainMenuLayoutParams(true);
        submenuAdapter.setRows(buildSubmenuRows(category));
        submenuRecycler.post(() -> {
            submenuRecycler.scrollToPosition(0);
            if (moveFocusToFirstSubItem) {
                focusSubmenuFirstItem();
            }
        });
    }

    private void closeSubmenu() {
        openCategory = 0;
        submenuContainer.setVisibility(View.GONE);
        applyMainMenuLayoutParams(false);
        focusMainMenuAtCategory(lastOpenedCategory);
    }

    /**
     * 将焦点移到右侧主菜单中指定分类一行（子菜单仍打开时用于「右键回父菜单」）。
     */
    private void focusMainMenuAtCategory(int categoryId) {
        if (mainMenuAdapter == null || mainMenuRecycler == null) {
            return;
        }
        int pos = mainMenuAdapter.positionOfCategory(categoryId);
        mainMenuRecycler.scrollToPosition(pos);
        mainMenuRecycler.post(() -> {
            RecyclerView.ViewHolder vh = mainMenuRecycler.findViewHolderForAdapterPosition(pos);
            if (vh != null) {
                vh.itemView.requestFocus();
            } else {
                mainMenuRecycler.post(() -> {
                    RecyclerView.ViewHolder vh2 = mainMenuRecycler.findViewHolderForAdapterPosition(pos);
                    if (vh2 != null) {
                        vh2.itemView.requestFocus();
                    } else {
                        mainMenuRecycler.requestFocus();
                    }
                });
            }
        });
    }

    private void applyMainMenuLayoutParams(boolean submenuOpen) {
        if (menuRow == null || submenuContainer == null || mainMenuRecycler == null) {
            return;
        }
        LinearLayout.LayoutParams lpSub =
                (LinearLayout.LayoutParams) submenuContainer.getLayoutParams();
        LinearLayout.LayoutParams lpMain =
                (LinearLayout.LayoutParams) mainMenuRecycler.getLayoutParams();
        if (submenuOpen) {
            lpSub.width = 0;
            lpSub.weight = 1f;
            lpMain.width = dp(240);
            lpMain.weight = 0f;
        } else {
            lpSub.width = 0;
            lpSub.weight = 0f;
            lpMain.width = ViewGroup.LayoutParams.MATCH_PARENT;
            lpMain.weight = 0f;
        }
        submenuContainer.setLayoutParams(lpSub);
        mainMenuRecycler.setLayoutParams(lpMain);
        menuRow.requestLayout();
    }

    private int dp(int d) {
        return (int) (d * getResources().getDisplayMetrics().density + 0.5f);
    }

    private List<SettingsPanelAdapter.Row> buildSubmenuRows(int category) {
        List<SettingsPanelAdapter.Row> rows = new ArrayList<>();
        Context ctx = requireContext();
        switch (category) {
            case CAT_ADDRESS:
                rows.add(new SettingsPanelAdapter.WebHintRow(
                        buildWebHint(ctx), buildWebQrUrl(ctx)));
                for (M3USource s : m3uCache) {
                    rows.add(new SettingsPanelAdapter.M3USourceRow(s));
                }
                break;
            case CAT_SWITCH:
                if (channelStreamCache.size() <= 1) {
                    rows.add(new SettingsPanelAdapter.EmptyHintRow(
                            ctx.getString(R.string.switch_stream_empty)));
                } else {
                    PlayerManager pm = host.getPlayerManagerOrNull();
                    int cur = pm != null ? pm.getCurrentSourceIndex() : 0;
                    for (int i = 0; i < channelStreamCache.size(); i++) {
                        rows.add(new SettingsPanelAdapter.StreamRow(i, channelStreamCache.get(i),
                                i == cur));
                    }
                }
                break;
            case CAT_SOURCE_TIMEOUT:
                long curMs = preferenceManager.getSourceSwitchTimeoutMs();
                for (int sec : PreferenceManager.getAllowedSourceTimeoutSeconds()) {
                    long ms = sec * 1000L;
                    rows.add(new SettingsPanelAdapter.SourceTimeoutRow(sec, ms == curMs));
                }
                break;
            case CAT_EPG:
                rows.add(new SettingsPanelAdapter.EpgRow(cachedEpgUrl));
                break;
            case CAT_PLAYBACK:
                rows.add(new SettingsPanelAdapter.CheckRow(SettingsPanelAdapter.CheckRow.Kind.AUTO_PLAY,
                        preferenceManager.isAutoPlayLastEnabled(),
                        ctx.getString(R.string.auto_play_last), null));
                rows.add(new SettingsPanelAdapter.CheckRow(
                        SettingsPanelAdapter.CheckRow.Kind.REFRESH_M3U_ON_STARTUP,
                        preferenceManager.isRefreshM3uOnStartupEnabled(),
                        ctx.getString(R.string.refresh_m3u_on_startup),
                        ctx.getString(R.string.refresh_m3u_on_startup_hint)));
                rows.add(new SettingsPanelAdapter.CheckRow(
                        SettingsPanelAdapter.CheckRow.Kind.USE_DISK_CACHE_FOR_LIVE_TS,
                        preferenceManager.isUseDiskCacheForLiveTsEnabled(),
                        ctx.getString(R.string.use_disk_cache_for_live_ts),
                        ctx.getString(R.string.use_disk_cache_for_live_ts_hint)));
                rows.add(new SettingsPanelAdapter.CheckRow(SettingsPanelAdapter.CheckRow.Kind.LOAD_SPEED,
                        preferenceManager.isShowLoadSpeedOverlay(),
                        ctx.getString(R.string.show_load_speed_overlay),
                        ctx.getString(R.string.show_load_speed_overlay_hint)));
                rows.add(new SettingsPanelAdapter.CheckRow(SettingsPanelAdapter.CheckRow.Kind.REVERSE_CHANNEL_KEYS,
                        preferenceManager.isReverseChannelKeysEnabled(),
                        ctx.getString(R.string.reverse_channel_keys),
                        ctx.getString(R.string.reverse_channel_keys_hint)));
                rows.add(new SettingsPanelAdapter.CheckRow(SettingsPanelAdapter.CheckRow.Kind.USE_AS_LAUNCHER,
                        LauncherHelper.isHomeEnabled(ctx),
                        ctx.getString(R.string.use_as_launcher),
                        ctx.getString(R.string.use_as_launcher_hint)));
                break;
            case CAT_MULTICAST:
                rows.add(new SettingsPanelAdapter.MulticastProxyRow(
                        preferenceManager.getUdpxyProxyBase()));
                break;
            case CAT_DECODER: {
                if (!isFfmpegSoftwareDecoderAvailable()) {
                    // ABI 不匹配或原生库被裁掉时，软解相关选项其实无效，先讲清楚
                    rows.add(new SettingsPanelAdapter.EmptyHintRow(
                            ctx.getString(R.string.decoder_mode_ffmpeg_missing)));
                }
                PlaybackDecoderMode current = preferenceManager.getPlaybackDecoderMode();
                for (PlaybackDecoderMode mode : PlaybackDecoderMode.values()) {
                    rows.add(new SettingsPanelAdapter.DecoderModeRow(
                            mode,
                            ctx.getString(decoderModeTitleRes(mode)),
                            ctx.getString(decoderModeDescriptionRes(mode)),
                            mode == current));
                }
                break;
            }
            case CAT_THEME: {
                AppTheme currentTheme = preferenceManager.getAppTheme();
                rows.add(new SettingsPanelAdapter.ThemeRow(AppTheme.STANDARD,
                        ctx.getString(R.string.theme_standard),
                        ctx.getString(R.string.theme_standard_desc),
                        currentTheme == AppTheme.STANDARD));
                rows.add(new SettingsPanelAdapter.ThemeRow(AppTheme.BROADCAST,
                        ctx.getString(R.string.theme_broadcast),
                        ctx.getString(R.string.theme_broadcast_desc),
                        currentTheme == AppTheme.BROADCAST));
                break;
            }
            case CAT_LANGUAGE: {
                AppLanguage currentLang = preferenceManager.getAppLanguage();
                rows.add(new SettingsPanelAdapter.LanguageRow(AppLanguage.SYSTEM,
                        ctx.getString(R.string.language_system),
                        ctx.getString(R.string.language_system_desc),
                        currentLang == AppLanguage.SYSTEM));
                rows.add(new SettingsPanelAdapter.LanguageRow(AppLanguage.CHINESE,
                        ctx.getString(R.string.language_chinese), null,
                        currentLang == AppLanguage.CHINESE));
                rows.add(new SettingsPanelAdapter.LanguageRow(AppLanguage.ENGLISH,
                        ctx.getString(R.string.language_english), null,
                        currentLang == AppLanguage.ENGLISH));
                break;
            }
            case CAT_HELP:
                if (host.shouldShowPlaybackMediaInfoHelp()) {
                    rows.add(new SettingsPanelAdapter.HelpSubRow(
                            SettingsPanelAdapter.HelpSubRow.Kind.MEDIA_INFO,
                            ctx.getString(R.string.settings_help_sub_media_info)));
                }
                rows.add(new SettingsPanelAdapter.HelpSubRow(
                        SettingsPanelAdapter.HelpSubRow.Kind.HELP_GUIDE,
                        ctx.getString(R.string.settings_help_sub_guide)));
                rows.add(new SettingsPanelAdapter.HelpSubRow(
                        SettingsPanelAdapter.HelpSubRow.Kind.ABOUT_APP,
                        ctx.getString(R.string.settings_help_sub_about)));
                break;
            default:
                break;
        }
        return rows;
    }

    private static String buildWebHint(Context ctx) {
        return ctx.getString(R.string.web_hint_format, buildWebUrl(ctx));
    }

    private static String buildWebUrl(Context ctx) {
        return WebServer.buildUrl(getDeviceIp(ctx));
    }

    /**
     * 二维码要编的地址；IP 还没解析出来时返回 {@code null}，由 ViewHolder 隐藏二维码。
     *
     * <p>不能照样编一个 {@code http://0.0.0.0:9979} 出来——扫出来是个手机连不上的地址，
     * 比干脆不显示更误导人。文字那行仍然照常显示，用户至少能看出是地址没拿到。
     */
    @Nullable
    private static String buildWebQrUrl(Context ctx) {
        String ip = getDeviceIp(ctx);
        return DeviceIpUtil.isResolved(ip) ? WebServer.buildUrl(ip) : null;
    }

    private static String getDeviceIp(Context context) {
        return DeviceIpUtil.resolve(context);
    }

    @Override
    public void onMainMenuItemClick(int categoryId) {
        // 用户明确按确认键进入子菜单，取消防抖中的待执行展开
        cancelPendingSubmenuOpen();
        if (openCategory == categoryId && submenuContainer.getVisibility() == View.VISIBLE) {
            focusSubmenuFirstItem();
            return;
        }
        openSubmenu(categoryId, true);
    }

    @Override
    public void onMainMenuItemFocused(int categoryId) {
        cancelPendingSubmenuOpen();
    }

    private void cancelPendingSubmenuOpen() {
        if (pendingSubmenuOpen != null) {
            focusHandler.removeCallbacks(pendingSubmenuOpen);
            pendingSubmenuOpen = null;
        }
    }

    private void showHelpDialog() {
        Context ctx = requireContext();
        float density = ctx.getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);
        int scrollMaxH = (int) (320 * density);

        ScrollView scrollView = new ScrollView(ctx);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, scrollMaxH));

        TextView body = new TextView(ctx);
        body.setText(R.string.settings_help_body);
        body.setTextColor(ThemeColors.get(ctx, R.attr.witvTextPrimary));
        body.setTextSize(15);
        body.setPadding(pad, pad, pad, pad);
        body.setLineSpacing(0, 1.35f);
        scrollView.addView(body);

        LinearLayout outer = new LinearLayout(ctx);
        outer.setOrientation(LinearLayout.VERTICAL);
        // 弹窗底色由主题的 dialog_bg 提供，这里不再叠一层
        outer.setBackgroundColor(Color.TRANSPARENT);
        outer.addView(scrollView);

        new AlertDialog.Builder(ctx)
                .setTitle(R.string.settings_help_sub_guide)
                .setView(outer)
                .setPositiveButton(android.R.string.ok, (d, w) -> d.dismiss())
                .show();
    }

    private void showAboutDialog() {
        Context ctx = requireContext();
        String ver = BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")";
        SimpleDateFormat df = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        String built = df.format(new Date(BuildConfig.BUILD_TIME_MILLIS));
        String body = getString(R.string.about_app_body_format, ver, built, ctx.getPackageName());
        new AlertDialog.Builder(ctx)
                .setTitle(R.string.about_app_title)
                .setMessage(body)
                .setPositiveButton(android.R.string.ok, (d, w) -> d.dismiss())
                .show();
    }

    @Override
    public void onActivateM3U(M3USource source) {
        executor.execute(() -> {
            try {
                if (db.channelDao().getBySource(source.id).isEmpty()) {
                    channelRepository.loadSource(source);
                }
                if (db.channelDao().getBySource(source.id).isEmpty()) {
                    throw new IllegalStateException("No channels");
                }
                db.runInTransaction(() -> {
                    if (db.m3uSourceDao().getById(source.id) == null) {
                        throw new IllegalStateException("Source no longer exists");
                    }
                    db.m3uSourceDao().deactivateAll();
                    db.m3uSourceDao().activate(source.id);
                });
                channelRepository.refreshEpgForSource(source.id);
            } catch (Exception e) {
                android.util.Log.w("WiTV", "Source activation failed", e);
                runOnUiThreadIfAdded(() -> {
                    Toast.makeText(requireContext(), getString(R.string.source_switch_failed, source.name),
                            Toast.LENGTH_LONG).show();
                    refreshDataFromDb();
                });
                return;
            }
            runOnUiThreadIfAdded(() -> {
                Toast.makeText(requireContext(), getString(R.string.source_switched_to, source.name), Toast.LENGTH_SHORT).show();
                host.onActiveM3USourceChanged(source.id);
                refreshDataFromDb();
            });
        });
    }

    @Override
    public void onSaveEpg(String url) {
        executor.execute(() -> {
            M3USource active = db.m3uSourceDao().getActive();
            if (active != null) {
                // 遥控器上手动填地址 = 填自定义地址并切到自定义；清空则退回直播源内的地址
                String custom = url != null ? url.trim() : "";
                active.customEpgUrl = custom.isEmpty() ? null : custom;
                active.useCustomEpg = !custom.isEmpty();
                active.applyEffectiveEpgUrl();
                db.m3uSourceDao().update(active);
                channelRepository.refreshEpgForSource(active.id);
                final String effective = active.epgUrl != null ? active.epgUrl : "";
                runOnUiThreadIfAdded(() -> {
                    cachedEpgUrl = effective;
                    Toast.makeText(requireContext(), R.string.epg_saved, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    @Override
    public void onReloadEpg(String url) {
        executor.execute(() -> {
            M3USource active = db.m3uSourceDao().getActive();
            if (active != null && active.epgUrl != null && !active.epgUrl.isEmpty()) {
                runOnUiThreadIfAdded(() ->
                        Toast.makeText(requireContext(), R.string.epg_refreshing, Toast.LENGTH_SHORT).show());
                // 用户主动触发：强制刷新，忽略节流。失败在 EpgRepository 内部打 WiTVEpg 日志，
                // 这里只负责把结果反馈给用户
                EpgRepository.RefreshResult result = epgRepository.refreshIfStale(active.epgUrl, true);
                if (result.success) {
                    runOnUiThreadIfAdded(() ->
                            Toast.makeText(requireContext(), R.string.epg_refresh_done, Toast.LENGTH_SHORT).show());
                } else {
                    String reason = result.errorMessage != null ? result.errorMessage : "";
                    runOnUiThreadIfAdded(() ->
                            Toast.makeText(requireContext(), getString(R.string.epg_refresh_failed, reason),
                                    Toast.LENGTH_LONG).show());
                }
            } else {
                runOnUiThreadIfAdded(() ->
                        Toast.makeText(requireContext(), R.string.epg_url_missing, Toast.LENGTH_SHORT).show());
            }
        });
    }

    @Override
    public void onStreamSwitch(int index) {
        host.onManualStreamSwitch(index);
        rebuildSubmenuIfOpen();
    }

    @Override
    public void onAutoPlay(boolean checked) {
        preferenceManager.setAutoPlayLast(checked);
        Toast.makeText(requireContext(),
                checked ? R.string.auto_play_last_on : R.string.auto_play_last_off,
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onLoadSpeed(boolean checked) {
        preferenceManager.setShowLoadSpeedOverlay(checked);
        Toast.makeText(requireContext(),
                checked ? R.string.load_speed_overlay_on : R.string.load_speed_overlay_off,
                Toast.LENGTH_SHORT).show();
        host.onPlaybackOverlayPreferenceChanged();
    }

    @Override
    public void onRefreshM3uOnStartup(boolean checked) {
        preferenceManager.setRefreshM3uOnStartup(checked);
        Toast.makeText(requireContext(),
                checked ? R.string.refresh_m3u_on_startup_on : R.string.refresh_m3u_on_startup_off,
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onUseDiskCacheForLiveTs(boolean checked) {
        preferenceManager.setUseDiskCacheForLiveTs(checked);
        Toast.makeText(requireContext(),
                checked ? R.string.disk_cache_on : R.string.disk_cache_off,
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onReverseChannelKeys(boolean checked) {
        preferenceManager.setReverseChannelKeys(checked);
        Toast.makeText(requireContext(),
                checked ? R.string.reverse_channel_keys_on : R.string.reverse_channel_keys_off,
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onUseAsLauncher(boolean checked) {
        LauncherHelper.setHomeEnabled(requireContext(), checked);
        if (checked) {
            Toast.makeText(requireContext(), R.string.use_as_launcher_enabled_toast,
                    Toast.LENGTH_LONG).show();
            LauncherHelper.requestChooseDefaultHome(requireActivity());
        } else {
            // HOME 组件被禁用后系统会自动回退到其他桌面或重新询问
            Toast.makeText(requireContext(), R.string.use_as_launcher_disabled_toast,
                    Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onSourceTimeoutSeconds(int seconds) {
        preferenceManager.setSourceSwitchTimeoutMs(seconds * 1000L);
        Toast.makeText(requireContext(),
                getString(R.string.source_timeout_saved, seconds),
                Toast.LENGTH_SHORT).show();
        host.onSourceSwitchTimeoutChanged();
        rebuildSubmenuIfOpen();
    }

    @Override
    public void onAppTheme(AppTheme theme) {
        if (theme == preferenceManager.getAppTheme()) {
            return;
        }
        preferenceManager.setAppTheme(theme);
        // 与切换语言相同：重建当前 Activity；栈里的播放页在 onResume 时自行检测并重建
        requireActivity().recreate();
    }

    @Override
    public void onAppLanguage(AppLanguage language) {
        if (language == preferenceManager.getAppLanguage()) {
            return;
        }
        preferenceManager.setAppLanguage(language);
        // 新语言在 attachBaseContext 中生效，重建当前 Activity；
        // 栈里其他 Activity（如设置页下面的播放页）在 onResume 时自行检测并重建
        requireActivity().recreate();
    }

    /** FFmpeg 原生库是否可加载；加载失败不应让设置页崩溃。 */
    private static boolean isFfmpegSoftwareDecoderAvailable() {
        try {
            return FfmpegLibrary.isAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    private static int decoderModeTitleRes(PlaybackDecoderMode mode) {
        switch (mode) {
            case SOFTWARE_AUDIO:
                return R.string.decoder_mode_software_audio;
            case PREFER_SOFTWARE:
                return R.string.decoder_mode_prefer_software;
            case HARDWARE_ONLY:
                return R.string.decoder_mode_hardware_only;
            case AUTO:
            default:
                return R.string.decoder_mode_auto;
        }
    }

    private static int decoderModeDescriptionRes(PlaybackDecoderMode mode) {
        switch (mode) {
            case SOFTWARE_AUDIO:
                return R.string.decoder_mode_software_audio_desc;
            case PREFER_SOFTWARE:
                return R.string.decoder_mode_prefer_software_desc;
            case HARDWARE_ONLY:
                return R.string.decoder_mode_hardware_only_desc;
            case AUTO:
            default:
                return R.string.decoder_mode_auto_desc;
        }
    }

    @Override
    public void onPlaybackDecoderMode(PlaybackDecoderMode mode) {
        if (mode == preferenceManager.getPlaybackDecoderMode()) {
            return;
        }
        preferenceManager.setPlaybackDecoderMode(mode);
        boolean rebuilt = host.onPlaybackDecoderModeChanged();
        Toast.makeText(requireContext(),
                rebuilt
                        ? getString(R.string.decoder_mode_saved,
                                getString(decoderModeTitleRes(mode)))
                        : getString(R.string.decoder_mode_saved_next_playback,
                                getString(decoderModeTitleRes(mode))),
                Toast.LENGTH_SHORT).show();
        rebuildSubmenuIfOpen();
    }

    @Override
    public void onSaveUdpxyProxy(String proxyBase) {
        preferenceManager.setUdpxyProxyBase(proxyBase);
        String saved = preferenceManager.getUdpxyProxyBase();
        Toast.makeText(requireContext(),
                saved.isEmpty()
                        ? getString(R.string.multicast_proxy_cleared)
                        : getString(R.string.multicast_proxy_saved),
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onHelpSubmenuClick(SettingsPanelAdapter.HelpSubRow.Kind kind) {
        switch (kind) {
            case MEDIA_INFO:
                host.showPlaybackMediaInfoDialog();
                break;
            case HELP_GUIDE:
                showHelpDialog();
                break;
            case ABOUT_APP:
                showAboutDialog();
                break;
        }
    }
}
