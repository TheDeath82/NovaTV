package app.novatv.iptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.exoplayer2.C;
import com.google.android.exoplayer2.DefaultLoadControl;
import com.google.android.exoplayer2.Format;
import com.google.android.exoplayer2.MediaItem;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.PlaybackParameters;
import com.google.android.exoplayer2.Player;
import com.google.android.exoplayer2.SimpleExoPlayer;
import com.google.android.exoplayer2.extractor.DefaultExtractorsFactory;
import com.google.android.exoplayer2.source.MediaSource;
import com.google.android.exoplayer2.source.TrackGroup;
import com.google.android.exoplayer2.source.TrackGroupArray;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.source.hls.HlsMediaSource;
import com.google.android.exoplayer2.text.Cue;
import com.google.android.exoplayer2.text.TextOutput;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;
import com.google.android.exoplayer2.trackselection.MappingTrackSelector;
import com.google.android.exoplayer2.trackselection.TrackSelection;
import com.google.android.exoplayer2.trackselection.TrackSelectionArray;
import com.google.android.exoplayer2.trackselection.TrackSelector;
import com.google.android.exoplayer2.upstream.DataSource;
import com.google.android.exoplayer2.upstream.DefaultDataSourceFactory;
import com.google.android.exoplayer2.upstream.DefaultHttpDataSourceFactory;
import com.google.android.exoplayer2.video.VideoSize;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fullscreen player for live channels (with zapping), VOD, episodes, catch-up and recordings.
 * Uses ExoPlayer (TS, HLS, MP4, local files). Stream URLs come from Api: directly
 * from the IPTV provider (direct mode) or via the own server's stream.php redirect.
 */
public class PlayerActivity extends BaseActivity {
    @Override
    protected boolean forceDarkTheme() {
        return true;
    }
    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_EXT = "ext";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_CAT = "cat";
    public static final String EXTRA_LOGO = "logo";
    public static final String EXTRA_START = "start";
    public static final String EXTRA_DUR = "dur";
    public static final String EXTRA_PATH = "path";
    /** Series id and series name, sent along with a single episode so that "Weiterschauen" can reopen the series. */
    public static final String EXTRA_SERIES_ID = "sid";
    public static final String EXTRA_SERIES_NAME = "sname";
    /** True when hidden live categories must stay hidden while zapping. */
    public static final String EXTRA_LOCKED = "lockHidden";

    /** Pseudo category: all live channels (used by search, TV guide and reminders). */
    public static final String CAT_ALL = "__all__";

    private static final String FAV_ID = "__fav__";
    private static final String[] LIVE_EXTS = {"ts", "m3u8"};
    /** If a stream is not ready after this time, try the next extension or show the error. */
    private static final long LOAD_TIMEOUT_MS = 12000;
    private static final long RESUME_MIN_MS = 5000;
    private static final long RESUME_END_MARGIN_MS = 15000;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;
    private static String liveHint() {
        return Loc.s(R.string.m_ok_controls_up_down_channel_number_s);
    }

    private static String tsHint() {
        return Loc.s(R.string.m_ok_controls_left_right_10_sec_live_b);
    }

    private Prefs prefs;
    private Api api;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newSingleThreadExecutor();
    private boolean destroyed = false;

    private View root;
    private SurfaceView surface;
    private ProgressBar buffering;
    private View osd;
    private TextView osdTitle;
    private TextView osdSub;
    private TextView osdBadge;
    private TextView osdHint;
    private ImageButton btnPrev;
    private ImageButton btnPlay;
    private ImageButton btnNext;
    private ImageButton btnRec;
    private ImageButton btnSettings;
    private ImageButton btnExit;
    private TextView btnGoLive;
    private FrameLayout videoBox;
    private SubtitleOverlay subtitleView;
    private int videoW = 16;
    private int videoH = 9;
    private float playSpeed = 1f;
    private View errorBox;
    private TextView tvError;
    private Button btnRetry;
    private Button btnExternal;

    private SimpleExoPlayer player;
    private DataSource.Factory dsFactory;

    private String kind = "live";
    private String seriesId = "";
    private String seriesName = "";
    private String curId = "";
    private String ext = "";
    private String title = "";
    private String catId = "";
    private String logo = "";
    private String startStr = "";
    private int durMin = 60;
    private String localPath = "";

    private final ArrayList<Models.LiveChannel> channels = new ArrayList<>();
    private int index = -1;
    /** Large live categories are zapped directly from SQLite; only the current channel is in memory. */
    private boolean zapDb = false;
    /** True while the zapping list is the favourites list (not SQLite, not a single fallback channel). */
    private boolean zapFav = false;
    private String zapCatId = null;
    private List<String> zapHiddenCats = Collections.emptyList();
    private List<String> zapCountries = Collections.emptyList();
    private int zapTotal = 0;
    private int zapOrd = 0;
    private Models.LiveChannel currentCh = null;
    private int liveAlt = 0;
    private int liveRetries = 0;
    private boolean serverFallbackTried = false;
    private boolean serverCheckRunning = false;
    private boolean prepared = false;
    private boolean osdVisible = false;
    private boolean wasPaused = false;
    private boolean lockHidden = false;
    private long resumePos = 0;
    private String lastUrl = "";
    private int lastChannelIndex = -1;
    private final StringBuilder numBuf = new StringBuilder();
    /** True while a live channel is paused via the provider's timeshift archive. */
    private boolean timeshift = false;
    /** True while the programme data for starting the live pause is loading. */
    private boolean tsPending = false;
    private int tsGen = 0;

    private final Runnable numTask = new Runnable() {
        @Override
        public void run() {
            commitChannelNumber();
        }
    };

    private final Runnable hideOsdTask = new Runnable() {
        @Override
        public void run() {
            hideOsd();
        }
    };

