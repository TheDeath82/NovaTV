package app.novatv.iptv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Main browser: Live TV, movies, series, TV guide (EPG) and the account page.
 * All Xtream Codes and EPG calls go through Api: directly to the IPTV provider
 * (direct mode) or through the own maintenance server (xtream.php, epg.php).
 */
public class MainActivity extends BaseActivity {
    private static final String FAV_ID = "__fav__";
    private static final String RESUME_ID = "__resume__";
    private static final String WATCH_ID = "__watch__";
    private static final String REC_ID = "__rec__";
    private static final String CAT_ALL = PlayerActivity.CAT_ALL;
    private static final int REQ_EXPORT = 9101;
    private static final int REQ_IMPORT = 9102;
    private static final int GUIDE_SEARCH_LIMIT = 300;
    private static final Pattern EXPIRY_ISO = Pattern.compile("(\\d{4})-(\\d{1,2})-(\\d{1,2})");
    private static final Pattern EXPIRY_DE = Pattern.compile("(\\d{1,2})[./](\\d{1,2})[./](\\d{4})");
    private static final int MAX_BACKUP_BYTES = 4 * 1024 * 1024;
    /** Automatic reload of the local lists and EPG every 12 hours; retry after a failure after 15 minutes. */
    private static final long AUTO_RETRY_MS = 15L * 60L * 1000L;

    private static final int TAB_LIVE = 0;
    private static final int TAB_VOD = 1;
    private static final int TAB_SERIES = 2;
    private static final int TAB_GUIDE = 3;
    private static final int TAB_ACCOUNT = 4;
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;
    /** Account expiry: show a reminder at start and in Konto from this many days before the end. */
    private static final long EXPIRY_WARN_DAYS = 7;
    /** Per-tab lookup tables (index 0 = Live, 1 = Filme, 2 = Serien). */
    private static final String[] TAB_PREFIX = {"live", "vod", "series"};
    private static final String[] TAB_KIND = {"live", "movie", "series"};
    private static final String[] TAB_CATEGORY_ACTION = {"get_live_categories", "get_vod_categories", "get_series_categories"};

    private Prefs prefs;
    private Api api;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService exec = Executors.newFixedThreadPool(3);
    private boolean destroyed = false;
    private boolean ready = false;

    private LinearLayout header;
    private TextView tvBrand;
    private TextView tvTag;
    private ImageView btnSearch;
    private LinearLayout searchRow;
    private EditText etSearch;
    private TextView btnSearchClose;
    private TextView btnSearchCountry;
    private LinearLayout browser;
    private LinearLayout leftPane;
    private View leftDivider;
    private TextView tvLeftTitle;
    private ListView catList;
    private GridView grid;
    private ListView liveList;
    private LinearLayout guidePane;
    private TextView btnDayPrev;
    private TextView tvGuideDay;
    private TextView btnDayNext;
    private TextView btnGuideNow;
    private TextView btnGuideReminders;
    private ListView guideList;
    private TextView tvGuideEmpty;
    private LinearLayout progressStrip;
    private ProgressBar stripProgress;
    private TextView tvStripProgress;
    private LinearLayout stateBox;
    private ProgressBar loading;
    private TextView tvState;
    private ProgressBar catalogProgress;
    private TextView tvCatalogProgress;
    private Button btnRetry;
    private ScrollView accountView;
    private TextView tabLive;
    private TextView tabVod;
    private TextView tabSeries;
    private TextView tabGuide;
    private TextView tabAccount;

    private View cardDevice;
    private TextView tvAccTitle;
    private TextView tvAccSubtitle;
    private TextView tvAccNameLabel;
    private TextView tvAccServerLabel;
    private TextView tvAccMac;
    private TextView tvAccPw;
    private TextView tvAccName;
    private TextView tvAccStatus;
    private TextView tvAccExpires;
    private TextView tvAccServer;
    private TextView tvAccInfo;
    private TextView tvAccLock;
    private Button btnAccRefresh;
    private Button btnAccServer;
    private Button btnAccSwitchProvider;
    private Button btnAccManageProviders;
    private Button btnAccTransfer;
    private Button btnAccSwitchServer;
    private Button btnAccUpdate;
    private Button btnAccUpdateUrl;
    private Button btnAccLock;
    private Button btnAccPin;
    private Button btnAccHideCats;
    private Button btnAccRemovePin;
    private Button btnAccZapFav;
    private Button btnAccResumeLast;
    private Button btnAccCountries;
    private Button btnAccReminders;
    private Button btnAccExport;
    private Button btnAccImport;
    private Button btnAccCatalog;
    private Button btnAccLanguage;
    private Button btnAccTheme;
    private Button btnAccRecPre;
    private Button btnAccRecPost;
    private TextView tvAccCatalogInfo;
    private ProgressBar accCatalogProgress;
    private TextView tvAccCatalogProgress;

    private final ArrayList<Models.Category> cats = new ArrayList<>();
    private final ArrayList<Models.Tile> tiles = new ArrayList<>();
    private final HashMap<Integer, ArrayList<Models.Category>> catsMem = new HashMap<>();
    private final String[] selectedCat = new String[3];

    private CategoryAdapter catAdapter;
    private TileAdapter tileAdapter;
    private LiveAdapter liveAdapter;

    private int tab = 0;
    private String currentCatId = null;
    private int gen = 0;
    // Large categories and the guide are read in small pages from SQLite instead of all at once.
    private boolean pagedMode = false;
    private PagedTiles pagedTiles = null;
    private boolean showingCatalogProgress = false;

    // search
    private boolean searchMode = false;
    private boolean suppressSearch = false;
    private String searchQuery = "";
    private int searchGen = 0;
    private boolean focusSearchResults = false;
    private final List<String> searchCountries = new ArrayList<>();
    private final Runnable searchTask = new Runnable() {
        @Override
        public void run() {
            if (searchMode && !destroyed) performSearch(searchQuery);
        }
    };

    // parental lock (session unlock only)
    private boolean unlocked = false;
    private List<String> hiddenCats = new ArrayList<>();
    private int pinFails = 0;
    private long pinBlockedUntil = 0;

    // country/language filter chosen in Konto (empty = show all) and for the search
    private List<String> countryFilter = new ArrayList<>();

    // double Back to close the app
    private boolean backArmed = false;
    private long backPressedAt = 0;

    // update
    private boolean updateBusy = false;
    private boolean initialFocusDone = false;
    private String pendingExport = null;

    // lifecycle / startup checks (last channel, expiry reminder, update check)
    private boolean resumed = false;
    private boolean startupChecksDone = false;
    private boolean expiryDialogShowing = false;
    private boolean updateDialogShowing = false;
    private boolean resumeTried = false;
    /** True only for a real cold start of this Activity instance (never after rotation/recreation). */
    private boolean resumeOnStart = false;
    private Runnable expiryDialogAfter = null;

