package com.whyun.witv.ui;

import com.whyun.witv.data.AppLanguage;
import android.content.Context;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.media.MediaCodecList;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkInfo;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.Button;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentActivity;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.whyun.witv.R;
import com.whyun.witv.WiTVApp;
import com.whyun.witv.data.AppTheme;
import com.whyun.witv.data.PreferenceManager;
import com.whyun.witv.data.db.AppDatabase;
import com.whyun.witv.server.DeviceIpUtil;
import com.whyun.witv.server.QrCodeUtil;
import com.whyun.witv.server.WebServer;
import com.whyun.witv.data.db.entity.Channel;
import com.whyun.witv.data.db.entity.ChannelSource;
import com.whyun.witv.data.db.entity.EpgProgram;
import com.whyun.witv.data.repository.ChannelRepository;
import com.whyun.witv.data.repository.EpgRepository;
import com.whyun.witv.player.PlayerManager;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PlayerActivity extends FragmentActivity implements PlayerManager.Callback,
        SettingsPanelHost, WiTVApp.SourceChangeListener {
    // 分组名随界面语言变化；切换语言会重建 Activity，因此在 onCreate 中按当前语言取值
    private String CHANNEL_GROUP_FAVORITES;
    private String CHANNEL_GROUP_ALL;
    private String CHANNEL_GROUP_UNCATEGORIZED;
    /** 由 recreate()（如切换语言）重建而非冷启动 */
    private boolean recreatedFromSavedState;
    /** 本实例创建时生效的界面语言 */
    private AppLanguage appliedLanguage;
    /** 本实例创建时生效的界面主题 */
    private AppTheme appliedTheme;

    public static final String EXTRA_CHANNEL_ID = "channel_id";
    public static final String EXTRA_SOURCE_ID = "source_id";

    private PlayerManager playerManager;
    private ChannelRepository channelRepository;
    private EpgRepository epgRepository;
    private PreferenceManager preferenceManager;

    private View epgOverlay;
    private View emptyState;
    private TextView channelNameView;
    private TextView sourceInfoView;
    private TextView webAddressView;
    private ImageView webAddressQrView;
    private ImageView channelLogoView;
    private ImageView favoriteIcon;
    private TextView currentProgramView;
    private TextView nextProgramView;
    private TextView mediaInfoVideoColumn;
    private TextView mediaInfoAudioColumn;
    private TextView switchingToast;
    private View bufferingIndicator;
    private View playbackFailedCard;
    private TextView playbackFailedDetail;
    private Button playbackRetryButton;
    private TextView loadSpeedOverlay;
    private View channelListPanel;
    private RecyclerView channelGroupListOverlay;
    private RecyclerView channelListOverlay;
    private ChannelGroupListAdapter channelGroupAdapter;
    @Nullable
    private ChannelListAdapter channelListAdapter;
    /** 频道菜单各行副标题用的「正在播出」节目名，每次打开菜单清空；"" 表示没有节目信息。仅主线程访问 */
    private final Map<Long, String> channelListProgramCache = new HashMap<>();
    private final Set<Long> channelListProgramPending = new HashSet<>();
    private TextView channelListEpgChannelName;
    private TextView channelListEpgContent;
    private TextView channelListEpgDate;
    private LinearLayout channelListEpgList;
    private ScrollView channelListEpgScroll;
    private int channelListEpgLoadSeq = 0;
    /** 主题决定的当前节目样式：true=整块高亮（见 witvEpgCurrentStyle） */
    @Nullable
    private Boolean epgCurrentIsBlock;
    private View settingsPanelOverlay;
    private PlayerView playerView;
    private Button refreshWebHintButton;

    private boolean isFavorite = false;

    private long currentChannelId;
    private long sourceId;
    /** onResume 之后、onPause 之前 */
    private boolean activityResumed;
    private Channel currentChannel;
    private List<Channel> allChannels;
    private List<String> visibleChannelGroups = new ArrayList<>();
    private List<Channel> visibleChannels = new ArrayList<>();
    private Set<Long> currentFavoriteIds = new HashSet<>();
    private int selectedChannelGroupIndex = 0;
    private int currentChannelIndex = 0;
    private final InteractionRequests requests = new InteractionRequests();
    private boolean changingSource;
    private boolean hasStartedOnce;
    private long channelMenuRequest;
    private long epgRequest;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    /** 频道菜单逐行查当前节目，单独一条线程，免得排在换台/右侧 EPG 预览前面 */
    private final ExecutorService channelListProgramExecutor = Executors.newSingleThreadExecutor();
    /** 启动时刷新 M3U 要走网络，可能卡很久，不能占着 {@link #executor} */
    private final ExecutorService startupRefreshExecutor = Executors.newSingleThreadExecutor();
    /**
     * 正在播的是启动刷新前缓存里的播放源。开「启动时刷新」通常就是因为地址会变，
     * 旧地址全部失败时要用刷新后的地址再播一次。以下三个仅主线程访问。
     */
    private boolean playingPreRefreshSources;
    private boolean startupRefreshSucceeded;
    private boolean allSourcesFailedShowing;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
    /** 节目单列顶部那行日期（今天 · 11月7日 星期六） */
    private final SimpleDateFormat dayFormat = new SimpleDateFormat("M月d日 EEEE", Locale.CHINA);

    private boolean overlayVisible = false;
    // 只收起底部信息条：换台/启动后 5 秒内用户可能已经打开了频道菜单，不能连菜单一起关掉
    private final Runnable hideOverlayRunnable = () -> hideEpgOverlay();
    private AlertDialog exitDialog;
    private Dialog appSwitcherDialog;

    /**
     * 当前存活的播放页。作为桌面时按 Home 键，系统会在桌面栈里另起一个任务新建实例，
     * singleTask 管不到原先从启动器打开的那个；不处理就会两个播放器同时拉流。
     */
    private static WeakReference<PlayerActivity> liveInstance;

    /** 网络未就绪时挂起首次加载，见 {@link #loadAndPlayWhenNetworkReady()} */
    private ConnectivityManager.NetworkCallback networkWaitCallback;

    /** 进程内已成功取到过解码器列表，之后不必再预热 */
    private static volatile boolean codecListReady;
    /** 预热超过这么久才提示「等待系统解码服务」，正常情况下几十毫秒就返回，不闪提示 */
    private static final long CODEC_WARMUP_HINT_DELAY_MS = 800L;
    /** 缓冲持续这么久才显示「缓冲中」，起播和正常的短暂缓冲不闪提示 */
    private static final long BUFFERING_HINT_DELAY_MS = 600L;
    private final Runnable showBufferingRunnable = () -> {
        ExoPlayer exo = playerManager != null ? playerManager.getPlayer() : null;
        if (exo == null || exo.getPlaybackState() != Player.STATE_BUFFERING) {
            return;
        }
        // 正在换源、播放失败或在空状态时，已有更具体的提示，不再叠一层
        if (switchingToast.getVisibility() == View.VISIBLE
                || allSourcesFailedShowing
                || (emptyState != null && emptyState.getVisibility() == View.VISIBLE)) {
            return;
        }
        bufferingIndicator.setVisibility(View.VISIBLE);
    };
    private final Runnable codecWarmupHintRunnable = () -> {
        switchingToast.setText(R.string.waiting_for_codec_service);
        switchingToast.setVisibility(View.VISIBLE);
    };

    private static final long CHANNEL_LIST_HIDE_IDLE_MS = 10_000L;
    private final Runnable hideChannelListIdleRunnable = () -> {
        if (isFocusInsideChannelListPanel()) {
            return;
        }
        if (channelListPanel != null) {
            channelListPanel.setVisibility(View.GONE);
        }
        restoreFocusAfterPanelClosed();
    };

    private final Runnable loadSpeedRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            updateLoadSpeedOverlayText();
            if (preferenceManager != null && preferenceManager.isShowLoadSpeedOverlay()) {
                handler.postDelayed(this, 500);
            }
        }
    };

    private final Player.Listener mediaInfoListener = new Player.Listener() {
        @Override
        public void onTracksChanged(Tracks tracks) {
            postUpdateMediaInfo();
        }

        @Override
        public void onVideoSizeChanged(VideoSize videoSize) {
            postUpdateMediaInfo();
        }

        @Override
        public void onPlaybackStateChanged(int playbackState) {
            postUpdateLoadSpeedOverlay();
            updateBufferingIndicator(playbackState);
        }
    };

    // Number input for direct channel switching
    private final ChannelNumberInput numberInput = new ChannelNumberInput();
    private String numberInputHint = "";
    private final Runnable numberInputRunnable = () -> {
        int index = numberInput.consume(allChannels == null ? 0 : allChannels.size());
        if (index >= 0 && !changingSource && !isSettingsPanelVisible() && !isChannelListPanelVisible()) {
            currentChannelIndex = index;
            playChannel(allChannels.get(index));
        } else if (switchingToast.getText().toString().equals(numberInputHint)) {
            switchingToast.setVisibility(View.GONE);
        }
        numberInputHint = "";
    };

    private void cancelNumberInput() {
        handler.removeCallbacks(numberInputRunnable);
        numberInput.clear();
        if (!numberInputHint.isEmpty() && switchingToast.getText().toString().equals(numberInputHint)) {
            switchingToast.setVisibility(View.GONE);
        }
        numberInputHint = "";
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLanguage.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // 主题必须在 super.onCreate 之前设置，否则已创建的窗口和视图不会用新主题
        PreferenceManager startupPrefs = new PreferenceManager(this);
        appliedTheme = startupPrefs.getAppTheme();
        setTheme(appliedTheme.getStyleRes());
        super.onCreate(savedInstanceState);
        PlayerActivity previous = liveInstance != null ? liveInstance.get() : null;
        liveInstance = new WeakReference<>(this);
        if (previous != null && previous != this && !previous.isFinishing()) {
            previous.finishAndRemoveTask();
        }
        recreatedFromSavedState = savedInstanceState != null;
        appliedLanguage = startupPrefs.getAppLanguage();
        CHANNEL_GROUP_FAVORITES = getString(R.string.favorites);
        CHANNEL_GROUP_ALL = getString(R.string.channel_group_all);
        CHANNEL_GROUP_UNCATEGORIZED = getString(R.string.channel_group_uncategorized);
        MediaInfoFormatter.setChinese(AppLanguage.isChinese(this));
        setContentView(R.layout.activity_player);

        currentChannelId = getIntent().getLongExtra(EXTRA_CHANNEL_ID, -1);
        sourceId = getIntent().getLongExtra(EXTRA_SOURCE_ID, -1);
        if (savedInstanceState != null) {
            // 重建时继续播放正在看的频道，而不是启动 Intent 里的频道
            currentChannelId = savedInstanceState.getLong(EXTRA_CHANNEL_ID, currentChannelId);
            sourceId = savedInstanceState.getLong(EXTRA_SOURCE_ID, sourceId);
        }

        initViews();
        initPlayer();
        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.settings_panel_content, new SettingsCollapsibleFragment(), "settings_drawer")
                    .commitNow();
        }
        applyLoadSpeedOverlayPreference();
        warmUpCodecListThen(this::loadAndPlayWhenNetworkReady);
    }

    /**
     * 起播前先在后台线程取一次系统解码器列表。
     *
     * <p>部分盒子（p230 实测）开机时 mediacodec 进程会崩溃，要等 init 约 30 秒后重新拉起；
     * 期间任何解码器查询都会阻塞。若直接起播，阻塞的是 ExoPlayer 的播放线程，
     * 数据照收、画面不出，15 秒后被换源超时判为「所有播放源均不可用」，停在失败页。
     * 先在这里等到解码服务可用，换源计时才从真正能播的时候开始。
     * MediaCodecList 在进程内只初始化一次，之后 ExoPlayer 的查询直接命中缓存。
     */
    private void warmUpCodecListThen(Runnable next) {
        if (codecListReady) {
            next.run();
            return;
        }
        handler.postDelayed(codecWarmupHintRunnable, CODEC_WARMUP_HINT_DELAY_MS);
        new Thread(() -> {
            try {
                new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();
                codecListReady = true;
            } catch (RuntimeException e) {
                // 取不到也照常起播，交给播放器自己的出错与换源逻辑
                android.util.Log.w("PlayerActivity", "Codec list warm-up failed", e);
            }
            handler.post(() -> {
                handler.removeCallbacks(codecWarmupHintRunnable);
                if (isFinishing()) {
                    return;
                }
                switchingToast.setVisibility(View.GONE);
                next.run();
            });
        }, "codec-warmup").start();
    }

    /**
     * 作为桌面开机自启时，播放页往往比网卡拿到 IP 还早一两秒：M3U 刷新失败、
     * 首个源超时后整页停在「所有播放源均不可用」。网络未连上就先提示等待，连上后再加载。
     */
    private void loadAndPlayWhenNetworkReady() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        NetworkInfo active = cm != null ? cm.getActiveNetworkInfo() : null;
        if (cm == null || (active != null && active.isConnected())) {
            loadAndPlay();
            return;
        }
        switchingToast.setText(R.string.waiting_for_network);
        switchingToast.setVisibility(View.VISIBLE);
        networkWaitCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                handler.post(() -> {
                    if (networkWaitCallback == null || isFinishing()) {
                        return;
                    }
                    unregisterNetworkWait();
                    reloadInitialChannel();
                });
            }
        };
        cm.registerNetworkCallback(new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build(), networkWaitCallback);
    }

    private void unregisterNetworkWait() {
        if (networkWaitCallback == null) {
            return;
        }
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm != null) {
            try {
                cm.unregisterNetworkCallback(networkWaitCallback);
            } catch (IllegalArgumentException ignored) {
                // 已注销
            }
        }
        networkWaitCallback = null;
    }

    private void initViews() {
        epgOverlay = findViewById(R.id.epg_overlay);
        emptyState = findViewById(R.id.empty_state);
        channelNameView = findViewById(R.id.channel_name);
        sourceInfoView = findViewById(R.id.source_info);
        webAddressView = findViewById(R.id.tv_web_address);
        webAddressQrView = findViewById(R.id.iv_web_address_qr);
        channelLogoView = findViewById(R.id.channel_logo);
        favoriteIcon = findViewById(R.id.favorite_icon);
        currentProgramView = findViewById(R.id.current_program);
        nextProgramView = findViewById(R.id.next_program);
        mediaInfoVideoColumn = findViewById(R.id.media_info_video_column);
        mediaInfoAudioColumn = findViewById(R.id.media_info_audio_column);
        switchingToast = findViewById(R.id.switching_toast);
        loadSpeedOverlay = findViewById(R.id.load_speed_overlay);
        channelListPanel = findViewById(R.id.channel_list_panel);
        channelGroupListOverlay = findViewById(R.id.channel_group_list_overlay);
        channelListOverlay = findViewById(R.id.channel_list_overlay);
        channelListEpgChannelName = findViewById(R.id.channel_list_epg_channel_name);
        channelListEpgContent = findViewById(R.id.channel_list_epg_content);
        channelListEpgDate = findViewById(R.id.channel_list_epg_date);
        channelListEpgList = findViewById(R.id.channel_list_epg_list);
        // ScrollView 构造时会强制 setFocusable(true)，XML 里关不掉；不关的话频道列表按右键
        // 焦点会落到这里，之后返回键直接关掉整个菜单，而不是先回到频道列表
        channelListEpgScroll = findViewById(R.id.channel_list_epg_scroll);
        channelListEpgScroll.setFocusable(false);
        channelListEpgScroll.setFocusableInTouchMode(false);
        refreshWebHintButton = findViewById(R.id.btn_refresh_web_hint);
        bufferingIndicator = findViewById(R.id.buffering_indicator);
        playbackFailedCard = findViewById(R.id.playback_failed_card);
        playbackFailedDetail = findViewById(R.id.playback_failed_detail);
        playbackRetryButton = findViewById(R.id.btn_playback_retry);
        playbackRetryButton.setOnClickListener(v -> {
            if (currentChannel != null) {
                playChannel(currentChannel);
            }
        });
        findViewById(R.id.btn_playback_next_channel).setOnClickListener(v -> switchChannel(1));
        findViewById(R.id.btn_playback_channel_list).setOnClickListener(v -> {
            // 只是暂时让出画面中央；菜单关掉而没换台时，失败卡片会回来
            playbackFailedCard.setVisibility(View.GONE);
            showChannelList();
        });
        channelGroupListOverlay.setLayoutManager(new LinearLayoutManager(this));
        channelListOverlay.setLayoutManager(new LinearLayoutManager(this));
        refreshWebHintButton.setOnClickListener(v -> reloadInitialChannel());
        updateWebAddress();

        settingsPanelOverlay = findViewById(R.id.settings_panel_overlay);
        findViewById(R.id.settings_scrim).setOnClickListener(v -> hideSettingsPanel());
    }

    private void initPlayer() {
        playerView = findViewById(R.id.player_view);
        playerView.setUseController(false);
        playerView.setOnTouchListener((v, event) -> {
            int action = event.getActionMasked();
            // PlayerView does not claim touches when its controller is disabled, so claim the sequence here.
            if (action == MotionEvent.ACTION_DOWN) {
                return true;
            }
            if (action != MotionEvent.ACTION_UP) {
                return false;
            }
            if (emptyState != null && emptyState.getVisibility() == View.VISIBLE) {
                return false;
            }
            if (isSettingsPanelVisible() || isChannelListPanelVisible()) {
                return false;
            }
            float touchX = event.getX();
            if (touchX < v.getWidth() / 2f) {
                showChannelList();
            } else {
                showSettingsPanel();
            }
            v.performClick();
            return true;
        });

        playerManager = new PlayerManager(this);
        playerManager.initialize(playerView);
        playerManager.setCallback(this);
        watchVideoSurfaceForBackground();

        channelRepository = new ChannelRepository(this);
        epgRepository = new EpgRepository(this);
        preferenceManager = new PreferenceManager(this);

        ExoPlayer exo = playerManager.getPlayer();
        if (exo != null) {
            exo.addListener(mediaInfoListener);
        }
        WiTVApp.getInstance().setActivePlayerManager(playerManager);
    }

    private void postUpdateLoadSpeedOverlay() {
        runOnUiThread(this::updateLoadSpeedOverlayText);
    }

    /** 根据设置显示/隐藏右上角加载速度，并刷新文案 */
    private void applyLoadSpeedOverlayPreference() {
        if (loadSpeedOverlay == null || preferenceManager == null) {
            return;
        }
        boolean show = preferenceManager.isShowLoadSpeedOverlay();
        loadSpeedOverlay.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) {
            updateLoadSpeedOverlayText();
        }
    }

    private void updateLoadSpeedOverlayText() {
        if (loadSpeedOverlay == null || preferenceManager == null
                || !preferenceManager.isShowLoadSpeedOverlay()) {
            return;
        }
        ExoPlayer exo = playerManager != null ? playerManager.getPlayer() : null;
        if (exo == null) {
            loadSpeedOverlay.setText("—");
            return;
        }
        int state = exo.getPlaybackState();
        if (state == Player.STATE_IDLE || state == Player.STATE_ENDED) {
            loadSpeedOverlay.setText(getString(R.string.load_speed_overlay_idle));
            return;
        }
        long bps = WiTVApp.getInstance().getPlaybackBitrateEstimate();
        if (bps <= 0) {
            loadSpeedOverlay.setText(getString(R.string.load_speed_overlay_collecting));
            return;
        }
        loadSpeedOverlay.setText(formatBitsPerSecond(bps));
    }

    private static String formatBitsPerSecond(long bps) {
        if (bps <= 0) {
            return "—";
        }
        if (bps >= 1_000_000) {
            return String.format(Locale.US, "%.2f Mbps", bps / 1_000_000.0);
        }
        if (bps >= 1_000) {
            return String.format(Locale.US, "%d kbps", bps / 1000);
        }
        return bps + " bps";
    }

    private void startLoadSpeedRefreshIfNeeded() {
        handler.removeCallbacks(loadSpeedRefreshRunnable);
        if (preferenceManager != null && preferenceManager.isShowLoadSpeedOverlay()) {
            handler.post(loadSpeedRefreshRunnable);
        }
    }

    private void postUpdateMediaInfo() {
        runOnUiThread(this::updateMediaInfoText);
    }

    private void updateMediaInfoText() {
        if (mediaInfoVideoColumn == null || mediaInfoAudioColumn == null) {
            return;
        }
        ExoPlayer exo = playerManager.getPlayer();
        String waiting = getString(R.string.media_info_waiting);
        MediaInfoFormatter.MediaInfoColumns cols = MediaInfoFormatter.buildTwoColumns(exo,
                getString(R.string.media_info_resolution),
                getString(R.string.media_info_video_codec),
                getString(R.string.media_info_audio_codec),
                getString(R.string.media_info_sample_rate),
                getString(R.string.media_info_channels),
                waiting);
        if (cols.videoColumn.isEmpty() && cols.audioColumn.isEmpty()) {
            mediaInfoVideoColumn.setText("");
            mediaInfoAudioColumn.setText("");
            return;
        }
        mediaInfoVideoColumn.setText(cols.videoColumn);
        mediaInfoAudioColumn.setText(cols.audioColumn);
    }

    /**
     * 先用本地缓存的频道列表起播，「启动时刷新 M3U」放到后台线程做。
     *
     * <p>以前是刷新完才起播，而且刷新占着 {@link #executor}：源站慢或卡住时（实测超时要等近 50 秒），
     * 这段时间画面不出、频道菜单也打不开。缓存为空（首次使用）时才等刷新结果再播。
     */
    private void loadAndPlay() {
        final boolean refresh = !recreatedFromSavedState
                && preferenceManager.isRefreshM3uOnStartupEnabled();
        final long generation = requests.newPlaylist();
        final long requestedChannelId = currentChannelId;
        final long lastChannelId = preferenceManager.getLastChannelId();
        changingSource = true;
        executor.execute(() -> {
            AppDatabase db = AppDatabase.getInstance(this);
            com.whyun.witv.data.db.entity.M3USource active = db.m3uSourceDao().getActive();
            long playlistId = active != null ? active.id : -1L;
            List<Channel> channels = playlistId > 0 ? db.channelDao().getBySource(playlistId) : new ArrayList<>();
            Channel initial = findChannelById(channels, requestedChannelId);
            if (initial == null) initial = findChannelById(channels, lastChannelId);
            if (initial == null && !channels.isEmpty()) initial = channels.get(0);
            final Channel selected = initial;
            runOnUiThread(() -> {
                if (!isPlaylistCurrent(generation)) return;
                if (selected != null || !refresh) {
                    applyPlaylist(playlistId, channels, selected, refresh && selected != null);
                } else {
                    switchingToast.setText(R.string.refreshing_channel_list);
                    switchingToast.setVisibility(View.VISIBLE);
                }
            });
            if (!refresh || startupRefreshExecutor.isShutdown()) return;
            startupRefreshExecutor.execute(() -> {
                boolean refreshed = tryRefreshActiveM3uSource(db, playlistId);
                List<Channel> latest = playlistId > 0 ? db.channelDao().getBySource(playlistId) : new ArrayList<>();
                runOnUiThread(() -> {
                    if (!isPlaylistCurrent(generation)) return;
                    if (selected == null) {
                        applyPlaylist(playlistId, latest, latest.isEmpty() ? null : latest.get(0), false);
                    } else if (refreshed && !latest.isEmpty()) {
                        refreshPlaylist(latest);
                    }
                });
            });
        });
    }

    private static Channel findChannelById(List<Channel> channels, long id) {
        for (Channel channel : channels) if (channel.id == id) return channel;
        return null;
    }

    private boolean isPlaylistCurrent(long generation) {
        return !isFinishing() && !isDestroyed() && requests.isPlaylistCurrent(generation);
    }

    private void refreshPlaylist(List<Channel> refreshed) {
        allChannels = refreshed;
        startupRefreshSucceeded = true;
        for (int i = 0; i < refreshed.size(); i++) {
            if (refreshed.get(i).id == currentChannelId) {
                currentChannelIndex = i;
                currentChannel = refreshed.get(i);
                if (playingPreRefreshSources && allSourcesFailedShowing) playChannel(currentChannel);
                return;
            }
        }
        currentChannelIndex = Math.min(currentChannelIndex, refreshed.size() - 1);
    }

    private void applyPlaylist(long playlistId, List<Channel> channels, Channel selected, boolean preRefresh) {
        changingSource = false;
        sourceId = playlistId;
        allChannels = channels;
        startupRefreshSucceeded = false;
        if (selected != null) {
            currentChannelIndex = Math.max(0, channels.indexOf(selected));
            showEmptyState(false);
            playChannel(selected);
            playingPreRefreshSources = preRefresh;
        } else {
            currentChannel = null;
            currentChannelId = -1;
            currentChannelIndex = 0;
            preferenceManager.saveLastChannel(-1L, playlistId);
            playerManager.clearChannel();
            hideOverlay();
            showEmptyState(true);
            switchingToast.setVisibility(View.GONE);
        }
    }

    /** @return 是否刷新成功 */
    private boolean tryRefreshActiveM3uSource(AppDatabase db, long playlistId) {
        com.whyun.witv.data.db.entity.M3USource activeSource = db.m3uSourceDao().getActive();
        if (activeSource == null || activeSource.id != playlistId || activeSource.url == null || activeSource.url.isEmpty()) {
            return false;
        }
        try {
            channelRepository.loadSource(activeSource);
            return true;
        } catch (Exception e) {
            // Keep existing channel cache if startup refresh fails; EPG can
            // still be refreshed independently (including after a DB upgrade).
            channelRepository.refreshEpgForSource(activeSource.id);
            android.util.Log.w("PlayerActivity", "Failed to refresh active M3U on startup", e);
            return false;
        }
    }

    private void reloadInitialChannel() {
        updateWebAddress();
        switchingToast.setVisibility(View.GONE);
        loadAndPlay();
    }

    private void reloadForActiveSourceChange(long newSourceId) {
        final long generation = requests.newPlaylist();
        final Channel previousChannel = currentChannel;
        changingSource = true;
        cancelNumberInput();
        channelMenuRequest++;
        channelListEpgLoadSeq++;
        cancelChannelListIdleHide();
        channelListPanel.setVisibility(View.GONE);
        hideEpgOverlay();
        currentChannel = null;
        currentChannelId = -1;
        allChannels = new ArrayList<>();
        playerManager.clearChannel();
        dismissAllSourcesFailedToast();
        bufferingIndicator.setVisibility(View.GONE);
        switchingToast.setText(R.string.refreshing_channel_list);
        switchingToast.setVisibility(View.VISIBLE);
        executor.execute(() -> {
            AppDatabase db = AppDatabase.getInstance(this);
            com.whyun.witv.data.db.entity.M3USource active = db.m3uSourceDao().getActive();
            // A slow earlier LAN request may notify after a newer activation; trust the DB.
            final long activeId = active != null ? active.id : -1L;
            List<Channel> channels = activeId > 0 ? db.channelDao().getBySource(activeId) : new ArrayList<>();
            Channel match = findBestChannelForSource(previousChannel, channels);
            final Channel selected = match != null ? match : channels.isEmpty() ? null : channels.get(0);
            runOnUiThread(() -> {
                if (!isPlaylistCurrent(generation)) return;
                applyPlaylist(activeId, channels, selected, false);
                if (!isSettingsPanelVisible() && selected != null) restoreFocusAfterPanelClosed();
            });
        });
    }

    private Channel findBestChannelForSource(Channel previousChannel, List<Channel> channels) {
        if (previousChannel == null || channels == null || channels.isEmpty()) {
            return null;
        }
        for (Channel candidate : channels) {
            if (sameChannelIdentity(previousChannel, candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean sameChannelIdentity(Channel first, Channel second) {
        if (first == null || second == null) {
            return false;
        }
        if (isSameText(first.tvgId, second.tvgId)) {
            return true;
        }
        if (isSameText(first.displayName, second.displayName)) {
            return true;
        }
        return isSameText(first.tvgName, second.tvgName);
    }

    private boolean isSameText(String first, String second) {
        return first != null && !first.trim().isEmpty()
                && second != null && first.trim().equalsIgnoreCase(second.trim());
    }

    private void showEmptyState(boolean show) {
        if (emptyState == null) {
            return;
        }
        emptyState.setVisibility(show ? View.VISIBLE : View.GONE);
        if (playerView != null) {
            playerView.setVisibility(show ? View.GONE : View.VISIBLE);
        }
        if (show) {
            // 没有频道可播时，上一个频道的失败卡片已无意义
            dismissAllSourcesFailedToast();
            updateWebAddress();
            if (refreshWebHintButton != null && !isSettingsPanelVisible()) {
                refreshWebHintButton.post(() -> {
                    if (!isSettingsPanelVisible() && emptyState.getVisibility() == View.VISIBLE) {
                        refreshWebHintButton.requestFocus();
                    }
                });
            }
        }
    }

    private void updateWebAddress() {
        if (webAddressView == null) {
            return;
        }
        String ip = getDeviceIp();
        String url = WebServer.buildUrl(ip);
        webAddressView.setText(url);
        // IP 没解析出来时地址文字照常显示（用户据此知道要查网络），但不给二维码：
        // 把 0.0.0.0 编成码，扫出来是个连不上的地址，比不给码更误导人
        updateWebAddressQr(DeviceIpUtil.isResolved(ip) ? url : null);
    }

    /** 电视上用遥控器输 URL 很痛苦，给手机留个扫码入口。 */
    private void updateWebAddressQr(@Nullable String url) {
        if (webAddressQrView == null) {
            return;
        }
        // 按实际显示尺寸生成，缩放会让模块边缘发虚、影响扫码成功率
        int sizePx = webAddressQrView.getWidth() - webAddressQrView.getPaddingLeft()
                - webAddressQrView.getPaddingRight();
        if (sizePx <= 0) {
            sizePx = getResources().getDimensionPixelSize(R.dimen.web_address_qr_size);
        }
        Bitmap qr = QrCodeUtil.encode(url, sizePx);
        if (qr == null) {
            webAddressQrView.setVisibility(View.GONE);
            return;
        }
        webAddressQrView.setImageBitmap(qr);
        webAddressQrView.setVisibility(View.VISIBLE);
    }

    private String getDeviceIp() {
        return DeviceIpUtil.resolve(this);
    }

    private void playChannel(Channel channel) {
        if (channel == null || changingSource || channel.sourceId != sourceId) return;
        cancelNumberInput();
        final long request = requests.newTune();
        epgRequest++;
        playingPreRefreshSources = false;
        currentChannel = channel;
        currentChannelId = channel.id;
        isFavorite = false;
        preferenceManager.saveLastChannel(channel.id, channel.sourceId);
        // Stop the previous channel immediately, so the UI and sound cannot describe different tunes.
        playerManager.clearChannel();
        hideEpgOverlay();
        dismissAllSourcesFailedToast();
        executor.execute(() -> {
            List<ChannelSource> sources = channelRepository.getChannelSources(channel.id);
            boolean favorite = channelRepository.isFavorite(channel.id);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || !requests.isTuneCurrent(request)) return;
                isFavorite = favorite;
                showEmptyState(false);
                updateChannelInfo();
                playerManager.playChannel(sources);
                showOverlayTemporarily();
            });
        });
    }

    /** 用户切换频道或重新发起播放时关闭「所有源失败」等常驻提示；成功开播时仍由 onPlaybackStarted 处理。 */
    private void dismissAllSourcesFailedToast() {
        boolean cardHadFocus = playbackFailedCard.getVisibility() == View.VISIBLE
                && playbackFailedCard.hasFocus();
        allSourcesFailedShowing = false;
        switchingToast.setVisibility(View.GONE);
        playbackFailedCard.setVisibility(View.GONE);
        if (cardHadFocus && playerView != null) {
            playerView.requestFocus();
        }
    }

    private void showPlaybackFailedCard() {
        int total = playerManager != null ? playerManager.getSourceCount() : 0;
        playbackFailedDetail.setText(total > 1
                ? getString(R.string.playback_failed_detail_multi, total)
                : getString(R.string.playback_failed_detail_single));
        switchingToast.setVisibility(View.GONE);
        handler.removeCallbacks(showBufferingRunnable);
        bufferingIndicator.setVisibility(View.GONE);
        if (emptyState != null && emptyState.getVisibility() == View.VISIBLE) {
            return;
        }
        if (isChannelListPanelVisible() || isSettingsPanelVisible()) {
            // 用户正在菜单里操作，先不抢焦点；菜单关闭时由 restoreFocusAfterPanelClosed 补上
            return;
        }
        playbackFailedCard.setVisibility(View.VISIBLE);
        playbackRetryButton.post(playbackRetryButton::requestFocus);
    }

    /** 频道菜单收起后把焦点还回去：频道还在失败状态就回到失败卡片，否则回到播放画面。 */
    private void restoreFocusAfterPanelClosed() {
        if (emptyState != null && emptyState.getVisibility() == View.VISIBLE) {
            refreshWebHintButton.requestFocus();
        } else if (allSourcesFailedShowing) {
            showPlaybackFailedCard();
        } else if (playerView != null) {
            playerView.requestFocus();
        }
    }

    private void updateBufferingIndicator(int playbackState) {
        handler.removeCallbacks(showBufferingRunnable);
        if (playbackState == Player.STATE_BUFFERING) {
            handler.postDelayed(showBufferingRunnable, BUFFERING_HINT_DELAY_MS);
        } else {
            bufferingIndicator.setVisibility(View.GONE);
        }
    }

    private void updateChannelInfo() {
        if (currentChannel == null) return;

        channelNameView.setText(currentChannel.displayName);
        updateFavoriteIcon();

        if (currentChannel.logoUrl != null && !currentChannel.logoUrl.isEmpty()) {
            Glide.with(this)
                    .asBitmap()
                    .load(currentChannel.logoUrl)
                    .placeholder(R.drawable.app_banner)
                    .into(channelLogoView);
        } else {
            // 与频道菜单一致：没有台标时显示默认图，不能沿用上一个频道的台标
            Glide.with(this).clear(channelLogoView);
            channelLogoView.setImageResource(R.drawable.app_banner);
        }

    }

    private void updateFavoriteIcon() {
        if (favoriteIcon != null) {
            favoriteIcon.setImageResource(isFavorite ? R.drawable.ic_favorite_filled : R.drawable.ic_favorite_border);
            favoriteIcon.setVisibility(View.VISIBLE);
        }
    }

    private void toggleFavorite() {
        if (currentChannel == null) return;
        final long channelId = currentChannelId;
        executor.execute(() -> {
            channelRepository.toggleFavorite(channelId);
            boolean favorite = channelRepository.isFavorite(channelId);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || currentChannelId != channelId) return;
                isFavorite = favorite;
                updateFavoriteIcon();
                String msg = favorite ? getString(R.string.added_to_favorites) : getString(R.string.removed_from_favorites);
                showTransientStatus(msg, 2000);
            });
        });
    }

    /** 频道列表内长按确认：切换任意行的收藏，并刷新列表心形与当前播放页心形 */
    private void toggleFavoriteForChannel(Channel channel) {
        if (channel == null) {
            return;
        }
        final long playlist = requests.playlist();
        executor.execute(() -> {
            channelRepository.toggleFavorite(channel.id);
            boolean nowFav = channelRepository.isFavorite(channel.id);
            Set<Long> favIds = new HashSet<>(channelRepository.getAllFavoriteChannelIds());
            runOnUiThread(() -> {
                if (!isPlaylistCurrent(playlist)) return;
                if (channel.id == currentChannelId) {
                    isFavorite = nowFav;
                    updateFavoriteIcon();
                }
                if (!isChannelListPanelVisible()) return;
                currentFavoriteIds = favIds;
                String selectedGroup = selectedChannelGroupIndex >= 0
                        && selectedChannelGroupIndex < visibleChannelGroups.size()
                        ? visibleChannelGroups.get(selectedChannelGroupIndex)
                        : null;
                visibleChannelGroups = buildVisibleChannelGroups(allChannels);
                if (visibleChannelGroups.isEmpty()) {
                    visibleChannels = new ArrayList<>();
                } else {
                    selectedChannelGroupIndex = selectedGroup != null
                            ? visibleChannelGroups.indexOf(selectedGroup)
                            : -1;
                    if (selectedChannelGroupIndex < 0) {
                        selectedChannelGroupIndex = findCurrentChannelGroupIndex();
                    }
                    visibleChannels = getChannelsForGroup(visibleChannelGroups.get(selectedChannelGroupIndex));
                    bindChannelGroupList();
                    bindChannelListForSelectedGroup(false);
                    channelGroupListOverlay.scrollToPosition(selectedChannelGroupIndex);
                }
                showTransientStatus(nowFav
                        ? getString(R.string.added_to_favorites)
                        : getString(R.string.removed_from_favorites), 2000);
                scheduleChannelListIdleHide();
            });
        });
    }

    private void loadEpgInfo() {
        final long seq = ++epgRequest;
        if (currentChannel == null) {
            currentProgramView.setText(getString(R.string.no_epg));
            nextProgramView.setVisibility(View.GONE);
            return;
        }

        boolean hasTvgId = currentChannel.tvgId != null && !currentChannel.tvgId.isEmpty();
        boolean hasTvgName = currentChannel.tvgName != null && !currentChannel.tvgName.isEmpty();
        if (!hasTvgId && !hasTvgName) {
            currentProgramView.setText(getString(R.string.no_epg));
            nextProgramView.setVisibility(View.GONE);
            return;
        }

        final Channel requestedChannel = currentChannel;
        currentProgramView.setText(getString(R.string.no_epg));
        nextProgramView.setVisibility(View.GONE);
        executor.execute(() -> {
            List<EpgProgram> programs = epgRepository.getCurrentAndNext(
                    requestedChannel.sourceId, requestedChannel.tvgId, requestedChannel.tvgName);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || seq != epgRequest
                        || currentChannel == null || currentChannel.id != requestedChannel.id) {
                    return;
                }
                if (programs != null && !programs.isEmpty()) {
                    EpgProgram first = programs.get(0);
                    long now = System.currentTimeMillis();
                    boolean currentPlaying = first.startTime <= now && now < first.endTime;
                    if (currentPlaying) {
                        String currentText = String.format("%s  %s - %s",
                                first.title,
                                timeFormat.format(new Date(first.startTime)),
                                timeFormat.format(new Date(first.endTime)));
                        currentProgramView.setText(getString(R.string.current_program) + "：" + currentText);
                    }
                    int nextIndex = currentPlaying ? 1 : 0;
                    if (programs.size() > nextIndex && programs.get(nextIndex).startTime > now) {
                        EpgProgram next = programs.get(nextIndex);
                        String nextText = String.format("%s  %s",
                                next.title,
                                timeFormat.format(new Date(next.startTime)));
                        nextProgramView.setText(getString(R.string.next_program) + "：" + nextText);
                        nextProgramView.setVisibility(View.VISIBLE);
                    } else {
                        nextProgramView.setVisibility(View.GONE);
                    }
                } else {
                    currentProgramView.setText(getString(R.string.no_epg));
                    nextProgramView.setVisibility(View.GONE);
                }
            });
        });
    }

    private void showOverlayTemporarily() {
        loadEpgInfo();
        epgOverlay.setVisibility(View.VISIBLE);
        overlayVisible = true;
        updateMediaInfoText();
        handler.removeCallbacks(hideOverlayRunnable);
        handler.postDelayed(hideOverlayRunnable, 5000);
    }

    private void hideEpgOverlay() {
        epgOverlay.setVisibility(View.GONE);
        overlayVisible = false;
    }

    private void hideOverlay() {
        channelMenuRequest++;
        channelListEpgLoadSeq++;
        cancelChannelListIdleHide();
        epgOverlay.setVisibility(View.GONE);
        if (channelListPanel != null) {
            channelListPanel.setVisibility(View.GONE);
        }
        overlayVisible = false;
        if (!isSettingsPanelVisible()) {
            restoreFocusAfterPanelClosed();
        }
    }

    private boolean isChannelListPanelVisible() {
        return channelListPanel != null && channelListPanel.getVisibility() == View.VISIBLE;
    }

    private void updateChannelListEpgPanel(Channel ch) {
        if (ch == null || channelListEpgChannelName == null || channelListEpgContent == null) {
            return;
        }
        final int seq = ++channelListEpgLoadSeq;
        channelListEpgChannelName.setText(ch.displayName);
        if (channelListEpgList != null) {
            channelListEpgList.removeAllViews();
        }
        if (channelListEpgDate != null) {
            channelListEpgDate.setText(getString(R.string.epg_today, dayFormat.format(new Date())));
            channelListEpgDate.setVisibility(View.VISIBLE);
        }
        if (!hasEpgKey(ch)) {
            channelListEpgContent.setText(getString(R.string.no_epg));
            channelListEpgContent.setVisibility(View.VISIBLE);
            return;
        }
        // 本地查询很快：加载期间先留白，不要先给一条「加载中」，否则切台时会与
        // 「暂无节目信息」来回跳一次（看起来就是在闪）。
        channelListEpgContent.setText("");
        channelListEpgContent.setVisibility(View.GONE);
        executor.execute(() -> {
            long[] range = todayRange();
            List<EpgProgram> programs =
                    epgRepository.getDayPrograms(ch.sourceId, ch.tvgId, ch.tvgName, range[0], range[1]);
            runOnUiThread(() -> {
                if (isFinishing() || channelListEpgList == null || seq != channelListEpgLoadSeq) {
                    return;
                }
                if (programs == null || programs.isEmpty()) {
                    channelListEpgContent.setText(getString(R.string.no_epg));
                    channelListEpgContent.setVisibility(View.VISIBLE);
                    return;
                }
                channelListEpgContent.setVisibility(View.GONE);
                inflateChannelListEpgRows(programs);
            });
        });
    }

    /**
     * 当天的节目列表：一行一个节目，当前节目原位高亮。
     * 电视包装主题还会给当前节目加金色「正在播出」牌与进度条（见 witvEpgCurrentStyle）。
     */
    private void inflateChannelListEpgRows(List<EpgProgram> programs) {
        channelListEpgList.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        long now = System.currentTimeMillis();
        View currentRow = null;
        for (EpgProgram p : programs) {
            View row = inflater.inflate(R.layout.item_epg_program, channelListEpgList, false);
            TextView timeView = row.findViewById(R.id.epg_program_time);
            TextView titleView = row.findViewById(R.id.epg_program_title);
            TextView badgeView = row.findViewById(R.id.epg_program_badge);
            View progressRow = row.findViewById(R.id.epg_program_progress_row);

            timeView.setText(timeFormat.format(new Date(p.startTime)));
            titleView.setText(p.title != null ? p.title : "");

            if (now >= p.endTime) {
                // 已经播完的节目名压暗，视线自然落到当前节目；稿里时间列保持原色
                titleView.setTextColor(ThemeColors.get(this, R.attr.witvEpgPastText));
            }
            if (now >= p.startTime && now < p.endTime) {
                timeView.setTypeface(null, Typeface.BOLD);
                titleView.setTypeface(null, Typeface.BOLD);
                if (!isEpgCurrentBlock()) {
                    // 标准主题没有整块底色，当前节目靠强调色区分（witvLive 是「直播中」牌子的白底，不能用）
                    int accent = ThemeColors.get(this, R.attr.witvAccent);
                    timeView.setTextColor(accent);
                    titleView.setTextColor(accent);
                } else {
                    timeView.setTextColor(ThemeColors.get(this, R.attr.witvLive));
                }
                if (isEpgCurrentBlock()) {
                    // 整块底色；比列表文字宽出的那一截由布局留好（见 item_epg_program 的注释），
                    // 这里不再用负 margin 外扩——那样会被父容器裁掉圆角和左右留白
                    row.setBackgroundResource(R.drawable.epg_program_row_current_bg);
                    badgeView.setVisibility(View.VISIBLE);
                    progressRow.setVisibility(View.VISIBLE);
                    row.findViewById(R.id.epg_program_progress).setClipToOutline(true);
                    long total = Math.max(1L, p.endTime - p.startTime);
                    float ratio = (now - p.startTime) / (float) total;
                    ratio = Math.max(0f, Math.min(1f, ratio));
                    setProgressWeight(row.findViewById(R.id.epg_program_progress_fill), ratio);
                    setProgressWeight(row.findViewById(R.id.epg_program_progress_rest), 1f - ratio);
                }
                currentRow = row;
            }
            channelListEpgList.addView(row);
        }
        if (currentRow != null && channelListEpgScroll != null) {
            final View target = currentRow;
            channelListEpgScroll.post(() -> channelListEpgScroll.smoothScrollTo(
                    0, Math.max(0, target.getTop() - dpToPx(8))));
        }
    }

    private static void setProgressWeight(View view, float weight) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) view.getLayoutParams();
        lp.width = 0;
        lp.weight = Math.max(0.0001f, weight);
        view.setLayoutParams(lp);
    }

    /** 今天的零点到明天零点 */
    private static long[] todayRange() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        long from = c.getTimeInMillis();
        c.add(Calendar.DAY_OF_MONTH, 1);
        return new long[]{from, c.getTimeInMillis()};
    }

    private boolean isEpgCurrentBlock() {
        if (epgCurrentIsBlock == null) {
            TypedValue tv = new TypedValue();
            boolean block = true;
            if (getTheme().resolveAttribute(R.attr.witvEpgCurrentStyle, tv, true)) {
                block = tv.data == 0;
            }
            epgCurrentIsBlock = block;
        }
        return epgCurrentIsBlock;
    }

    private int dpToPx(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private static boolean hasEpgKey(Channel ch) {
        return (ch.tvgId != null && !ch.tvgId.isEmpty())
                || (ch.tvgName != null && !ch.tvgName.isEmpty());
    }

    private final ChannelListAdapter.CurrentProgramSource channelListProgramSource =
            new ChannelListAdapter.CurrentProgramSource() {
                @Nullable
                @Override
                public String getCachedCurrentProgram(Channel channel) {
                    if (!hasEpgKey(channel)) {
                        return "";
                    }
                    return channelListProgramCache.get(channel.id);
                }

                @Override
                public void requestCurrentProgram(Channel channel) {
                    requestChannelListProgram(channel);
                }
            };

    private void requestChannelListProgram(Channel ch) {
        if (!channelListProgramPending.add(ch.id)) {
            return;
        }
        final long menuRequest = channelMenuRequest;
        channelListProgramExecutor.execute(() -> {
            String title = "";
            long now = System.currentTimeMillis();
            for (EpgProgram p : epgRepository.getCurrentAndNext(ch.sourceId, ch.tvgId, ch.tvgName)) {
                if (now >= p.startTime && now < p.endTime && p.title != null) {
                    title = p.title;
                    break;
                }
            }
            final String result = title;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || menuRequest != channelMenuRequest) return;
                channelListProgramPending.remove(ch.id);
                channelListProgramCache.put(ch.id, result);
                notifyChannelListProgramLoaded(ch.id);
            });
        });
    }

    private void notifyChannelListProgramLoaded(long channelId) {
        if (channelListAdapter == null) {
            return;
        }
        if (RecyclerViewUpdateGate.postponeIfBusy(channelListOverlay,
                () -> notifyChannelListProgramLoaded(channelId), channelListOverlay)) {
            return;
        }
        channelListAdapter.notifyCurrentProgramLoaded(channelId);
    }

    private void scheduleChannelListIdleHide() {
        handler.removeCallbacks(hideChannelListIdleRunnable);
        handler.postDelayed(hideChannelListIdleRunnable, CHANNEL_LIST_HIDE_IDLE_MS);
    }

    private void cancelChannelListIdleHide() {
        handler.removeCallbacks(hideChannelListIdleRunnable);
    }

    private boolean isFocusInsideChannelListPanel() {
        if (channelListPanel == null || channelListPanel.getVisibility() != View.VISIBLE) {
            return false;
        }
        View focused = getCurrentFocus();
        return focused != null && isDescendantOf(focused, channelListPanel);
    }

    private int channelStepForUpDown(int baseStep) {
        if (preferenceManager != null && preferenceManager.isReverseChannelKeysEnabled()) {
            return -baseStep;
        }
        return baseStep;
    }

    private void hideSettingsPanel() {
        SettingsCollapsibleFragment f = (SettingsCollapsibleFragment) getSupportFragmentManager()
                .findFragmentByTag("settings_drawer");
        if (f != null) {
            f.onSettingsDrawerDismiss();
        }
        if (settingsPanelOverlay != null) {
            settingsPanelOverlay.setVisibility(View.GONE);
        }
        restoreFocusAfterPanelClosed();
    }

    private void showSettingsPanel() {
        if (settingsPanelOverlay == null) {
            return;
        }
        cancelNumberInput();
        channelMenuRequest++;
        handler.removeCallbacks(hideOverlayRunnable);
        settingsPanelOverlay.setVisibility(View.VISIBLE);
        SettingsCollapsibleFragment f = (SettingsCollapsibleFragment) getSupportFragmentManager()
                .findFragmentByTag("settings_drawer");
        if (f != null) {
            f.refreshAndFocus();
        }
    }

    private boolean isSettingsPanelVisible() {
        return settingsPanelOverlay != null && settingsPanelOverlay.getVisibility() == View.VISIBLE;
    }

    /** 供 {@link SettingsCollapsibleFragment} 读取当前频道以展示「切换源」列表 */
    public long getCurrentChannelIdForPanel() {
        return currentChannelId;
    }

    @Override
    public boolean shouldShowStreamSwitchGroup() {
        return currentChannelId > 0;
    }

    @Override
    public boolean shouldShowSourceTimeoutGroup() {
        return true;
    }

    @Override
    public boolean shouldShowPlaybackMediaInfoHelp() {
        return true;
    }

    @Override
    public PlayerManager getPlayerManagerOrNull() {
        return playerManager;
    }

    @Override
    public void onManualStreamSwitch(int index) {
        if (playerManager != null) {
            playerManager.manualSwitchSource(index);
        }
    }

    @Override
    public void onPlaybackOverlayPreferenceChanged() {
        applyLoadSpeedOverlayPreference();
        startLoadSpeedRefreshIfNeeded();
    }

    @Override
    public void onActiveM3USourceChanged(long sourceId) {
        reloadForActiveSourceChange(sourceId);
    }

    @Override
    public void onSourceSwitchTimeoutChanged() {
        if (playerManager != null) {
            playerManager.rescheduleSourceTimeoutFromPreferences();
        }
    }

    /**
     * 解码方式变更：RenderersFactory 只能在构建 ExoPlayer 时指定，必须重建播放器，
     * 重建前后要把本页挂在旧实例上的监听器摘下、重新挂到新实例上。
     */
    @Override
    public boolean onPlaybackDecoderModeChanged() {
        if (playerManager == null) {
            return false;
        }
        ExoPlayer oldPlayer = playerManager.getPlayer();
        if (oldPlayer != null) {
            oldPlayer.removeListener(mediaInfoListener);
        }
        boolean rebuilt = playerManager.reinitializeForDecoderModeChange();
        ExoPlayer newPlayer = playerManager.getPlayer();
        if (newPlayer != null) {
            newPlayer.addListener(mediaInfoListener);
        }
        return rebuilt;
    }

    @Override
    public void showPlaybackMediaInfoDialog() {
        if (currentChannel == null || playerManager == null) {
            Toast.makeText(this, R.string.media_info_no_playback, Toast.LENGTH_SHORT).show();
            return;
        }
        executor.execute(() -> {
            Channel ch = currentChannel;
            List<EpgProgram> programs = null;
            if ((ch.tvgId != null && !ch.tvgId.isEmpty())
                    || (ch.tvgName != null && !ch.tvgName.isEmpty())) {
                programs = epgRepository.getCurrentAndNext(ch.sourceId, ch.tvgId, ch.tvgName);
            }
            final List<EpgProgram> programsFinal = programs;
            runOnUiThread(() -> {
                if (isFinishing()) {
                    return;
                }
                String text = buildPlaybackMediaInfoSummary(programsFinal);
                showScrollableInfoDialog(R.string.settings_help_sub_media_info, text);
            });
        });
    }

    private void showScrollableInfoDialog(int titleRes, String message) {
        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * density);
        int maxH = (int) (360 * density);
        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, maxH));
        TextView tv = new TextView(this);
        tv.setText(message);
        tv.setTextColor(ThemeColors.get(this, R.attr.witvTextPrimary));
        tv.setTextSize(15);
        tv.setPadding(pad, pad, pad, pad);
        tv.setLineSpacing(0, 1.35f);
        sv.addView(tv);
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        // 弹窗底色由主题的 dialog_bg 提供，这里不再叠一层
        outer.setBackgroundColor(Color.TRANSPARENT);
        outer.addView(sv);
        new AlertDialog.Builder(this)
                .setTitle(titleRes)
                .setView(outer)
                .setPositiveButton(android.R.string.ok, (d, w) -> d.dismiss())
                .show();
    }

    private String buildPlaybackMediaInfoSummary(List<EpgProgram> programs) {
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.media_info_summary_channel, currentChannel.displayName)).append('\n');
        int total = playerManager.getSourceCount();
        int idx = playerManager.getCurrentSourceIndex();
        sb.append(getString(R.string.media_info_summary_stream, idx + 1, Math.max(total, 1))).append('\n');
        String url = playerManager.getCurrentPlaybackUrl();
        sb.append(getString(R.string.media_info_summary_url)).append('\n')
                .append(url != null ? url : "—").append("\n\n");

        ExoPlayer exo = playerManager.getPlayer();
        String waiting = getString(R.string.media_info_waiting);
        MediaInfoFormatter.MediaInfoColumns cols = MediaInfoFormatter.buildTwoColumns(exo,
                getString(R.string.media_info_resolution),
                getString(R.string.media_info_video_codec),
                getString(R.string.media_info_audio_codec),
                getString(R.string.media_info_sample_rate),
                getString(R.string.media_info_channels),
                waiting);
        sb.append(getString(R.string.media_info_summary_video_section)).append('\n');
        sb.append(cols.videoColumn.isEmpty() ? "—" : cols.videoColumn);
        sb.append("\n\n").append(getString(R.string.media_info_summary_audio_section)).append('\n');
        sb.append(cols.audioColumn.isEmpty() ? "—" : cols.audioColumn);
        sb.append("\n\n").append(getString(R.string.media_info_summary_epg_section)).append('\n');
        if (programs != null && !programs.isEmpty()) {
            EpgProgram cur = programs.get(0);
            sb.append(getString(R.string.current_program)).append(getString(R.string.label_separator))
                    .append(cur.title).append("  ")
                    .append(timeFormat.format(new Date(cur.startTime))).append(" - ")
                    .append(timeFormat.format(new Date(cur.endTime))).append('\n');
            if (programs.size() > 1) {
                EpgProgram next = programs.get(1);
                sb.append(getString(R.string.next_program)).append(getString(R.string.label_separator))
                        .append(next.title).append("  ")
                        .append(timeFormat.format(new Date(next.startTime))).append('\n');
            }
        } else {
            sb.append(getString(R.string.no_epg));
        }
        return sb.toString();
    }

    private void switchChannel(int direction) {
        if (changingSource || allChannels == null || allChannels.isEmpty()) return;

        currentChannelIndex += direction;
        if (currentChannelIndex < 0) currentChannelIndex = allChannels.size() - 1;
        if (currentChannelIndex >= allChannels.size()) currentChannelIndex = 0;

        playChannel(allChannels.get(currentChannelIndex));
    }

    private void showChannelList() {
        if (changingSource || allChannels == null || allChannels.isEmpty()) return;
        cancelNumberInput();
        final long menuRequest = ++channelMenuRequest;
        final long playlist = requests.playlist();
        executor.execute(() -> {
            Set<Long> favIds = new HashSet<>(channelRepository.getAllFavoriteChannelIds());
            runOnUiThread(() -> {
                if (!isPlaylistCurrent(playlist) || menuRequest != channelMenuRequest
                        || isSettingsPanelVisible() || allChannels == null || allChannels.isEmpty()) return;
                currentFavoriteIds = favIds;
                // 节目随时间变化，每次打开菜单都重新查
                channelListProgramCache.clear();
                channelListProgramPending.clear();
                visibleChannelGroups = buildVisibleChannelGroups(allChannels);
                selectedChannelGroupIndex = findCurrentChannelGroupIndex();
                visibleChannels = getChannelsForGroup(visibleChannelGroups.get(selectedChannelGroupIndex));
                bindChannelGroupList();
                bindChannelListForSelectedGroup(false);
                if (channelListPanel != null) {
                    channelListPanel.setVisibility(View.VISIBLE);
                }
                scheduleChannelListIdleHide();
                channelGroupListOverlay.scrollToPosition(selectedChannelGroupIndex);
                channelListOverlay.post(this::focusCurrentChannelRow);
            });
        });
    }

    private void bindChannelGroupList() {
        channelGroupAdapter = new ChannelGroupListAdapter(
                visibleChannelGroups,
                selectedChannelGroupIndex,
                (position, groupName) -> {
                    scheduleChannelListIdleHide();
                    updateSelectedGroup(position, true);
                },
                (position, groupName) -> {
                    scheduleChannelListIdleHide();
                    updateSelectedGroup(position, false);
                });
        channelGroupListOverlay.setAdapter(channelGroupAdapter);
    }

    private void updateSelectedGroup(int position, boolean requestChannelFocus) {
        // 分组焦点可能是频道列表回收带焦点行、焦点逃到根节点重新分发时同步落过来的，
        // 此时两个列表都可能正在布局中，setSelectedIndex 的 notifyItemChanged 与
        // 下面的 setAdapter 都会抛 IllegalStateException。见 RecyclerViewUpdateGate。
        if (RecyclerViewUpdateGate.postponeIfBusy(channelListOverlay,
                () -> updateSelectedGroup(position, requestChannelFocus),
                channelListOverlay, channelGroupListOverlay)) {
            return;
        }
        if (position < 0 || position >= visibleChannelGroups.size()) {
            return;
        }
        if (position == selectedChannelGroupIndex && !visibleChannels.isEmpty()) {
            if (requestChannelFocus) {
                channelListOverlay.post(this::focusCurrentChannelRow);
            }
            return;
        }
        selectedChannelGroupIndex = position;
        visibleChannels = getChannelsForGroup(visibleChannelGroups.get(position));
        if (channelGroupAdapter != null) {
            channelGroupAdapter.setSelectedIndex(position);
        }
        bindChannelListForSelectedGroup(requestChannelFocus);
    }

    private void bindChannelListForSelectedGroup(boolean requestChannelFocus) {
        // 也可能被 updateSelectedGroup 之外的路径直接调用，这里再挡一次
        if (RecyclerViewUpdateGate.postponeIfBusy(channelListOverlay,
                () -> bindChannelListForSelectedGroup(requestChannelFocus),
                channelListOverlay, channelGroupListOverlay)) {
            return;
        }
        int playingIndexInGroup = indexOfCurrentChannelInVisibleChannels();
        int selectedIndexInGroup = Math.max(0, playingIndexInGroup);
        // 只给真正在播的那一行打「选中」标记；当前分组里没有在播频道时传 -1，别把第一行标成在播
        final long playlist = requests.playlist();
        ChannelListAdapter adapter = new ChannelListAdapter(visibleChannels, playingIndexInGroup, currentFavoriteIds, channel -> {
            if (!isPlaylistCurrent(playlist) || changingSource || channel.sourceId != sourceId
                    || !isChannelListPanelVisible()) return;
            cancelChannelListIdleHide();
            if (channelListPanel != null) {
                channelListPanel.setVisibility(View.GONE);
            }
            for (int i = 0; i < allChannels.size(); i++) {
                if (allChannels.get(i).id == channel.id) {
                    currentChannelIndex = i;
                    break;
                }
            }
            playChannel(channel);
        }, ch -> {
            if (!isPlaylistCurrent(playlist) || ch.sourceId != sourceId) return;
            scheduleChannelListIdleHide();
            updateChannelListEpgPanel(ch);
        }, ch -> {
            if (!isPlaylistCurrent(playlist) || ch.sourceId != sourceId) return true;
            toggleFavoriteForChannel(ch);
            return true;
        });
        adapter.setChannelNumbers(buildChannelNumbers());
        adapter.setCurrentProgramSource(channelListProgramSource);
        channelListAdapter = adapter;
        channelListOverlay.setAdapter(adapter);
        if (!visibleChannels.isEmpty()) {
            Channel target = visibleChannels.get(selectedIndexInGroup);
            updateChannelListEpgPanel(target);
            channelListOverlay.scrollToPosition(selectedIndexInGroup);
        } else {
            channelListEpgLoadSeq++;
            channelListEpgChannelName.setText("");
            if (channelListEpgDate != null) {
                channelListEpgDate.setVisibility(View.GONE);
            }
            if (channelListEpgList != null) {
                channelListEpgList.removeAllViews();
            }
            channelListEpgContent.setText(getString(R.string.no_epg));
            channelListEpgContent.setVisibility(View.VISIBLE);
        }
        if (requestChannelFocus) {
            channelListOverlay.post(this::focusCurrentChannelRow);
        }
    }

    private void focusCurrentChannelRow() {
        int selectedIndexInGroup = findCurrentChannelIndexInVisibleChannels();
        if (selectedIndexInGroup < 0) {
            selectedIndexInGroup = 0;
        }
        final int targetPosition = selectedIndexInGroup;
        channelListOverlay.scrollToPosition(targetPosition);
        channelListOverlay.post(() -> {
            RecyclerView.ViewHolder vh = channelListOverlay.findViewHolderForAdapterPosition(targetPosition);
            if (vh != null) {
                vh.itemView.requestFocus();
            }
        });
    }

    private List<String> buildVisibleChannelGroups(List<Channel> channels) {
        LinkedHashSet<String> groups = new LinkedHashSet<>();
        if (!currentFavoriteIds.isEmpty()) {
            groups.add(CHANNEL_GROUP_FAVORITES);
        }
        groups.add(CHANNEL_GROUP_ALL);
        for (Channel channel : channels) {
            String groupName = normalizeChannelGroup(channel);
            groups.add(groupName);
        }
        return new ArrayList<>(groups);
    }

    private int findCurrentChannelGroupIndex() {
        if (visibleChannelGroups.isEmpty()) {
            return 0;
        }
        if (currentFavoriteIds.contains(currentChannelId)) {
            return 0;
        }
        String currentGroup = normalizeChannelGroup(currentChannel);
        for (int i = 0; i < visibleChannelGroups.size(); i++) {
            if (visibleChannelGroups.get(i).equals(currentGroup)) {
                return i;
            }
        }
        return 0;
    }

    private List<Channel> getChannelsForGroup(String groupName) {
        if (CHANNEL_GROUP_FAVORITES.equals(groupName)) {
            List<Channel> result = new ArrayList<>();
            for (Channel channel : allChannels) {
                if (currentFavoriteIds.contains(channel.id)) {
                    result.add(channel);
                }
            }
            return result;
        }
        if (CHANNEL_GROUP_ALL.equals(groupName)) {
            return new ArrayList<>(allChannels);
        }
        List<Channel> result = new ArrayList<>();
        for (Channel channel : allChannels) {
            if (groupName.equals(normalizeChannelGroup(channel))) {
                result.add(channel);
            }
        }
        return result;
    }

    private int findCurrentChannelIndexInVisibleChannels() {
        return Math.max(0, indexOfCurrentChannelInVisibleChannels());
    }

    /** 当前在播频道在 visibleChannels 中的位置，不在当前分组时返回 -1 */
    private int indexOfCurrentChannelInVisibleChannels() {
        for (int i = 0; i < visibleChannels.size(); i++) {
            if (visibleChannels.get(i).id == currentChannelId) {
                return i;
            }
        }
        return -1;
    }

    /** 频道 id → 全局频道号（从 1 开始），与数字键换台用的是同一套编号 */
    private Map<Long, Integer> buildChannelNumbers() {
        Map<Long, Integer> numbers = new HashMap<>();
        if (allChannels != null) {
            for (int i = 0; i < allChannels.size(); i++) {
                numbers.put(allChannels.get(i).id, i + 1);
            }
        }
        return numbers;
    }

    private String normalizeChannelGroup(Channel channel) {
        if (channel == null || channel.groupTitle == null || channel.groupTitle.trim().isEmpty()) {
            return CHANNEL_GROUP_UNCATEGORIZED;
        }
        return channel.groupTitle.trim();
    }

    private void focusSelectedGroupRow() {
        int targetPosition = Math.max(0, selectedChannelGroupIndex);
        channelGroupListOverlay.scrollToPosition(targetPosition);
        channelGroupListOverlay.post(() -> {
            RecyclerView.ViewHolder vh = channelGroupListOverlay.findViewHolderForAdapterPosition(targetPosition);
            if (vh != null) {
                vh.itemView.requestFocus();
            }
        });
    }

    private boolean handleChannelListBack() {
        if (!isChannelListPanelVisible()) {
            return false;
        }
        View focused = getCurrentFocus();
        if (focused != null && channelListOverlay != null && isDescendantOf(focused, channelListOverlay)) {
            focusSelectedGroupRow();
            return true;
        }
        channelMenuRequest++;
        channelListEpgLoadSeq++;
        cancelChannelListIdleHide();
        channelListPanel.setVisibility(View.GONE);
        restoreFocusAfterPanelClosed();
        return true;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (isSettingsPanelVisible()) {
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                SettingsCollapsibleFragment f = (SettingsCollapsibleFragment) getSupportFragmentManager()
                        .findFragmentByTag("settings_drawer");
                if (f != null && f.handleBack()) {
                    return true;
                }
                hideSettingsPanel();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_F6) {
                hideSettingsPanel();
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER) {
                SettingsCollapsibleFragment navFragment =
                        (SettingsCollapsibleFragment) getSupportFragmentManager()
                                .findFragmentByTag("settings_drawer");
                if (navFragment != null) {
                    navFragment.dispatchDrawerKey(keyCode, event);
                }
                return true;
            }
        }

        switch (keyCode) {
            case KeyEvent.KEYCODE_CHANNEL_UP:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                if (!changingSource && !isSettingsPanelVisible() && !isChannelListPanelVisible()) {
                    switchChannel(keyCode == KeyEvent.KEYCODE_CHANNEL_UP ? 1 : -1);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (emptyState != null && emptyState.getVisibility() == View.VISIBLE) {
                    break;
                }
                if (!isChannelListPanelVisible()) {
                    switchChannel(channelStepForUpDown(-1));
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (emptyState != null && emptyState.getVisibility() == View.VISIBLE) {
                    break;
                }
                if (!isChannelListPanelVisible()) {
                    switchChannel(channelStepForUpDown(1));
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                if (emptyState != null && emptyState.getVisibility() == View.VISIBLE) {
                    break;
                }
                if (!isChannelListPanelVisible()) {
                    showChannelList();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (isChannelListPanelVisible()) {
                    View focused = getCurrentFocus();
                    if (focused != null && channelGroupListOverlay != null
                            && isDescendantOf(focused, channelGroupListOverlay)) {
                        focusCurrentChannelRow();
                        return true;
                    }
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (isChannelListPanelVisible()) {
                    View focused = getCurrentFocus();
                    if (focused != null && channelListOverlay != null
                            && isDescendantOf(focused, channelListOverlay)) {
                        focusSelectedGroupRow();
                        return true;
                    }
                }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (handleChannelListBack()) {
                    return true;
                }
                showExitDialog();
                return true;
            case KeyEvent.KEYCODE_INFO:
            case KeyEvent.KEYCODE_SPACE:
                if (emptyState != null && emptyState.getVisibility() == View.VISIBLE) {
                    return true;
                }
                if (overlayVisible) {
                    hideOverlay();
                } else if (!changingSource && currentChannel != null) {
                    updateChannelInfo();
                    showOverlayTemporarily();
                }
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_F6:
                showSettingsPanel();
                return true;
            case KeyEvent.KEYCODE_BOOKMARK:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_F:
                toggleFavorite();
                return true;
            default:
                // Handle number keys (0-9) for direct channel input
                if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
                    if (event.getRepeatCount() > 0 || changingSource || isSettingsPanelVisible()
                            || isChannelListPanelVisible() || allChannels == null || allChannels.isEmpty()) return true;
                    numberInput.append(keyCode - KeyEvent.KEYCODE_0);
                    numberInputHint = getString(R.string.channel_number_input, numberInput.text());
                    switchingToast.setText(numberInputHint);
                    switchingToast.setVisibility(View.VISIBLE);
                    handler.removeCallbacks(numberInputRunnable);
                    handler.postDelayed(numberInputRunnable, 1500);
                    return true;
                }
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (isSettingsPanelVisible()) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP
                    || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                    || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
                    || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
                    || keyCode == KeyEvent.KEYCODE_ENTER) {
                return true;
            }
        }
        return super.onKeyUp(keyCode, event);
    }

    @Override
    public void onBackPressed() {
        if (isSettingsPanelVisible()) {
            SettingsCollapsibleFragment f = (SettingsCollapsibleFragment) getSupportFragmentManager()
                    .findFragmentByTag("settings_drawer");
            if (f != null && f.handleBack()) {
                return;
            }
            hideSettingsPanel();
            return;
        }
        if (isChannelListPanelVisible()) {
            handleChannelListBack();
            return;
        }
        showExitDialog();
    }

    private void showExitDialog() {
        channelMenuRequest++;
        cancelNumberInput();
        if (isFinishing()) {
            return;
        }
        if (exitDialog != null && exitDialog.isShowing()) {
            return;
        }
        // 退出面板保持改版前的系统样式：不走主题里的 Theme.WiTV.Dialog，直接用平台默认的 Material 弹窗
        exitDialog = new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(R.string.exit_dialog_title)
                .setMessage(R.string.exit_dialog_message)
                .setNegativeButton(R.string.settings, (dialog, which) -> showSettingsPanel())
                .setNeutralButton(R.string.exit_dialog_switch_app, (dialog, which) -> showAppSwitcher())
                .setPositiveButton(R.string.exit_dialog_rest, (dialog, which) -> rest())
                .create();
        exitDialog.setOnDismissListener(dialog -> exitDialog = null);
        exitDialog.show();
        Button restButton = exitDialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (restButton != null) {
            restButton.post(restButton::requestFocus);
        }
    }

    /**
     * 作为默认桌面时不能 finish：系统会立刻重新拉起桌面，看起来就是「退不出去」。
     * 改为把任务退到后台，回到上一个应用（没有的话保持原样）。
     */
    private void rest() {
        if (LauncherHelper.isDefaultHome(this)) {
            moveTaskToBack(true);
        } else {
            finish();
        }
    }

    private void showAppSwitcher() {
        if (isFinishing()) {
            return;
        }
        if (appSwitcherDialog != null && appSwitcherDialog.isShowing()) {
            return;
        }
        appSwitcherDialog = AppSwitcherDialog.show(this);
        appSwitcherDialog.setOnDismissListener(dialog -> appSwitcherDialog = null);
    }

    /**
     * singleTask：作为桌面时每次按 Home 都会走到这里。只收起面板和弹窗回到全屏播放，
     * 不重新加载频道，避免打断正在播的节目。
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (exitDialog != null && exitDialog.isShowing()) {
            exitDialog.dismiss();
        }
        if (appSwitcherDialog != null && appSwitcherDialog.isShowing()) {
            appSwitcherDialog.dismiss();
        }
        if (isSettingsPanelVisible()) {
            hideSettingsPanel();
        }
        hideOverlay();
    }

    // PlayerManager.Callback implementations

    @Override
    public void onSourceSwitching(int newIndex, int total) {
        bufferingIndicator.setVisibility(View.GONE);
        switchingToast.setText(String.format(Locale.getDefault(),
                "%s (%d/%d)", getString(R.string.switching_source), newIndex + 1, total));
        switchingToast.setVisibility(View.VISIBLE);
    }

    /** 播放器被内部重建（解码器起不来时重建 Surface），把自己的监听器挂到新实例上。 */
    @Override
    public void onPlayerRebuilt() {
        if (playerManager == null) {
            return;
        }
        ExoPlayer rebuilt = playerManager.getPlayer();
        if (rebuilt != null) {
            rebuilt.addListener(mediaInfoListener);
        }
    }

    @Override
    public void onAllSourcesFailed() {
        if (playingPreRefreshSources && startupRefreshSucceeded && currentChannel != null) {
            // 缓存里的旧地址都失效了，而刷新已经拿到新地址：直接用新地址重播（只重试这一次）
            playChannel(currentChannel);
            return;
        }
        allSourcesFailedShowing = true;
        showPlaybackFailedCard();
    }

    @Override
    public void onPlaybackStarted(int sourceIndex, int total) {
        dismissAllSourcesFailedToast();
        sourceInfoView.setText(getString(R.string.source_count_with_current, total, sourceIndex + 1));
        preferenceManager.saveLastPlayStreamIndex(sourceIndex);
        updateMediaInfoText();
        updateLoadSpeedOverlayText();
    }

    @Override
    public void onError(String message) {
        showTransientStatus(message, 3000);
    }

    private void showTransientStatus(String text, long durationMs) {
        switchingToast.setText(text);
        switchingToast.setVisibility(View.VISIBLE);
        handler.postDelayed(() -> {
            if (switchingToast.getText().toString().equals(text)) switchingToast.setVisibility(View.GONE);
        }, durationMs);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putLong(EXTRA_CHANNEL_ID, currentChannelId);
        outState.putLong(EXTRA_SOURCE_ID, sourceId);
    }

    /**
     * 播放页退到后台、视频 Surface 被系统拆掉的那一刻就释放播放器（见 PlayerManager#suspendForBackground）。
     *
     * <p>不能只靠 onStop：系统要等切过去的那个应用 idle 了才给前一个 Activity 发 onStop，
     * 实测切到 DIYP 影音时 onStop 一直拖到切回 WiTV 才到，而 Surface 在切走时就已经被拆了，
     * 解码器照样在两块 Surface 之间来回倒。也不能在 onPause 里释放：作为桌面时按 Home 会走
     * onPause → onNewIntent → onResume，每按一次 Home 都重开一遍播放。
     */
    private void watchVideoSurfaceForBackground() {
        View videoSurface = playerView.getVideoSurfaceView();
        if (!(videoSurface instanceof SurfaceView)) {
            return;
        }
        ((SurfaceView) videoSurface).getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(@NonNull SurfaceHolder holder) {
            }

            @Override
            public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
            }

            @Override
            public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
                // 前台时主动重建 Surface（解码器起不来时收起 PlayerView）也会走到这里，不能释放
                if (!activityResumed) {
                    suspendPlayerForBackground();
                }
            }
        });
    }

    private void suspendPlayerForBackground() {
        ExoPlayer exo = playerManager.getPlayer();
        if (exo != null) {
            exo.removeListener(mediaInfoListener);
        }
        playerManager.suspendForBackground();
    }

    @Override
    protected void onPause() {
        activityResumed = false;
        super.onPause();
        handler.removeCallbacks(loadSpeedRefreshRunnable);
        playerManager.pause();
        if (exitDialog != null && exitDialog.isShowing()) {
            exitDialog.dismiss();
        }
        if (appSwitcherDialog != null && appSwitcherDialog.isShowing()) {
            appSwitcherDialog.dismiss();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 在设置页切换了语言后回到播放页：按新语言重建
        if (preferenceManager.getAppLanguage() != appliedLanguage
                || preferenceManager.getAppTheme() != appliedTheme) {
            recreate();
            return;
        }
        activityResumed = true;
        // 没挂起过（首次进入、按 Home 回到自己）时什么都不做；从别的应用回来时重建播放器续播
        playerManager.resumeFromBackground();
        if (emptyState.getVisibility() == View.VISIBLE) playerView.setVisibility(View.GONE);
        playerManager.resume();
        applyLoadSpeedOverlayPreference();
        startLoadSpeedRefreshIfNeeded();
    }

    @Override
    protected void onStart() {
        super.onStart();
        WiTVApp.getInstance().addSourceChangeListener(this);
        if (hasStartedOnce && !changingSource) {
            final long playlist = requests.playlist();
            final long displayedSourceId = sourceId;
            executor.execute(() -> {
                com.whyun.witv.data.db.entity.M3USource active = AppDatabase.getInstance(this).m3uSourceDao().getActive();
                final long activeId = active == null ? -1L : active.id;
                runOnUiThread(() -> {
                    if (isPlaylistCurrent(playlist) && activeId != displayedSourceId) {
                        reloadForActiveSourceChange(activeId);
                    }
                });
            });
        }
        hasStartedOnce = true;
    }

    @Override
    protected void onStop() {
        WiTVApp.getInstance().removeSourceChangeListener(this);
        // 兜底：一般在 Surface 被拆时就已经释放了（见 watchVideoSurfaceForBackground）
        suspendPlayerForBackground();
        super.onStop();
    }

    /** 播放线程卡死在解码器里且进程内重建也救不回：重启进程续播当前频道。 */
    @Override
    public void onPlaybackEngineUnrecoverable() {
        if (isFinishing()) {
            return;
        }
        Intent relaunch = new Intent(this, PlayerActivity.class)
                .putExtra(EXTRA_CHANNEL_ID, currentChannelId)
                .putExtra(EXTRA_SOURCE_ID, sourceId);
        ProcessRestartActivity.restart(this, relaunch);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterNetworkWait();
        handler.removeCallbacksAndMessages(null);
        ExoPlayer exo = playerManager.getPlayer();
        if (exo != null) {
            exo.removeListener(mediaInfoListener);
        }
        // 被新实例顶替时，新实例已经登记了自己的 PlayerManager，不能把它清掉
        if (WiTVApp.getInstance().getActivePlayerManager() == playerManager) {
            WiTVApp.getInstance().setActivePlayerManager(null);
        }
        if (liveInstance != null && liveInstance.get() == this) {
            liveInstance = null;
        }
        playerManager.release();
        executor.shutdown();
        channelListProgramExecutor.shutdown();
        startupRefreshExecutor.shutdown();
    }

    @Override
    public void onActiveSourceChanged(long sourceId) {
        onActiveM3USourceChanged(sourceId);
    }

    private boolean isDescendantOf(View child, View parent) {
        View current = child;
        while (current != null) {
            if (current == parent) {
                return true;
            }
            if (!(current.getParent() instanceof View)) {
                break;
            }
            current = (View) current.getParent();
        }
        return false;
    }
}