    private final Runnable loadTimeoutTask = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && !prepared) onPlaybackError(null);
        }
    };

    private final Runnable reconnectTask = new Runnable() {
        @Override
        public void run() {
            if (!destroyed && "live".equals(kind) && errorBox.getVisibility() != View.VISIBLE) playCurrent();
        }
    };

    private final Runnable recIconTask = new Runnable() {
        @Override
        public void run() {
            if (!destroyed) updateRecIcon();
        }
    };

    private final Runnable progressTask = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            if (prepared && isProgressKind() && player != null && player.isPlaying()) saveProgress();
            ui.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_player);
        enterFullscreen();
        prefs = new Prefs(this);
        api = new Api(this);

        root = findViewById(R.id.playerRoot);
        surface = findViewById(R.id.video);
        buffering = findViewById(R.id.buffering);
        osd = findViewById(R.id.osd);
        osdTitle = findViewById(R.id.osdTitle);
        osdSub = findViewById(R.id.osdSub);
        osdBadge = findViewById(R.id.osdBadge);
        osdHint = findViewById(R.id.osdHint);
        btnPrev = findViewById(R.id.btnPrev);
        btnPlay = findViewById(R.id.btnPlay);
        btnNext = findViewById(R.id.btnNext);
        btnRec = findViewById(R.id.btnRec);
        btnSettings = findViewById(R.id.btnSettings);
        btnExit = findViewById(R.id.btnExit);
        btnGoLive = findViewById(R.id.btnGoLive);
        videoBox = findViewById(R.id.videoBox);
        subtitleView = new SubtitleOverlay(this);
        int hm = Math.round(20 * getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.setMargins(hm, 0, hm, hm + Math.round(30 * getResources().getDisplayMetrics().density));
        subtitleView.setVisibility(View.GONE);
        if (root instanceof FrameLayout) {
            FrameLayout box = (FrameLayout) root;
            int osdIndex = box.indexOfChild(osd);
            if (osdIndex >= 0) box.addView(subtitleView, osdIndex, sp);
            else box.addView(subtitleView, sp);
        }
        errorBox = findViewById(R.id.errorBox);
        tvError = findViewById(R.id.tvError);
        btnRetry = findViewById(R.id.btnRetry);
        btnExternal = findViewById(R.id.btnExternal);

        Intent it = getIntent();
        kind = it.getStringExtra(EXTRA_KIND);
        if (kind == null) kind = "live";
        curId = it.getStringExtra(EXTRA_ID);
        if (curId == null) curId = "";
        ext = it.getStringExtra(EXTRA_EXT);
        if (ext == null) ext = "";
        title = it.getStringExtra(EXTRA_TITLE);
        if (title == null) title = "";
        catId = it.getStringExtra(EXTRA_CAT);
        if (catId == null) catId = "";
        logo = it.getStringExtra(EXTRA_LOGO);
        if (logo == null) logo = "";
        startStr = it.getStringExtra(EXTRA_START);
        if (startStr == null) startStr = "";
        durMin = it.getIntExtra(EXTRA_DUR, 60);
        localPath = it.getStringExtra(EXTRA_PATH);
        if (localPath == null) localPath = "";
        seriesId = it.getStringExtra(EXTRA_SERIES_ID);
        if (seriesId == null) seriesId = "";
        seriesName = it.getStringExtra(EXTRA_SERIES_NAME);
        if (seriesName == null) seriesName = "";
        lockHidden = it.getBooleanExtra(EXTRA_LOCKED, false);

        setupPlayer();
        setupButtons();

        if ("live".equals(kind)) {
            osdBadge.setText("LIVE");
            btnPrev.setVisibility(View.VISIBLE);
            btnNext.setVisibility(View.VISIBLE);
            btnRec.setVisibility(View.VISIBLE);
            btnGoLive.setVisibility(View.GONE);
            osdHint.setText(liveHint());
            buffering.setVisibility(View.VISIBLE);
            updateRecIcon();
            loadChannelsAndPlay();
        } else {
            boolean movie = "movie".equals(kind);
            boolean series = "series".equals(kind);
            btnPrev.setVisibility(View.GONE);
            btnNext.setVisibility(View.GONE);
            btnRec.setVisibility(View.GONE);
            btnGoLive.setVisibility(View.GONE);
            osdHint.setText(Loc.s(R.string.m_ok_controls_left_right_seek_10_sec_b));
            osdTitle.setText(title);
            if ("catchup".equals(kind)) {
                osdBadge.setText("CATCH-UP");
                osdSub.setText(Loc.s(R.string.m_catch_up_2));
            } else if ("local".equals(kind)) {
                osdBadge.setText(Loc.s(R.string.m_recording));
                osdSub.setText(Loc.s(R.string.m_recording_2));
            } else {
                osdBadge.setText(movie ? Loc.s(R.string.m_movie_2) : Loc.s(R.string.m_series_3));
                String sub = movie ? Loc.s(R.string.m_movie_3) : Loc.s(R.string.m_series_4);
                if (movie || series) {
                    JSONObject pg = prefs.getProgress(kind, curId);
                    if (pg != null) {
                        long p = pg.optLong("pos", 0);
                        long d = pg.optLong("dur", 0);
                        if (p > RESUME_MIN_MS && (d <= 0 || p < d - RESUME_END_MARGIN_MS)) {
                            resumePos = p;
                            sub += Loc.s(R.string.m_resume_at) + fmt(resumePos);
                        }
                    }
                }
                osdSub.setText(sub);
            }
            playSingle();
            showOsd(true);
        }
    }

    /** Hide the status and navigation bars so the video uses the whole screen. */
    private void enterFullscreen() {
        Window w = getWindow();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            w.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) enterFullscreen();
    }

    private void setupPlayer() {
        DefaultHttpDataSourceFactory http = new DefaultHttpDataSourceFactory(
                Config.APP_NAME + "/" + Config.VERSION_NAME, null, 15000, 15000, true);
        dsFactory = new DefaultDataSourceFactory(this, http);
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 45000, 1500, 3000)
                .build();
        player = new SimpleExoPlayer.Builder(this).setLoadControl(loadControl).build();
        try {
            TrackSelector ts = player.getTrackSelector();
            if (ts instanceof DefaultTrackSelector) {
                DefaultTrackSelector dts = (DefaultTrackSelector) ts;
                dts.setParameters(dts.getParameters().buildUpon()
                        .setPreferredAudioLanguage(Loc.lang()).build());
            }
        } catch (Throwable ignored) { }
        player.setVideoSurfaceView(surface);
        player.addTextOutput(subtitleView);
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> applyVideoLayout());
        player.addListener(new Player.Listener() {
            @Override
            public void onPlaybackStateChanged(int state) {
                if (destroyed) return;
                if (state == Player.STATE_READY) {
                    onPrepared();
                } else if (state == Player.STATE_BUFFERING) {
                    if (prepared) buffering.setVisibility(View.VISIBLE);
                } else if (state == Player.STATE_ENDED) {
                    onEnded();
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                if (!destroyed) onPlaybackError(error);
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                if (!destroyed) updatePlayIcon();
            }

            @Override
            public void onVideoSizeChanged(VideoSize videoSize) {
                if (videoSize != null && videoSize.width > 0 && videoSize.height > 0) {
                    videoW = videoSize.width;
                    videoH = videoSize.height;
                    if (!destroyed) applyVideoLayout();
                }
            }

            @Override
            public void onTracksChanged(TrackGroupArray trackGroups, TrackSelectionArray trackSelections) {
                if (subtitleView != null) subtitleView.clear();
            }
        });
        root.setOnClickListener(v -> {
            if (errorBox.getVisibility() == View.VISIBLE) return;
            if (osdVisible) hideOsd();
            else showOsd(true);
        });
        surface.setOnClickListener(v -> {
            if (errorBox.getVisibility() == View.VISIBLE) return;
            if (osdVisible) hideOsd();
            else showOsd(true);
        });
    }

    private void setupButtons() {
        btnPrev.setOnClickListener(v -> {
            if ("live".equals(kind)) zap(-1);
        });
        btnNext.setOnClickListener(v -> {
            if ("live".equals(kind)) zap(1);
        });
        btnPlay.setOnClickListener(v -> {
            togglePlay();
            scheduleHideOsd(6000);
        });
        btnRec.setOnClickListener(v -> toggleRecording());
        btnSettings.setOnClickListener(v -> openSettingsDialog());
        btnGoLive.setOnClickListener(v -> goLive());
        btnExit.setOnClickListener(v -> finish());
        btnRetry.setOnClickListener(v -> retry());
        btnExternal.setOnClickListener(v -> openExternal());
        osd.setOnClickListener(v -> hideOsd());
    }

    // ------------------------------------------------------------- aspect, tracks, speed, subtitles

    private static class TrackInfo {
        int renderer;
        int groupIndex;
        int trackIndex;
        String label;
    }

    /** Keeps the SurfaceView at the chosen aspect ratio: original, 16:9, 4:3 or fill (crop). */
    private void applyVideoLayout() {
        if (root == null || videoBox == null) return;
        int availW = root.getWidth();
        int availH = root.getHeight();
        if (availW <= 0 || availH <= 0) return;
        String aspect = prefs == null ? "original" : prefs.getPlayerAspect();
        boolean fill = "fill".equals(aspect);
        float ratio;
        if ("16:9".equals(aspect)) ratio = 16f / 9f;
        else if ("4:3".equals(aspect)) ratio = 4f / 3f;
        else ratio = (videoW > 0 && videoH > 0) ? (float) videoW / (float) videoH : (float) availW / (float) availH;
        if (ratio <= 0.01f || Float.isNaN(ratio)) ratio = 16f / 9f;
        int w;
        int h;
        float screenRatio = (float) availW / (float) availH;
        if (fill) {
            if (ratio >= screenRatio) { h = availH; w = Math.round(h * ratio); }
            else { w = availW; h = Math.round(w / ratio); }
        } else {
            if (ratio >= screenRatio) { w = availW; h = Math.round(w / ratio); }
            else { h = availH; w = Math.round(h * ratio); }
        }
        w = Math.max(1, w);
        h = Math.max(1, h);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoBox.getLayoutParams();
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            lp.gravity = Gravity.CENTER;
            videoBox.setLayoutParams(lp);
        }
    }

    private MappingTrackSelector.MappedTrackInfo mappedInfo() {
        if (player == null) return null;
        TrackSelector ts = player.getTrackSelector();
        if (ts instanceof MappingTrackSelector) return ((MappingTrackSelector) ts).getCurrentMappedTrackInfo();
        return null;
    }

    private List<TrackInfo> trackList(int type) {
        List<TrackInfo> out = new ArrayList<>();
        MappingTrackSelector.MappedTrackInfo info = mappedInfo();
        if (info == null) return out;
        for (int r = 0; r < info.getRendererCount(); r++) {
            if (info.getRendererType(r) != type) continue;
            TrackGroupArray groups = info.getTrackGroups(r);
            for (int g = 0; g < groups.length; g++) {
                TrackGroup grp = groups.get(g);
                for (int t = 0; t < grp.length; t++) {
                    if (info.getTrackSupport(r, g, t) == C.FORMAT_UNSUPPORTED_TYPE) continue;
                    TrackInfo ti = new TrackInfo();
                    ti.renderer = r;
                    ti.groupIndex = g;
                    ti.trackIndex = t;
                    ti.label = trackName(grp.getFormat(t), out.size() + 1);
                    out.add(ti);
                }
            }
        }
        return out;
    }

    private String trackName(Format f, int number) {
        String lang = f == null ? null : f.language;
        String name = "";
        if (lang != null && !lang.isEmpty() && !"und".equalsIgnoreCase(lang) && !"zxx".equalsIgnoreCase(lang)) {
            try {
                String dn = new Locale(lang).getDisplayLanguage(Loc.locale());
                if (dn != null && !dn.isEmpty() && !dn.equalsIgnoreCase(lang)) name = dn;
            } catch (Throwable ignored) { }
        }
        String fl = (f == null || f.label == null) ? "" : f.label.trim();
        if (!fl.isEmpty()) name = name.isEmpty() ? fl : name + " – " + fl;
        if (name.isEmpty()) name = Loc.s(R.string.ps_track_n, number);
        return name;
    }

    /** {renderer, groupIndex, trackIndex} of the current selection of this track type, or null. */
    private int[] selectedTrack(int type) {
        if (player == null) return null;
        MappingTrackSelector.MappedTrackInfo info = mappedInfo();
        TrackSelectionArray arr = player.getCurrentTrackSelections();
        if (info == null || arr == null) return null;
        for (int r = 0; r < info.getRendererCount() && r < arr.length; r++) {
            if (info.getRendererType(r) != type) continue;
            TrackSelection sel = arr.get(r);
            if (sel == null || sel.length() == 0) continue;
            TrackGroupArray groups = info.getTrackGroups(r);
            TrackGroup tg = sel.getTrackGroup();
            Format f0 = sel.getFormat(0);
            for (int g = 0; g < groups.length; g++) {
                if (groups.get(g) == tg) {
                    int t = f0 == null ? -1 : tg.indexOf(f0);
                    if (t >= 0) return new int[]{r, g, t};
                }
            }
        }
        return null;
    }

    private boolean textDisabled(int renderer) {
        if (player == null) return false;
        TrackSelector ts = player.getTrackSelector();
        if (ts instanceof DefaultTrackSelector) {
            return ((DefaultTrackSelector) ts).getParameters().getRendererDisabled(renderer);
        }
        return false;
    }

    private void applyTrack(TrackInfo t, boolean disable) {
        try {
            if (player == null) return;
            TrackSelector ts = player.getTrackSelector();
            if (!(ts instanceof DefaultTrackSelector)) return;
            DefaultTrackSelector dts = (DefaultTrackSelector) ts;
            MappingTrackSelector.MappedTrackInfo info = mappedInfo();
            if (info == null) return;
            DefaultTrackSelector.ParametersBuilder pb = dts.getParameters().buildUpon();
            if (disable) {
                for (int r = 0; r < info.getRendererCount(); r++) {
                    if (info.getRendererType(r) == C.TRACK_TYPE_TEXT) {
                        pb.setRendererDisabled(r, true);
                        pb.clearSelectionOverrides(r);
                    }
                }
            } else if (t != null) {
                TrackGroupArray groups = info.getTrackGroups(t.renderer);
                pb.setRendererDisabled(t.renderer, false);
                pb.setSelectionOverride(t.renderer, groups, new DefaultTrackSelector.SelectionOverride(t.groupIndex, t.trackIndex));
            }
            dts.setParameters(pb);
        } catch (Throwable ignored) { }
    }

    private static String speedLabel(float v) {
        if (v == 0.5f) return "0.5×";
        if (v == 0.75f) return "0.75×";
        if (v == 1f) return "1×";
        if (v == 1.25f) return "1.25×";
        if (v == 1.5f) return "1.5×";
        if (v == 2f) return "2×";
        return v + "×";
    }

    private static String aspectLabel(String aspect) {
        if ("16:9".equals(aspect)) return "16:9";
        if ("4:3".equals(aspect)) return "4:3";
        if ("fill".equals(aspect)) return Loc.s(R.string.ps_aspect_fill);
        return Loc.s(R.string.ps_aspect_original);
    }

    private String currentAudioName(List<TrackInfo> list) {
        int[] sel = selectedTrack(C.TRACK_TYPE_AUDIO);
        if (sel != null) {
            for (TrackInfo t : list) {
                if (t.renderer == sel[0] && t.groupIndex == sel[1] && t.trackIndex == sel[2]) return t.label;
            }
            for (TrackInfo t : list) {
                if (t.renderer == sel[0] && t.groupIndex == sel[1]) return t.label;
            }
        }
        return list.isEmpty() ? Loc.s(R.string.ps_off) : list.get(0).label;
    }

    private String currentSubtitleName(List<TrackInfo> list) {
        int[] sel = selectedTrack(C.TRACK_TYPE_TEXT);
        if (sel != null && !textDisabled(sel[0])) {
            for (TrackInfo t : list) {
                if (t.renderer == sel[0] && t.groupIndex == sel[1] && t.trackIndex == sel[2]) return t.label;
            }
            for (TrackInfo t : list) {
                if (t.renderer == sel[0] && t.groupIndex == sel[1]) return t.label;
            }
        }
        return Loc.s(R.string.ps_off);
    }

    private void openSettingsDialog() {
        if (player == null || destroyed) return;
        ui.removeCallbacks(hideOsdTask);
        final List<String> labels = new ArrayList<>();
        final List<Integer> actions = new ArrayList<>();
        final List<TrackInfo> audio = trackList(C.TRACK_TYPE_AUDIO);
        if (audio.size() > 1) {
            labels.add(Loc.s(R.string.ps_audio) + ": " + currentAudioName(audio));
            actions.add(1);
        }
        final List<TrackInfo> subs = trackList(C.TRACK_TYPE_TEXT);
        if (!subs.isEmpty()) {
            labels.add(Loc.s(R.string.ps_subtitle) + ": " + currentSubtitleName(subs));
            actions.add(2);
        }
        labels.add(Loc.s(R.string.ps_aspect) + ": " + aspectLabel(prefs.getPlayerAspect()));
        actions.add(3);
        if (isProgressKind()) {
            labels.add(Loc.s(R.string.ps_speed) + ": " + speedLabel(playSpeed));
            actions.add(4);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(R.string.ps_title)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    int a = actions.get(which);
                    if (a == 1) showAudioDialog(audio);
                    else if (a == 2) showSubtitleDialog(subs);
                    else if (a == 3) showAspectDialog();
                    else if (a == 4) showSpeedDialog();
                })
                .setNegativeButton(R.string.ps_close, null);
        b.setOnDismissListener(d -> {
            if (!destroyed && osdVisible) scheduleHideOsd(4000);
        });
        b.show();
    }

    private void showAudioDialog(final List<TrackInfo> list) {
        final String[] names = new String[list.size()];
        int checked = 0;
        int[] sel = selectedTrack(C.TRACK_TYPE_AUDIO);
        for (int i = 0; i < list.size(); i++) {
            TrackInfo t = list.get(i);
            names[i] = t.label;
            if (sel != null && t.renderer == sel[0] && t.groupIndex == sel[1] && t.trackIndex == sel[2]) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.ps_audio)
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    d.dismiss();
                    applyTrack(list.get(which), false);
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    private void showSubtitleDialog(final List<TrackInfo> list) {
        final String[] names = new String[list.size() + 1];
        names[0] = Loc.s(R.string.ps_off);
        int checked = 0;
        int[] sel = selectedTrack(C.TRACK_TYPE_TEXT);
        boolean on = sel != null && !textDisabled(sel[0]);
        for (int i = 0; i < list.size(); i++) {
            TrackInfo t = list.get(i);
            names[i + 1] = t.label;
            if (on && sel != null && t.renderer == sel[0] && t.groupIndex == sel[1] && t.trackIndex == sel[2]) checked = i + 1;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.ps_subtitle)
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    d.dismiss();
                    if (which == 0) {
                        applyTrack(null, true);
                        if (subtitleView != null) subtitleView.clear();
                    } else {
                        applyTrack(list.get(which - 1), false);
                    }
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    private void showAspectDialog() {
        final String[] values = {"original", "16:9", "4:3", "fill"};
        final String[] labels = {
                Loc.s(R.string.ps_aspect_original), "16:9", "4:3", Loc.s(R.string.ps_aspect_fill)
        };
        String cur = prefs.getPlayerAspect();
        int checked = 0;
        for (int i = 0; i < values.length; i++) if (values[i].equals(cur)) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(R.string.ps_aspect)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    prefs.setPlayerAspect(values[which]);
                    applyVideoLayout();
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    private void showSpeedDialog() {
        final float[] values = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
        final String[] labels = {"0.5×", "0.75×", "1×", "1.25×", "1.5×", "2×"};
        int checked = 2;
        for (int i = 0; i < values.length; i++) if (values[i] == playSpeed) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(R.string.ps_speed)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    playSpeed = values[which];
                    if (player != null) player.setPlaybackParameters(new PlaybackParameters(playSpeed));
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    /** Subtitle text overlay for the current cues. */
    private static class SubtitleOverlay extends TextView implements TextOutput {
        SubtitleOverlay(Context context) {
            super(context);
            setTextColor(0xFFFFFFFF);
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            setGravity(Gravity.CENTER);
            setLineSpacing(0, 1.15f);
            setShadowLayer(4f, 1f, 1f, 0xFF000000);
            setBackgroundColor(0x66000000);
            setPadding(16, 8, 16, 8);
            setMaxLines(4);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void clear() {
            setText("");
            setVisibility(GONE);
        }

        @Override
        public void onCues(java.util.List<Cue> cues) {
            if (cues == null || cues.isEmpty()) {
                clear();
                return;
            }
            StringBuilder sb = new StringBuilder();
            for (Cue c : cues) {
                if (c == null || c.text == null) continue;
                String t = c.text.toString().trim();
                if (t.isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(t);
            }
            if (sb.length() == 0) {
                clear();
                return;
            }
            setText(sb.toString());
            setVisibility(VISIBLE);
        }
    }

    // ------------------------------------------------------------- playback

    private void loadChannelsAndPlay() {
        final String wantedId = curId;
        final String wantedTitle = title;
        final String wantedCat = catId;
        final List<String> hidden = lockHidden ? prefs.getHiddenCats() : Collections.emptyList();
        final List<String> countries = prefs.getCountryFilter();
        exec.execute(() -> {
            ArrayList<Models.LiveChannel> list = null;
            // Never start a channel of a locked (hidden) category, e.g. from a reminder notification.
            Models.LiveChannel wantedCh = null;
            try { wantedCh = Catalog.liveById(PlayerActivity.this, wantedId); } catch (Throwable ignored) { }
            if (wantedCh != null && hiddenForPlayback(hidden, wantedCh.catId)) {
                ui.post(() -> {
                    if (!destroyed) {
                        Toast.makeText(PlayerActivity.this, Loc.s(R.string.m_this_channel_is_hidden_by_the_parent), Toast.LENGTH_LONG).show();
                        finish();
                    }
                });
                return;
            }
            boolean useFav = FAV_ID.equals(wantedCat);
            // Optional comfort setting: zap only through the favourites when the current channel is one.
            if (!useFav && prefs.isZapFavorites()) {
                for (Models.LiveChannel ch : prefs.getFavorites()) {
                    if (ch.id.equals(wantedId) && !hiddenForPlayback(hidden, ch.catId)
                            && (countries.isEmpty() || countries.contains(Catalog.countryOf(ch.name)))) { useFav = true; break; }
                }
            }
            boolean useDb = false;
            String dbCat = null;
            int dbTotal = 0;
            int dbIndex = 0;
            int dbOrd = 0;
            Models.LiveChannel dbFirst = null;
            if (useFav) {
                list = favoritesForPlayback(hidden, countries);
            } else {
                try {
                    dbCat = (CAT_ALL.equals(wantedCat) || wantedCat == null || wantedCat.isEmpty()) ? null : wantedCat;
                    int total = Catalog.countItems(PlayerActivity.this, Catalog.TYPE_LIVE, dbCat, hidden, countries);
                    int[] loc = Catalog.locateLive(PlayerActivity.this, dbCat, hidden, wantedId, countries);
                    Models.LiveChannel lc = loc == null ? null : Catalog.liveById(PlayerActivity.this, wantedId);
                    if (total > 0 && loc != null && lc != null) {
                        useDb = true;
                        dbTotal = total;
                        dbIndex = loc[0];
                        dbOrd = loc[1];
                        dbFirst = lc;
                    }
                } catch (Exception ignored) { }
            }
            final ArrayList<Models.LiveChannel> fl = list;
            final boolean fUseDb = useDb;
            final String fDbCat = dbCat;
            final int fDbTotal = dbTotal;
            final int fDbIndex = dbIndex;
            final int fDbOrd = dbOrd;
            final Models.LiveChannel fDbFirst = dbFirst;
            ui.post(() -> {
                if (destroyed) return;
                channels.clear();
                zapDb = fUseDb;
                zapFav = !fUseDb && fl != null;
                zapCatId = fDbCat;
                zapHiddenCats = hidden;
                zapCountries = countries;
                zapTotal = fDbTotal;
                zapOrd = fDbOrd;
                currentCh = fDbFirst;
                index = -1;
                if (fUseDb) {
                    index = fDbIndex;
                } else {
                    if (fl != null) channels.addAll(fl);
                    for (int i = 0; i < channels.size(); i++) {
                        if (channels.get(i).id.equals(wantedId)) {
                            index = i;
                            break;
                        }
                    }
                    if (index < 0) {
                        Models.LiveChannel lc = new Models.LiveChannel();
                        lc.id = wantedId;
                        lc.name = wantedTitle.isEmpty() ? Loc.s(R.string.m_channel_2) : wantedTitle;
                        channels.clear();
                        channels.add(lc);
                        index = 0;
                        zapDb = false;
                        zapFav = false;
                        currentCh = lc;
                    }
                }
                playCurrent();
            });
        });
    }

    private int channelCount() {
        return zapDb ? zapTotal : channels.size();
    }

    private Models.LiveChannel currentChannel() {
        if (zapDb) return currentCh;
        return index >= 0 && index < channels.size() ? channels.get(index) : null;
    }

    /** Remembers the running live channel and its zapping list so the next start can continue. */
    private void rememberLastChannel(Models.LiveChannel ch) {
        if (ch == null || ch.id == null || ch.id.isEmpty()) return;
        String c;
        if (zapDb) c = (zapCatId == null || zapCatId.isEmpty()) ? CAT_ALL : zapCatId;
        else if (zapFav) c = FAV_ID;
        else c = (catId == null || catId.isEmpty()) ? CAT_ALL : catId;
        prefs.setLastChannel(ch.id, ch.name, ch.logo, c);
    }

    /** True when this live category is hidden by the parental lock (no zapping into it). */
    private static boolean hiddenForPlayback(List<String> hidden, String channelCat) {
        return channelCat != null && !channelCat.isEmpty() && hidden.contains("live:" + channelCat);
    }

    /** Playable favourites (visible categories) with their catch-up days filled in. */
    private ArrayList<Models.LiveChannel> favoritesForPlayback(List<String> hidden, List<String> countries) {
        ArrayList<Models.LiveChannel> favs = new ArrayList<>();
        boolean needArchive = false;
        for (Models.LiveChannel ch : prefs.getFavorites()) {
            if (hiddenForPlayback(hidden, ch.catId)) continue;
            if (countries != null && !countries.isEmpty() && !countries.contains(Catalog.countryOf(ch.name))) continue;
            if (ch.archiveDays < 0) needArchive = true;
            favs.add(ch);
        }
        if (needArchive) fillArchiveDays(favs);
        return favs;
    }

    /** Favourites saved by older versions have no archive days: look them up once in the local catalog. */
    private void fillArchiveDays(ArrayList<Models.LiveChannel> favs) {
        List<String> missing = new ArrayList<>();
        for (Models.LiveChannel ch : favs) {
            if (ch.archiveDays < 0) missing.add(ch.id);
        }
        if (missing.isEmpty()) return;
        Map<String, Integer> archive;
        try {
            archive = Catalog.liveArchiveDaysFor(PlayerActivity.this, missing);
        } catch (Exception ignored) {
            archive = new HashMap<>();
        }
        for (Models.LiveChannel ch : favs) {
            if (ch.archiveDays < 0) {
                Integer days = archive.get(ch.id);
                ch.archiveDays = days == null ? 0 : days;
            }
        }
    }

    private void playCurrent() {
        Models.LiveChannel ch = currentChannel();
        if (destroyed || index < 0 || ch == null) return;
        curId = ch.id;
        rememberLastChannel(ch);
        timeshift = false;
        tsPending = false;
        tsGen++;
        osdBadge.setText("LIVE");
        btnGoLive.setVisibility(View.GONE);
        osdHint.setText(liveHint());
        osdTitle.setText(ch.name);
        final String baseSub = Loc.s(R.string.m_channel) + (index + 1) + " / " + channelCount();
        osdSub.setText(baseSub + (RecordingService.isRecording() ? Loc.s(R.string.m_recording_3) : ""));
        boolean hls = "m3u8".equalsIgnoreCase(LIVE_EXTS[liveAlt]);
        String url = api.streamUrl("live", ch.id, LIVE_EXTS[liveAlt]);
        playUrl(url, 0, hls);
        updateRecIcon();
        showOsd(true);
        fetchEpg(ch.id, baseSub);
    }

    private void playSingle() {
        String url;
        boolean hls = false;
        if ("local".equals(kind)) {
            url = Uri.fromFile(new File(localPath)).toString();
        } else if ("catchup".equals(kind)) {
            url = api.catchUpUrl(curId, startStr, durMin);
        } else {
            String e = ext.isEmpty() ? "mp4" : ext;
            url = api.streamUrl(kind, curId, e);
            hls = "m3u8".equalsIgnoreCase(e);
        }
        playUrl(url, resumePos, hls);
    }

    private void playUrl(String url, long seekMs, boolean hls) {
        if (destroyed || player == null) return;
        lastUrl = url == null ? "" : url;
        ui.removeCallbacks(numTask);
        numBuf.setLength(0);
        prepared = false;
        errorBox.setVisibility(View.GONE);
        buffering.setVisibility(View.VISIBLE);
        ui.removeCallbacks(loadTimeoutTask);
        ui.removeCallbacks(reconnectTask);
        try {
            MediaSource ms;
            if (hls) {
                ms = new HlsMediaSource.Factory(dsFactory).createMediaSource(MediaItem.fromUri(Uri.parse(url)));
            } else {
                ms = new ProgressiveMediaSource.Factory(dsFactory, new DefaultExtractorsFactory())
                        .createMediaSource(MediaItem.fromUri(Uri.parse(url)));
            }
            player.setMediaSource(ms);
            if (seekMs > 0) player.seekTo(seekMs);
            player.setPlayWhenReady(true);
            player.prepare();
        } catch (Throwable t) {
            showError(Loc.s(R.string.m_the_stream_could_not_be_loaded_nchec), true);
            return;
        }
        ui.postDelayed(loadTimeoutTask, LOAD_TIMEOUT_MS);
    }

    private void onPrepared() {
        ui.removeCallbacks(loadTimeoutTask);
        ui.removeCallbacks(reconnectTask);
        buffering.setVisibility(View.GONE);
        if (!prepared) {
            prepared = true;
            liveRetries = 0;
            serverFallbackTried = false;
            scheduleHideOsd(4500);
            if (isProgressKind()) {
                ui.removeCallbacks(progressTask);
                ui.postDelayed(progressTask, 3000);
            }
            if (player != null) {
                VideoSize vs = player.getVideoSize();
                if (vs != null && vs.width > 0 && vs.height > 0) {
                    videoW = vs.width;
                    videoH = vs.height;
                }
                if (isProgressKind() && playSpeed != 1f) player.setPlaybackParameters(new PlaybackParameters(playSpeed));
            }
            applyVideoLayout();
        }
        updatePlayIcon();
    }

    private void onPlaybackError(PlaybackException error) {
        buffering.setVisibility(View.GONE);
        if ("live".equals(kind)) {
            if (timeshift) {
                // Pausing live TV is not possible for this channel: continue with the live stream.
                Toast.makeText(this, Loc.s(R.string.m_live_pause_is_not_available_for_this), Toast.LENGTH_LONG).show();
                liveAlt = 0;
                liveRetries = 0;
                serverFallbackTried = false;
                playCurrent();
                return;
            }
            if (liveAlt + 1 < LIVE_EXTS.length) {
                liveAlt++;
                liveRetries = 0;
                playCurrent();
                return;
            }
            if (liveRetries < 2) {
                if (!serverFallbackTried && prefs.isDirect() && prefs.getDirectServers().size() > 1) {
                    // The active provider server may be down: check the account API in the background
                    // (it switches to the next working server) and then play from there.
                    serverFallbackTried = true;
                    checkServerFallback(true, error);
                    return;
                }
                liveRetries++;
                ui.removeCallbacks(reconnectTask);
                ui.postDelayed(reconnectTask, 1500);
                return;
            }
        }
        boolean formatError = error != null && isFormatError(error);
        if (!"live".equals(kind) && !formatError && !serverFallbackTried
                && prefs.isDirect() && prefs.getDirectServers().size() > 1) {
            // Movie, series or catch-up: try the next saved server once when the active one is down.
            serverFallbackTried = true;
            checkServerFallback(false, error);
            return;
        }
        showPlaybackErrorFinal(error, formatError);
    }

    /** Final error box after all retries and server fallback attempts failed. */
    private void showPlaybackErrorFinal(PlaybackException error, boolean formatError) {
        String msg = formatError
                ? Loc.s(R.string.m_the_app_cannot_play_this_video_forma)
                : Loc.s(R.string.m_the_stream_could_not_be_loaded_nchec);
        showError(msg, true);
    }

    /**
     * Direct mode with several servers: asks the provider API in the background whether the active
     * server still answers. If not, Api switches to the next working server automatically and the
     * stream starts again from there; without a switch the normal retry/error path continues.
     */
    private void checkServerFallback(final boolean livePlayback, final PlaybackException error) {
        if (serverCheckRunning || destroyed) return;
        final String wantId = curId;
        final String wantKind = kind;
        final int before = prefs.getDirectActiveIndex();
        serverCheckRunning = true;
        ui.removeCallbacks(loadTimeoutTask);
        ui.removeCallbacks(reconnectTask);
        buffering.setVisibility(View.VISIBLE);
        exec.execute(() -> {
            boolean didSwitch = false;
            try {
                api.ping(prefs.getServer(), prefs.getToken());
                didSwitch = prefs.getDirectActiveIndex() != before;
            } catch (Throwable ignored) { }
            final boolean switched = didSwitch;
            ui.post(() -> {
                serverCheckRunning = false;
                if (destroyed || !wantId.equals(curId) || !wantKind.equals(kind)) return;
                if (switched) {
                    serverFallbackTried = true;
                    liveAlt = 0;
                    liveRetries = 0;
                    buffering.setVisibility(View.VISIBLE);
                    if (livePlayback) {
                        playCurrent();
                    } else {
                        playSingle();
                        showOsd(true);
                    }
                } else if (livePlayback && liveRetries < 2) {
                    liveRetries++;
                    ui.postDelayed(reconnectTask, 1500);
                } else {
                    showPlaybackErrorFinal(error, error != null && isFormatError(error));
                }
            });
        });
    }

    /** Codec or container problems: an external player may handle the stream. */
    private static boolean isFormatError(PlaybackException e) {
        int c = e.errorCode;
        return c == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                || c == PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED
                || c == PlaybackException.ERROR_CODE_DECODING_FAILED
                || c == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES
                || c == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
                || c == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                || c == PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED;
    }

    private void onEnded() {
        if ("live".equals(kind)) {
            if (timeshift) {
                Toast.makeText(this, Loc.s(R.string.m_the_programme_has_ended_back_to_live), Toast.LENGTH_SHORT).show();
                liveAlt = 0;
                liveRetries = 0;
                playCurrent();
                return;
            }
            onPlaybackError(null);
            return;
        }
        resumePos = 0;
        if (isProgressKind()) {
            prefs.removeProgress(kind, curId);
            // "Erneut versuchen" starts from the beginning: drop the old "Weiter ab ..." label.
            osdSub.setText("movie".equals(kind) ? Loc.s(R.string.m_movie_3) : Loc.s(R.string.m_series_4));
        }
        showError(Loc.s(R.string.m_playback_ended), false);
    }

    private void showError(String msg, boolean allowExternal) {
        ui.removeCallbacks(loadTimeoutTask);
        ui.removeCallbacks(reconnectTask);
        buffering.setVisibility(View.GONE);
        hideOsd();
        tvError.setText(msg);
        btnExternal.setVisibility(allowExternal && isHttpUrl(lastUrl) ? View.VISIBLE : View.GONE);
        errorBox.setVisibility(View.VISIBLE);
        btnRetry.requestFocus();
    }

    private void retry() {
        errorBox.setVisibility(View.GONE);
        serverFallbackTried = false;
        if ("live".equals(kind)) {
            liveAlt = 0;
            liveRetries = 0;
            playCurrent();
        } else {
            playSingle();
            showOsd(true);
        }
    }

    private static boolean isHttpUrl(String u) {
        return u != null && (u.startsWith("http://") || u.startsWith("https://"));
    }

    /** Opens the current stream in another installed player (for formats ExoPlayer cannot decode). */
    private void openExternal() {
        if (!isHttpUrl(lastUrl)) {
            Toast.makeText(this, Loc.s(R.string.m_this_recording_does_not_need_another), Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(Uri.parse(lastUrl), "video/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, Loc.s(R.string.m_no_other_player_found), Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Toast.makeText(this, Loc.s(R.string.m_the_other_player_could_not_be_opened), Toast.LENGTH_LONG).show();
        }
    }

    private void zap(int delta) {
        int total = channelCount();
        if (total < 2) {
            showOsd(true);
            return;
        }
        if (zapDb) {
            int step = delta >= 0 ? 1 : -1;
            int newIndex = (index + step + total) % total;
            Models.LiveChannel ch = dbChannelAt(newIndex, step);
            if (ch != null) switchToDbChannel(newIndex, ch);
            return;
        }
        switchChannel((index + delta + total) % total);
    }

    /** Channel at a position of the SQLite zapping list; step is +1/-1 for neighbour zapping or 0 for a jump. */
    private Models.LiveChannel dbChannelAt(int newIndex, int step) {
        int total = channelCount();
        Models.LiveChannel ch;
        if (newIndex == 0) {
            ch = Catalog.liveEdge(this, zapCatId, zapHiddenCats, false, zapCountries);
        } else if (newIndex == total - 1) {
            ch = Catalog.liveEdge(this, zapCatId, zapHiddenCats, true, zapCountries);
        } else if (step != 0) {
            // Fast keyset lookup: next/previous channel by order number (no full list in memory).
            ch = Catalog.liveNeighbor(this, zapCatId, zapHiddenCats, zapOrd, step, zapCountries);
        } else {
            ch = Catalog.liveAt(this, zapCatId, zapHiddenCats, newIndex, zapCountries);
        }
        if (ch == null) ch = Catalog.liveAt(this, zapCatId, zapHiddenCats, newIndex, zapCountries);
        return ch;
    }

    private void switchToDbChannel(int newIndex, Models.LiveChannel ch) {
        if (index >= 0 && index != newIndex) lastChannelIndex = index;
        index = newIndex;
        currentCh = ch;
        zapOrd = ch.ord;
        liveAlt = 0;
        liveRetries = 0;
        serverFallbackTried = false;
        timeshift = false;
        playCurrent();
    }

    private void switchChannel(int newIndex) {
        int total = channelCount();
        if (newIndex < 0 || newIndex >= total) return;
        if (zapDb) {
            if (newIndex == index && !timeshift) {
                showOsd(true);
                return;
            }
            Models.LiveChannel ch = dbChannelAt(newIndex, 0);
            if (ch != null) switchToDbChannel(newIndex, ch);
            return;
        }
        if (newIndex == index && !timeshift) {
            showOsd(true);
            return;
        }
        if (index >= 0 && index != newIndex) lastChannelIndex = index;
        index = newIndex;
        liveAlt = 0;
        liveRetries = 0;
        serverFallbackTried = false;
        timeshift = false;
        playCurrent();
    }

    private void goLive() {
        if (!"live".equals(kind) || !timeshift) return;
        liveAlt = 0;
        liveRetries = 0;
        serverFallbackTried = false;
        timeshift = false;
        playCurrent();
    }

    // ------------------------------------------------------------- channel numbers / live pause

    private static int digitOf(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) return keyCode - KeyEvent.KEYCODE_0;
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) return keyCode - KeyEvent.KEYCODE_NUMPAD_0;
        return -1;
    }

    /** Remote number keys: type a channel number, or 0 alone for the previous channel. */
    private void handleDigit(int d) {
        if (!"live".equals(kind)) return;
        if (numBuf.length() >= 6) numBuf.setLength(0);
        numBuf.append(d);
        ui.removeCallbacks(numTask);
        showOsd(false);
        osdSub.setText(Loc.s(R.string.select_channel_n, numBuf));
        ui.postDelayed(numTask, 1200);
    }

    private void commitChannelNumber() {
        if (numBuf.length() == 0) return;
        String txt = numBuf.toString();
        numBuf.setLength(0);
        int n;
        try {
            n = Integer.parseInt(txt);
        } catch (Exception e) {
            n = -1;
        }
        int total = channelCount();
        if (n == 0) {
            if (lastChannelIndex >= 0 && lastChannelIndex < total && lastChannelIndex != index) {
                switchChannel(lastChannelIndex);
            } else {
                Toast.makeText(this, Loc.s(R.string.m_no_previous_channel), Toast.LENGTH_SHORT).show();
                osdSub.setText(Loc.s(R.string.m_channel) + (index + 1) + " / " + total);
                scheduleHideOsd(3000);
            }
            return;
        }
        if (n >= 1 && n <= total) {
            switchChannel(n - 1);
        } else {
            Toast.makeText(this, Loc.s(R.string.channel_not_exist, n), Toast.LENGTH_SHORT).show();
            osdSub.setText(Loc.s(R.string.m_channel) + (index + 1) + " / " + total);
            scheduleHideOsd(3000);
        }
    }

    /**
     * Live pause with the provider's timeshift archive: plays the running programme from the
     * archive (same position as live), so pause and 10-second jumps work. Needs catch-up (tv_archive).
     */
    private void startTimeshift() {
        if (!"live".equals(kind) || timeshift || tsPending || destroyed || index < 0) return;
        final Models.LiveChannel ch = currentChannel();
        if (ch == null) return;
        if (ch.archiveDays <= 0) {
            Toast.makeText(this, Loc.s(R.string.m_this_channel_does_not_support_live_p), Toast.LENGTH_LONG).show();
            return;
        }
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        final long day = c.getTimeInMillis();
        final long now = System.currentTimeMillis();
        final String base = prefs.getServer();
        final String token = prefs.getToken();
        final String cid = ch.id;
        tsPending = true;
        final int gen = ++tsGen;
        Toast.makeText(this, Loc.s(R.string.m_preparing_live_pause), Toast.LENGTH_SHORT).show();
        exec.execute(() -> {
            try {
                JSONObject r = api.epgCached(base, token, day / 1000L, (day + DAY_MS) / 1000L, cid, "ts_" + cid + "_" + (day / 1000L));
                JSONObject chs = r.optJSONObject("channels");
                JSONArray arr = chs == null ? null : chs.optJSONArray(cid);
                long ps = 0, pe = 0;
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        if (o == null) continue;
                        long s = o.optLong("s", 0), e = o.optLong("e", 0);
                        if (s > 0 && s < 100000000000L) s *= 1000L;
                        if (e > 0 && e < 100000000000L) e *= 1000L;
                        if (s <= now && e > now) { ps = s; pe = e; break; }
                    }
                }
                final long fps = ps, fpe = pe;
                ui.post(() -> {
                    if (gen != tsGen) return;
                    tsPending = false;
                    Models.LiveChannel nowCh = currentChannel();
                    if (destroyed || nowCh == null || !nowCh.id.equals(cid)) return;
                    if (fps <= 0 || fpe <= fps) {
                        Toast.makeText(PlayerActivity.this, Loc.s(R.string.m_live_pause_not_available_no_programm), Toast.LENGTH_LONG).show();
                        return;
                    }
                    String tsStart = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).format(new Date(fps));
                    int tsDur = (int) Math.max(1, (fpe - fps) / 60000L);
                    long pos = Math.max(0, Math.min(fpe - fps - 2000L, System.currentTimeMillis() - fps));
                    timeshift = true;
                    osdBadge.setText("TIMESHIFT");
                    osdHint.setText(tsHint());
                    btnGoLive.setVisibility(View.VISIBLE);
                    String url = api.catchUpUrl(cid, tsStart, tsDur);
                    playUrl(url, pos, false);
                    fetchEpg(cid, Loc.s(R.string.m_live_pause) + " · " + Loc.s(R.string.m_channel) + (index + 1) + " / " + channelCount());
                    showOsd(true);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (gen != tsGen) return;
                    tsPending = false;
                    if (!destroyed) Toast.makeText(PlayerActivity.this, Loc.s(R.string.m_live_pause_is_not_available_for_this), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void seek(int deltaMs) {
        if (!prepared || player == null) return;
        if ("live".equals(kind) && !timeshift) return;
        long dur = player.getDuration();
        long pos = player.getCurrentPosition() + deltaMs;
        if (pos < 0) pos = 0;
        if (dur != C.TIME_UNSET && dur > 0 && pos > dur) pos = dur;
        player.seekTo(pos);
    }

    private void togglePlay() {
        if ("live".equals(kind) && !timeshift) {
            if (!prepared) return;
            startTimeshift();
            return;
        }
        if (!prepared || player == null) return;
        if (player.isPlaying()) player.setPlayWhenReady(false);
        else player.setPlayWhenReady(true);
        updatePlayIcon();
    }

    private void updatePlayIcon() {
        if (btnPlay == null || player == null) return;
        btnPlay.setImageResource(player.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    // ------------------------------------------------------------- progress

    private boolean isProgressKind() {
        return "movie".equals(kind) || "series".equals(kind);
    }

    private void saveProgress() {
        if (!isProgressKind() || !prepared || player == null || prefs == null) return;
        long dur = player.getDuration();
        if (dur == C.TIME_UNSET || dur <= 0) return;
        long pos = player.getCurrentPosition();
        if (pos < 2000) return;
        if (pos >= dur - RESUME_END_MARGIN_MS) {
            prefs.removeProgress(kind, curId);
            return;
        }
        prefs.saveProgress(kind, curId, ext, title, logo, pos, dur, seriesId, seriesName, catId);
    }

    private static String fmt(long ms) {
        long total = Math.max(0, ms / 1000);
        long h = total / 3600;
        long m = (total % 3600) / 60;
        long s = total % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    // ------------------------------------------------------------- recording

    private void updateRecIcon() {
        if (btnRec == null || !"live".equals(kind)) return;
        btnRec.setImageResource(RecordingService.isRecording() ? R.drawable.ic_rec_on : R.drawable.ic_rec);
    }

    private void toggleRecording() {
        if (!"live".equals(kind) || destroyed) return;
        if (RecordingService.isRecording()) {
            startService(new Intent(this, RecordingService.class).setAction(RecordingService.ACTION_STOP));
            Toast.makeText(this, Loc.s(R.string.m_recording_stopped), Toast.LENGTH_SHORT).show();
        } else {
            Models.LiveChannel ch = currentChannel();
            if (ch == null) return;
            requestNotifPermission();
            try {
                RecordingService.start(this, api.streamUrl("live", ch.id, "ts"), api.streamUrl("live", ch.id, "m3u8"),
                        ch.name, 0);
                Toast.makeText(this, Loc.s(R.string.m_recording_started) + ch.name, Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, Loc.s(R.string.m_recording_could_not_be_started), Toast.LENGTH_LONG).show();
            }
        }
        ui.removeCallbacks(recIconTask);
        ui.postDelayed(recIconTask, 400);
        ui.postDelayed(recIconTask, 1500);
    }

    /** Android 13+: ask for the notification permission so the recording notification with "Stopp" is visible. */
    private void requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 78);
                }
            } catch (Throwable ignored) { }
        }
    }

    // ------------------------------------------------------------- EPG in OSD

    private void fetchEpg(final String streamId, final String baseSub) {
        exec.execute(() -> {
            final String epg = loadEpgText(streamId);
            if (epg.isEmpty()) return;
            ui.post(() -> {
                if (destroyed || !"live".equals(kind)) return;
                Models.LiveChannel ch = currentChannel();
                if (ch != null && ch.id.equals(streamId)) {
                    osdSub.setText(baseSub + "   ·   " + epg);
                }
            });
        });
    }

    private String loadEpgText(String streamId) {
        try {
            if (prefs.isDirect()) {
                long nowSec = System.currentTimeMillis() / 1000L;
                JSONObject r = DirectEpg.window(PlayerActivity.this, api,
                        nowSec - 6L * 3600L, nowSec + 36L * 3600L, streamId, false);
                JSONObject chs = r.optJSONObject("channels");
                JSONArray arr = chs == null ? null : chs.optJSONArray(streamId);
                String local = nowNextText(arr, nowSec);
                if (!local.isEmpty()) return local;
            }
            Map<String, String> params = new HashMap<>();
            params.put("stream_id", streamId);
            params.put("limit", "2");
            JSONObject r = api.xtream(prefs.getServer(), prefs.getToken(), "get_short_epg", params);
            JSONArray arr = r.optJSONArray("epg_listings");
            if (arr == null || arr.length() == 0) return "";
            JSONObject e0 = arr.optJSONObject(0);
            String t1 = Models.decodeMaybeBase64(e0 == null ? "" : e0.optString("title", ""));
            StringBuilder sb = new StringBuilder();
            if (!t1.isEmpty()) sb.append(Loc.s(R.string.m_now)).append(t1);
            if (arr.length() > 1) {
                JSONObject e1 = arr.optJSONObject(1);
                String t2 = Models.decodeMaybeBase64(e1 == null ? "" : e1.optString("title", ""));
                if (!t2.isEmpty()) {
                    if (sb.length() > 0) sb.append("   ·   ");
                    sb.append(Loc.s(R.string.m_next_2)).append(t2);
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Formats current and next programme from the local Xtream/XMLTV window. */
    private static String nowNextText(JSONArray arr, long nowSec) {
        if (arr == null || arr.length() == 0) return "";
        long curStart = Long.MIN_VALUE;
        String curTitle = "";
        long nextStart = Long.MAX_VALUE;
        String nextTitle = "";
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            long s = o.optLong("s", 0);
            long e = o.optLong("e", 0);
            String t = o.optString("t", "");
            if (t.isEmpty()) continue;
            if (s <= nowSec && (e <= 0 || nowSec < e)) {
                if (s > curStart) {
                    curStart = s;
                    curTitle = t;
                }
            } else if (s > nowSec && s < nextStart) {
                nextStart = s;
                nextTitle = t;
            }
        }
        if (!curTitle.isEmpty() && !nextTitle.isEmpty() && nextStart < curStart) nextTitle = "";
        StringBuilder sb = new StringBuilder();
        if (!curTitle.isEmpty()) sb.append(Loc.s(R.string.m_now)).append(curTitle);
        if (!nextTitle.isEmpty()) {
            if (sb.length() > 0) sb.append("   ·   ");
            sb.append(Loc.s(R.string.m_next_2)).append(nextTitle);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------- OSD/keys

    private void showOsd(boolean autoHide) {
        if (errorBox.getVisibility() == View.VISIBLE) return;
        osdVisible = true;
        osd.setVisibility(View.VISIBLE);
        updatePlayIcon();
        updateRecIcon();
        btnPlay.requestFocus();
        ui.removeCallbacks(hideOsdTask);
        if (autoHide) ui.postDelayed(hideOsdTask, 6000);
    }

    private void hideOsd() {
        osdVisible = false;
        osd.setVisibility(View.GONE);
        ui.removeCallbacks(hideOsdTask);
        root.requestFocus();
    }

    private void scheduleHideOsd(long ms) {
        ui.removeCallbacks(hideOsdTask);
        if (osdVisible && errorBox.getVisibility() != View.VISIBLE) ui.postDelayed(hideOsdTask, ms);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // While the error box is shown, keys belong to its buttons (e.g. "Erneut versuchen" with OK).
        if (errorBox != null && errorBox.getVisibility() == View.VISIBLE) return super.dispatchKeyEvent(e);
        int code = e.getKeyCode();
        int action = e.getAction();
        if (action == KeyEvent.ACTION_DOWN && "live".equals(kind)) {
            int digit = digitOf(code);
            if (digit >= 0) {
                handleDigit(digit);
                return true;
            }
        }
        if (action == KeyEvent.ACTION_DOWN) {
            boolean live = "live".equals(kind);
            if (osdVisible) {
                if (code == KeyEvent.KEYCODE_DPAD_UP && live) { zap(-1); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && live) { zap(1); return true; }
                if (code == KeyEvent.KEYCODE_MEDIA_NEXT && live) { zap(1); return true; }
                if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS && live) { zap(-1); return true; }
                if (code == KeyEvent.KEYCODE_MEDIA_RECORD && live) { toggleRecording(); return true; }
                if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                    togglePlay();
                    return true;
                }
                scheduleHideOsd(6000);
            } else {
                switch (code) {
                    case KeyEvent.KEYCODE_DPAD_UP:
                        if (live) { zap(-1); return true; }
                        showOsd(true);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if (live) { zap(1); return true; }
                        showOsd(true);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_CENTER:
                    case KeyEvent.KEYCODE_ENTER:
                    case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    case KeyEvent.KEYCODE_MENU:
                        showOsd(true);
                        return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT:
                    case KeyEvent.KEYCODE_DPAD_RIGHT:
                        if (!live || timeshift) {
                            seek(code == KeyEvent.KEYCODE_DPAD_LEFT ? -10000 : 10000);
                            return true;
                        }
                        showOsd(true);
                        return true;
                    case KeyEvent.KEYCODE_MEDIA_NEXT:
                        if (live) { zap(1); return true; }
                        break;
                    case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                        if (live) { zap(-1); return true; }
                        break;
                    case KeyEvent.KEYCODE_MEDIA_RECORD:
                        if (live) { toggleRecording(); return true; }
                        break;
                    case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    case KeyEvent.KEYCODE_MEDIA_PLAY:
                    case KeyEvent.KEYCODE_MEDIA_PAUSE:
                        togglePlay();
                        showOsd(true);
                        return true;
                    default:
                        break;
                }
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override
    public void onBackPressed() {
        if (osdVisible) {
            hideOsd();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null && prepared) {
            saveProgress();
            if (player.getPlayWhenReady()) {
                wasPaused = true;
                player.setPlayWhenReady(false);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        enterFullscreen();
        if (wasPaused) {
            wasPaused = false;
            if ("live".equals(kind) && !timeshift) {
                liveAlt = 0;
                liveRetries = 0;
                serverFallbackTried = false;
                playCurrent();
            } else if (prepared && player != null) {
                player.setPlayWhenReady(true);
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (player != null && prepared) saveProgress();
        destroyed = true;
        ui.removeCallbacksAndMessages(null);
        if (player != null) {
            try { player.release(); } catch (Throwable ignored) { }
            player = null;
        }
        exec.shutdownNow();
        super.onDestroy();
    }
}