    // local catalog refresh and background TV guide (EPG) refresh
    private volatile boolean catalogRefreshing = false;
    private long lastAutoRefreshTry = 0;
    private Api.DirectServerListener directListener;
    private boolean serverSwitchBusy = false;
    private long epgSeenGen = -1;
    private boolean epgForceRequested = false;
    private boolean manualEpgPending = false;
    private boolean epgStartedForRefresh = false;
    private boolean epgDoneForRefresh = false;
    private boolean guideWaitingForEpg = false;
    private boolean guideSearchWaiting = false;
    private boolean searchWaitingForLists = false;
    private String pendingGuideSearchQuery = "";
    private final Runnable autoRefreshTask = new Runnable() {
        @Override
        public void run() {
            if (destroyed) return;
            maybeAutoRefresh();
            scheduleAutoRefresh();
        }
    };
    /** Updates every progress bar (list download/import, background EPG) and detects a finished EPG refresh. */
    private final Runnable progressTask = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !resumed) return;
            updateProgressUi();
            ui.postDelayed(this, 300);
        }
    };

    private void startProgressTicker() {
        if (destroyed) return;
        ui.removeCallbacks(progressTask);
        ui.post(progressTask);
    }

    // live channel list: EPG only for the visible range of channels
    private int liveEpgGen = 0;
    private final HashSet<String> liveEpgPending = new HashSet<>();
    private final HashMap<String, Long> liveEpgRetryAt = new HashMap<>();

    // guide search results (kind = "epg" tiles)
    private final HashMap<String, Models.Programme> guideSearchProgs = new HashMap<>();
    private final HashMap<String, Models.Tile> guideSearchChannels = new HashMap<>();

    private static class GuideHit {
        final Models.Tile ch;
        final Models.Programme p;
        GuideHit(Models.Tile ch, Models.Programme p) {
            this.ch = ch;
            this.p = p;
        }
    }

    /** Parsed account expiry date; daysLeft is negative when the date is in the past. */
    private static class ExpiryInfo {
        final String displayDate;
        final long daysLeft;
        ExpiryInfo(String displayDate, long daysLeft) {
            this.displayDate = displayDate;
            this.daysLeft = daysLeft;
        }
    }

    // guide
    private PagedTiles guideStore = null;
    private boolean guideLoaded = false;
    private GuideAdapter guideAdapter;
    private int guideSelected = -1;
    private int guideDayOffset = 0;
    private static final int EPG_CACHE_MAX = 1500;
    private final LinkedHashMap<String, ArrayList<Models.Programme>> epgCache =
            new LinkedHashMap<String, ArrayList<Models.Programme>>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, ArrayList<Models.Programme>> eldest) {
                    return size() > EPG_CACHE_MAX;
                }
            };
    private final ArrayList<Models.Programme> guideProgrammes = new ArrayList<>();
    private ProgrammeAdapter progAdapter;
    private String guideShownChannelId = "";
    private String guideWantedKey = "";
    private long overviewDayFor = -1;
    private boolean overviewLoading = false;
    private int overviewGen = 0;
    private final SimpleDateFormat hhmm = new SimpleDateFormat("HH:mm", Locale.GERMANY);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        epgSeenGen = DirectEpg.completedGen();
        if (!prefs.isLoggedIn()) {
            startActivity(new Intent(this, ActivationActivity.class));
            finish();
            return;
        }
        api = new Api(this);
        directListener = activeIndex -> ui.post(() -> {
            if (!destroyed) onDirectServerSwitched(activeIndex);
        });
        Api.setDirectServerListener(directListener);
        hiddenCats = prefs.getHiddenCats();
        countryFilter = prefs.getCountryFilter();
        ImageLoader.init(this);
        setContentView(R.layout.activity_main);

        header = findViewById(R.id.header);
        tvBrand = findViewById(R.id.tvBrand);
        tvTag = findViewById(R.id.tvTag);
        btnSearch = findViewById(R.id.btnSearch);
        searchRow = findViewById(R.id.searchRow);
        etSearch = findViewById(R.id.etSearch);
        btnSearchClose = findViewById(R.id.btnSearchClose);
        btnSearchCountry = findViewById(R.id.btnSearchCountry);
        browser = findViewById(R.id.browser);
        leftPane = findViewById(R.id.leftPane);
        leftDivider = findViewById(R.id.leftDivider);
        tvLeftTitle = findViewById(R.id.tvLeftTitle);
        catList = findViewById(R.id.catList);
        grid = findViewById(R.id.grid);
        liveList = findViewById(R.id.liveList);
        guidePane = findViewById(R.id.guidePane);
        btnDayPrev = findViewById(R.id.btnDayPrev);
        tvGuideDay = findViewById(R.id.tvGuideDay);
        btnDayNext = findViewById(R.id.btnDayNext);
        btnGuideNow = findViewById(R.id.btnGuideNow);
        btnGuideReminders = findViewById(R.id.btnGuideReminders);
        guideList = findViewById(R.id.guideList);
        tvGuideEmpty = findViewById(R.id.tvGuideEmpty);
        progressStrip = findViewById(R.id.progressStrip);
        stripProgress = findViewById(R.id.stripProgress);
        tvStripProgress = findViewById(R.id.tvStripProgress);
        stateBox = findViewById(R.id.stateBox);
        loading = findViewById(R.id.loading);
        tvState = findViewById(R.id.tvState);
        catalogProgress = findViewById(R.id.catalogProgress);
        tvCatalogProgress = findViewById(R.id.tvCatalogProgress);
        btnRetry = findViewById(R.id.btnRetry);
        accountView = findViewById(R.id.accountView);
        tabLive = findViewById(R.id.tabLive);
        tabVod = findViewById(R.id.tabVod);
        tabSeries = findViewById(R.id.tabSeries);
        tabGuide = findViewById(R.id.tabGuide);
        tabAccount = findViewById(R.id.tabAccount);

        cardDevice = findViewById(R.id.cardDevice);
        tvAccTitle = findViewById(R.id.tvAccTitle);
        tvAccSubtitle = findViewById(R.id.tvAccSubtitle);
        tvAccNameLabel = findViewById(R.id.tvAccNameLabel);
        tvAccServerLabel = findViewById(R.id.tvAccServerLabel);
        tvAccMac = findViewById(R.id.tvAccMac);
        tvAccPw = findViewById(R.id.tvAccPw);
        tvAccName = findViewById(R.id.tvAccName);
        tvAccStatus = findViewById(R.id.tvAccStatus);
        tvAccExpires = findViewById(R.id.tvAccExpires);
        tvAccServer = findViewById(R.id.tvAccServer);
        tvAccInfo = findViewById(R.id.tvAccInfo);
        tvAccLock = findViewById(R.id.tvAccLock);
        btnAccRefresh = findViewById(R.id.btnAccRefresh);
        btnAccServer = findViewById(R.id.btnAccServer);
        btnAccSwitchProvider = findViewById(R.id.btnAccSwitchProvider);
        btnAccManageProviders = findViewById(R.id.btnAccManageProviders);
        btnAccTransfer = findViewById(R.id.btnAccTransfer);
        btnAccSwitchServer = findViewById(R.id.btnAccSwitchServer);
        btnAccUpdate = findViewById(R.id.btnAccUpdate);
        btnAccUpdateUrl = findViewById(R.id.btnAccUpdateUrl);
        btnAccLock = findViewById(R.id.btnAccLock);
        btnAccPin = findViewById(R.id.btnAccPin);
        btnAccHideCats = findViewById(R.id.btnAccHideCats);
        btnAccRemovePin = findViewById(R.id.btnAccRemovePin);
        btnAccZapFav = findViewById(R.id.btnAccZapFav);
        btnAccResumeLast = findViewById(R.id.btnAccResumeLast);
        btnAccCountries = findViewById(R.id.btnAccCountries);
        btnAccReminders = findViewById(R.id.btnAccReminders);
        btnAccExport = findViewById(R.id.btnAccExport);
        btnAccImport = findViewById(R.id.btnAccImport);
        btnAccCatalog = findViewById(R.id.btnAccCatalog);
        btnAccLanguage = findViewById(R.id.btnAccLanguage);
        btnAccTheme = findViewById(R.id.btnAccTheme);
        btnAccRecPre = findViewById(R.id.btnAccRecPre);
        btnAccRecPost = findViewById(R.id.btnAccRecPost);
        tvAccCatalogInfo = findViewById(R.id.tvAccCatalogInfo);
        accCatalogProgress = findViewById(R.id.accCatalogProgress);
        tvAccCatalogProgress = findViewById(R.id.tvAccCatalogProgress);

        catAdapter = new CategoryAdapter();
        tileAdapter = new TileAdapter();
        liveAdapter = new LiveAdapter();
        guideAdapter = new GuideAdapter();
        progAdapter = new ProgrammeAdapter();
        catList.setAdapter(catAdapter);
        grid.setAdapter(tileAdapter);
        liveList.setAdapter(liveAdapter);
        guideList.setAdapter(progAdapter);

        float d = getResources().getDisplayMetrics().density;
        int screenWdp = (int) (getResources().getDisplayMetrics().widthPixels / d);
        if (screenWdp < 620) {
            ViewGroup.LayoutParams lp = leftPane.getLayoutParams();
            lp.width = Math.round(140 * d);
            leftPane.setLayoutParams(lp);
            // Compact header for phones: five tabs and the search button must fit.
            header.setPadding(Math.round(10 * d), 0, Math.round(4 * d), 0);
            tvBrand.setTextSize(17);
            tvTag.setVisibility(View.GONE);
            TextView[] tabs = {tabLive, tabVod, tabSeries, tabGuide, tabAccount};
            for (TextView tb : tabs) {
                tb.setTextSize(12);
                tb.setPadding(Math.round(6 * d), 0, Math.round(6 * d), 0);
                LinearLayout.LayoutParams tlp = (LinearLayout.LayoutParams) tb.getLayoutParams();
                tlp.setMarginStart(Math.round(1 * d));
                tb.setLayoutParams(tlp);
            }
            ViewGroup.LayoutParams slp = btnSearch.getLayoutParams();
            slp.width = Math.round(32 * d);
            slp.height = Math.round(40 * d);
            btnSearch.setLayoutParams(slp);
            btnSearch.setPadding(Math.round(6 * d), Math.round(6 * d), Math.round(6 * d), Math.round(6 * d));
            ViewGroup.MarginLayoutParams smlp = (ViewGroup.MarginLayoutParams) btnSearch.getLayoutParams();
            smlp.setMarginEnd(Math.round(2 * d));
            btnSearch.setLayoutParams(smlp);
        }
        fitHeaderTabs();

        tabLive.setOnClickListener(v -> switchTab(TAB_LIVE));
        tabVod.setOnClickListener(v -> switchTab(TAB_VOD));
        tabSeries.setOnClickListener(v -> switchTab(TAB_SERIES));
        tabGuide.setOnClickListener(v -> switchTab(TAB_GUIDE));
        tabAccount.setOnClickListener(v -> switchTab(TAB_ACCOUNT));
        btnSearch.setOnClickListener(v -> openSearch());
        btnSearchClose.setOnClickListener(v -> exitSearchMode(true));

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { onSearchTextChanged(s == null ? "" : s.toString()); }
        });
        // Enter/Search on keyboard or remote starts the search at once and closes the keyboard.
        // Without this the TV keyboard/launcher handles the search action itself and leaves the app.
        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE
                    || actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEND
                    || actionId == EditorInfo.IME_NULL) {
                submitSearchFromKeyboard();
                return true;
            }
            if (event != null && (event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    || event.getKeyCode() == KeyEvent.KEYCODE_NUMPAD_ENTER)) {
                if (event.getAction() == KeyEvent.ACTION_UP) submitSearchFromKeyboard();
                return true;
            }
            return false;
        });
        etSearch.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (event.getAction() == KeyEvent.ACTION_UP) submitSearchFromKeyboard();
                return true;
            }
            return false;
        });
        btnSearchCountry.setOnClickListener(v -> chooseSearchCountriesDialog());

        btnRetry.setOnClickListener(v -> retryCurrent());
        btnAccRefresh.setOnClickListener(v -> refreshPing(true));
        btnAccServer.setOnClickListener(v -> changeServerDialog());
        btnAccSwitchProvider.setOnClickListener(v -> showProviderSwitchDialog());
        btnAccManageProviders.setOnClickListener(v -> {
            if (catalogRefreshing || Catalog.isRefreshing()) {
                Toast.makeText(this, Loc.s(R.string.m_please_wait_the_lists_are_still_load), Toast.LENGTH_LONG).show();
                return;
            }
            Intent i = new Intent(this, ActivationActivity.class);
            i.putExtra(ActivationActivity.EXTRA_EDIT, true);
            i.putExtra(ActivationActivity.EXTRA_PICK, true);
            startActivity(i);
        });
        btnAccTransfer.setOnClickListener(v -> {
            if (catalogRefreshing || Catalog.isRefreshing()) {
                Toast.makeText(this, Loc.s(R.string.m_please_wait_the_lists_are_still_load), Toast.LENGTH_LONG).show();
                return;
            }
            startActivity(new Intent(this, TransferActivity.class));
        });
        btnAccSwitchServer.setOnClickListener(v -> showServerSwitchDialog());
        btnAccUpdate.setOnClickListener(v -> checkForUpdate(true));
        btnAccUpdateUrl.setOnClickListener(v -> updateUrlDialog(false));
        btnAccPin.setOnClickListener(v -> changePinDialog());
        btnAccRemovePin.setOnClickListener(v -> removePinDialog());
        btnAccHideCats.setOnClickListener(v -> chooseHiddenCatsDialog());
        btnAccZapFav.setOnClickListener(v -> {
            prefs.setZapFavorites(!prefs.isZapFavorites());
            updateComfortLabels();
            Toast.makeText(this, prefs.isZapFavorites()
                    ? Loc.s(R.string.m_zapping_now_uses_favourites)
                    : Loc.s(R.string.m_zapping_now_uses_all_channels_of_the), Toast.LENGTH_SHORT).show();
        });
        btnAccResumeLast.setOnClickListener(v -> {
            prefs.setResumeLastChannel(!prefs.isResumeLastChannel());
            updateComfortLabels();
            Toast.makeText(this, prefs.isResumeLastChannel()
                    ? Loc.s(R.string.m_on_the_next_start_the_last_channel_w)
                    : Loc.s(R.string.m_the_last_channel_is_no_longer_resume), Toast.LENGTH_SHORT).show();
        });
        btnAccCountries.setOnClickListener(v -> chooseCountryFilterDialog());
        btnAccReminders.setOnClickListener(v -> openRemindersDialog());
        btnAccExport.setOnClickListener(v -> exportData());
        btnAccImport.setOnClickListener(v -> confirmImportDialog());
        btnAccCatalog.setOnClickListener(v -> startCatalogRefresh(true));
        btnAccLanguage.setOnClickListener(v -> showLanguageDialog());
        btnAccTheme.setOnClickListener(v -> showThemeDialog());
        btnAccRecPre.setOnClickListener(v -> showRecBufferDialog(true));
        btnAccRecPost.setOnClickListener(v -> showRecBufferDialog(false));
        btnAccLock.setOnClickListener(v -> {
            unlocked = false;
            resetGuide();
            applyAccountLabels();
            // The focused button gets hidden; keep the remote focus inside the account page.
            btnAccRefresh.requestFocus();
            Toast.makeText(this, Loc.s(R.string.m_parental_lock_is_active_again), Toast.LENGTH_SHORT).show();
        });
        btnDayPrev.setOnClickListener(v -> {
            if (guideDayOffset > -1) {
                guideDayOffset--;
                showGuideForSelection();
            }
        });
        btnDayNext.setOnClickListener(v -> {
            if (guideDayOffset < 6) {
                guideDayOffset++;
                showGuideForSelection();
            }
        });
        btnGuideNow.setOnClickListener(v -> {
            guideDayOffset = 0;
            showGuideForSelection();
        });
        btnGuideReminders.setOnClickListener(v -> openRemindersDialog());

        catList.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                // TV: moving through the list only highlights. The list opens on OK/click.
                if (tab == TAB_GUIDE) highlightGuideAt(position);
                else highlightCategoryAt(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        catList.setOnItemClickListener((parent, view, position, id) -> {
            if (tab == TAB_GUIDE) {
                selectGuideAt(position);
            } else if (tab == TAB_LIVE && position >= 0 && position < cats.size() && REC_ID.equals(cats.get(position).id)) {
                loadItems(TAB_LIVE, cats.get(position)); // opens the recordings list
            } else {
                selectCategoryAt(position);
            }
        });

        // TV: when the category/channel list gets D-pad focus, align its selection with the loaded content.
        // The focus ring is drawn by the adapter, so refresh it when the list gains or loses focus.
        catList.setOnFocusChangeListener((v, hasFocus) -> {
            if (destroyed) return;
            if (!hasFocus) {
                // Focus left the list: the marker shows the category/channel that is really open.
                if (tab == TAB_GUIDE) {
                    guideAdapter.selectedPos = guideSelected;
                    guideAdapter.notifyDataSetChanged();
                } else if (tab <= TAB_SERIES) {
                    int open = -1;
                    for (int i = 0; i < cats.size(); i++) {
                        if (cats.get(i).id.equals(currentCatId)) { open = i; break; }
                    }
                    catAdapter.selectedPos = open;
                    catAdapter.notifyDataSetChanged();
                }
                return;
            }
            if (tab == TAB_GUIDE) guideAdapter.notifyDataSetChanged();
            else if (tab <= TAB_SERIES) catAdapter.notifyDataSetChanged();
            if (tab == TAB_GUIDE) {
                final int want = guideSelected;
                if (want < 0 || want >= guideCount()) return;
                guideAdapter.selectedPos = want;
                guideAdapter.notifyDataSetChanged();
                catList.post(() -> {
                    if (!destroyed && tab == TAB_GUIDE && catList.isFocused() && want < guideCount()) catList.setSelection(want);
                });
            } else if (tab <= TAB_SERIES) {
                int want = -1;
                for (int i = 0; i < cats.size(); i++) {
                    if (cats.get(i).id.equals(currentCatId)) { want = i; break; }
                }
                if (want < 0) return;
                final int w = want;
                catAdapter.selectedPos = w;
                catAdapter.notifyDataSetChanged();
                catList.post(() -> {
                    if (!destroyed && tab <= TAB_SERIES && catList.isFocused() && w < cats.size()) catList.setSelection(w);
                });
            }
        });

        guideList.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= guideProgrammes.size()) return;
            Models.Tile ch = guideChannelAt(guideSelected);
            if (ch == null) return;
            openProgrammeDialog(ch, guideProgrammes.get(position));
        });

        // TV: a programme list without a selection jumps to its first (oldest) row when it gets focus.
        // Start at the running or next programme instead.
        guideList.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus || destroyed) return;
            final int want = currentProgrammeIndex();
            if (want < 0) return;
            guideList.post(() -> {
                if (!destroyed && tab == TAB_GUIDE && guideList.isFocused() && want < guideProgrammes.size()) {
                    guideList.setSelection(want);
                }
            });
        });

        grid.setOnItemClickListener((parent, view, position, id) -> {
            Models.Tile t = getTileAt(position);
            if (t != null) onTileClick(t);
        });
        grid.setOnItemLongClickListener((parent, view, position, id) -> {
            Models.Tile t = getTileAt(position);
            return t != null && onTileLongClick(t);
        });
        liveList.setOnItemClickListener((parent, view, position, id) -> {
            Models.Tile t = getTileAt(position);
            if (t != null) onTileClick(t);
        });
        liveList.setOnItemLongClickListener((parent, view, position, id) -> {
            Models.Tile t = getTileAt(position);
            return t != null && onTileLongClick(t);
        });

        grid.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol)) updateColumns();
        });

        // TV: GridView swallows the first arrow key after focus arrives until its selection is valid.
        grid.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && !destroyed) {
                grid.post(() -> {
                    if (!destroyed && grid.isFocused() && grid.getVisibility() == View.VISIBLE) grid.setSelection(0);
                });
            }
        });
        liveList.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && !destroyed) {
                liveList.post(() -> {
                    if (!destroyed && liveList.isFocused() && liveList.getVisibility() == View.VISIBLE) liveList.setSelection(0);
                });
            }
        });

        // TV remote: fixed focus paths between header, categories and content.
        grid.setNextFocusLeftId(R.id.catList);
        grid.setNextFocusRightId(R.id.grid);
        liveList.setNextFocusLeftId(R.id.catList);
        liveList.setNextFocusRightId(R.id.liveList);
        guideList.setNextFocusLeftId(R.id.catList);
        guideList.setNextFocusRightId(R.id.guideList);
        guideList.setNextFocusUpId(R.id.btnGuideNow);
        btnSearch.setNextFocusDownId(R.id.catList);
        etSearch.setNextFocusDownId(R.id.grid);
        etSearch.setNextFocusRightId(R.id.btnSearchCountry);
        btnSearchCountry.setNextFocusDownId(R.id.grid);
        btnSearchCountry.setNextFocusLeftId(R.id.etSearch);
        btnSearchCountry.setNextFocusRightId(R.id.btnSearchClose);
        btnSearchClose.setNextFocusLeftId(R.id.btnSearchCountry);
        btnSearchClose.setNextFocusDownId(R.id.grid);
        // Guide day bar and comfort buttons.
        btnDayPrev.setNextFocusLeftId(R.id.catList);
        btnDayPrev.setNextFocusRightId(R.id.btnDayNext);
        btnDayPrev.setNextFocusDownId(R.id.btnGuideNow);
        btnDayPrev.setNextFocusUpId(R.id.tabGuide);
        btnDayNext.setNextFocusLeftId(R.id.btnDayPrev);
        btnDayNext.setNextFocusDownId(R.id.btnGuideNow);
        btnDayNext.setNextFocusUpId(R.id.tabGuide);
        btnGuideNow.setNextFocusLeftId(R.id.catList);
        btnGuideNow.setNextFocusRightId(R.id.btnGuideReminders);
        btnGuideNow.setNextFocusDownId(R.id.guideList);
        btnGuideNow.setNextFocusUpId(R.id.btnDayPrev);
        btnGuideReminders.setNextFocusLeftId(R.id.btnGuideNow);
        btnGuideReminders.setNextFocusRightId(R.id.btnGuideReminders);
        btnGuideReminders.setNextFocusDownId(R.id.guideList);
        btnGuideReminders.setNextFocusUpId(R.id.btnDayNext);
        // Konto page: UP from the top-most button returns to the tab bar instead of dropping focus.
        View.OnKeyListener accTopUp = (v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN || keyCode != KeyEvent.KEYCODE_DPAD_UP) return false;
            if (v == btnAccPin) {
                tabAccount.requestFocus();
                return true;
            }
            if (v == btnAccLock && !prefs.isDirect()) {
                tabAccount.requestFocus();
                return true;
            }
            if (v == btnAccRefresh && !prefs.isDirect() && btnAccLock.getVisibility() != View.VISIBLE) {
                tabAccount.requestFocus();
                return true;
            }
            return false;
        };
        btnAccPin.setOnKeyListener(accTopUp);
        btnAccLock.setOnKeyListener(accTopUp);
        btnAccRefresh.setOnKeyListener(accTopUp);

        int startTab = savedInstanceState != null ? savedInstanceState.getInt("tab", 0) : 0;
        if (startTab < 0 || startTab > TAB_ACCOUNT) startTab = 0;
        if (savedInstanceState != null) {
            selectedCat[0] = savedInstanceState.getString("sel0");
            selectedCat[1] = savedInstanceState.getString("sel1");
            selectedCat[2] = savedInstanceState.getString("sel2");
            guideDayOffset = savedInstanceState.getInt("guideday", 0);
            pendingExport = savedInstanceState.getString("pendingExport");
        } else {
            // TiviMate-style: remember the last category of Live, Filme and Serien across app restarts.
            for (int i = 0; i < 3; i++) {
                String saved = prefs.getSelectedCategory(i);
                if (saved != null && !saved.isEmpty()) selectedCat[i] = saved;
            }
        }
        ready = true;
        switchTab(startTab);
        scheduleAutoRefresh();
        if (!Catalog.hasAnyData(this)) startCatalogRefresh(false);
        resumeOnStart = savedInstanceState == null && prefs.isResumeLastChannel();
        scheduleStartupChecks(1500);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("tab", tab);
        outState.putString("sel0", selectedCat[0]);
        outState.putString("sel1", selectedCat[1]);
        outState.putString("sel2", selectedCat[2]);
        outState.putInt("guideday", guideDayOffset);
        if (pendingExport != null) outState.putString("pendingExport", pendingExport);
    }

    // ---------------------------------------------------------------- tabs

    private void updateTabs() {
        tabLive.setSelected(tab == TAB_LIVE);
        tabVod.setSelected(tab == TAB_VOD);
        tabSeries.setSelected(tab == TAB_SERIES);
        tabGuide.setSelected(tab == TAB_GUIDE);
        tabAccount.setSelected(tab == TAB_ACCOUNT);
    }

    private boolean lockActive() { return !prefs.getPin().isEmpty(); }

    private boolean vodSeriesLocked() { return lockActive() && !unlocked; }

    /** True while hidden categories must be filtered (categories hidden and not unlocked). */
    private boolean hiddenLocked() { return !hiddenCats.isEmpty() && (!lockActive() || !unlocked); }

    private boolean isHidden(String prefix, String catId) {
        return catId != null && !catId.isEmpty() && hiddenLocked() && hiddenCats.contains(prefix + ":" + catId);
    }

    private void askPin(final int targetTab) {
        askPin(targetTab, null);
    }

    private void askPin(final int targetTab, final Runnable afterUnlock) {
        if (System.currentTimeMillis() < pinBlockedUntil) {
            Toast.makeText(this, Loc.s(R.string.m_too_many_failed_attempts_please_wait), Toast.LENGTH_LONG).show();
            return;
        }
        final EditText et = newPinField(Loc.s(R.string.m_pin));
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_parental_lock))
                .setMessage(Loc.s(R.string.m_enter_the_pin_to_open_movies_and_ser))
                .setView(wrapPin(et))
                .setPositiveButton("OK", (d, w) -> {
                    String in = et.getText().toString().trim();
                    if (in.equals(prefs.getPin())) {
                        pinFails = 0;
                        unlocked = true;
                        resetGuide();
                        applyAccountLabels();
                        if (afterUnlock != null) afterUnlock.run();
                        else switchTab(targetTab);
                    } else {
                        pinFails++;
                        if (pinFails >= 5) {
                            pinFails = 0;
                            pinBlockedUntil = System.currentTimeMillis() + 30000;
                            Toast.makeText(MainActivity.this, Loc.s(R.string.m_too_many_failed_attempts_please_wait_2), Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(MainActivity.this, Loc.s(R.string.m_wrong_pin), Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
        focusPositiveOnDpad(dlg, et);
    }

    /** TV remote: explicit focus links between header tabs, category list and content. */
    private void applyFocusMap(int t) {
        int activeTab;
        switch (t) {
            case TAB_VOD: activeTab = R.id.tabVod; break;
            case TAB_SERIES: activeTab = R.id.tabSeries; break;
            case TAB_GUIDE: activeTab = R.id.tabGuide; break;
            case TAB_ACCOUNT: activeTab = R.id.tabAccount; break;
            default: activeTab = R.id.tabLive; break;
        }
        int tabDown;
        if (searchMode) {
            tabDown = t == TAB_ACCOUNT ? View.NO_ID : R.id.grid;
        } else {
            tabDown = t == TAB_ACCOUNT ? View.NO_ID : (t == TAB_GUIDE ? R.id.btnDayPrev : (t == TAB_LIVE ? R.id.liveList : R.id.grid));
        }
        tabLive.setNextFocusDownId(tabDown);
        tabVod.setNextFocusDownId(tabDown);
        tabSeries.setNextFocusDownId(tabDown);
        tabGuide.setNextFocusDownId(tabDown);
        tabAccount.setNextFocusDownId(tabDown);
        catList.setNextFocusUpId(activeTab);
        grid.setNextFocusUpId(activeTab);
        liveList.setNextFocusUpId(activeTab);
        catList.setNextFocusRightId(t == TAB_GUIDE ? R.id.guideList : (t == TAB_LIVE ? R.id.liveList : R.id.grid));
        if (searchMode) {
            catList.setNextFocusUpId(R.id.etSearch);
            grid.setNextFocusUpId(R.id.etSearch);
            liveList.setNextFocusUpId(R.id.etSearch);
        }
    }

    private void switchTab(final int t) {
        if ((t == TAB_VOD || t == TAB_SERIES) && vodSeriesLocked()) {
            askPin(t);
            return;
        }
        tab = t;
        updateTabs();
        applyFocusMap(t);
        exitSearchMode(false);
        if (t == TAB_ACCOUNT) {
            browser.setVisibility(View.GONE);
            accountView.setVisibility(View.VISIBLE);
            showAccount();
            return;
        }
        accountView.setVisibility(View.GONE);
        if (t == TAB_GUIDE) {
            enterGuide();
            return;
        }
        browser.setVisibility(View.VISIBLE);
        leftPane.setVisibility(View.VISIBLE);
        leftDivider.setVisibility(View.VISIBLE);
        tvLeftTitle.setText(Loc.s(R.string.m_categories));
        guidePane.setVisibility(View.GONE);
        grid.setVisibility(View.INVISIBLE);
        liveList.setVisibility(View.GONE);
        if (catList.getAdapter() != catAdapter) catList.setAdapter(catAdapter);
        gen++;
        currentCatId = null;
        pagedMode = false;
        pagedTiles = null;
        showingCatalogProgress = false;
        catalogProgress.setVisibility(View.GONE);
        tvCatalogProgress.setVisibility(View.GONE);
        tiles.clear();
        notifyTileAdapters();
        loading.setVisibility(View.GONE);
        stateBox.setVisibility(View.GONE);

        ArrayList<Models.Category> cached = catsMem.get(t);
        if (cached != null) {
            showCategories(t, cached);
        } else {
            cats.clear();
            catAdapter.notifyDataSetChanged();
            loadCategories(t);
        }
    }

    /** TV D-pad: only move the highlight; the category is opened on OK/click. */
    private void highlightCategoryAt(int position) {
        if (tab >= TAB_GUIDE || destroyed) return;
        if (!catList.hasFocus()) return;
        if (position < 0 || position >= cats.size()) return;
        if (catAdapter.selectedPos != position) {
            catAdapter.selectedPos = position;
            catAdapter.notifyDataSetChanged();
        }
    }

    /** TV D-pad in the Guide: only move the highlight; the programmes load on OK/click. */
    private void highlightGuideAt(int position) {
        if (tab != TAB_GUIDE || destroyed) return;
        if (!catList.hasFocus()) return;
        if (position < 0 || position >= guideCount()) return;
        if (guideAdapter.selectedPos != position) {
            guideAdapter.selectedPos = position;
            guideAdapter.notifyDataSetChanged();
        }
    }

    private void selectCategoryAt(int position) {
        if (tab >= TAB_GUIDE || destroyed) return;
        if (position < 0 || position >= cats.size()) return;
        Models.Category c = cats.get(position);
        if (catAdapter.selectedPos != position) {
            catAdapter.selectedPos = position;
            catAdapter.notifyDataSetChanged();
        }
        // "Aufnahmen" opens only on OK/click, not while moving through the list with the remote.
        if (tab == TAB_LIVE && REC_ID.equals(c.id)) return;
        if (!c.id.equals(currentCatId)) loadItems(tab, c);
    }

    private Models.Category findCat(String id) {
        if (id == null) return null;
        for (Models.Category c : cats) {
            if (id.equals(c.id)) return c;
        }
        return null;
    }

    private void rebuildSideCategories(int t) {
        if (t < 0 || t > TAB_SERIES) return;
        ArrayList<Models.Category> real = catsMem.get(t);
        if (real == null || tab != t || searchMode) return;
        showCategories(t, real);
    }

    private void loadCategories(final int t) {
        final int req = gen;
        final List<String> cf = new ArrayList<>(countryFilter);
        showAutoWaitState(Loc.s(R.string.m_reading_categories));
        exec.execute(() -> {
            try {
                if (!Catalog.hasType(MainActivity.this, t)) {
                    // Full list download + import runs once with a progress bar (also for large lists).
                    ui.post(() -> {
                        if (destroyed || tab != t || req != gen) return;
                        cats.clear();
                        catAdapter.notifyDataSetChanged();
                        if (catalogRefreshing) {
                            showCatalogProgressState();
                        } else if (autoRefreshAllowed()) {
                            showCatalogProgressState();
                            startCatalogRefresh(false);
                        } else {
                            showState(Loc.s(R.string.m_the_lists_could_not_be_loaded_yet_np), true);
                        }
                    });
                    return;
                }
                List<Models.Category> parsed = Catalog.loadCategories(MainActivity.this, t, cf);
                if (Catalog.countUncategorized(MainActivity.this, t, cf) > 0) {
                    parsed.add(new Models.Category(Catalog.CAT_NOCAT, Loc.s(R.string.m_uncategorised)));
                }
                final List<Models.Category> fparsed = parsed;
                ui.post(() -> {
                    if (destroyed || tab != t || req != gen) return;
                    if (fparsed.isEmpty()) {
                        cats.clear();
                        catAdapter.notifyDataSetChanged();
                        showState(Loc.s(R.string.m_no_categories_found));
                        scheduleAutoRefresh();
                        return;
                    }
                    catsMem.put(t, new ArrayList<>(fparsed));
                    showCategories(t, fparsed);
                    scheduleAutoRefresh();
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed || tab != t || req != gen) return;
                    if (handleSessionError(e)) return;
                    showState(errorText(e));
                });
            }
        });
    }

    private void showCategories(final int t, List<Models.Category> real) {
        ArrayList<Models.Category> display = new ArrayList<>();
        if (t == TAB_LIVE) {
            display.add(new Models.Category(FAV_ID, Loc.s(R.string.m_favourites)));
            display.add(new Models.Category(REC_ID, Loc.s(R.string.m_recordings)));
        } else {
            String kind = TAB_KIND[t];
            if (!prefs.getProgressList(kind).isEmpty()) display.add(new Models.Category(RESUME_ID, Loc.s(R.string.m_continue_watching)));
            if (!prefs.getWatchlist(kind).isEmpty()) display.add(new Models.Category(WATCH_ID, Loc.s(R.string.m_watchlist)));
        }
        for (Models.Category c : real) {
            if (isHidden(TAB_PREFIX[t], c.id)) continue;
            display.add(c);
        }
        cats.clear();
        cats.addAll(display);
        catAdapter.notifyDataSetChanged();
        if (cats.isEmpty()) {
            showState(Loc.s(R.string.m_no_categories_found));
            return;
        }
        String want = selectedCat[t];
        int idx = -1;
        if (want != null) {
            for (int i = 0; i < cats.size(); i++) {
                if (cats.get(i).id.equals(want)) { idx = i; break; }
            }
        }
        if (idx < 0) {
            // First visit or the remembered category is gone: prefer a real category over "Favourites".
            idx = 0;
            for (int i = 0; i < cats.size(); i++) {
                if (!cats.get(i).id.startsWith("__")) { idx = i; break; }
            }
        }
        final int sel = idx;
        final int tabNow = t;
        catAdapter.selectedPos = sel;
        catAdapter.notifyDataSetChanged();
        catList.post(() -> {
            if (destroyed || tab != tabNow || searchMode) return;
            catList.setSelection(sel);
            if (catAdapter.selectedPos != sel) {
                // List selection callbacks fired during layout can overwrite the marker.
                catAdapter.selectedPos = sel;
                catAdapter.notifyDataSetChanged();
            }
            if (sel < cats.size()) {
                Models.Category c = cats.get(sel);
                if (!c.id.equals(currentCatId)) loadItems(tabNow, c);
            }
        });
    }

    private void loadItems(final int t, final Models.Category c) {
        if (t == TAB_LIVE && REC_ID.equals(c.id)) {
            startActivity(new Intent(this, RecordingsActivity.class));
            return;
        }
        currentCatId = c.id;
        selectedCat[t] = c.id;
        prefs.setSelectedCategory(t, c.id);
        final int req = ++gen;

        if (t == TAB_LIVE && FAV_ID.equals(c.id)) {
            ArrayList<Models.Tile> favs = new ArrayList<>();
            for (Models.LiveChannel ch : prefs.getFavorites()) {
                if (!countryAllows(ch.name)) continue;
                if (!isHidden("live", ch.catId)) favs.add(liveTile(ch));
            }
            if (favs.isEmpty()) {
                showState(Loc.s(R.string.m_no_favourites_yet_npress_and_hold_ok), false);
            } else {
                applyTiles(favs);
            }
            return;
        }

        if ((t == TAB_VOD || t == TAB_SERIES) && (RESUME_ID.equals(c.id) || WATCH_ID.equals(c.id))) {
            String kind = TAB_KIND[t];
            ArrayList<Models.Tile> out = new ArrayList<>();
            if (RESUME_ID.equals(c.id)) {
                HashSet<String> seenSeries = new HashSet<>();
                for (JSONObject o : prefs.getProgressList(kind)) {
                    if (!countryAllows(o.optString("name", ""))) continue;
                    if (isHidden(TAB_PREFIX[t], o.optString("cat", ""))) continue;
                    Models.Tile tl = storedTile(o, kind);
                    if (t == TAB_SERIES) {
                        // Episodes are stored by episode id; the list needs the series id + name to reopen the series.
                        String sid = o.optString("sid", "");
                        String sname = o.optString("sname", "");
                        if (!sid.isEmpty()) tl.id = sid;
                        if (!sname.isEmpty()) tl.name = sname;
                        // One "Weiterschauen" entry per series (the most recently watched episode comes first).
                        if (!seenSeries.add(tl.id.isEmpty() ? o.optString("id", "") : tl.id)) continue;
                    }
                    long pos = o.optLong("pos", 0);
                    long dur = o.optLong("dur", 0);
                    tl.sub = dur > 0 ? Math.min(99, pos * 100 / dur) + Loc.s(R.string.m_watched) : Loc.s(R.string.m_continue_watching);
                    out.add(tl);
                }
                if (out.isEmpty()) {
                    showState(Loc.s(R.string.m_nothing_started_yet_nopen_a_movie_or), false);
                } else {
                    applyTiles(out);
                }
            } else {
                for (JSONObject o : prefs.getWatchlist(kind)) {
                    if (!countryAllows(o.optString("name", ""))) continue;
                    if (isHidden(TAB_PREFIX[t], o.optString("cat", ""))) continue;
                    out.add(storedTile(o, kind));
                }
                if (out.isEmpty()) {
                    showState(Loc.s(R.string.m_the_watchlist_is_empty_npress_and_ho), false);
                } else {
                    applyTiles(out);
                }
            }
            return;
        }

        final List<String> cf = new ArrayList<>(countryFilter);
        showAutoWaitState(t == TAB_LIVE ? Loc.s(R.string.m_loading_channels) : (t == TAB_VOD ? Loc.s(R.string.m_loading_movies) : Loc.s(R.string.m_loading_series)));
        exec.execute(() -> {
            try {
                final int total = Catalog.countItems(MainActivity.this, t, c.id, null, cf);
                if (total <= 0) {
                    ui.post(() -> {
                        if (destroyed || req != gen) return;
                        showState(Loc.s(R.string.m_no_entries_in_this_category));
                    });
                    return;
                }
                if (total <= 320) {
                    final List<Models.Tile> parsed = Catalog.loadItems(MainActivity.this, t, c.id, cf);
                    ui.post(() -> {
                        if (destroyed || req != gen) return;
                        if (parsed.isEmpty()) showState(Loc.s(R.string.m_no_entries_in_this_category));
                        else applyTiles(parsed);
                    });
                } else {
                    // Large category: only the visible page is loaded; never all 800,000 rows at once.
                    final PagedTiles pt = new PagedTiles(MainActivity.this, t, c.id, null, cf);
                    pt.get(0);
                    ui.post(() -> {
                        if (destroyed || req != gen) return;
                        if (pt.size() <= 0) showState(Loc.s(R.string.m_no_entries_in_this_category));
                        else applyPagedTiles(pt);
                    });
                }
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed || req != gen) return;
                    loading.setVisibility(View.GONE);
                    showState(errorText(e));
                });
            }
        });
    }

    private static Models.Tile liveTile(Models.LiveChannel ch) {
        Models.Tile tl = new Models.Tile();
        tl.id = ch.id;
        tl.name = ch.name;
        tl.logo = ch.logo;
        tl.kind = "live";
        tl.ext = "ts";
        tl.sub = "";
        tl.live = ch;
        return tl;
    }

    private static Models.Tile storedTile(JSONObject o, String kind) {
        Models.Tile tl = new Models.Tile();
        tl.kind = kind;
        tl.id = o.optString("id", "");
        tl.name = o.optString("name", "");
        tl.logo = o.optString("logo", "");
        tl.ext = o.optString("ext", "mp4");
        tl.cat = o.optString("cat", "");
        tl.sub = "";
        return tl;
    }

    private void retryCurrent() {
        if (tab == TAB_ACCOUNT) return;
        if (tab == TAB_GUIDE) {
            if (!guideLoaded || guideStore == null) {
                gen++;
                enterGuide();
            } else {
                showGuideForSelection();
            }
            return;
        }
        if (!Catalog.hasType(this, tab)) {
            showCatalogProgressState();
            if (!catalogRefreshing) startCatalogRefresh(false);
            return;
        }
        Models.Category current = findCat(currentCatId);
        if (current != null) {
            loadItems(tab, current);
        } else {
            catsMem.remove(tab);
            switchTab(tab);
        }
    }

    private void showState(String msg) {
        showState(msg, true);
    }

    private void showState(String msg, boolean showRetry) {
        loading.setVisibility(View.GONE);
        pagedMode = false;
        pagedTiles = null;
        tiles.clear();
        notifyTileAdapters();
        grid.setVisibility(View.INVISIBLE);
        liveList.setVisibility(View.GONE);
        guidePane.setVisibility(View.GONE);
        stateBox.setVisibility(View.VISIBLE);
        tvState.setText(msg);
        btnRetry.setVisibility(showRetry ? View.VISIBLE : View.GONE);
        showingCatalogProgress = false;
        catalogProgress.setVisibility(View.GONE);
        tvCatalogProgress.setVisibility(View.GONE);
    }

    /**
     * Waiting state with a horizontal progress bar (list download/import or background TV guide)
     * instead of an endless spinner. Used while the app finishes work in the background.
     */
    private void showAutoWaitState(String msg) {
        loading.setVisibility(View.GONE);
        pagedMode = false;
        pagedTiles = null;
        tiles.clear();
        notifyTileAdapters();
        grid.setVisibility(View.INVISIBLE);
        liveList.setVisibility(View.GONE);
        guidePane.setVisibility(View.GONE);
        stateBox.setVisibility(View.VISIBLE);
        tvState.setText(msg);
        btnRetry.setVisibility(View.GONE);
        showingCatalogProgress = true;
        updateCatalogProgressViews();
    }

    /** Both adapters share the tile list; keep them in sync so hidden views never hold stale data. */
    private void notifyTileAdapters() {
        tileAdapter.notifyDataSetChanged();
        liveAdapter.notifyDataSetChanged();
    }

    private void applyTiles(List<Models.Tile> list) {
        pagedMode = false;
        pagedTiles = null;
        showingCatalogProgress = false;
        catalogProgress.setVisibility(View.GONE);
        tvCatalogProgress.setVisibility(View.GONE);
        tiles.clear();
        tiles.addAll(list);
        notifyTileAdapters();
        stateBox.setVisibility(View.GONE);
        loading.setVisibility(View.GONE);
        guidePane.setVisibility(View.GONE);
        // Live channels are shown as a list with the current programme under each channel.
        boolean liveMode = tab == TAB_LIVE && !searchMode && !tiles.isEmpty() && "live".equals(tiles.get(0).kind);
        if (liveMode) {
            grid.setVisibility(View.GONE);
            liveList.setVisibility(View.VISIBLE);
            liveList.post(() -> liveList.setSelection(0));
            ensureLiveEpgRange(0, Math.min(tiles.size(), 100));
        } else {
            liveList.setVisibility(View.GONE);
            grid.setVisibility(View.VISIBLE);
            updateColumns();
            grid.post(() -> grid.setSelection(0));
        }
        initialContentFocus(liveMode);
    }

    /** Shows a large category from SQLite pages; only the visible rows are in memory. */
    private void applyPagedTiles(PagedTiles pt) {
        pagedMode = true;
        pagedTiles = pt;
        showingCatalogProgress = false;
        catalogProgress.setVisibility(View.GONE);
        tvCatalogProgress.setVisibility(View.GONE);
        tiles.clear();
        notifyTileAdapters();
        stateBox.setVisibility(View.GONE);
        loading.setVisibility(View.GONE);
        guidePane.setVisibility(View.GONE);
        boolean liveMode = tab == TAB_LIVE && !searchMode && pt.type == Catalog.TYPE_LIVE;
        if (liveMode) {
            grid.setVisibility(View.GONE);
            liveList.setVisibility(View.VISIBLE);
            liveList.post(() -> liveList.setSelection(0));
            ensureLiveEpgRange(0, Math.min(pt.size(), 100));
        } else {
            liveList.setVisibility(View.GONE);
            grid.setVisibility(View.VISIBLE);
            updateColumns();
            grid.post(() -> grid.setSelection(0));
        }
        initialContentFocus(liveMode);
    }

    private void initialContentFocus(boolean liveMode) {
        if (!initialFocusDone && !searchMode) {
            // TV: start in the content so the remote can pick a channel or film right away.
            initialFocusDone = true;
            final View target = liveMode ? liveList : grid;
            target.post(() -> {
                if (!destroyed && target.getVisibility() == View.VISIBLE) target.requestFocus();
            });
        }
    }

    private Models.Tile getTileAt(int position) {
        if (pagedMode) return pagedTiles == null ? null : pagedTiles.get(position);
        return position >= 0 && position < tiles.size() ? tiles.get(position) : null;
    }

    /** SQLite page cache: a small window of rows instead of the whole (possibly huge) category. */
    private final class PagedTiles {
        final int type;
        final String catId;
        final ArrayList<String> hidden;
        final ArrayList<String> countries;
        final int total;
        final LinkedHashMap<Integer, ArrayList<Models.Tile>> pages =
                new LinkedHashMap<Integer, ArrayList<Models.Tile>>(16, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<Integer, ArrayList<Models.Tile>> eldest) {
                        return size() > 8;
                    }
                };

        PagedTiles(Context ctx, int type, String catId, List<String> hiddenCats, List<String> countries) {
            this.type = type;
            this.catId = catId;
            this.hidden = hiddenCats == null ? null : new ArrayList<>(hiddenCats);
            this.countries = countries == null || countries.isEmpty() ? null : new ArrayList<>(countries);
            this.total = Catalog.countItems(ctx, type, catId, this.hidden, this.countries);
        }

        int size() { return total; }

        synchronized Models.Tile get(int position) {
            if (position < 0 || position >= total) return null;
            int p = position / Catalog.PAGE_SIZE;
            ArrayList<Models.Tile> page = page(p);
            int idx = position - p * Catalog.PAGE_SIZE;
            return idx >= 0 && idx < page.size() ? page.get(idx) : null;
        }

        private ArrayList<Models.Tile> page(int p) {
            ArrayList<Models.Tile> cached = pages.get(p);
            if (cached != null) return cached;
            List<Models.Tile> loaded = null;
            if (p > 0) {
                ArrayList<Models.Tile> prev = pages.get(p - 1);
                if (prev != null && !prev.isEmpty()) {
                    int lastOrd = prev.get(prev.size() - 1).ord;
                    loaded = Catalog.loadItemsAfter(MainActivity.this, type, catId, hidden, lastOrd, Catalog.PAGE_SIZE, countries);
                }
            }
            if (loaded == null) {
                loaded = Catalog.loadItemsAt(MainActivity.this, type, catId, hidden, p * Catalog.PAGE_SIZE, Catalog.PAGE_SIZE, countries);
            }
            ArrayList<Models.Tile> al = new ArrayList<>(loaded);
            pages.put(p, al);
            return al;
        }
    }

    private void onTileClick(Models.Tile t) {
        if ("epg".equals(t.kind)) {
            Models.Programme p = guideSearchProgs.get(t.id + "|" + t.progStart);
            Models.Tile ch = guideSearchChannels.get(t.id);
            if (ch == null) {
                Models.LiveChannel lc = Catalog.liveById(this, t.id);
                if (lc != null) ch = liveTile(lc);
            }
            if (ch != null && p != null) openProgrammeDialog(ch, p);
            return;
        }
        if ("live".equals(t.kind)) {
            startPlayer("live", t.id, "ts", t.name, searchMode ? CAT_ALL : currentCatId, t.logo);
        } else if ("movie".equals(t.kind)) {
            startPlayer("movie", t.id, t.ext, t.name, t.cat, t.logo);
        } else {
            openSeries(t);
        }
    }

    private boolean onTileLongClick(Models.Tile t) {
        if ("live".equals(t.kind) && t.live != null) {
            boolean added = prefs.toggleFavorite(t.live);
            Toast.makeText(this, added ? Loc.s(R.string.m_added_to_favourites) : Loc.s(R.string.m_removed_from_favourites), Toast.LENGTH_SHORT).show();
            if (!searchMode && tab == TAB_LIVE) {
                if (FAV_ID.equals(currentCatId)) {
                    Models.Category cc = findCat(FAV_ID);
                    if (cc != null) loadItems(TAB_LIVE, cc);
                }
            }
            return true;
        }
        if ("movie".equals(t.kind) || "series".equals(t.kind)) {
            boolean added = prefs.toggleWatch(t.kind, t.id, t.name, t.logo, t.ext, t.cat);
            Toast.makeText(this, added ? Loc.s(R.string.m_added_to_watchlist) : Loc.s(R.string.m_removed_from_watchlist), Toast.LENGTH_SHORT).show();
            if (!searchMode && tab <= TAB_SERIES) {
                if (RESUME_ID.equals(currentCatId) || WATCH_ID.equals(currentCatId)) {
                    Models.Category cc = findCat(currentCatId);
                    if (cc != null) loadItems(tab, cc);
                }
                rebuildSideCategories(tab);
            }
            return true;
        }
        return false;
    }

    /** Loads today's programmes only for the visible block of live channels (not all 800,000). */
    private void ensureLiveEpgPosition(int position) {
        int total = pagedMode ? (pagedTiles == null ? 0 : pagedTiles.size()) : tiles.size();
        if (total <= 0) return;
        int start = Math.max(0, (position / 80) * 80);
        ensureLiveEpgRange(start, Math.min(total - start, 80));
    }

    private void ensureLiveEpgRange(int start, int count) {
        if (destroyed || tab != TAB_LIVE || searchMode) return;
        final long today = dayStart(0);
        int total = pagedMode ? (pagedTiles == null ? 0 : pagedTiles.size()) : tiles.size();
        if (total <= 0) return;
        final List<String> ids = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        long now = System.currentTimeMillis();
        int end = Math.min(total, start + Math.max(0, count));
        for (int i = Math.max(0, start); i < end; i++) {
            Models.Tile t = getTileAt(i);
            if (t == null || t.live == null) continue;
            String key = t.id + "|" + today;
            if (epgCache.containsKey(key) || liveEpgPending.contains(key)) continue;
            Long retry = liveEpgRetryAt.get(key);
            if (retry != null && retry > now) continue;
            if (seen.add(t.id)) ids.add(t.id);
        }
        if (ids.isEmpty()) return;
        final ArrayList<String> fc = new ArrayList<>(ids);
        for (String cid : fc) liveEpgPending.add(cid + "|" + today);
        final int req = liveEpgGen;
        final String base = prefs.getServer();
        final String token = prefs.getToken();
        final long fromSec = today / 1000L;
        final long toSec = (today + DAY_MS) / 1000L;
        exec.execute(() -> {
            for (int i = 0; i < fc.size(); i += 100) {
                if (destroyed || req != liveEpgGen) return;
                final List<String> chunk = fc.subList(i, Math.min(fc.size(), i + 100));
                StringBuilder csv = new StringBuilder();
                for (String cid : chunk) {
                    if (csv.length() > 0) csv.append(',');
                    csv.append(cid);
                }
                try {
                    JSONObject r = api.epgCached(base, token, fromSec, toSec, csv.toString(), "lv_" + csv.toString().hashCode() + "_" + fromSec);
                    final JSONObject fr = r;
                    final ArrayList<String> fchunk = new ArrayList<>(chunk);
                    ui.post(() -> {
                        if (destroyed || req != liveEpgGen) return;
                        mergeEpg(fr, today);
                        JSONObject chs = fr.optJSONObject("channels");
                        boolean firstLoad = prefs.isDirect() && DirectEpg.isRefreshing() && !DirectEpg.hasData(MainActivity.this);
                        for (String cid : fchunk) {
                            String key = cid + "|" + today;
                            liveEpgPending.remove(key);
                            if ((chs == null || !chs.has(cid)) && !firstLoad) epgCache.put(key, new ArrayList<>());
                        }
                        if (tab == TAB_LIVE && liveList.getVisibility() == View.VISIBLE) liveAdapter.notifyDataSetChanged();
                    });
                } catch (final Exception e) {
                    if (e instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) e).code)) {
                        final String msg = e.getMessage();
                        ui.post(() -> { if (!destroyed) sessionLost(msg); });
                        return;
                    }
                    final long retryAt = System.currentTimeMillis() + 60000L;
                    final ArrayList<String> fchunk = new ArrayList<>(chunk);
                    ui.post(() -> {
                        if (destroyed) return;
                        // Do not hammer the server: retry this block after a minute.
                        for (String cid : fchunk) {
                            String key = cid + "|" + today;
                            liveEpgPending.remove(key);
                            liveEpgRetryAt.put(key, retryAt);
                        }
                        if (tab == TAB_LIVE && liveList.getVisibility() == View.VISIBLE) liveAdapter.notifyDataSetChanged();
                    });
                }
            }
        });
    }

    /** Second line of a live row: current programme, next programme or "Kein Programm". */
    private String liveNowLine(String cid) {
        ArrayList<Models.Programme> list = epgCache.get(cid + "|" + dayStart(0));
        if (list == null) return "";
        if (list.isEmpty()) return Loc.s(R.string.m_no_programme);
        long now = System.currentTimeMillis();
        for (Models.Programme p : list) {
            if (p.s <= now && p.e > now) {
                return Loc.s(R.string.m_now) + p.title + "  ·  " + hhmm.format(new Date(p.s)) + "–" + hhmm.format(new Date(p.e));
            }
        }
        for (Models.Programme p : list) {
            if (p.s > now) return Loc.s(R.string.m_from) + hhmm.format(new Date(p.s)) + ": " + p.title;
        }
        return Loc.s(R.string.m_no_programme);
    }

    private void updateColumns() {
        int w = grid.getWidth();
        if (w <= 0) return;
        float d = getResources().getDisplayMetrics().density;
        int wdp = (int) (w / d);
        int cols;
        if (tab == TAB_LIVE) cols = Math.max(2, wdp / 160);
        else cols = Math.max(2, wdp / 132);
        if (cols > 8) cols = 8;
        if (grid.getNumColumns() != cols) grid.setNumColumns(cols);
    }

    private String errorText(Exception e) {
        if (e instanceof Api.ApiException) return e.getMessage();
        return Loc.s(R.string.m_server_not_reachable_ncheck_your_int) + e.getMessage() + ")";
    }

    private boolean handleSessionError(Exception e) {
        if (e instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) e).code)) {
            sessionLost(e.getMessage());
            return true;
        }
        return false;
    }

    // ---------------------------------------------------------------- search

    private void openSearch() {
        if (tab == TAB_ACCOUNT) switchTab(TAB_LIVE);
        if (tab > TAB_GUIDE) return;
        searchMode = true;
        searchQuery = "";
        focusSearchResults = false;
        searchWaitingForLists = false;
        guideSearchWaiting = false;
        pendingGuideSearchQuery = "";
        searchCountries.clear();
        updateSearchCountryLabel();
        applyFocusMap(tab);
        searchRow.setVisibility(View.VISIBLE);
        leftPane.setVisibility(View.GONE);
        leftDivider.setVisibility(View.GONE);
        guidePane.setVisibility(View.GONE);
        liveList.setVisibility(View.GONE);
        etSearch.setHint(tab == TAB_GUIDE
                ? Loc.s(R.string.m_search_programmes_in_the_guide_today)
                : Loc.s(R.string.m_search_channels_movies_series));
        suppressSearch = true;
        etSearch.setText("");
        suppressSearch = false;
        showSearchStartState();
        etSearch.requestFocus();
        ui.postDelayed(() -> {
            if (destroyed) return;
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(etSearch, InputMethodManager.SHOW_IMPLICIT);
        }, 150);
    }

    private void exitSearchMode(boolean reload) {
        if (!searchMode) {
            searchRow.setVisibility(View.GONE);
            return;
        }
        searchMode = false;
        focusSearchResults = false;
        searchWaitingForLists = false;
        guideSearchWaiting = false;
        pendingGuideSearchQuery = "";
        searchCountries.clear();
        searchGen++;
        ui.removeCallbacks(searchTask);
        suppressSearch = true;
        etSearch.setText("");
        suppressSearch = false;
        searchRow.setVisibility(View.GONE);
        leftPane.setVisibility(View.VISIBLE);
        leftDivider.setVisibility(View.VISIBLE);
        applyFocusMap(tab);
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            try { imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0); } catch (Throwable ignored) { }
        }
        guideSearchProgs.clear();
        guideSearchChannels.clear();
        if (reload && tab == TAB_GUIDE) {
            grid.setVisibility(View.GONE);
            if (guideCount() <= 0) {
                enterGuide();
                btnSearch.requestFocus();
                return;
            }
            showGuideForSelection();
            btnSearch.requestFocus();
            return;
        }
        if (reload && tab <= TAB_SERIES) {
            Models.Category cur = findCat(currentCatId);
            if (cur != null) loadItems(tab, cur);
            else switchTab(tab);
            btnSearch.requestFocus();
        }
    }

    private void onSearchTextChanged(String s) {
        if (suppressSearch || !searchMode) return;
        searchQuery = s == null ? "" : s.trim();
        ui.removeCallbacks(searchTask);
        if (searchQuery.length() < 2) {
            searchGen++;
            searchWaitingForLists = false;
            guideSearchWaiting = false;
            pendingGuideSearchQuery = "";
            loading.setVisibility(View.GONE);
            showSearchStartState();
            return;
        }
        ui.postDelayed(searchTask, 350);
    }

    /** Called from the keyboard/remote Enter or Search key: search at once and hide the keyboard. */
    private void submitSearchFromKeyboard() {
        if (!searchMode) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            try { imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0); } catch (Throwable ignored) { }
        }
        ui.removeCallbacks(searchTask);
        String q = etSearch.getText() == null ? "" : etSearch.getText().toString().trim();
        searchQuery = q;
        if (q.length() >= 2) {
            focusSearchResults = true;
            performSearch(q);
        } else {
            searchGen++;
            loading.setVisibility(View.GONE);
            showSearchStartState();
        }
    }

    /** Message shown in the search area before at least two characters are typed. */
    private void showSearchStartState() {
        showState(tab == TAB_GUIDE
                ? Loc.s(R.string.m_search_today_s_programmes_ntype_at_l)
                : Loc.s(R.string.m_search_for_channels_movies_and_serie), false);
    }

    /** After a keyboard search the focus jumps to the first hit. */
    private void focusSearchGridIfWanted() {
        if (!focusSearchResults) return;
        focusSearchResults = false;
        grid.post(() -> {
            if (!destroyed && searchMode && grid.getVisibility() == View.VISIBLE) grid.requestFocus();
        });
    }

    private void performSearch(final String q) {
        if (tab == TAB_GUIDE) {
            performGuideSearch(q);
            return;
        }
        final int req = ++searchGen;
        searchWaitingForLists = false;
        guideSearchWaiting = false;
        pendingGuideSearchQuery = "";
        showAutoWaitState(Loc.s(R.string.m_searching));
        grid.setVisibility(View.INVISIBLE);
        guidePane.setVisibility(View.GONE);
        final String[] tokens = q.toLowerCase(Locale.GERMANY).split("\\s+");
        final boolean locked = vodSeriesLocked();
        final boolean hide = hiddenLocked();
        final ArrayList<String> hiddenSnapshot = new ArrayList<>(hiddenCats);
        final ArrayList<String> countries = effectiveSearchCountries();
        exec.execute(() -> {
            final ArrayList<Models.Tile> out = new ArrayList<>();
            final Exception[] firstError = new Exception[1];
            boolean missing = false;
            try {
                missing |= searchOneType(Catalog.TYPE_LIVE, tokens, 30, hiddenSnapshot, hide, countries, out, firstError);
                if (!locked) {
                    missing |= searchOneType(Catalog.TYPE_VOD, tokens, 40, hiddenSnapshot, hide, countries, out, firstError);
                    missing |= searchOneType(Catalog.TYPE_SERIES, tokens, 30, hiddenSnapshot, hide, countries, out, firstError);
                }
                if (out.isEmpty() && firstError[0] != null && !missing) throw firstError[0];
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed || req != searchGen || !searchMode) return;
                    loading.setVisibility(View.GONE);
                    searchWaitingForLists = false;
                    if (handleSessionError(e)) return;
                    showState(errorText(e), true);
                });
                return;
            }
            final ArrayList<Models.Tile> fout = out;
            final boolean stillLoading = missing && Catalog.isRefreshing();
            ui.post(() -> {
                if (destroyed || req != searchGen || !searchMode) return;
                loading.setVisibility(View.GONE);
                searchWaitingForLists = stillLoading;
                if (fout.isEmpty()) {
                    focusSearchResults = false;
                    if (stillLoading) {
                        showAutoWaitState(Loc.s(R.string.m_the_lists_are_still_loading_nthe_sea));
                    } else {
                        showState(Loc.s(R.string.m_no_results_for) + q + Loc.s(R.string.m_text_2), false);
                    }
                    return;
                }
                showingCatalogProgress = false;
                stateBox.setVisibility(View.GONE);
                updateCatalogProgressViews();
                guidePane.setVisibility(View.GONE);
                liveList.setVisibility(View.GONE);
                grid.setVisibility(View.VISIBLE);
                tiles.clear();
                tiles.addAll(fout);
                notifyTileAdapters();
                updateColumns();
                grid.post(() -> grid.setSelection(0));
                focusSearchGridIfWanted();
            });
        });
    }

    /**
     * Searches one list when local data exists. Missing lists are downloaded only when no list
     * refresh is running; otherwise true is returned so the search can restart when data arrives.
     */
    private boolean searchOneType(int type, String[] tokens, int limit, List<String> hidden, boolean hide,
                                  List<String> countries, List<Models.Tile> out, Exception[] firstError)
            throws IOException, JSONException {
        if (!Catalog.hasType(this, type)) {
            if (Catalog.isRefreshing()) return true;
            ensureTypeForSearch(type, firstError);
            if (!Catalog.hasType(this, type)) return true;
        }
        out.addAll(Catalog.search(this, type, tokens, limit, hidden, hide, countries));
        return false;
    }

    /** Downloads a missing list for the search, but keeps searching local data when it fails. */
    private void ensureTypeForSearch(int type, Exception[] firstError) throws IOException, JSONException {
        try {
            Catalog.ensureType(this, api, type);
        } catch (Api.ApiException ae) {
            if (Api.isSessionError(ae.code)) throw ae;
            if (firstError[0] == null) firstError[0] = ae;
        } catch (IOException io) {
            if (io instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) io).code)) throw io;
            if (firstError[0] == null) firstError[0] = io;
        } catch (JSONException je) {
            if (firstError[0] == null) firstError[0] = je;
        }
    }

    /** True when the title contains every search word. */
    private static boolean titleHasAllTokens(String title, String[] tokens) {
        String t = title == null ? "" : title.toLowerCase(Locale.GERMANY);
        for (String tok : tokens) {
            if (!t.contains(tok)) return false;
        }
        return true;
    }

    /**
     * Searches today's programme titles on all guide channels with the active filters and pin
     * lock and shows the hits as tiles. Channels without an EPG id are skipped. In direct mode
     * with XMLTV only the local EPG files are read; otherwise the channels are requested in
     * chunks of 100 until all are checked or GUIDE_SEARCH_LIMIT hits are found.
     */
    private void performGuideSearch(final String q) {
        final int req = ++searchGen;
        pendingGuideSearchQuery = "";
        guideSearchWaiting = false;
        showAutoWaitState(Loc.s(R.string.m_searching_the_guide));
        grid.setVisibility(View.INVISIBLE);
        guidePane.setVisibility(View.GONE);
        startProgressTicker();
        // Direct mode: wait for the background XMLTV load with a real progress bar instead of
        // searching an empty guide. The search restarts by itself when the guide is ready.
        if (prefs.isDirect() && !DirectEpg.hasData(this) && DirectEpg.refreshInBackground(this, false)) {
            pendingGuideSearchQuery = q;
            guideSearchWaiting = true;
            showAutoWaitState(Loc.s(R.string.m_tv_guide_is_loading_nthe_search_star));
            return;
        }
        final String base = prefs.getServer();
        final String token = prefs.getToken();
        final long today = dayStart(0);
        final long fromSec = today / 1000L;
        final long toSec = (today + DAY_MS) / 1000L;
        final String[] tokens = q.toLowerCase(Locale.GERMANY).split("\\s+");
        final List<String> hiddenSql = hiddenLocked() ? new ArrayList<>(hiddenCats) : null;
        final List<String> countries = effectiveSearchCountries();
        exec.execute(() -> {
            try {
                if (!Catalog.hasType(MainActivity.this, Catalog.TYPE_LIVE)) {
                    if (Catalog.isRefreshing()) {
                        ui.post(() -> {
                            if (destroyed || req != searchGen || !searchMode || tab != TAB_GUIDE) return;
                            pendingGuideSearchQuery = q;
                            guideSearchWaiting = true;
                            showAutoWaitState(Loc.s(R.string.m_the_channel_list_is_loading_nthe_sea));
                        });
                        return;
                    }
                    Catalog.ensureType(MainActivity.this, api, Catalog.TYPE_LIVE);
                    if (prefs.isDirect() && !DirectEpg.hasData(MainActivity.this)
                            && DirectEpg.refreshInBackground(MainActivity.this, false)) {
                        ui.post(() -> {
                            if (destroyed || req != searchGen || !searchMode || tab != TAB_GUIDE) return;
                            pendingGuideSearchQuery = q;
                            guideSearchWaiting = true;
                            showAutoWaitState(Loc.s(R.string.m_tv_guide_is_loading_nthe_search_star));
                        });
                        return;
                    }
                }
                final ArrayList<GuideHit> hits = new ArrayList<>();
                boolean capped = false;
                int afterOrd = -1;
                while (!destroyed && req == searchGen) {
                    List<Models.Tile> chans = Catalog.loadEpgChannelsAfter(MainActivity.this, hiddenSql, countries, afterOrd, 100);
                    if (chans.isEmpty()) break;
                    afterOrd = chans.get(chans.size() - 1).ord;
                    StringBuilder csv = new StringBuilder();
                    for (Models.Tile t : chans) {
                        if (csv.length() > 0) csv.append(',');
                        csv.append(t.id);
                    }
                    JSONObject r = api.epgCached(base, token, fromSec, toSec, csv.toString(),
                            "gs_" + csv.toString().hashCode() + "_" + fromSec, true);
                    JSONObject chs = r.optJSONObject("channels");
                    if (chs == null) continue;
                    for (Models.Tile t : chans) {
                        for (Models.Programme p : Models.parseProgrammes(chs, t.id)) {
                            if (!titleHasAllTokens(p.title, tokens)) continue;
                            hits.add(new GuideHit(t, p));
                            if (hits.size() >= GUIDE_SEARCH_LIMIT) {
                                capped = true;
                                break;
                            }
                        }
                        if (capped) break;
                    }
                    if (capped) break;
                }
                Collections.sort(hits, (a, b) -> Long.compare(a.p.s, b.p.s));
                final ArrayList<GuideHit> fh = hits;
                final boolean fcapped = capped;
                ui.post(() -> {
                    if (destroyed || req != searchGen || !searchMode || tab != TAB_GUIDE) return;
                    pendingGuideSearchQuery = "";
                    guideSearchWaiting = false;
                    loading.setVisibility(View.GONE);
                    guideSearchProgs.clear();
                    guideSearchChannels.clear();
                    if (fh.isEmpty()) {
                        focusSearchResults = false;
                        showState(Loc.s(R.string.m_no_programmes_found_for) + q + Loc.s(R.string.m_text_2), false);
                        return;
                    }
                    showingCatalogProgress = false;
                    stateBox.setVisibility(View.GONE);
                    updateCatalogProgressViews();
                    guidePane.setVisibility(View.GONE);
                    liveList.setVisibility(View.GONE);
                    grid.setVisibility(View.VISIBLE);
                    tiles.clear();
                    for (GuideHit h : fh) {
                        Models.Tile tl = new Models.Tile();
                        tl.kind = "epg";
                        tl.id = h.ch.id;
                        tl.name = h.p.title;
                        tl.cat = h.ch.cat;
                        tl.logo = "";
                        tl.progStart = h.p.s;
                        tl.sub = hhmm.format(new Date(h.p.s)) + "–" + hhmm.format(new Date(h.p.e)) + " · " + h.ch.name;
                        tiles.add(tl);
                        guideSearchProgs.put(h.ch.id + "|" + h.p.s, h.p);
                        guideSearchChannels.put(h.ch.id, h.ch);
                    }
                    if (fcapped) {
                                Toast.makeText(MainActivity.this, Loc.s(R.string.m_only_the_first) + GUIDE_SEARCH_LIMIT
                + Loc.s(R.string.m_results_are_shown_please_narrow_the), Toast.LENGTH_LONG).show();
                    }
                    notifyTileAdapters();
                    updateColumns();
                    grid.post(() -> grid.setSelection(0));
                    focusSearchGridIfWanted();
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed || req != searchGen || !searchMode || tab != TAB_GUIDE) return;
                    pendingGuideSearchQuery = "";
                    guideSearchWaiting = false;
                    loading.setVisibility(View.GONE);
                    if (handleSessionError(e)) return;
                    showState(errorText(e), true);
                });
            }
        });
    }

    // ---------------------------------------------------------------- TV guide

    private long dayStart(int offset) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (offset != 0) c.add(Calendar.DAY_OF_YEAR, offset);
        return c.getTimeInMillis();
    }

    private void updateDayLabel() {
        long day = dayStart(guideDayOffset);
        String prefix;
        if (guideDayOffset == 0) prefix = Loc.s(R.string.m_today);
        else if (guideDayOffset == 1) prefix = Loc.s(R.string.m_tomorrow);
        else if (guideDayOffset == -1) prefix = Loc.s(R.string.m_yesterday);
        else prefix = "";
        SimpleDateFormat longFmt = new SimpleDateFormat(Loc.s(R.string.m_eee_mmm_d), numLocale());
        SimpleDateFormat shortFmt = new SimpleDateFormat(Loc.s(R.string.m_mmm_d), numLocale());
        String date = prefix.isEmpty() ? longFmt.format(new Date(day)) : shortFmt.format(new Date(day));
        tvGuideDay.setText(prefix.isEmpty() ? date : prefix + ", " + date);
    }

    private int guideCount() {
        return guideStore == null ? 0 : guideStore.size();
    }

    private Models.Tile guideChannelAt(int position) {
        return guideStore == null ? null : guideStore.get(position);
    }

    /** Drops cached guide channels so the next Guide visit applies the current lock state. */
    private void resetGuide() {
        guideStore = null;
        guideLoaded = false;
        guideSelected = -1;
        guideShownChannelId = "";
        guideWantedKey = "";
        guideAdapter.selectedPos = -1;
        guideAdapter.notifyDataSetChanged();
        overviewGen++;
        overviewLoading = false;
        overviewDayFor = -1;
    }

    private void enterGuide() {
        gen++;
        browser.setVisibility(View.VISIBLE);
        accountView.setVisibility(View.GONE);
        leftPane.setVisibility(View.VISIBLE);
        leftDivider.setVisibility(View.VISIBLE);
        tvLeftTitle.setText(Loc.s(R.string.m_channels));
        pagedMode = false;
        pagedTiles = null;
        showingCatalogProgress = false;
        catalogProgress.setVisibility(View.GONE);
        tvCatalogProgress.setVisibility(View.GONE);
        tiles.clear();
        notifyTileAdapters();
        grid.setVisibility(View.GONE);
        stateBox.setVisibility(View.GONE);
        loading.setVisibility(View.GONE);
        if (catList.getAdapter() != guideAdapter) catList.setAdapter(guideAdapter);
        updateDayLabel();
        if (!guideLoaded || guideStore == null) {
            guidePane.setVisibility(View.GONE);
            guideAdapter.notifyDataSetChanged();
            showState(Loc.s(R.string.m_tv_guide_is_loading), false);
            loadGuideChannels();
        } else {
            if (guideSelected < 0 || guideSelected >= guideCount()) guideSelected = 0;
            guideAdapter.selectedPos = guideSelected;
            guideAdapter.notifyDataSetChanged();
            final int sel = guideSelected;
            catList.post(() -> {
                if (!destroyed && tab == TAB_GUIDE && sel < guideCount()) catList.setSelection(sel);
            });
            showGuideForSelection();
            if (!guideWaitingForEpg && overviewDayFor != dayStart(0) && !overviewLoading) loadTodayOverview();
        }
    }

    private void loadGuideChannels() {
        final int req = gen;
        final List<String> hiddenSnapshot = hiddenLocked() ? new ArrayList<>(hiddenCats) : null;
        final List<String> countrySnapshot = countryFilter.isEmpty() ? null : new ArrayList<>(countryFilter);
        exec.execute(() -> {
            try {
                if (!Catalog.hasType(MainActivity.this, Catalog.TYPE_LIVE)) {
                    ui.post(() -> {
                        if (destroyed || req != gen || searchMode) return;
                        if (catalogRefreshing) {
                            showAutoWaitState(Loc.s(R.string.m_the_channel_list_is_loading_nthe_tv));
                        } else if (autoRefreshAllowed()) {
                            showCatalogProgressState();
                            startCatalogRefresh(false);
                        } else {
                            showState(Loc.s(R.string.m_the_channel_list_could_not_be_loaded), true);
                        }
                    });
                    return;
                }
                // Paged guide channel list: only the visible rows are loaded from SQLite.
                final PagedTiles store = new PagedTiles(MainActivity.this, Catalog.TYPE_LIVE, null, hiddenSnapshot, countrySnapshot);
                if (store.size() > 0) store.get(0);
                final int total = store.size();
                String want = prefs.getGuideChannel();
                int sel = 0;
                if (!want.isEmpty()) {
                    int idx = Catalog.liveIndexForId(MainActivity.this, want, hiddenSnapshot, countrySnapshot);
                    if (idx >= 0 && idx < total) sel = idx;
                }
                final int fsel = sel;
                ui.post(() -> {
                    if (destroyed || req != gen || searchMode) return;
                    if (total <= 0) {
                        if (tab == TAB_GUIDE) showState(Loc.s(R.string.m_no_channels_found), true);
                        return;
                    }
                    guideStore = store;
                    guideLoaded = true;
                    scheduleAutoRefresh();
                    guideSelected = fsel;
                    guideShownChannelId = "";
                    guideWantedKey = "";
                    guideAdapter.selectedPos = guideSelected;
                    guideAdapter.notifyDataSetChanged();
                    if (tab != TAB_GUIDE || req != gen) return;
                    catList.post(() -> {
                        if (!destroyed && tab == TAB_GUIDE && fsel < guideCount()) catList.setSelection(fsel);
                    });
                    showGuideForSelection();
                    if (!guideWaitingForEpg && overviewDayFor != dayStart(0) && !overviewLoading) loadTodayOverview();
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed || req != gen || searchMode) return;
                    if (handleSessionError(e)) return;
                    if (tab == TAB_GUIDE) showState(errorText(e), true);
                });
            }
        });

    }

    private void selectGuideAt(int position) {
        if (tab != TAB_GUIDE || destroyed) return;
        if (position < 0 || position >= guideCount()) return;
        Models.Tile ch = guideChannelAt(position);
        if (ch == null) return;
        if (position == guideSelected && ch.id.equals(guideShownChannelId)) return;
        guideSelected = position;
        prefs.setGuideChannel(ch.id);
        if (guideAdapter.selectedPos != position) {
            guideAdapter.selectedPos = position;
            guideAdapter.notifyDataSetChanged();
        }
        showGuideForSelection();
    }

    private void showGuideForSelection() {
        if (guideCount() <= 0) return;
        if (guideSelected < 0 || guideSelected >= guideCount()) guideSelected = 0;
        final Models.Tile ch = guideChannelAt(guideSelected);
        if (ch == null) return;
        final long dayStart = dayStart(guideDayOffset);
        updateDayLabel();
        guideShownChannelId = ch.id;
        final String key = ch.id + "|" + dayStart;
        guideWantedKey = key;
        // Remember a focused day button: hiding the guide pane while loading would drop its focus.
        final View dayBtn = getCurrentFocus() == btnDayPrev ? btnDayPrev : (getCurrentFocus() == btnDayNext ? btnDayNext : null);
        final ArrayList<Models.Programme> cached = epgCache.get(key);
        // While the very first XMLTV load runs, live rows may have cached empty lists. Treat them
        // as "not ready yet" so the guide shows the progress state instead of "Kein Programm".
        final boolean firstEpgLoad = prefs.isDirect() && !DirectEpg.hasData(this) && DirectEpg.refreshInBackground(this, false);
        if (cached != null && !(firstEpgLoad && cached.isEmpty())) {
            renderProgrammes(cached);
            restoreGuideDayFocus(dayBtn);
            return;
        }
        guideWaitingForEpg = false;
        // First direct-mode load: the XMLTV list is still downloading in the background. Show its
        // progress bar and render the programmes automatically when it is ready.
        if (firstEpgLoad) {
            guideWaitingForEpg = true;
            showAutoWaitState(Loc.s(R.string.m_tv_guide_is_loading_nthe_programmes));
            startProgressTicker();
            return;
        }
        showAutoWaitState(Loc.s(R.string.m_loading_programmes));
        grid.setVisibility(View.GONE);
        final String base = prefs.getServer();
        final String token = prefs.getToken();
        exec.execute(() -> {
            try {
                JSONObject r = api.epgCached(base, token, dayStart / 1000L, (dayStart + DAY_MS) / 1000L, ch.id,
                        "ch_" + ch.id + "_" + (dayStart / 1000L));
                final JSONObject fr = r;
                ui.post(() -> {
                    if (destroyed) return;
                    mergeEpg(fr, dayStart);
                    if (tab != TAB_GUIDE) return;
                    if (!guideWantedKey.equals(key)) return;
                    ArrayList<Models.Programme> list = epgCache.get(key);
                    renderProgrammes(list == null ? new ArrayList<>() : list);
                    guideAdapter.notifyDataSetChanged();
                    restoreGuideDayFocus(dayBtn);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed || tab != TAB_GUIDE) return;
                    if (!guideWantedKey.equals(key)) return;
                    loading.setVisibility(View.GONE);
                    if (handleSessionError(e)) return;
                    showState(errorText(e), true);
                });
            }
        });
    }

    /** Gives focus back to the day button after the guide pane became visible again. */
    private void restoreGuideDayFocus(final View btn) {
        if (btn == null) return;
        btn.post(() -> {
            if (destroyed || tab != TAB_GUIDE || !btn.isShown()) return;
            View f = getCurrentFocus();
            if (f == null || f == btn || f == btnSearch) btn.requestFocus();
        });
    }

    private void mergeEpg(JSONObject r, long dayStart) {
        JSONObject chs = r == null ? null : r.optJSONObject("channels");
        if (chs == null) return;
        // Do not poison the cache with empty lists while the first XMLTV download is running.
        boolean firstLoad = prefs.isDirect() && DirectEpg.isRefreshing() && !DirectEpg.hasData(this);
        Iterator<String> it = chs.keys();
        while (it.hasNext()) {
            String cid = it.next();
            ArrayList<Models.Programme> parsed = new ArrayList<>(Models.parseProgrammes(chs, cid));
            if (parsed.isEmpty() && firstLoad) continue;
            epgCache.put(cid + "|" + dayStart, parsed);
        }
    }

    private void renderProgrammes(List<Models.Programme> list) {
        guideWaitingForEpg = false;
        guideProgrammes.clear();
        guideProgrammes.addAll(list);
        progAdapter.notifyDataSetChanged();
        loading.setVisibility(View.GONE);
        showingCatalogProgress = false;
        stateBox.setVisibility(View.GONE);
        updateCatalogProgressViews();
        grid.setVisibility(View.GONE);
        liveList.setVisibility(View.GONE);
        guideList.setVisibility(View.GONE);
        tvGuideEmpty.setVisibility(View.GONE);
        guidePane.setVisibility(View.VISIBLE);
        if (guideProgrammes.isEmpty()) {
            tvGuideEmpty.setVisibility(View.VISIBLE);
            return;
        }
        guideList.setVisibility(View.VISIBLE);
        final int sel = Math.max(0, currentProgrammeIndex());
        guideList.post(() -> {
            if (!destroyed && tab == TAB_GUIDE) guideList.setSelection(sel);
        });
    }

    /** Index of the first programme that is still running or starts later; 0 when all are over. */
    private int currentProgrammeIndex() {
        long now = System.currentTimeMillis();
        for (int i = 0; i < guideProgrammes.size(); i++) {
            if (guideProgrammes.get(i).e > now) return i;
        }
        return guideProgrammes.isEmpty() ? -1 : 0;
    }

    private void loadTodayOverview() {
        final long today = dayStart(0);
        if (guideWaitingForEpg || overviewLoading || overviewDayFor == today) return;
        StringBuilder ids = new StringBuilder();
        int count = 0;
        int totalChannels = guideCount();
        for (int gi = 0; gi < totalChannels && gi < 200; gi++) {
            Models.Tile t = guideChannelAt(gi);
            if (t == null) continue;
            if (t.live != null && t.live.epgId != null && !t.live.epgId.isEmpty()) {
                if (count > 0) ids.append(',');
                ids.append(t.id);
                count++;
                if (count >= 200) break;
            }
        }
        if (count == 0) {
            overviewDayFor = today;
            return;
        }
        overviewLoading = true;
        final int oreq = ++overviewGen;
        final String allIds = ids.toString();
        final String base = prefs.getServer();
        final String token = prefs.getToken();
        exec.execute(() -> {
            boolean any = false;
            String[] parts = allIds.split(",");
            for (int i = 0; i < parts.length; i += 100) {
                StringBuilder chunk = new StringBuilder();
                for (int j = i; j < Math.min(parts.length, i + 100); j++) {
                    if (chunk.length() > 0) chunk.append(',');
                    chunk.append(parts[j]);
                }
                try {
                    JSONObject r = api.epgCached(base, token, today / 1000L, (today + DAY_MS) / 1000L, chunk.toString(),
                            "ov_" + chunk.toString().hashCode() + "_" + (today / 1000L));
                    final JSONObject fr = r;
                    any = true;
                    ui.post(() -> {
                        if (destroyed || oreq != overviewGen) return;
                        mergeEpg(fr, today);
                        guideAdapter.notifyDataSetChanged();
                        if (tab == TAB_GUIDE) {
                            ArrayList<Models.Programme> cur = epgCache.get(guideWantedKey);
                            if (cur != null && guidePane.getVisibility() != View.VISIBLE && stateBox.getVisibility() != View.VISIBLE) {
                                renderProgrammes(cur);
                            }
                        }
                    });
                } catch (Exception e) {
                    if (e instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) e).code)) {
                        final String msg = e.getMessage();
                        ui.post(() -> {
                            if (!destroyed) sessionLost(msg);
                        });
                        break;
                    }
                }
            }
            final boolean ok = any;
            ui.post(() -> {
                if (destroyed || oreq != overviewGen) return;
                overviewLoading = false;
                if (ok) overviewDayFor = today;
                guideAdapter.notifyDataSetChanged();
            });
        });
    }

    private void openProgrammeDialog(final Models.Tile ch, final Models.Programme p) {
        long now = System.currentTimeMillis();
        boolean current = p.s <= now && p.e > now;
        boolean past = p.e <= now;
        boolean hasArchive = ch.live != null && ch.live.archiveDays > 0;
        boolean canCatch = past && hasArchive
                && p.s >= now - ch.live.archiveDays * DAY_MS && p.e - p.s >= 60000;
        StringBuilder msg = new StringBuilder();
        msg.append(hhmm.format(new Date(p.s))).append(" – ").append(hhmm.format(new Date(p.e))).append(Loc.s(R.string.m_text_3));
        if (p.cat != null && !p.cat.isEmpty()) msg.append("  ·  ").append(p.cat);
        if (p.desc != null && !p.desc.trim().isEmpty()) msg.append("\n\n").append(p.desc.trim());
        if (past && !hasArchive) msg.append(Loc.s(R.string.m_n_ncatch_up_is_not_available_for_thi));
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(p.title)
                .setMessage(msg.toString())
                .setNegativeButton(Loc.s(R.string.m_close), null);
        if (past) {
            if (canCatch) b.setPositiveButton(Loc.s(R.string.m_catch_up), (d, w) -> startCatchup(ch, p));
        } else if (current) {
            b.setPositiveButton(Loc.s(R.string.m_watch), (d, w) -> startPlayer("live", ch.id, "ts", ch.name, CAT_ALL, ch.logo));
            b.setNeutralButton(Loc.s(R.string.m_record), (d, w) -> startRecordingNow(ch, p));
        } else {
            final boolean has = prefs.hasReminder(ch.id, p.s);
            b.setPositiveButton(has ? Loc.s(R.string.m_delete_reminder) : Loc.s(R.string.m_remind_me), (d, w) -> {
                if (has) {
                    Reminders.remove(MainActivity.this, ch.id, p.s);
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_reminder_deleted), Toast.LENGTH_SHORT).show();
                } else {
                    Reminders.add(MainActivity.this, ch.id, ch.name, p.title, p.s, p.e);
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_reminder_set_5_minutes_before_the_st), Toast.LENGTH_LONG).show();
                    requestNotifPermission();
                }
            });
            final boolean scheduled = prefs.hasScheduledRecording(ch.id, p.s);
            b.setNeutralButton(scheduled ? Loc.s(R.string.m_delete_recording) : Loc.s(R.string.m_record), (d, w) -> {
                if (prefs.hasScheduledRecording(ch.id, p.s)) {
                    ScheduledRecordings.remove(MainActivity.this, ch.id, p.s);
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_scheduled_recording_deleted), Toast.LENGTH_SHORT).show();
                } else {
                    scheduleRecording(ch, p);
                }
            });
        }
        b.show();
    }

    /** Starts a recording of the running programme right away; it stops at the programme end. */
    private void startRecordingNow(Models.Tile ch, Models.Programme p) {
        if (RecordingService.isRecording()) {
            RecordingService.notifyNotStarted(this);
            Toast.makeText(this, Loc.s(R.string.m_a_recording_is_already_running), Toast.LENGTH_LONG).show();
            return;
        }
        requestNotifPermission();
        try {
            String title = p != null && p.title != null && !p.title.isEmpty() ? ch.name + " – " + p.title : ch.name;
            long endMs = p == null ? 0 : p.e + prefs.getRecPost() * 1000L;
            RecordingService.start(this, api.streamUrl("live", ch.id, "ts"), api.streamUrl("live", ch.id, "m3u8"),
                    title, endMs);
            Toast.makeText(this, Loc.s(R.string.m_recording_started) + ch.name, Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, Loc.s(R.string.m_the_recording_could_not_be_started), Toast.LENGTH_LONG).show();
        }
    }

    /** Stores a planned recording; asks when it overlaps another plan, hints to exact alarms. */
    private void scheduleRecording(final Models.Tile ch, final Models.Programme p) {
        final int pre = prefs.getRecPre();
        final int post = prefs.getRecPost();
        final long ns = p.s - pre * 1000L;
        final long ne = p.e + post * 1000L;
        long now = System.currentTimeMillis();
        boolean clash = false;
        for (JSONObject r : prefs.getScheduledRecordings()) {
            long oe = r.optLong("e", 0);
            if (oe <= now) continue;
            long as = r.optLong("s", 0) - pre * 1000L;
            long ae = oe + post * 1000L;
            if (ns < ae && as < ne) { clash = true; break; }
        }
        if (clash) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.rec_conflict_title)
                    .setMessage(Loc.s(R.string.rec_conflict_msg, p.title))
                    .setPositiveButton(R.string.rec_conflict_replace, (d, w) -> {
                        long now2 = System.currentTimeMillis();
                        for (JSONObject r : prefs.getScheduledRecordings()) {
                            long oe = r.optLong("e", 0);
                            if (oe <= now2) continue;
                            long as = r.optLong("s", 0) - pre * 1000L;
                            long ae = oe + post * 1000L;
                            if (ns < ae && as < ne) {
                                ScheduledRecordings.remove(MainActivity.this, r.optString("cid", ""), r.optLong("s", 0));
                            }
                        }
                        addScheduledRecording(ch, p);
                    })
                    .setNegativeButton(R.string.m_cancel, null)
                    .show();
            return;
        }
        addScheduledRecording(ch, p);
    }

    private void addScheduledRecording(Models.Tile ch, Models.Programme p) {
        ScheduledRecordings.add(this, ch.id, ch.name, p.title, p.s, p.e);
        Toast.makeText(this, Loc.s(R.string.m_recording_scheduled) + hhmm.format(new Date(p.s)) + Loc.s(R.string.m_text_4), Toast.LENGTH_LONG).show();
        requestNotifPermission();
        if (ScheduledRecordings.needsExactAlarmPermission(this)) {
            new AlertDialog.Builder(this)
                    .setTitle(Loc.s(R.string.m_on_time_recording_start))
                    .setMessage(Loc.s(R.string.m_android_only_allows_recordings_to_st))
                    .setPositiveButton(Loc.s(R.string.m_open_settings), (d, w) -> ScheduledRecordings.openExactAlarmSettings(MainActivity.this))
                    .setNegativeButton(Loc.s(R.string.m_later), null)
                    .show();
        }
    }

    /** Lists all planned reminders; tap a row to see details and delete it. */
    private void openRemindersDialog() {
        long now = System.currentTimeMillis();
        final List<JSONObject> list = new ArrayList<>();
        for (JSONObject r : prefs.getReminders()) {
            if (r.optLong("e", 0) > now) list.add(r);
        }
        Collections.sort(list, (a, b) -> Long.compare(a.optLong("s", 0), b.optLong("s", 0)));
        if (list.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle(Loc.s(R.string.m_reminders))
                    .setMessage(Loc.s(R.string.m_no_reminders_scheduled))
                    .setPositiveButton(Loc.s(R.string.m_close), null)
                    .show();
            return;
        }
        SimpleDateFormat dayFmt = new SimpleDateFormat(Loc.s(R.string.m_eee_mmm_d_hh_mm), numLocale());
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            JSONObject r = list.get(i);
            String t = r.optString("title", "");
            if (t.isEmpty()) t = r.optString("cname", "");
            labels[i] = dayFmt.format(new Date(r.optLong("s", 0))) + " · " + r.optString("cname", "") + " · " + t;
        }
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_reminders))
                .setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels), (d, which) -> showReminderDetail(list.get(which)))
                .setNegativeButton(Loc.s(R.string.m_close), null)
                .show();
    }

    private void showReminderDetail(final JSONObject r) {
        final String cid = r.optString("cid", "");
        final long s = r.optLong("s", 0);
        String msg = r.optString("cname", "") + "\n"
                + new SimpleDateFormat(Loc.s(R.string.m_eee_mmm_d_yyyy_hh_mm), numLocale()).format(new Date(s)) + " – "
                + new SimpleDateFormat("HH:mm", numLocale()).format(new Date(r.optLong("e", 0))) + Loc.s(R.string.m_text_3)
                + Loc.s(R.string.m_n_nreminder_5_minutes_before_the_sta);
        new AlertDialog.Builder(this)
                .setTitle(r.optString("title", Loc.s(R.string.m_reminder)))
                .setMessage(msg)
                .setPositiveButton(Loc.s(R.string.m_delete_reminder), (d, w) -> {
                    Reminders.remove(MainActivity.this, cid, s);
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_reminder_deleted), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(Loc.s(R.string.m_close), null)
                .show();
    }

    private void requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 77);
                }
            } catch (Throwable ignored) { }
        }
    }

    private void startCatchup(Models.Tile ch, Models.Programme p) {
        String start = new SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).format(new Date(p.s));
        int dur = (int) Math.max(1, (p.e - p.s) / 60000L);
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra(PlayerActivity.EXTRA_KIND, "catchup");
        i.putExtra(PlayerActivity.EXTRA_ID, ch.id);
        i.putExtra(PlayerActivity.EXTRA_TITLE, ch.name);
        i.putExtra(PlayerActivity.EXTRA_START, start);
        i.putExtra(PlayerActivity.EXTRA_DUR, dur);
        i.putExtra(PlayerActivity.EXTRA_CAT, CAT_ALL);
        i.putExtra(PlayerActivity.EXTRA_LOGO, ch.logo);
        i.putExtra(PlayerActivity.EXTRA_LOCKED, hiddenLocked());
        startActivity(i);
    }

    // ---------------------------------------------------------------- series

    private void openSeries(final Models.Tile tl) {
        final int req = gen;
        loading.setVisibility(View.VISIBLE);
        Map<String, String> params = new HashMap<>();
        params.put("series_id", tl.id);
        exec.execute(() -> {
            final List<Models.Episode> eps;
            try {
                JSONObject r = api.xtream(prefs.getServer(), prefs.getToken(), "get_series_info", params);
                eps = Models.parseEpisodes(r);
            } catch (final Exception e) {
                ui.post(() -> {
                    if (destroyed) return;
                    loading.setVisibility(View.GONE);
                    if (e instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) e).code)) {
                        sessionLost(e.getMessage());
                    } else {
                        Toast.makeText(MainActivity.this, errorText(e), Toast.LENGTH_LONG).show();
                    }
                });
                return;
            }
            ui.post(() -> {
                if (destroyed || req != gen) return;
                loading.setVisibility(View.GONE);
                if (eps.isEmpty()) {
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_no_episodes_found), Toast.LENGTH_LONG).show();
                    return;
                }
                String[] labels = new String[eps.size()];
                for (int i = 0; i < eps.size(); i++) labels[i] = eps.get(i).label;
                AlertDialog d = new AlertDialog.Builder(MainActivity.this)
                        .setTitle(tl.name)
                        .setAdapter(new ArrayAdapter<>(MainActivity.this, android.R.layout.simple_list_item_1, labels), (dlg, which) -> {
                            startEpisode(tl, eps.get(which));
                        })
                        .setNegativeButton(Loc.s(R.string.m_close), null)
                        .create();
                d.show();
            });
        });
    }

    private void startEpisode(Models.Tile series, Models.Episode ep) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra(PlayerActivity.EXTRA_KIND, "series");
        i.putExtra(PlayerActivity.EXTRA_ID, ep.id);
        i.putExtra(PlayerActivity.EXTRA_EXT, ep.ext == null ? "" : ep.ext);
        i.putExtra(PlayerActivity.EXTRA_TITLE, series.name + " · " + ep.label);
        i.putExtra(PlayerActivity.EXTRA_LOGO, series.logo == null ? "" : series.logo);
        i.putExtra(PlayerActivity.EXTRA_SERIES_ID, series.id == null ? "" : series.id);
        i.putExtra(PlayerActivity.EXTRA_SERIES_NAME, series.name == null ? "" : series.name);
        i.putExtra(PlayerActivity.EXTRA_CAT, series.cat == null ? "" : series.cat);
        i.putExtra(PlayerActivity.EXTRA_LOCKED, hiddenLocked());
        startActivity(i);
    }

    private void startPlayer(String kind, String id, String ext, String title, String catId, String logo) {
        Intent i = new Intent(this, PlayerActivity.class);
        i.putExtra(PlayerActivity.EXTRA_KIND, kind);
        i.putExtra(PlayerActivity.EXTRA_ID, id);
        i.putExtra(PlayerActivity.EXTRA_EXT, ext == null ? "" : ext);
        i.putExtra(PlayerActivity.EXTRA_TITLE, title == null ? "" : title);
        i.putExtra(PlayerActivity.EXTRA_CAT, catId == null ? "" : catId);
        i.putExtra(PlayerActivity.EXTRA_LOGO, logo == null ? "" : logo);
        i.putExtra(PlayerActivity.EXTRA_LOCKED, hiddenLocked());
        startActivity(i);
    }

    // ---------------------------------------------------------------- account

    private void showAccount() {
        boolean direct = prefs.isDirect();
        cardDevice.setVisibility(direct ? View.GONE : View.VISIBLE);
        tvAccTitle.setText(direct ? Loc.s(R.string.m_account_access) : Loc.s(R.string.m_account_device));
        tvAccSubtitle.setText(direct
                ? Loc.s(R.string.m_direct_access_to_the_iptv_provider_t)
                : Loc.s(R.string.m_this_device_is_identified_by_its_mac));
        tvAccNameLabel.setText(direct ? Loc.s(R.string.m_user) : Loc.s(R.string.m_device_name));
        int serverCount = direct ? prefs.getDirectServers().size() : 0;
        tvAccServerLabel.setText(direct ? (serverCount > 1 ? Loc.s(R.string.m_provider_address_several_servers) : Loc.s(R.string.m_provider_address)) : Loc.s(R.string.m_server_address));
        tvAccMac.setText(prefs.getMac());
        tvAccPw.setText(prefs.getPassword());
        tvAccServer.setText(direct ? prefs.getDirectHost() : prefs.getServer());
        btnAccServer.setText(direct ? Loc.s(R.string.m_change_access) : Loc.s(R.string.m_change_server_address));
        btnAccUpdate.setVisibility(View.VISIBLE);
        btnAccUpdateUrl.setVisibility(direct ? View.VISIBLE : View.GONE);
        updateComfortLabels();
        updateDisplayLabels();
        applyAccountLabels();
        updateCatalogLabel();
        refreshPing(false);
    }

    private void updateCatalogLabel() {
        if (tvAccCatalogInfo == null || destroyed) return;
        long at = Catalog.lastUpdated(this);
        String text;
        if (at <= 0) {
            text = Loc.s(R.string.m_no_local_data_yet_the_lists_are_load);
        } else {
            text = Loc.s(R.string.m_saved_locally)
                    + new SimpleDateFormat(Loc.s(R.string.m_mmm_d_yyyy_hh_mm), numLocale()).format(new Date(at)) + Loc.s(R.string.m_text_3);
        }
        text += Loc.s(R.string.m_nautomatic_update_every_12_hours);
        if (catalogRefreshing) text += Loc.s(R.string.m_nlocal_lists_are_being_updated);
        DirectEpg.Progress ep = prefs != null && prefs.isDirect() ? DirectEpg.progress() : null;
        if (ep != null && ep.active) text += Loc.s(R.string.m_ntv_guide_is_loading_in_the_backgrou);
        setTextIfChanged(tvAccCatalogInfo, text);
        if (btnAccCatalog != null) {
            setTextIfChanged(btnAccCatalog, catalogRefreshing ? Loc.s(R.string.m_update_running) : Loc.s(R.string.m_update_lists_tv_guide));
        }
        updateCatalogProgressViews();
    }

    // ---------------------------------------------------------------- progress UI (lists and background TV guide)

    private static void setVis(View v, int vis) {
        if (v != null && v.getVisibility() != vis) v.setVisibility(vis);
    }

    private static void setTextIfChanged(TextView tv, String s) {
        if (tv != null && s != null && !s.equals(tv.getText().toString())) tv.setText(s);
    }

    /** Number and date locale matching the selected app language. */
    private static Locale numLocale() {
        return Loc.locale();
    }

    private static String fmtData(long bytes) {
        if (bytes < 0) bytes = 0;
        if (bytes >= 1073741824L) return String.format(numLocale(), "%.2f GB", bytes / 1073741824.0);
        if (bytes >= 1048576L) return String.format(numLocale(), "%.1f MB", bytes / 1048576.0);
        return Math.max(0, bytes / 1024L) + " KB";
    }

    /** Text with the data amount for the list download / import progress bar. */
    private String catalogProgressText(Catalog.Progress p) {
        if (p == null || !p.active) return Loc.s(R.string.m_preparing_lists);
        String name = p.type >= 0 && p.type < 3 ? new String[]{Loc.s(R.string.m_live), Loc.s(R.string.m_movies), Loc.s(R.string.m_series)}[p.type] : Loc.s(R.string.m_list);
        String step = Loc.s(R.string.m_list_2) + (p.type + 1) + "/3";
        if (p.phase == Catalog.PHASE_DOWNLOAD) {
            if (p.total > 0) {
                int pct = (int) Math.min(100L, Math.max(0L, p.bytes * 100L / p.total));
                return step + " · " + name + Loc.s(R.string.m_list_3) + fmtData(p.bytes) + Loc.s(R.string.m_of) + fmtData(p.total) + " (" + pct + " %)";
            }
            return step + " · " + name + Loc.s(R.string.m_list_3) + fmtData(p.bytes) + Loc.s(R.string.m_loaded);
        }
        if (p.phase == Catalog.PHASE_PARSE) {
            String items = Loc.s(R.string.entries_count, String.format(numLocale(), "%,d", p.items));
            if (p.total > 0) {
                int pct = (int) Math.min(100L, Math.max(0L, p.bytes * 100L / p.total));
                return step + " · " + name + Loc.s(R.string.m_is_being_imported) + fmtData(p.bytes) + Loc.s(R.string.m_of) + fmtData(p.total) + " (" + pct + " %) · " + items;
            }
            return step + " · " + name + Loc.s(R.string.m_is_being_imported) + fmtData(p.bytes) + " · " + items;
        }
        return step + " · " + name + Loc.s(R.string.m_loading_categories);
    }

    /** Text for the background XMLTV download/import (direct mode). */
    private String epgProgressText(DirectEpg.Progress p) {
        if (p == null || !p.active) return Loc.s(R.string.m_tv_guide_is_loading);
        if (p.phase == DirectEpg.PROGRESS_PREPARE) return Loc.s(R.string.m_tv_guide_is_loading_connecting);
        String data;
        if (p.total > 0) {
            int pct = (int) Math.min(100L, Math.max(0L, p.bytes * 100L / p.total));
            data = fmtData(p.bytes) + Loc.s(R.string.m_of) + fmtData(p.total) + " (" + pct + " %)";
        } else {
            data = fmtData(p.bytes) + Loc.s(R.string.m_loaded);
        }
        String items = p.items > 0 ? " · " + String.format(numLocale(), "%,d", p.items) + Loc.s(R.string.m_programmes) : "";
        return Loc.s(R.string.m_tv_guide_is_loading_2) + data + items;
    }

    private void applyCatalogProgress(ProgressBar bar, Catalog.Progress p) {
        if (bar == null) return;
        boolean indeterminate = p == null || !p.active || p.total <= 0 || p.phase == Catalog.PHASE_PREPARE;
        if (indeterminate) {
            if (!bar.isIndeterminate()) bar.setIndeterminate(true);
        } else {
            if (bar.isIndeterminate()) bar.setIndeterminate(false);
            int prog = (int) Math.min(1000L, Math.max(0L, p.bytes * 1000L / p.total));
            bar.setProgress(prog);
        }
    }

    private void applyEpgProgress(ProgressBar bar, DirectEpg.Progress p) {
        if (bar == null) return;
        boolean indeterminate = p == null || !p.active || p.total <= 0 || p.phase == DirectEpg.PROGRESS_PREPARE;
        if (indeterminate) {
            if (!bar.isIndeterminate()) bar.setIndeterminate(true);
        } else {
            if (bar.isIndeterminate()) bar.setIndeterminate(false);
            int prog = (int) Math.min(1000L, Math.max(0L, p.bytes * 1000L / p.total));
            bar.setProgress(prog);
        }
    }

    private void updateCatalogProgressViews() {
        if (destroyed) return;
        Catalog.Progress p = Catalog.progress();
        DirectEpg.Progress ep = prefs != null && prefs.isDirect() ? DirectEpg.progress() : null;
        boolean listActive = catalogRefreshing || p.active;
        boolean epActive = ep != null && ep.active;
        boolean active = listActive || epActive;
        if (accCatalogProgress != null) {
            setVis(accCatalogProgress, active ? View.VISIBLE : View.GONE);
            setVis(tvAccCatalogProgress, active ? View.VISIBLE : View.GONE);
            if (active) {
                if (listActive) {
                    applyCatalogProgress(accCatalogProgress, p);
                    setTextIfChanged(tvAccCatalogProgress, catalogProgressText(p));
                } else {
                    applyEpgProgress(accCatalogProgress, ep);
                    setTextIfChanged(tvAccCatalogProgress, epgProgressText(ep));
                }
            }
        }
        if (catalogProgress != null) {
            boolean showMain = showingCatalogProgress && stateBox.getVisibility() == View.VISIBLE;
            setVis(catalogProgress, showMain ? View.VISIBLE : View.GONE);
            setVis(tvCatalogProgress, (showMain && active) ? View.VISIBLE : View.GONE);
            if (showMain) {
                if (listActive) {
                    applyCatalogProgress(catalogProgress, p);
                    setTextIfChanged(tvCatalogProgress, catalogProgressText(p));
                } else if (epActive) {
                    applyEpgProgress(catalogProgress, ep);
                    setTextIfChanged(tvCatalogProgress, epgProgressText(ep));
                } else if (!catalogProgress.isIndeterminate()) {
                    // Local work without byte counter (categories, search): moving bar without spinner.
                    catalogProgress.setIndeterminate(true);
                }
            }
        }
    }

    /** Small progress strip under the header: stays visible while lists or the TV guide load in the background. */
    private void updateProgressStrip() {
        if (progressStrip == null) return;
        Catalog.Progress p = Catalog.progress();
        DirectEpg.Progress ep = prefs != null && prefs.isDirect() ? DirectEpg.progress() : null;
        boolean listActive = catalogRefreshing || p.active;
        boolean epActive = ep != null && ep.active;
        boolean show = listActive || epActive;
        setVis(progressStrip, show ? View.VISIBLE : View.GONE);
        if (!show) return;
        if (listActive) {
            applyCatalogProgress(stripProgress, p);
            setTextIfChanged(tvStripProgress, catalogProgressText(p));
        } else {
            applyEpgProgress(stripProgress, ep);
            setTextIfChanged(tvStripProgress, epgProgressText(ep));
        }
    }

    /** Refreshes all progress bars and reacts when the background TV guide refresh has finished. */
    private void updateProgressUi() {
        if (destroyed || prefs == null) return;
        long gen = DirectEpg.completedGen();
        if (epgSeenGen < 0) {
            epgSeenGen = gen;
        } else if (gen != epgSeenGen) {
            epgSeenGen = gen;
            onEpgRefreshFinished(DirectEpg.lastOk());
        }
        updateCatalogProgressViews();
        updateProgressStrip();
    }

    /** Replaces the spinner on the main screen while the local lists are downloaded and imported. */
    private void showCatalogProgressState() {
        showingCatalogProgress = true;
        pagedMode = false;
        pagedTiles = null;
        tiles.clear();
        notifyTileAdapters();
        loading.setVisibility(View.GONE);
        grid.setVisibility(View.INVISIBLE);
        liveList.setVisibility(View.GONE);
        guidePane.setVisibility(View.GONE);
        stateBox.setVisibility(View.VISIBLE);
        tvState.setText(Loc.s(R.string.m_loading_local_lists));
        btnRetry.setVisibility(View.GONE);
        updateCatalogProgressViews();
    }

    // ---------------------------------------------------------------- local catalog refresh

    private boolean autoRefreshAllowed() {
        return lastAutoRefreshTry == 0 || System.currentTimeMillis() - lastAutoRefreshTry >= AUTO_RETRY_MS;
    }

    private void scheduleAutoRefresh() {
        if (destroyed || !ready || !resumed) return;
        ui.removeCallbacks(autoRefreshTask);
        long now = System.currentTimeMillis();
        long delay;
        boolean any = Catalog.hasAnyData(this);
        boolean listDue = Catalog.needsRefresh(this);
        boolean direct = prefs != null && prefs.isDirect();
        boolean epgDue = direct && Catalog.hasType(this, Catalog.TYPE_LIVE)
                && !DirectEpg.isRefreshing() && DirectEpg.millisUntilRefresh(this) <= 0;
        if (!any || listDue || epgDue) {
            long sinceTry = now - lastAutoRefreshTry;
            if (lastAutoRefreshTry > 0 && sinceTry < AUTO_RETRY_MS) delay = AUTO_RETRY_MS - sinceTry;
            else delay = 1500L;
        } else {
            delay = Catalog.millisUntilRefresh(this);
            if (delay <= 0) delay = 1500L;
            if (direct && Catalog.hasType(this, Catalog.TYPE_LIVE)) {
                long epgIn = DirectEpg.isRefreshing() ? AUTO_RETRY_MS : DirectEpg.millisUntilRefresh(this);
                if (epgIn > 0 && epgIn < delay) delay = epgIn;
            }
            if (delay < 15000L) delay = 15000L;
            if (delay > AUTO_RETRY_MS) delay = AUTO_RETRY_MS;
        }
        ui.postDelayed(autoRefreshTask, delay);
    }

    private void maybeAutoRefresh() {
        if (destroyed || !resumed || catalogRefreshing || prefs == null || !prefs.isLoggedIn()) return;
        if (Catalog.needsRefresh(this)) {
            if (!autoRefreshAllowed()) return;
            startCatalogRefresh(false);
            return;
        }
        // Lists are fresh: the TV guide refresh (direct mode) runs separately in the background.
        if (prefs.isDirect()) startEpgBackground(false);
    }

    /** Starts the background XMLTV refresh (direct mode) once the live list exists. */
    private boolean startEpgBackground(boolean force) {
        if (prefs == null || !prefs.isDirect() || !Catalog.hasType(this, Catalog.TYPE_LIVE)) {
            if (force) {
                epgForceRequested = false;
                manualEpgPending = false;
            }
            return false;
        }
        if (force) {
            if (epgForceRequested && DirectEpg.isRefreshing()) {
                manualEpgPending = true;
                return true;
            }
            epgForceRequested = true;
        }
        boolean started = DirectEpg.refreshInBackground(this, force);
        if (started) {
            if (force) manualEpgPending = true;
            startProgressTicker();
            updateCatalogLabel();
        } else if (force) {
            epgForceRequested = false;
            manualEpgPending = false;
        }
        return started;
    }

    /** Called on the UI thread after one list was stored; the app updates that tab right away. */
    private void onCatalogTypeReady(final int type, final boolean manual) {
        if (destroyed) return;
        catsMem.remove(type);
        if (type == Catalog.TYPE_LIVE) {
            resetGuide();
            epgCache.clear();
            liveEpgGen++;
            liveEpgPending.clear();
            liveEpgRetryAt.clear();
            if (prefs.isDirect()) {
                boolean started = startEpgBackground(manual);
                if (started) epgStartedForRefresh = true;
            }
            tryResumeLastChannel();
        }
        if (searchMode) {
            rerunPendingSearchIfNeeded();
            return;
        }
        if (tab == TAB_GUIDE && type == Catalog.TYPE_LIVE) {
            enterGuide();
        } else if (tab == type) {
            switchTab(type);
        }
    }

    private void rerunPendingSearchIfNeeded() {
        if (!searchMode) return;
        if (guideSearchWaiting && tab == TAB_GUIDE && !pendingGuideSearchQuery.isEmpty()) {
            performSearch(pendingGuideSearchQuery);
        } else if (searchWaitingForLists && searchQuery.length() >= 2) {
            performSearch(searchQuery);
        }
    }

    /** Clears in-memory EPG data after the background guide refresh (the request caches are cleared too). */
    private void clearEpgMemory() {
        epgCache.clear();
        liveEpgGen++;
        liveEpgPending.clear();
        liveEpgRetryAt.clear();
        overviewGen++;
        overviewLoading = false;
        overviewDayFor = -1;
        guideWantedKey = "";
        guideWaitingForEpg = false;
    }

    /** Reacts on the UI thread after a background XMLTV refresh has finished. */
    private void onEpgRefreshFinished(boolean ok) {
        if (destroyed) return;
        boolean manual = manualEpgPending;
        manualEpgPending = false;
        epgForceRequested = false;
        if (epgStartedForRefresh) epgDoneForRefresh = true;
        clearEpgMemory();
        if (searchMode) {
            if (tab == TAB_GUIDE && guideSearchWaiting && !pendingGuideSearchQuery.isEmpty()) {
                String q = pendingGuideSearchQuery;
                guideSearchWaiting = false;
                performSearch(q);
            }
        } else if (tab == TAB_GUIDE) {
            if (guideLoaded) enterGuide();
        } else if (tab == TAB_LIVE) {
            if (liveList.getVisibility() == View.VISIBLE) liveAdapter.notifyDataSetChanged();
        }
        updateCatalogLabel();
        updateCatalogProgressViews();
        updateProgressStrip();
        if (manual && !catalogRefreshing) {
            Toast.makeText(MainActivity.this, ok ? Loc.s(R.string.m_tv_guide_updated) : Loc.s(R.string.m_tv_guide_could_not_be_updated),
                    ok ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
        }
        scheduleAutoRefresh();
    }

    private void startCatalogRefresh(final boolean manual) {
        if (catalogRefreshing) {
            if (manual) Toast.makeText(this, Loc.s(R.string.m_update_is_already_running), Toast.LENGTH_SHORT).show();
            return;
        }
        if (prefs == null || !prefs.isLoggedIn()) return;
        catalogRefreshing = true;
        lastAutoRefreshTry = System.currentTimeMillis();
        epgStartedForRefresh = false;
        epgDoneForRefresh = false;
        if (!DirectEpg.isRefreshing()) epgForceRequested = false;
        if (manual) manualEpgPending = false;
        updateCatalogLabel();
        startProgressTicker();
        updateProgressUi();
        if (manual) Toast.makeText(this, Loc.s(R.string.m_updating_lists_and_tv_guide), Toast.LENGTH_SHORT).show();
        exec.execute(() -> {
            final Catalog.RefreshResult res = Catalog.refreshAll(MainActivity.this, api, manual,
                    type -> {
                        if (destroyed) return;
                        ui.post(() -> {
                            if (!destroyed) onCatalogTypeReady(type, manual);
                        });
                    });
            ui.post(() -> {
                if (destroyed) return;
                catalogRefreshing = false;
                if (res.sessionError != null) {
                    updateCatalogLabel();
                    updateCatalogProgressViews();
                    updateProgressStrip();
                    sessionLost(res.sessionError.getMessage());
                    return;
                }
                if (prefs.isDirect() && !epgStartedForRefresh) {
                    boolean started = startEpgBackground(manual);
                    if (started) epgStartedForRefresh = true;
                }
                if (!searchMode && tab <= TAB_SERIES && !Catalog.hasType(this, tab)) {
                    String msg = res.error.isEmpty()
                            ? Loc.s(R.string.m_the_lists_could_not_be_loaded)
                            : Loc.s(R.string.m_the_lists_could_not_be_loaded_n) + res.error;
                    showState(msg, true);
                }
                updateCatalogLabel();
                updateCatalogProgressViews();
                updateProgressStrip();
                tryResumeLastChannel();
                if (manual) {
                    if (!res.error.isEmpty()) {
                        Toast.makeText(MainActivity.this, Loc.s(R.string.m_updated_with_a_note) + res.error, Toast.LENGTH_LONG).show();
                    } else if (prefs.isDirect() && epgStartedForRefresh && (DirectEpg.isRefreshing() || !epgDoneForRefresh)) {
                        Toast.makeText(MainActivity.this, Loc.s(R.string.m_list_updated_tv_guide_is_loading_in), Toast.LENGTH_SHORT).show();
                    } else if (prefs.isDirect() && epgDoneForRefresh) {
                        Toast.makeText(MainActivity.this, DirectEpg.lastOk()
                                ? Loc.s(R.string.m_lists_and_tv_guide_updated)
                                : Loc.s(R.string.m_list_updated_tv_guide_could_not_be_l),
                                DirectEpg.lastOk() ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
                    } else if (prefs.isDirect()) {
                        Toast.makeText(MainActivity.this, Loc.s(R.string.m_list_updated_tv_guide_is_up_to_date), Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(MainActivity.this, Loc.s(R.string.m_lists_and_tv_guide_updated), Toast.LENGTH_SHORT).show();
                    }
                }
                if (!searchMode && tab <= TAB_SERIES && Catalog.hasType(this, tab)) {
                    switchTab(tab);
                } else if (!searchMode && tab == TAB_GUIDE && Catalog.hasType(this, Catalog.TYPE_LIVE)) {
                    resetGuide();
                    enterGuide();
                }
                scheduleAutoRefresh();
                rerunPendingSearchIfNeeded();
            });
        });
    }

    private void clearCatalogMemory() {
        catsMem.clear();
        clearEpgMemory();
        resetGuide();
    }

    /** Shrinks the tab labels a little when a long translation would not fit on a narrow phone screen. */
    private void fitHeaderTabs() {
        if (header == null) return;
        header.post(() -> {
            if (destroyed || header.getWidth() <= 0) return;
            final TextView[] tabs = {tabLive, tabVod, tabSeries, tabGuide, tabAccount};
            float d = getResources().getDisplayMetrics().density;
            int width = header.getWidth() - header.getPaddingLeft() - header.getPaddingRight();
            int fixed = tvBrand.getMeasuredWidth() + btnSearch.getMeasuredWidth();
            if (tvTag != null && tvTag.getVisibility() == View.VISIBLE) {
                fixed += tvTag.getMeasuredWidth() + Math.round(8 * d);
            }
            if (btnSearch.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams slp = (ViewGroup.MarginLayoutParams) btnSearch.getLayoutParams();
                fixed += slp.getMarginStart() + slp.getMarginEnd();
            }
            int tabSpace = width - fixed;
            int pad = 0;
            float textTotal = 0;
            for (TextView tb : tabs) {
                pad += tb.getPaddingLeft() + tb.getPaddingRight();
                if (tb.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    pad += ((ViewGroup.MarginLayoutParams) tb.getLayoutParams()).getMarginStart();
                }
                textTotal += tb.getPaint().measureText(tb.getText().toString());
            }
            if (tabSpace <= 0 || textTotal + pad <= tabSpace) return;
            int newPad = Math.round(3 * d);
            for (TextView tb : tabs) {
                tb.setPadding(newPad, 0, newPad, 0);
                if (tb.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tb.getLayoutParams();
                    lp.setMarginStart(0);
                    tb.setLayoutParams(lp);
                }
            }
            float avail = tabSpace - newPad * 2 * tabs.length;
            if (avail <= 0) return;
            if (textTotal > avail) {
                float curSp = tabs[0].getTextSize() / getResources().getDisplayMetrics().scaledDensity;
                float newSp = Math.max(8.5f, Math.min(curSp, curSp * avail / textTotal - 0.2f));
                for (TextView tb : tabs) tb.setTextSize(newSp);
            }
        });
    }

    private void updateDisplayLabels() {
        if (btnAccLanguage != null) btnAccLanguage.setText(Loc.s(R.string.acc_language, languageLabel(prefs.getAppLang())));
        if (btnAccTheme != null) btnAccTheme.setText(Loc.s(R.string.acc_theme, themeLabel(prefs.getUiTheme())));
        if (btnAccRecPre != null) btnAccRecPre.setText(Loc.s(R.string.acc_rec_pre, durationLabel(prefs.getRecPre())));
        if (btnAccRecPost != null) btnAccRecPost.setText(Loc.s(R.string.acc_rec_post, durationLabel(prefs.getRecPost())));
    }

    private static String languageLabel(String code) {
        if ("de".equals(code)) return Loc.s(R.string.lang_de);
        if ("en".equals(code)) return Loc.s(R.string.lang_en);
        if ("es".equals(code)) return Loc.s(R.string.lang_es);
        if ("tr".equals(code)) return Loc.s(R.string.lang_tr);
        if ("fr".equals(code)) return Loc.s(R.string.lang_fr);
        if ("it".equals(code)) return Loc.s(R.string.lang_it);
        if ("pt".equals(code)) return Loc.s(R.string.lang_pt);
        if ("nl".equals(code)) return Loc.s(R.string.lang_nl);
        if ("pl".equals(code)) return Loc.s(R.string.lang_pl);
        if ("ru".equals(code)) return Loc.s(R.string.lang_ru);
        if ("el".equals(code)) return Loc.s(R.string.lang_el);
        return Loc.s(R.string.lang_system);
    }

    private static String themeLabel(String value) {
        if ("light".equals(value)) return Loc.s(R.string.theme_light);
        if ("dark".equals(value)) return Loc.s(R.string.theme_dark);
        return Loc.s(R.string.theme_auto);
    }

    private static String durationLabel(int seconds) {
        if (seconds >= 60) return Loc.s(R.string.dur_min, seconds / 60);
        if (seconds > 0) return Loc.s(R.string.dur_sec, seconds);
        return Loc.s(R.string.dur_off);
    }

    private void showLanguageDialog() {
        final String[] codes = Loc.languages();
        final String[] labels = new String[codes.length];
        int checked = 0;
        for (int i = 0; i < codes.length; i++) {
            labels[i] = languageLabel(codes[i]);
            if (codes[i].equals(prefs.getAppLang())) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.lang_dialog_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    String code = codes[which];
                    if (!code.equals(prefs.getAppLang())) {
                        prefs.setAppLang(code);
                        recreate();
                    }
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    private void showThemeDialog() {
        final String[] values = {"auto", "light", "dark"};
        final String[] labels = {themeLabel("auto"), themeLabel("light"), themeLabel("dark")};
        int checked = 0;
        String cur = prefs.getUiTheme();
        for (int i = 0; i < values.length; i++) if (values[i].equals(cur)) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(R.string.theme_dialog_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    if (!values[which].equals(prefs.getUiTheme())) {
                        prefs.setUiTheme(values[which]);
                        recreate();
                    }
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    private void showRecBufferDialog(final boolean pre) {
        final int[] values = {0, 30, 60, 120, 300};
        final String[] labels = {durationLabel(0), durationLabel(30), durationLabel(60), durationLabel(120), durationLabel(300)};
        int cur = pre ? prefs.getRecPre() : prefs.getRecPost();
        int checked = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == cur) checked = i;
        new AlertDialog.Builder(this)
                .setTitle(pre ? R.string.rec_pre_title : R.string.rec_post_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    d.dismiss();
                    if (pre) prefs.setRecPre(values[which]);
                    else prefs.setRecPost(values[which]);
                    updateDisplayLabels();
                })
                .setNegativeButton(R.string.m_cancel, null)
                .show();
    }

    private void updateComfortLabels() {
        if (btnAccZapFav != null) btnAccZapFav.setText(Loc.s(R.string.m_zap_only_through_favourites) + (prefs.isZapFavorites() ? Loc.s(R.string.m_on) : Loc.s(R.string.m_off)));
        if (btnAccResumeLast != null) btnAccResumeLast.setText(Loc.s(R.string.m_resume_last_channel_on_start) + (prefs.isResumeLastChannel() ? Loc.s(R.string.m_on) : Loc.s(R.string.m_off)));
        if (btnAccCountries != null) btnAccCountries.setText(Loc.s(R.string.m_countries_languages) + (countryFilter.isEmpty() ? Loc.s(R.string.m_all) : joinCodes(countryFilter)));
    }

    private void applyAccountLabels() {
        if (tvAccName == null || destroyed) return;
        String name = prefs.getDevName();
        if (name.isEmpty() && prefs.isDirect()) name = prefs.getDirectUser();
        tvAccName.setText(name.isEmpty() ? "—" : name);
        String exp = prefs.getExpires();
        ExpiryInfo expInfo = parseExpiry(exp);
        if (exp.isEmpty() || "null".equals(exp) || "unbegrenzt".equalsIgnoreCase(exp)) {
            tvAccExpires.setText(Loc.s(R.string.m_unlimited));
            tvAccExpires.setTextColor(getResources().getColor(R.color.text));
        } else if (expInfo != null && expInfo.daysLeft <= EXPIRY_WARN_DAYS) {
            tvAccExpires.setText(expInfo.displayDate + " · " + relativeExpiry(expInfo.daysLeft));
            tvAccExpires.setTextColor(getResources().getColor(expInfo.daysLeft < 0 ? R.color.danger : R.color.warn));
        } else {
            tvAccExpires.setText(expInfo != null ? expInfo.displayDate : exp);
            tvAccExpires.setTextColor(getResources().getColor(R.color.text));
        }
        String status = prefs.getStatus();
        String label;
        int color;
        if ("active".equals(status)) {
            label = prefs.isDirect() ? Loc.s(R.string.m_active_3) : Loc.s(R.string.m_active_approved);
            color = getResources().getColor(R.color.ok);
        } else if ("blocked".equals(status)) {
            label = Loc.s(R.string.m_blocked);
            color = getResources().getColor(R.color.danger);
        } else if ("expired".equals(status)) {
            label = Loc.s(R.string.m_expired);
            color = getResources().getColor(R.color.warn);
        } else if ("pending".equals(status)) {
            label = Loc.s(R.string.m_waiting_for_approval);
            color = getResources().getColor(R.color.warn);
        } else {
            label = Loc.s(R.string.m_unknown);
            color = getResources().getColor(R.color.muted);
        }
        tvAccStatus.setText(label);
        tvAccStatus.setTextColor(color);
        if (btnAccSwitchProvider != null) btnAccSwitchProvider.setVisibility(View.GONE);
        if (btnAccManageProviders != null) btnAccManageProviders.setVisibility(View.GONE);
        if (btnAccTransfer != null) btnAccTransfer.setVisibility(View.GONE);
        if (prefs.isDirect()) {
            List<Prefs.DirectServer> servers = prefs.getDirectServers();
            int activeIdx = prefs.getDirectActiveIndex();
            boolean multi = servers.size() > 1;
            boolean multiProviders = prefs.getProviders().size() > 1;
            String srvText = prefs.getDirectHost();
            if (multiProviders) srvText = prefs.getProviderDisplayName(prefs.getActiveProviderIndex()) + "\n" + srvText;
            if (multi) {
                srvText += Loc.s(R.string.m_nserver) + (activeIdx + 1) + Loc.s(R.string.m_of) + servers.size()
                        + Loc.s(R.string.m_active_automatic_switch_on_failure);
            }
            tvAccServer.setText(srvText);
            tvAccServerLabel.setText(multiProviders ? Loc.s(R.string.m_provider_server) : (multi ? Loc.s(R.string.m_provider_address_several_servers) : Loc.s(R.string.m_provider_address)));
            btnAccSwitchServer.setVisibility(multi ? View.VISIBLE : View.GONE);
            if (btnAccSwitchProvider != null) btnAccSwitchProvider.setVisibility(multiProviders ? View.VISIBLE : View.GONE);
            if (btnAccManageProviders != null) btnAccManageProviders.setVisibility(View.VISIBLE);
            if (btnAccTransfer != null) btnAccTransfer.setVisibility(View.VISIBLE);
        } else {
            tvAccServer.setText(prefs.getServer());
            btnAccSwitchServer.setVisibility(View.GONE);
        }
        tvAccInfo.setText(prefs.isDirect()
                ? "App: " + Config.APP_NAME + " " + Config.VERSION_NAME
                + Loc.s(R.string.m_ndirect_access_xtream_codes_the_acce)
                : "App: " + Config.APP_NAME + " " + Config.VERSION_NAME
                + Loc.s(R.string.m_nthe_iptv_provider_access_data_is_ma));

        String pin = prefs.getPin();
        int hiddenCount = hiddenCats.size();
        String hiddenInfo = hiddenCount > 0 ? Loc.s(R.string.hidden_cats_count, hiddenCount) : "";
        if (pin.isEmpty()) {
            tvAccLock.setText(Loc.s(R.string.m_off) + hiddenInfo);
            tvAccLock.setTextColor(getResources().getColor(R.color.muted));
            btnAccLock.setVisibility(View.GONE);
        } else if (unlocked) {
            tvAccLock.setText(Loc.s(R.string.m_active_unlocked_for_this_session) + hiddenInfo);
            tvAccLock.setTextColor(getResources().getColor(R.color.ok));
            btnAccLock.setVisibility(View.VISIBLE);
        } else {
            tvAccLock.setText(Loc.s(R.string.m_active_movies_series_protected_by_pi) + hiddenInfo);
            tvAccLock.setTextColor(getResources().getColor(R.color.accent_light));
            btnAccLock.setVisibility(View.GONE);
        }
        boolean direct = prefs.isDirect();
        btnAccPin.setVisibility(direct ? View.VISIBLE : View.GONE);
        btnAccHideCats.setVisibility(direct ? View.VISIBLE : View.GONE);
        btnAccRemovePin.setVisibility(direct && !pin.isEmpty() ? View.VISIBLE : View.GONE);
        if (direct) btnAccPin.setText(pin.isEmpty() ? Loc.s(R.string.m_set_pin) : Loc.s(R.string.m_change_pin));
    }

    private void refreshPing(final boolean announce) {
        if (!prefs.isLoggedIn()) return;
        final String base = prefs.getServer();
        final String token = prefs.getToken();
        final boolean directStart = prefs.isDirect();
        final int providerStart = prefs.getActiveProviderIndex();
        exec.execute(() -> {
            try {
                final JSONObject r = api.ping(base, token);
                // Ignore an answer that belongs to a previous provider or mode (e.g. after switching).
                if (prefs.isDirect() != directStart || (directStart && prefs.getActiveProviderIndex() != providerStart)) return;
                final boolean ok = r.optBoolean("ok", false);
                final String status = r.optString("status", "");
                if (ok && "active".equals(status)) {
                    prefs.setStatus("active");
                    if (r.has("name")) prefs.setDevName(r.optString("name", ""));
                    if (r.has("expires")) prefs.setExpires(r.optString("expires", ""));
                    final String oldPin = prefs.getPin();
                    final List<String> oldHidden = hiddenCats;
                    // Direct mode uses the local PIN; server policy must not overwrite it.
                    if (!prefs.isDirect()) prefs.setDevicePolicy(r.optString("pin", ""), r.optJSONArray("hidden_cats"));
                    final List<String> newHidden = prefs.getHiddenCats();
                    final boolean policyChanged = !oldPin.equals(prefs.getPin()) || !oldHidden.equals(newHidden);
                    if (announce) ui.post(() -> {
                        if (!destroyed) Toast.makeText(MainActivity.this, Loc.s(R.string.m_account_is_active), Toast.LENGTH_SHORT).show();
                    });
                    ui.post(() -> {
                        if (destroyed) return;
                        hiddenCats = newHidden;
                        if (policyChanged) {
                            unlocked = false;
                            resetGuide();
                            if (tab == TAB_GUIDE) enterGuide();
                            else if ((tab == TAB_VOD || tab == TAB_SERIES) && vodSeriesLocked()) switchTab(TAB_LIVE);
                            else if (tab <= TAB_SERIES && !searchMode) rebuildSideCategories(tab);
                        }
                        applyAccountLabels();
                        maybeShowExpiryWarning(null);
                    });
                } else {
                    final String msg = r.optString("message", Loc.s(R.string.m_the_approval_for_this_device_is_no_l));
                    ui.post(() -> {
                        if (!destroyed) sessionLost(msg);
                    });
                }
            } catch (final Exception e) {
                if (prefs.isDirect() != directStart || (directStart && prefs.getActiveProviderIndex() != providerStart)) return;
                if (e instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) e).code)) {
                    final String msg = e.getMessage();
                    ui.post(() -> {
                        if (!destroyed) sessionLost(msg);
                    });
                } else if (announce) {
                    ui.post(() -> {
                        if (!destroyed) Toast.makeText(MainActivity.this, Loc.s(R.string.m_server_not_reachable), Toast.LENGTH_SHORT).show();
                    });
                }
            }
        });
    }

    private void sessionLost(String msg) {
        if (destroyed || isFinishing()) return;
        if (prefs.isDirect() && Catalog.isRefreshing()) {
            // Wait until a running list refresh has stopped before clearing its account data.
            ui.postDelayed(() -> {
                if (!destroyed && !isFinishing()) sessionLost(msg);
            }, 800);
            return;
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        Intent i;
        if (prefs.isDirect()) {
            // Only the rejected provider is removed; other saved providers stay available.
            if (!prefs.getProviders().isEmpty()) prefs.deleteProviderAt(prefs.getActiveProviderIndex());
            else prefs.clearDirect();
            Api.clearCache(this);
            i = new Intent(this, ActivationActivity.class);
            i.putExtra(ActivationActivity.EXTRA_ERROR, msg == null ? "" : msg);
        } else {
            prefs.clearToken();
            i = new Intent(this, ServerActivationActivity.class);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(i);
        finish();
    }

    private void changeServerDialog() {
        if (prefs.isDirect()) {
            if (catalogRefreshing || Catalog.isRefreshing()) {
                Toast.makeText(this, Loc.s(R.string.m_please_wait_the_lists_are_still_load), Toast.LENGTH_LONG).show();
                return;
            }
            Intent i = new Intent(this, ActivationActivity.class);
            i.putExtra(ActivationActivity.EXTRA_EDIT, true);
            startActivity(i);
            return;
        }
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setText(prefs.getServer());
        et.setSelection(et.getText().length());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(et, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_server_address))
                .setMessage(Loc.s(R.string.m_after_the_change_the_device_signs_in))
                .setView(box)
                .setPositiveButton(Loc.s(R.string.m_save), (d, w) -> {
                    String base = Api.normalizeBase(et.getText().toString());
                    if (base.isEmpty()) {
                        Toast.makeText(MainActivity.this, Loc.s(R.string.m_please_enter_a_valid_address), Toast.LENGTH_LONG).show();
                        return;
                    }
                    prefs.setServer(base);
                    prefs.setMode(Prefs.MODE_SERVER);
                    prefs.clearToken();
                    Api.clearCache(MainActivity.this);
                    catsMem.clear();
                    Intent i = new Intent(MainActivity.this, ServerActivationActivity.class);
                    i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i);
                    finish();
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
        focusPositiveOnDpad(dlg, et);
    }

    // ---------------------------------------------------------------- direct mode: several providers / servers

    /** Opens the provider list (direct mode with more than one saved provider). */
    private void showProviderSwitchDialog() {
        final List<Prefs.Provider> providers = prefs.getProviders();
        if (providers.size() < 2) return;
        final int active = prefs.getActiveProviderIndex();
        CharSequence[] items = new CharSequence[providers.size()];
        for (int i = 0; i < providers.size(); i++) {
            Prefs.Provider p = providers.get(i);
            String name = prefs.getProviderDisplayName(i) + (i == active ? Loc.s(R.string.m_active) : "");
            String srv = p.servers.isEmpty() ? "" : p.servers.get(p.active).host + " · " + p.servers.get(p.active).user
                    + Loc.s(R.string.m_nserver) + (p.active + 1) + Loc.s(R.string.m_of) + p.servers.size() + Loc.s(R.string.m_active_2);
            items[i] = name + "\n" + srv;
        }
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_switch_provider))
                .setItems(items, (d, which) -> switchDirectProvider(which))
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
    }

    /** Tests the chosen provider (its saved active server first) and makes it active. */
    private void switchDirectProvider(final int idx) {
        final List<Prefs.Provider> providers = prefs.getProviders();
        if (idx < 0 || idx >= providers.size()) return;
        if (idx == prefs.getActiveProviderIndex()) {
            Toast.makeText(this, prefs.getProviderDisplayName(idx) + Loc.s(R.string.m_is_already_active), Toast.LENGTH_SHORT).show();
            return;
        }
        if (serverSwitchBusy || catalogRefreshing || Catalog.isRefreshing()) {
            Toast.makeText(this, Loc.s(R.string.m_please_wait_the_app_is_still_busy), Toast.LENGTH_SHORT).show();
            return;
        }
        final Prefs.Provider target = providers.get(idx);
        final String label = prefs.getProviderDisplayName(idx);
        final List<Prefs.DirectServer> targetServers = new ArrayList<>(target.servers);
        if (targetServers.isEmpty()) return;
        final int n = targetServers.size();
        final int[] order = new int[n];
        int start = Math.max(0, Math.min(target.active, n - 1));
        for (int k = 0; k < n; k++) order[k] = (start + k) % n;
        serverSwitchBusy = true;
        Toast.makeText(this, label + Loc.s(R.string.m_is_being_checked), Toast.LENGTH_SHORT).show();
        exec.execute(() -> {
            int ok = -1;
            String lastErr = null;
            for (int k = 0; k < n && ok < 0; k++) {
                Prefs.DirectServer s = targetServers.get(order[k]);
                try {
                    Api.testDirectLogin(s.host, s.user, s.pass);
                    ok = order[k];
                } catch (Exception e) {
                    lastErr = errorText(e);
                }
            }
            final int okIdx = ok;
            final String errText = lastErr;
            ui.post(() -> {
                serverSwitchBusy = false;
                if (destroyed) return;
                List<Prefs.Provider> now = prefs.getProviders();
                boolean same = idx < now.size() && now.get(idx).servers.size() == targetServers.size();
                if (same) {
                    for (int i = 0; i < targetServers.size(); i++) {
                        if (!now.get(idx).servers.get(i).sameAccount(targetServers.get(i))) {
                            same = false;
                            break;
                        }
                    }
                }
                if (!same) {
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_the_provider_list_has_changed_please_2), Toast.LENGTH_LONG).show();
                    return;
                }
                if (okIdx < 0) {
                    Toast.makeText(MainActivity.this, label + Loc.s(R.string.m_not_usable) + errText, Toast.LENGTH_LONG).show();
                    return;
                }
                if (catalogRefreshing || Catalog.isRefreshing()) {
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_please_wait_the_app_is_still_busy), Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean changed = prefs.switchActiveProvider(idx, okIdx);
                if (!changed) return;
                Api.clearCache(MainActivity.this);
                Toast.makeText(MainActivity.this, label + Loc.s(R.string.m_is_now_active_server) + (okIdx + 1) + Loc.s(R.string.m_of) + targetServers.size() + ").", Toast.LENGTH_SHORT).show();
                // Fresh task: reload lists, TV guide, favourites and all labels for the new provider.
                Intent m = new Intent(MainActivity.this, MainActivity.class);
                m.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(m);
                finish();
            });
        });
    }

    /** Opens the server list (direct mode with more than one saved server of the active provider). */
    private void showServerSwitchDialog() {
        final List<Prefs.DirectServer> servers = prefs.getDirectServers();
        if (servers.size() < 2) return;
        final int active = prefs.getDirectActiveIndex();
        CharSequence[] items = new CharSequence[servers.size()];
        for (int i = 0; i < servers.size(); i++) {
            Prefs.DirectServer s = servers.get(i);
            items[i] = Loc.s(R.string.m_server) + (i + 1) + (i == active ? Loc.s(R.string.m_active) : "") + "\n" + s.host + " · " + s.user;
        }
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_switch_server))
                .setItems(items, (d, which) -> switchDirectServer(which))
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
    }

    /** Tests the chosen server and makes it the active one (manual rollback). */
    private void switchDirectServer(final int idx) {
        final List<Prefs.DirectServer> servers = prefs.getDirectServers();
        if (idx < 0 || idx >= servers.size()) return;
        if (idx == prefs.getDirectActiveIndex()) {
            Toast.makeText(this, Loc.s(R.string.m_server) + (idx + 1) + Loc.s(R.string.m_is_already_active), Toast.LENGTH_SHORT).show();
            return;
        }
        if (serverSwitchBusy || catalogRefreshing || Catalog.isRefreshing()) {
            Toast.makeText(this, Loc.s(R.string.m_please_wait_the_app_is_still_busy), Toast.LENGTH_SHORT).show();
            return;
        }
        final Prefs.DirectServer s = servers.get(idx);
        serverSwitchBusy = true;
        Toast.makeText(this, Loc.s(R.string.m_server) + (idx + 1) + Loc.s(R.string.m_is_being_checked), Toast.LENGTH_SHORT).show();
        exec.execute(() -> {
            try {
                Api.testDirectLogin(s.host, s.user, s.pass);
                ui.post(() -> {
                    serverSwitchBusy = false;
                    if (destroyed) return;
                    List<Prefs.DirectServer> now = prefs.getDirectServers();
                    if (idx >= now.size() || !now.get(idx).sameAccount(s)) {
                        Toast.makeText(this, Loc.s(R.string.m_the_server_list_has_changed_please_c), Toast.LENGTH_LONG).show();
                        return;
                    }
                    api.selectDirectServer(idx);
                    DirectEpg.invalidate();
                    Api.clearEpgCache(MainActivity.this);
                    clearEpgMemory();
                    applyAccountLabels();
                    updateCatalogLabel();
                    if (Catalog.hasType(MainActivity.this, Catalog.TYPE_LIVE)) startEpgBackground(true);
                    if (Catalog.needsRefresh(MainActivity.this)) startCatalogRefresh(false);
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_server) + (idx + 1) + Loc.s(R.string.m_is_now_active), Toast.LENGTH_SHORT).show();
                    refreshPing(false);
                });
            } catch (final Exception e) {
                ui.post(() -> {
                    serverSwitchBusy = false;
                    if (!destroyed) Toast.makeText(MainActivity.this, Loc.s(R.string.m_server) + (idx + 1) + Loc.s(R.string.m_not_usable) + errorText(e), Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    /** Called when direct mode switched to another server automatically because the active one failed. */
    private void onDirectServerSwitched(int activeIndex) {
        if (destroyed || prefs == null) return;
        List<Prefs.DirectServer> servers = prefs.getDirectServers();
        int n = servers.size();
        if (n < 2) return;
        int active = activeIndex >= 0 && activeIndex < n ? activeIndex : prefs.getDirectActiveIndex();
        String which = Loc.s(R.string.m_server) + (active + 1) + Loc.s(R.string.m_of) + n;
        Toast.makeText(this, which + Loc.s(R.string.m_is_now_active_automatic_switch), Toast.LENGTH_LONG).show();
        // Show the user name of the new active server right away; the next ping fills the details.
        prefs.setDevName("");
        Api.clearEpgCache(this);
        clearEpgMemory();
        if (Catalog.hasType(this, Catalog.TYPE_LIVE)) startEpgBackground(true);
        applyAccountLabels();
        updateCatalogLabel();
    }

    // ---------------------------------------------------------------- local parental lock (direct mode)

    private EditText newPinField(String hint) {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        et.setHint(hint);
        et.setGravity(android.view.Gravity.CENTER);
        et.setTextSize(22);
        return et;
    }

    private FrameLayout wrapPin(EditText et) {
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(et, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    /** TV remote: EditText swallows D-pad down, so jump to the dialog's positive button. */
    private static void focusPositiveOnDpad(AlertDialog d, EditText et) {
        et.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                Button pos = d.getButton(AlertDialog.BUTTON_POSITIVE);
                if (pos != null) {
                    pos.requestFocus();
                    return true;
                }
            }
            return false;
        });
    }

    private static String validPin(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.matches("\\d{4,6}") ? t : null;
    }

    private void changePinDialog() {
        if (!prefs.getPin().isEmpty()) {
            final EditText et = newPinField(Loc.s(R.string.m_current_pin));
            AlertDialog dlg = new AlertDialog.Builder(this)
                    .setTitle(Loc.s(R.string.m_change_pin))
                    .setMessage(Loc.s(R.string.m_first_enter_the_current_pin))
                    .setView(wrapPin(et))
                    .setPositiveButton(Loc.s(R.string.m_next), (d, w) -> {
                        if (prefs.getPin().equals(et.getText().toString().trim())) newPinDialog();
                        else Toast.makeText(this, Loc.s(R.string.m_wrong_pin), Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(Loc.s(R.string.m_cancel), null)
                    .show();
            focusPositiveOnDpad(dlg, et);
            return;
        }
        newPinDialog();
    }

    private void newPinDialog() {
        final EditText et = newPinField(Loc.s(R.string.m_new_pin_4_6_digits));
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_set_pin))
                .setMessage(Loc.s(R.string.m_the_pin_protects_movies_series_and_t))
                .setView(wrapPin(et))
                .setPositiveButton(Loc.s(R.string.m_save), (d, w) -> {
                    String pin = validPin(et.getText().toString());
                    if (pin == null) {
                        Toast.makeText(this, Loc.s(R.string.m_please_enter_4_to_6_digits), Toast.LENGTH_LONG).show();
                        return;
                    }
                    prefs.setLocalPin(pin);
                    unlocked = false;
                    pinFails = 0;
                    hiddenCats = prefs.getHiddenCats();
                    resetGuide();
                    applyAccountLabels();
                    Toast.makeText(this, Loc.s(R.string.m_pin_saved), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
        focusPositiveOnDpad(dlg, et);
    }

    private void removePinDialog() {
        final EditText et = newPinField(Loc.s(R.string.m_pin));
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_remove_pin))
                .setMessage(Loc.s(R.string.m_enter_the_current_pin_after_that_mov))
                .setView(wrapPin(et))
                .setPositiveButton(Loc.s(R.string.m_remove), (d, w) -> {
                    if (!prefs.getPin().equals(et.getText().toString().trim())) {
                        Toast.makeText(this, Loc.s(R.string.m_wrong_pin), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    prefs.setLocalPin("");
                    prefs.setLocalHiddenCats(new ArrayList<>());
                    unlocked = false;
                    pinFails = 0;
                    hiddenCats = prefs.getHiddenCats();
                    resetGuide();
                    applyAccountLabels();
                    btnAccPin.post(() -> { if (!destroyed) btnAccPin.requestFocus(); });
                    Toast.makeText(this, Loc.s(R.string.m_parental_lock_removed), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
        focusPositiveOnDpad(dlg, et);
    }

    /** Lets the user hide live, movie and series categories on this device (direct mode). */
    private void chooseHiddenCatsDialog() {
        if (prefs.getPin().isEmpty()) {
            Toast.makeText(this, Loc.s(R.string.m_please_set_a_pin_first), Toast.LENGTH_LONG).show();
            newPinDialog();
            return;
        }
        if (lockActive() && !unlocked) {
            askPin(TAB_ACCOUNT, this::chooseHiddenCatsDialog);
            return;
        }
        final String base = prefs.getServer();
        final String token = prefs.getToken();
        exec.execute(() -> {
            final ArrayList<String> values = new ArrayList<>();
            final ArrayList<String> labels = new ArrayList<>();
            String[] names = {Loc.s(R.string.m_live), Loc.s(R.string.m_movies), Loc.s(R.string.m_series)};
            String[] prefixes = {"live", "vod", "series"};
            for (int t = 0; t < 3; t++) {
                try {
                    List<Models.Category> catList = Catalog.loadCategories(MainActivity.this, t);
                    if (catList.isEmpty()) {
                        JSONObject r = api.xtream(base, token, TAB_CATEGORY_ACTION[t], null);
                        catList = Models.parseCategories(Api.asArray(r));
                    }
                    for (Models.Category c : catList) {
                        values.add(prefixes[t] + ":" + c.id);
                        labels.add("[" + names[t] + "] " + c.name);
                    }
                } catch (final Exception e) {
                    if (e instanceof Api.ApiException && Api.isSessionError(((Api.ApiException) e).code)) {
                        final String msg = e.getMessage();
                        ui.post(() -> { if (!destroyed) sessionLost(msg); });
                        return;
                    }
                }
            }
            ui.post(() -> {
                if (destroyed) return;
                if (values.isEmpty()) {
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_no_categories_found), Toast.LENGTH_LONG).show();
                    return;
                }
                final boolean[] checked = new boolean[values.size()];
                for (int i = 0; i < values.size(); i++) checked[i] = hiddenCats.contains(values.get(i));
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(Loc.s(R.string.m_hide_categories))
                        .setMultiChoiceItems(labels.toArray(new String[0]), checked, (d, which, isChecked) -> checked[which] = isChecked)
                        .setPositiveButton(Loc.s(R.string.m_save), (d, w) -> {
                            ArrayList<String> sel = new ArrayList<>();
                            for (int i = 0; i < values.size(); i++) if (checked[i]) sel.add(values.get(i));
                            prefs.setLocalHiddenCats(sel);
                            hiddenCats = prefs.getHiddenCats();
                            resetGuide();
                            applyAccountLabels();
                            Toast.makeText(MainActivity.this,
                                    sel.isEmpty()
                                            ? Loc.s(R.string.m_all_categories_are_visible)
                                            : Loc.s(R.string.hidden_cats_count_toast, sel.size()),
                                    Toast.LENGTH_SHORT).show();
                        })
                        .setNegativeButton(Loc.s(R.string.m_cancel), null)
                        .show();
            });
        });
    }

    /** Countries used by the search: chosen search countries, else the Konto filter (empty = all). */
    private ArrayList<String> effectiveSearchCountries() {
        return searchCountries.isEmpty() ? new ArrayList<>(countryFilter) : new ArrayList<>(searchCountries);
    }

    private boolean countryAllows(String name) {
        return countryFilter.isEmpty() || countryFilter.contains(Catalog.countryOf(name));
    }

    private static String joinCodes(List<String> codes) {
        StringBuilder sb = new StringBuilder();
        int max = Math.min(codes.size(), 4);
        for (int i = 0; i < max; i++) {
            if (i > 0) sb.append(", ");
            sb.append(codes.get(i));
        }
        if (codes.size() > max) sb.append(" +").append(codes.size() - max);
        return sb.toString();
    }

    private static String countryLabel(String code, int count) {
        return code + "  ·  " + Loc.s(R.string.entries_count, String.format(numLocale(), "%,d", count));
    }

    private void updateSearchCountryLabel() {
        if (btnSearchCountry == null) return;
        ArrayList<String> eff = effectiveSearchCountries();
        btnSearchCountry.setText(eff.isEmpty() ? Loc.s(R.string.m_country_all) : Loc.s(R.string.m_country) + joinCodes(eff));
    }

    /** Search: choose one or more countries for this search (only countries allowed in Konto). */
    private void chooseSearchCountriesDialog() {
        if (!searchMode) return;
        final List<String> allowed = new ArrayList<>(countryFilter);
        exec.execute(() -> {
            final LinkedHashMap<String, Integer> all = Catalog.listCountries(MainActivity.this);
            final ArrayList<String> codes = new ArrayList<>();
            final ArrayList<String> labels = new ArrayList<>();
            for (java.util.Map.Entry<String, Integer> en : all.entrySet()) {
                if (!allowed.isEmpty() && !allowed.contains(en.getKey())) continue;
                codes.add(en.getKey());
                labels.add(countryLabel(en.getKey(), en.getValue()));
            }
            ui.post(() -> {
                if (destroyed || !searchMode) return;
                if (codes.isEmpty()) {
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_no_country_codes_found_in_the_lists), Toast.LENGTH_LONG).show();
                    return;
                }
                final boolean[] checked = new boolean[codes.size()];
                for (int i = 0; i < codes.size(); i++) {
                    checked[i] = searchCountries.isEmpty() ? countryFilter.contains(codes.get(i)) : searchCountries.contains(codes.get(i));
                }
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(countryFilter.isEmpty()
                                ? Loc.s(R.string.m_country_in_the_search_nothing_select)
                                : Loc.s(R.string.m_country_in_the_search_nothing_select_2))
                        .setMultiChoiceItems(labels.toArray(new String[0]), checked, (d, which, isChecked) -> checked[which] = isChecked)
                        .setPositiveButton("OK", (d, w) -> applySearchCountries(codes, checked))
                        .setNeutralButton(Loc.s(R.string.m_all), (d, w) -> {
                            searchCountries.clear();
                            updateSearchCountryLabel();
                            rerunSearchIfPossible();
                        })
                        .setNegativeButton(Loc.s(R.string.m_cancel), null)
                        .show();
            });
        });
    }

    private void applySearchCountries(List<String> codes, boolean[] checked) {
        searchCountries.clear();
        for (int i = 0; i < codes.size(); i++) if (checked[i]) searchCountries.add(codes.get(i));
        updateSearchCountryLabel();
        rerunSearchIfPossible();
    }

    private void rerunSearchIfPossible() {
        if (!searchMode || searchQuery.length() < 2) return;
        ui.removeCallbacks(searchTask);
        focusSearchResults = true;
        performSearch(searchQuery);
    }

    /** Konto: choose the countries/languages shown in Live TV, Filme and Serien. */
    private void chooseCountryFilterDialog() {
        exec.execute(() -> {
            final LinkedHashMap<String, Integer> all = Catalog.listCountries(MainActivity.this);
            ui.post(() -> {
                if (destroyed) return;
                if (all.isEmpty()) {
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_no_country_codes_found_names_like_de), Toast.LENGTH_LONG).show();
                    return;
                }
                final String[] codes = all.keySet().toArray(new String[0]);
                final String[] labels = new String[codes.length];
                for (int i = 0; i < codes.length; i++) {
                    labels[i] = countryLabel(codes[i], all.get(codes[i]));
                }
                final boolean[] checked = new boolean[codes.length];
                for (int i = 0; i < codes.length; i++) checked[i] = countryFilter.contains(codes[i]);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(Loc.s(R.string.m_show_countries_languages_nothing_sel))
                        .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                        .setPositiveButton(Loc.s(R.string.m_save), (d, w) -> {
                            ArrayList<String> sel = new ArrayList<>();
                            for (int i = 0; i < codes.length; i++) if (checked[i]) sel.add(codes[i]);
                            applyCountryFilter(sel, sel.isEmpty()
                                    ? Loc.s(R.string.m_all_countries_are_shown)
                                    : Loc.s(R.string.m_shown) + joinCodes(sel));
                        })
                        .setNeutralButton(Loc.s(R.string.m_all), (d, w) -> applyCountryFilter(new ArrayList<>(), Loc.s(R.string.m_all_countries_are_shown)))
                        .setNegativeButton(Loc.s(R.string.m_cancel), null)
                        .show();
            });
        });
    }

    /** Saves the Konto country filter and updates all labels and cached lists. */
    private void applyCountryFilter(List<String> sel, String toast) {
        prefs.setCountryFilter(sel);
        countryFilter = prefs.getCountryFilter();
        searchCountries.clear();
        clearCatalogMemory();
        updateComfortLabels();
        applyAccountLabels();
        Toast.makeText(MainActivity.this, toast, Toast.LENGTH_SHORT).show();
        btnAccCountries.post(() -> { if (!destroyed) btnAccCountries.requestFocus(); });
    }

    // ---------------------------------------------------------------- backup (export / import)

    /** True when the system has a real file picker (not the Android TV stub that only shows a message). */
    private boolean hasFilePicker(Intent i) {
        try {
            ResolveInfo ri = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri == null || ri.activityInfo == null) return false;
            String pkg = ri.activityInfo.packageName;
            String cls = ri.activityInfo.name;
            if (pkg != null && pkg.contains("frameworkpackagestubs")) return false;
            if (cls != null && cls.contains("Stubs$")) return false;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void exportData() {
        final JSONObject data = prefs.exportBackup();
        pendingExport = data.toString();
        String name = "novatv-backup-" + new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date()) + ".json";
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, name);
        if (hasFilePicker(i)) {
            try {
                startActivityForResult(i, REQ_EXPORT);
                return;
            } catch (ActivityNotFoundException ignored) { }
        }
        pendingExport = null;
        writeExportFallback(data);
    }

    /** App backup folder: external app storage when usable, internal storage otherwise. */
    private File backupDir() {
        File dir = getExternalFilesDir("backup");
        if (dir != null && (dir.exists() || dir.mkdirs())) return dir;
        File inner = new File(getFilesDir(), "backup");
        if (!inner.exists()) inner.mkdirs();
        return inner;
    }

    /** Some TV devices have no file picker: store the backup in the app's external folder instead. */
    private void writeExportFallback(final JSONObject data) {
        exec.execute(() -> {
            String path = "";
            try {
                File dir = backupDir();
                File f = new File(dir, "novatv-backup.json");
                FileOutputStream fos = new FileOutputStream(f);
                fos.write(data.toString(2).getBytes(StandardCharsets.UTF_8));
                fos.close();
                path = f.getAbsolutePath();
            } catch (Exception ignored) { }
            final String fp = path;
            ui.post(() -> {
                if (!destroyed) Toast.makeText(MainActivity.this,
                        fp.isEmpty() ? Loc.s(R.string.m_backup_failed) : Loc.s(R.string.m_backup_saved_n) + fp, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void confirmImportDialog() {
        new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_restore_data))
                .setMessage(Loc.s(R.string.m_existing_favourites_watchlist_progre))
                .setPositiveButton(Loc.s(R.string.m_choose_file), (d, w) -> pickImportFile())
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
    }

    private void pickImportFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        if (hasFilePicker(i)) {
            try {
                startActivityForResult(i, REQ_IMPORT);
                return;
            } catch (ActivityNotFoundException ignored) { }
        }
        importFallback();
    }

    /** No file picker on this TV: restore the backup that Export stored in the app folder. */
    private void importFallback() {
        exec.execute(() -> {
            JSONObject obj = null;
            boolean missing = false;
            try {
                File f = new File(backupDir(), "novatv-backup.json");
                if (!f.exists()) {
                    missing = true;
                } else {
                    obj = readBackup(new FileInputStream(f));
                }
            } catch (Exception ignored) { }
            final JSONObject fobj = obj;
            final boolean fmissing = missing;
            ui.post(() -> {
                if (destroyed) return;
                if (fmissing) {
                    Toast.makeText(MainActivity.this, Loc.s(R.string.m_no_file_picker_on_this_device_first), Toast.LENGTH_LONG).show();
                } else {
                    applyImport(fobj);
                }
            });
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_EXPORT) {
            final String json = pendingExport;
            pendingExport = null;
            if (resultCode != RESULT_OK || data == null || data.getData() == null || json == null) return;
            final Uri uri = data.getData();
            exec.execute(() -> {
                boolean ok = false;
                try {
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    if (os != null) {
                        os.write(json.getBytes(StandardCharsets.UTF_8));
                        os.close();
                        ok = true;
                    }
                } catch (Exception ignored) { }
                final boolean fok = ok;
                ui.post(() -> {
                    if (!destroyed) Toast.makeText(MainActivity.this, fok ? Loc.s(R.string.m_backup_saved) : Loc.s(R.string.m_backup_failed), Toast.LENGTH_SHORT).show();
                });
            });
        } else if (requestCode == REQ_IMPORT) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            final Uri uri = data.getData();
            exec.execute(() -> {
                JSONObject obj = null;
                try {
                    InputStream in = getContentResolver().openInputStream(uri);
                    if (in != null) obj = readBackup(in);
                } catch (Exception ignored) { }
                final JSONObject fobj = obj;
                ui.post(() -> { if (!destroyed) applyImport(fobj); });
            });
        }
    }

    /** Reads a UTF-8 JSON backup from a stream and closes it. */
    private static JSONObject readBackup(InputStream in) throws Exception {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (bos.size() + n > MAX_BACKUP_BYTES) throw new IOException(Loc.s(R.string.m_backup_file_too_large));
                bos.write(buf, 0, n);
            }
            return new JSONObject(new String(bos.toByteArray(), StandardCharsets.UTF_8));
        } finally {
            try { in.close(); } catch (Exception ignored) { }
        }
    }

    private void applyImport(JSONObject o) {
        if (o == null || (!o.has("favorites") && !o.has("watchlist") && !o.has("progress") && !o.has("reminders"))) {
            Toast.makeText(this, Loc.s(R.string.m_this_file_is_not_a_novatv_backup), Toast.LENGTH_LONG).show();
            return;
        }
        // Remove alarms of the previous reminders before replacing them with the imported ones.
        try {
            for (JSONObject r : prefs.getReminders()) {
                Reminders.cancel(this, r.optString("cid", ""), r.optLong("s", 0));
            }
        } catch (Throwable ignored) { }
        boolean importHidden = !lockActive() || unlocked;
        int[] c = prefs.importBackup(o, importHidden);
        try { Reminders.rescheduleAll(this); } catch (Throwable ignored) { }
        if (importHidden) hiddenCats = prefs.getHiddenCats();
        unlocked = false;
        pinFails = 0;
        resetGuide();
        catsMem.clear();
        applyAccountLabels();
        Toast.makeText(this, Loc.s(R.string.m_restored) + c[0] + Loc.s(R.string.m_favourites_2)
                + c[1] + Loc.s(R.string.m_watchlist_2) + c[2] + Loc.s(R.string.m_progress)
                + c[3] + Loc.s(R.string.m_reminders_2), Toast.LENGTH_LONG).show();
    }

    // ---------------------------------------------------------------- update

    private int currentVersionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Full URL of version.json for the direct mode, or "" when the update check is switched off. */
    private String directUpdateJsonUrl() {
        String raw = prefs.hasUpdateUrlSetting() ? prefs.getUpdateUrl() : Config.UPDATE_URL;
        if (raw == null || raw.trim().isEmpty()) return "";
        raw = raw.trim();
        if (!raw.matches("(?i)^https?://.*")) raw = "https://" + raw;
        String low = raw.toLowerCase(Locale.US);
        int q = low.indexOf('?');
        String path = q >= 0 ? low.substring(0, q) : low;
        if (path.endsWith(".json")) return raw;
        while (raw.endsWith("/")) raw = raw.substring(0, raw.length() - 1);
        return raw + "/download/version.json";
    }

    /** Lets the user enter the update address used in direct mode (e.g. a GitHub Releases link). */
    private void updateUrlDialog(final boolean thenCheck) {
        final EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setHint("https://…/version.json");
        String cur = prefs.hasUpdateUrlSetting() ? prefs.getUpdateUrl() : Config.UPDATE_URL;
        et.setText(cur);
        et.setSelection(et.getText().length());
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(et, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(Loc.s(R.string.m_update_address))
                .setMessage(Loc.s(R.string.m_address_of_version_json_for_updates))
                .setView(box)
                .setPositiveButton(Loc.s(R.string.m_save), (d, w) -> {
                    String v = et.getText().toString().trim();
                    if (v.isEmpty()) {
                        prefs.setUpdateUrl("");
                        Toast.makeText(this, Loc.s(R.string.m_update_check_switched_off), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (!v.matches("(?i)^https?://.*")) v = "https://" + v;
                    prefs.setUpdateUrl(v);
                    Toast.makeText(this, Loc.s(R.string.m_update_address_saved), Toast.LENGTH_SHORT).show();
                    if (thenCheck) checkForUpdate(true);
                })
                .setNeutralButton(Loc.s(R.string.m_default), (d, w) -> {
                    prefs.clearUpdateUrl();
                    Toast.makeText(this, Loc.s(R.string.m_default_address_restored), Toast.LENGTH_SHORT).show();
                    if (thenCheck) checkForUpdate(true);
                })
                .setNegativeButton(Loc.s(R.string.m_cancel), null)
                .show();
        focusPositiveOnDpad(dlg, et);
    }

    private void checkForUpdate(final boolean manual) {
        if (updateBusy) return;
        if (!manual && !resumed) return;
        final String jsonUrl;
        if (prefs.isDirect()) {
            jsonUrl = directUpdateJsonUrl();
            if (jsonUrl.isEmpty()) {
                if (manual) updateUrlDialog(true);
                return;
            }
        } else {
            if (prefs.getToken().isEmpty()) return;
            jsonUrl = prefs.getServer() + "/download/version.json";
        }
        updateBusy = true;
        exec.execute(() -> {
            JSONObject info = null;
            String err = null;
            try {
                info = UpdateManager.fetchLatestUrl(jsonUrl);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final JSONObject finfo = info;
            final String ferr = err;
            ui.post(() -> {
                updateBusy = false;
                if (destroyed) return;
                if (!manual && !resumed) return;
                int cur = currentVersionCode();
                if (finfo == null) {
                    if (manual) Toast.makeText(MainActivity.this, Loc.s(R.string.m_update_server_not_reachable) + ferr + ")", Toast.LENGTH_LONG).show();
                    return;
                }
                final int code = finfo.optInt("code", 0);
                final String name = finfo.optString("name", "");
                final String apk = finfo.optString("apk", "novatv.apk");
                final String sha = finfo.optString("sha256", "");
                if (code <= cur) {
                    if (manual) Toast.makeText(MainActivity.this, Loc.s(R.string.m_you_have_the_latest_version) + Config.VERSION_NAME + ").", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!manual && prefs.getSkippedUpdate() >= code) return;
                final String baseDir = jsonUrl.substring(0, jsonUrl.lastIndexOf('/') + 1);
                updateDialogShowing = true;
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(Loc.s(R.string.m_update_available))
                        .setMessage("Version " + name + Loc.s(R.string.m_is_available_you_have) + Config.VERSION_NAME + Loc.s(R.string.m_ninstall_now))
                        .setPositiveButton(Loc.s(R.string.m_install), (d, w) -> UpdateManager.downloadAndInstall(MainActivity.this, baseDir + apk, sha))
                        .setNegativeButton(Loc.s(R.string.m_later), (d, w) -> prefs.setSkippedUpdate(code))
                        .setOnDismissListener(d -> updateDialogShowing = false)
                        .show();
            });
        });
    }

    // ---------------------------------------------------------------- startup checks

    private final Runnable startupChecksTask = new Runnable() {
        @Override
        public void run() {
            runStartupChecks();
        }
    };
    private final Runnable resumeTask = new Runnable() {
        @Override
        public void run() {
            tryResumeLastChannel();
        }
    };

    private void scheduleStartupChecks(long delay) {
        ui.removeCallbacks(startupChecksTask);
        ui.postDelayed(startupChecksTask, delay);
    }

    /** Runs once per start while the screen is in front: expiry reminder first, then the update check. */
    private void runStartupChecks() {
        if (destroyed || isFinishing() || !ready || startupChecksDone || !resumed) return;
        startupChecksDone = true;
        maybeShowExpiryWarning(() -> {
            if (!destroyed && !isFinishing()) checkForUpdate(false);
        });
    }

    /**
     * Opens the last watched live channel when "Letzten Sender beim Start fortsetzen" is on.
     * Runs once per cold start after the local live list is available. Falls back silently to
     * the normal start when the channel is gone, filtered out by country or hidden by the PIN lock.
     */
    private void tryResumeLastChannel() {
        if (!resumeOnStart || resumeTried || destroyed || isFinishing() || !ready || !resumed) return;
        if (!prefs.isResumeLastChannel()) {
            resumeTried = true;
            return;
        }
        final JSONObject saved = prefs.getLastChannel();
        if (saved == null) {
            resumeTried = true;
            return;
        }
        if (!Catalog.hasType(this, Catalog.TYPE_LIVE)) return; // first catalog download still running
        resumeTried = true;
        Models.LiveChannel ch = Catalog.liveById(this, saved.optString("id", ""));
        if (ch == null) return;
        if (isHidden("live", ch.catId)) return;
        if (!countryAllows(ch.name)) return;
        // Favourites and "all channels" are kept as zapping list; every other saved value is a
        // category id and is replaced by the channel's current category (it may have moved).
        String cat = saved.optString("cat", "");
        if (!FAV_ID.equals(cat) && !CAT_ALL.equals(cat)) {
            cat = (ch.catId == null || ch.catId.isEmpty()) ? CAT_ALL : ch.catId;
        }
        if (FAV_ID.equals(cat) && !isFavoriteChannel(ch.id)) cat = (ch.catId == null || ch.catId.isEmpty()) ? CAT_ALL : ch.catId;
        startPlayer("live", ch.id, "ts", ch.name, cat, ch.logo);
    }

    private boolean isFavoriteChannel(String id) {
        for (Models.LiveChannel f : prefs.getFavorites()) {
            if (f.id.equals(id)) return true;
        }
        return false;
    }

    /** Parses "dd.MM.yyyy" (direct mode) and "yyyy-MM-dd" (server mode); null when unreadable. */
    private static ExpiryInfo parseExpiry(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty() || "null".equalsIgnoreCase(s) || "unbegrenzt".equalsIgnoreCase(s) || s.equals("—")) return null;
        try {
            Matcher iso = EXPIRY_ISO.matcher(s);
            Matcher de = EXPIRY_DE.matcher(s);
            int y, mo, d;
            if (iso.find()) {
                y = Integer.parseInt(iso.group(1));
                mo = Integer.parseInt(iso.group(2));
                d = Integer.parseInt(iso.group(3));
            } else if (de.find()) {
                d = Integer.parseInt(de.group(1));
                mo = Integer.parseInt(de.group(2));
                y = Integer.parseInt(de.group(3));
            } else {
                return null;
            }
            Calendar exp = Calendar.getInstance();
            exp.setLenient(false);
            exp.set(y, mo - 1, d, 0, 0, 0);
            exp.set(Calendar.MILLISECOND, 0);
            long expMs = exp.getTimeInMillis();
            Calendar today = Calendar.getInstance();
            today.set(Calendar.HOUR_OF_DAY, 0);
            today.set(Calendar.MINUTE, 0);
            today.set(Calendar.SECOND, 0);
            today.set(Calendar.MILLISECOND, 0);
            long days = Math.round((expMs - today.getTimeInMillis()) / (double) DAY_MS);
            String shown = new SimpleDateFormat(Loc.s(R.string.date_pattern_short), Loc.locale()).format(exp.getTime());
            return new ExpiryInfo(shown, days);
        } catch (Exception e) {
            return null;
        }
    }

    private static String relativeExpiry(long daysLeft) {
        if (daysLeft < 0) return Loc.s(R.string.m_expired_2);
        if (daysLeft == 0) return Loc.s(R.string.m_expires_today);
        if (daysLeft == 1) return Loc.s(R.string.m_expires_tomorrow);
        return Loc.s(R.string.m_expires_in) + daysLeft + Loc.s(R.string.m_days);
    }

    private static String expiryWarningMessage(ExpiryInfo ei) {
        if (ei.daysLeft < 0) {
            return Loc.s(R.string.m_your_iptv_access_expired_on) + ei.displayDate + Loc.s(R.string.m_nplease_renew_it_with_your_provider);
        }
        if (ei.daysLeft == 0) {
            return Loc.s(R.string.m_your_iptv_access_expires_today) + ei.displayDate + Loc.s(R.string.m_nplease_renew_it_with_your_provider_2);
        }
        if (ei.daysLeft == 1) {
            return Loc.s(R.string.m_your_iptv_access_expires_tomorrow) + ei.displayDate + Loc.s(R.string.m_nplease_renew_it_with_your_provider_2);
        }
        return Loc.s(R.string.m_your_iptv_access_expires_on) + ei.displayDate + Loc.s(R.string.m_in) + ei.daysLeft + Loc.s(R.string.m_days_nplease_renew_it_with_your_prov);
    }

    private static Runnable chain(Runnable first, Runnable second) {
        if (first == null) return second;
        if (second == null) return first;
        return () -> {
            first.run();
            second.run();
        };
    }

    /** Shows one reminder per day when the account expires within 7 days (or has expired). */
    private void maybeShowExpiryWarning(final Runnable after) {
        // Never stack dialogs: chain the follow-up work to the end of the dialog that is already open.
        if (updateDialogShowing) return;
        if (expiryDialogShowing) {
            expiryDialogAfter = chain(expiryDialogAfter, after);
            return;
        }
        final ExpiryInfo ei = parseExpiry(prefs.getExpires());
        final boolean due = ei != null && ei.daysLeft <= EXPIRY_WARN_DAYS;
        final String today = new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date());
        if (!due || today.equals(prefs.getExpiryWarnDay())) {
            if (after != null) after.run();
            return;
        }
        if (destroyed || isFinishing() || !resumed) return;
        expiryDialogShowing = true;
        expiryDialogAfter = after;
        final boolean expired = ei.daysLeft < 0;
        try {
            new AlertDialog.Builder(this)
                    .setTitle(expired ? Loc.s(R.string.m_access_expired) : Loc.s(R.string.m_access_expires_soon))
                    .setMessage(expiryWarningMessage(ei))
                    .setPositiveButton("OK", null)
                    .setOnDismissListener(d -> {
                        expiryDialogShowing = false;
                        Runnable next = expiryDialogAfter;
                        expiryDialogAfter = null;
                        if (next != null && !destroyed && !isFinishing()) next.run();
                    })
                    .show();
            prefs.setExpiryWarnDay(today);
        } catch (Throwable t) {
            expiryDialogShowing = false;
            expiryDialogAfter = null;
            if (after != null) after.run();
        }
    }

    // ---------------------------------------------------------------- lifecycle

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (!ready || prefs == null) return;
        startProgressTicker();
        // Re-arms planned recordings, e.g. after the exact-alarm permission was granted in the settings.
        try { ScheduledRecordings.rescheduleAll(this); } catch (Throwable ignored) { }
        if (tab <= TAB_SERIES && !searchMode) {
            // Progress / watchlist / favorites may have changed in the player: refresh the side list too.
            rebuildSideCategories(tab);
            tileAdapter.notifyDataSetChanged();
            liveAdapter.notifyDataSetChanged();
            if (RESUME_ID.equals(currentCatId) || WATCH_ID.equals(currentCatId) || (tab == TAB_LIVE && FAV_ID.equals(currentCatId))) {
                Models.Category c = findCat(currentCatId);
                if (c != null) loadItems(tab, c);
            }
        } else if (tab == TAB_ACCOUNT) {
            applyAccountLabels();
            updateCatalogLabel();
        }
        if (!catalogRefreshing) {
            maybeAutoRefresh();
            scheduleAutoRefresh();
        }
        if (!startupChecksDone) scheduleStartupChecks(600);
        if (resumeOnStart && !resumeTried) {
            ui.removeCallbacks(resumeTask);
            ui.postDelayed(resumeTask, 450);
        }
    }

    @Override
    protected void onPause() {
        resumed = false;
        ui.removeCallbacks(progressTask);
        ui.removeCallbacks(autoRefreshTask);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (searchMode) {
            backArmed = false;
            exitSearchMode(true);
            return;
        }
        // First Back: focus the active tab (Live TV / Filme / Serien / Guide / Konto) and keep the list as it is.
        // Second Back within ~2.2 seconds: close the app.
        long now = SystemClock.uptimeMillis();
        if (backArmed && now - backPressedAt <= 2200L) {
            backArmed = false;
            super.onBackPressed();
            return;
        }
        TextView activeTab = activeTabView();
        View focus = getCurrentFocus();
        boolean onTab = focus != null && (focus == tabLive || focus == tabVod || focus == tabSeries
                || focus == tabGuide || focus == tabAccount);
        if (!onTab && activeTab != null) activeTab.requestFocus();
        backArmed = true;
        backPressedAt = now;
        Toast.makeText(this, Loc.s(R.string.m_press_back_again_to_close_the_app), Toast.LENGTH_SHORT).show();
    }

    private TextView activeTabView() {
        switch (tab) {
            case TAB_VOD: return tabVod;
            case TAB_SERIES: return tabSeries;
            case TAB_GUIDE: return tabGuide;
            case TAB_ACCOUNT: return tabAccount;
            default: return tabLive;
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        UpdateManager.dismissProgress();
        Api.clearDirectServerListener(directListener);
        ui.removeCallbacksAndMessages(null);
        exec.shutdownNow();
        super.onDestroy();
    }

    // ---------------------------------------------------------------- adapters

    private class CategoryAdapter extends BaseAdapter {
        int selectedPos = -1;

        @Override
        public int getCount() { return cats.size(); }

        @Override
        public Object getItem(int position) { return cats.get(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_category, parent, false);
            TextView tv = (TextView) v;
            tv.setText(cats.get(position).name);
            // Styling is set directly: ListView overwrites the child's selected state during layout.
            boolean sel = position == selectedPos;
            boolean focus = catList.hasFocus() && sel;
            tv.setSelected(sel);
            if (focus) {
                tv.setBackgroundResource(R.drawable.bg_cat_focus_selected);
                tv.setTextColor(getResources().getColor(R.color.text));
            } else if (sel) {
                tv.setBackgroundResource(R.drawable.bg_cat_selected);
                tv.setTextColor(getResources().getColor(R.color.accent));
            } else {
                tv.setBackgroundColor(0x00000000);
                tv.setTextColor(getResources().getColor(R.color.text_soft));
            }
            return v;
        }
    }

    private class GuideAdapter extends BaseAdapter {
        int selectedPos = -1;

        @Override
        public int getCount() { return guideCount(); }

        @Override
        public Object getItem(int position) { return guideChannelAt(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_guide_channel, parent, false);
            Models.Tile t = guideChannelAt(position);
            TextView name = v.findViewById(R.id.tvGcName);
            TextView now = v.findViewById(R.id.tvGcNow);
            if (t == null) {
                name.setText("");
                now.setText("");
                return v;
            }
            name.setText(t.name);
            now.setText(nowTitle(t.id));
            boolean sel = position == selectedPos;
            boolean focus = catList.hasFocus() && sel;
            v.setSelected(sel);
            if (focus) {
                v.setBackgroundResource(R.drawable.bg_cat_focus_selected);
                name.setTextColor(getResources().getColor(R.color.text));
            } else if (sel) {
                v.setBackgroundResource(R.drawable.bg_cat_selected);
                name.setTextColor(getResources().getColor(R.color.accent));
            } else {
                v.setBackgroundColor(0x00000000);
                name.setTextColor(getResources().getColor(R.color.text));
            }
            return v;
        }

        private String nowTitle(String cid) {
            ArrayList<Models.Programme> list = epgCache.get(cid + "|" + dayStart(0));
            if (list == null) return "";
            if (list.isEmpty()) return Loc.s(R.string.m_no_programme);
            long now = System.currentTimeMillis();
            for (Models.Programme p : list) {
                if (p.s <= now && p.e > now) return Loc.s(R.string.m_now) + p.title;
            }
            return "";
        }
    }

    private class ProgrammeAdapter extends BaseAdapter {
        @Override
        public int getCount() { return guideProgrammes.size(); }

        @Override
        public Object getItem(int position) { return guideProgrammes.get(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_programme, parent, false);
            Models.Programme p = guideProgrammes.get(position);
            long now = System.currentTimeMillis();
            TextView tvStart = v.findViewById(R.id.tvStart);
            TextView tvEnd = v.findViewById(R.id.tvEnd);
            TextView tvTitle = v.findViewById(R.id.tvTitle);
            TextView tvNow = v.findViewById(R.id.tvNow);
            TextView tvCat = v.findViewById(R.id.tvCat);
            TextView tvDesc = v.findViewById(R.id.tvDesc);
            tvStart.setText(hhmm.format(new Date(p.s)));
            tvEnd.setText(hhmm.format(new Date(p.e)));
            tvTitle.setText(p.title);
            boolean current = p.s <= now && p.e > now;
            tvNow.setVisibility(current ? View.VISIBLE : View.GONE);
            if (p.cat != null && !p.cat.isEmpty()) {
                tvCat.setVisibility(View.VISIBLE);
                tvCat.setText(p.cat);
            } else {
                tvCat.setVisibility(View.GONE);
            }
            if (p.desc != null && !p.desc.trim().isEmpty()) {
                tvDesc.setVisibility(View.VISIBLE);
                tvDesc.setText(p.desc.trim());
            } else {
                tvDesc.setVisibility(View.GONE);
            }
            v.setAlpha(p.e <= now ? 0.55f : 1f);
            return v;
        }
    }

    /** Live channels as a list: name and current programme under it (comfort view). */
    private class LiveAdapter extends BaseAdapter {
        @Override
        public int getCount() { return pagedMode ? (pagedTiles == null ? 0 : pagedTiles.size()) : tiles.size(); }

        @Override
        public Object getItem(int position) { return getTileAt(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_live_channel, parent, false);
            ImageView logo = v.findViewById(R.id.ivLcLogo);
            TextView name = v.findViewById(R.id.tvLcName);
            TextView now = v.findViewById(R.id.tvLcNow);
            Models.Tile t = getTileAt(position);
            if (t == null) {
                name.setText("");
                now.setText("");
                now.setVisibility(View.GONE);
                return v;
            }
            name.setText(t.name);
            ImageLoader.load(t.logo, logo);
            String line = liveNowLine(t.id);
            now.setText(line);
            now.setVisibility(line.isEmpty() ? View.GONE : View.VISIBLE);
            // Only the visible block of channels asks for its EPG (never all 800,000).
            ensureLiveEpgPosition(position);
            return v;
        }
    }

    private class TileAdapter extends BaseAdapter {
        @Override
        public int getCount() { return pagedMode ? (pagedTiles == null ? 0 : pagedTiles.size()) : tiles.size(); }

        @Override
        public Object getItem(int position) { return getTileAt(position); }

        @Override
        public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            View v = convertView;
            if (v == null) v = LayoutInflater.from(MainActivity.this).inflate(R.layout.item_tile, parent, false);
            Models.Tile t = getTileAt(position);
            ImageView iv = v.findViewById(R.id.ivLogo);
            TextView name = v.findViewById(R.id.tvName);
            TextView sub = v.findViewById(R.id.tvSub);
            ProgressBar pb = v.findViewById(R.id.progress);
            if (t == null) {
                name.setText("");
                sub.setVisibility(View.GONE);
                pb.setVisibility(View.GONE);
                return v;
            }
            name.setText(t.name);
            if (t.sub == null || t.sub.isEmpty()) {
                sub.setVisibility(View.GONE);
            } else {
                sub.setVisibility(View.VISIBLE);
                sub.setText(t.sub);
            }
            if ("movie".equals(t.kind) || "series".equals(t.kind)) {
                JSONObject pg = "series".equals(t.kind) ? prefs.getSeriesProgress(t.id) : prefs.getProgress(t.kind, t.id);
                long dur = pg == null ? 0 : pg.optLong("dur", 0);
                if (pg != null && dur > 0) {
                    pb.setVisibility(View.VISIBLE);
                    pb.setProgress((int) Math.max(0, Math.min(1000, pg.optLong("pos", 0) * 1000 / dur)));
                } else {
                    pb.setVisibility(View.GONE);
                }
            } else {
                pb.setVisibility(View.GONE);
            }
            ImageLoader.load(t.logo, iv);
            return v;
        }
    }
}
