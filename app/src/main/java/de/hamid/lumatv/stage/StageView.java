package de.hamid.lumatv.stage;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import de.hamid.lumatv.R;

/**
 * Luma's Home, Settings, All apps and editor on one remote-driven canvas. Behaviour follows
 * CleanFrame's interaction spec (docs/interaction-behaviour.md): focus alone never launches or
 * applies, OK commits, Back closes one panel at a time, held keys act once.
 */
public final class StageView extends View {

    /** What the activity provides: launching, system screens and background work. */
    public interface Host {
        void launch(HomeItem item);
        void openTvSettings();
        void openInput(String inputId);
        void openClassic();
        Map<String, String> inputs();
        void work(Runnable task);
        boolean homeVariant();
        void leave();
        void catalogChanged();
        void toast(String text);
        /** Opens a text box for the name in the greeting. */
        void editName();
        /** Text box to rename an app or input on Home. */
        void editLabel(String key, String current);
        /** List of bundled icons to choose from. */
        void chooseMark(String key);
        /** Text box for the app search. */
        void searchApps();
        /** List of installed apps to choose the media app from. */
        void pickMediaApp();
        /** Reads the HorizonHome photo folder; asks for permission first when {@code ask} is true. */
        void scanPhotos(boolean ask);
        /** Package names of recently started apps, newest first. */
        List<String> recents();
        /** Short diagnostic text for one HDMI input. */
        String inputInfo(String inputId);
        /** Asks "really?" and runs {@code yes} when the person agrees. */
        void confirm(String message, Runnable yes);
        /** Text box for the birthday (day.month). */
        void editBirthday();
        /** The app language changed; the activity restarts to apply it. */
        void languageChanged();
        /** Dialog to choose the photo folders used for own photos. */
        void pickFolders();
        /** Grid of photos to tick one by one. */
        void pickPhotos();
        /** Single-choice list; calls back with the chosen position. */
        void choose(String title, String[] items, int checked, java.util.function.IntConsumer result);
        /** Asks for a city name, searches it and lets the person pick one. */
        void searchCity();
        /** The last system messages about plugged-in devices, newest first. */
        List<String> diagLines();
        /** One line about the song that is playing and its words. */
        String songInfo();
        boolean notificationAccess();
        /** Explains and opens the system page that allows reading the playing song. */
        void openNotificationAccess();
        /** Grid of photos; one tap makes that photo the background. */
        void pickWallpaperPhoto();
        /** Reloads the weather now, ignoring the cache. */
        void refreshWeatherNow();
        /** The place finding switched between automatic and by hand. */
        void weatherAutoChanged();
        /** Lyrics were switched on or off, or the internet source changed. */
        void musicChanged();
        /** Shows a sample device card (to check that notices are visible). */
        void testPopup();
        boolean overlayAllowed();
        /** Explains and opens "display over other apps" for device notices. */
        void openOverlayAccess();
        /** Shows the words of the current song earlier (negative) or later. */
        void shiftLyrics(int ms);
        boolean storageAccess();
        void openStorageAccess();
        /** Leaves the classic view for the Juke view. */
        void openNewView();
        /** Settings were opened from the classic view and lead back there. */
        boolean fromClassic();
        void openClassicOptions();
        /** Looks for a newer release on GitHub. */
        void checkUpdate(boolean manual);
        /** Downloads the newer release and starts the system installer. */
        void installUpdate();
        String updateStatus();
        boolean updateReady();
        /** Writes the settings to a file in Downloads. */
        void exportSettings();
        /** Loads settings from a file. */
        void importSettings();
        void openNetworkSettings();
        void openBluetoothSettings();
        /** Current weather as short text, empty when unknown. */
        String weatherText();
        void refreshWeather();
        String versionText();
    }

    static final int S_HOME = 0, S_ALL = 1, S_SETTINGS = 2, S_BACKGROUND = 3, S_WALLPAPER = 4,
            S_ROTATION = 5, S_LAYOUT = 6, S_TYPE = 7, S_FOCUS = 8, S_EDITOR = 9,
            S_INPUTS = 11, S_CLOCK = 13, S_GREETING = 14, S_CONNECTED = 15, S_SLIDESHOW = 16, S_APPS = 17, S_APPEDIT = 18, S_SEARCH = 19, S_LANG = 20, S_STYLE = 21, S_UPDATE = 25,
            S_PANEL = 26, S_GENERAL = 27, S_FX = 28, S_NET = 29, S_ABOUT = 30, S_DISPLAY = 31, S_SOUNDS = 32, S_TOUR = 33,
            S_HOMEHUB = 34, S_LYRICS = 35, S_LICENSES = 36, S_DIAG = 37, S_LYRLOOK = 38, S_MIT = 39;
    static final int ED_HEAD = 0, ED_LEFT = 1, ED_REMOVE = 2, ED_RIGHT = 3;
    private static final int CAP_NONE = 0, CAP_POPUP = 1, CAP_PANEL = 2;
    private static final long WALL_DELAY = 200;

    private final Host host;
    private final Look look;
    private final Gfx gfx = new Gfx();
    private final Type type;
    private final Marks marks;
    private final HomePainter homePainter;
    private final PanelPainter panelPainter;
    private final TourPainter tourPainter;
    private int tourStep = -1, tourFocus, tourBlipAt;
    private boolean tourClassic;
    private final List<TourPainter.Option> tourOptions = new ArrayList<>();
    /** The song that is playing, or null. */
    private Lyrics song;
    /** Waiting for a key to be assigned: CAP_POPUP or CAP_PANEL. */
    private int capture;
    private boolean captureWarn;
    private boolean saverDemo;
    private int saverDemoLeft;
    private long tourAt, pageAt;
    private final Sfx sfx = new Sfx();
    private int panelFocus, popIndex = -1, netKind;
    private boolean netOnline;
    private String popupTitle, popupSub, popupGlyph;
    private Runnable popupAction;
    private long popupAt;
    private static final long POPUP_MS = 5000;
    private long panelOpenedAt, popAt;
    private final SheetPainter sheet;

    private final List<Integer> stack = new ArrayList<>();
    private List<HomeItem> catalog = new ArrayList<>();
    private final Map<String, HomeItem> byKey = new HashMap<>();
    private List<HomeItem> homeItems = new ArrayList<>();

    // Home focus
    private int homeIndex;
    private int homeZone = HomePainter.Z_APPS;
    private int util;
    private int listFirst;
    private final Anim dockOff = new Anim(0), plate = new Anim(0), plateRow = new Anim(0), listOff = new Anim(0), lens = new Anim(0);
    private String clock = "";
    private String greeting = "";
    /** HDMI inputs with a device plugged in; the Inputs control shows only when this is not empty. */
    private Map<String, String> connected = new LinkedHashMap<>();
    private String editKey;
    private String searchQuery = "";
    private boolean homeVisible;
    private String date = "";
    private boolean night;
    /** Crossfade between two photos on Home. */
    private static final long FADE_MS = 1200;
    private Bitmap fadeFrom;
    private long fadeStart;
    private String backdropWall;

    // Photo screensaver: starts after the chosen idle time on Home, any key ends it.
    private static final long SAVER_CHECK_MS = 15000, SAVER_SLIDE_MS = 20000, SAVER_FADE_MS = 1400;
    private boolean saverOn;
    private long lastInput = SystemClock.uptimeMillis();
    private long saverFadeStart;
    private int saverToken;
    private int saverCount;
    private long saverCurStart, saverNextStart;
    private int swallowKey = -1;
    private String saverId;
    private Bitmap saverCur, saverNext;
    private final java.util.Random random = new java.util.Random();
    private final Runnable saverCheck = this::checkSaver;
    private final Runnable saverTick = this::saverAdvance;
    private final android.graphics.Paint saverPaint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
    private final android.graphics.Rect saverSrc = new android.graphics.Rect();
    private final android.graphics.RectF saverDst = new android.graphics.RectF(0, 0, 1920, 1080);
    private final android.text.TextPaint saverText = new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);

    // Scenes
    private Scene scene;
    private Bitmap backdrop;
    private String backdropKey;
    private Scene candidate;
    private Bitmap candidateBackdrop;
    private String loadingWall;
    private int wallToken;
    private final Map<String, Bitmap> thumbs = new HashMap<>();
    private boolean thumbsRequested;

    // Settings
    private final Map<Integer, int[]> pageFocus = new HashMap<>();
    private Page page;

    // Wallpaper gallery
    private int wallFocus;
    private boolean wallBack;
    private final Anim wallFirst = new Anim(0);
    private boolean applyWhenLoaded;

    // All apps
    private int allFocus;
    private boolean allHead;
    private final Anim allFirst = new Anim(0);
    private int allFirstRow;

    // Editor
    private int edZone = ED_LEFT, edLeft, edRight;
    private boolean edLifted;
    private List<String> edBeforeLift;
    private final Anim edRightFirst = new Anim(0);
    private int edRightFirstRow;
    private String edMessage;
    private boolean edMessageWarn;

    // Keys
    private int heldKey = -1;
    private boolean longFired;

    // Rotation (visible Photo Home time only)
    private long rotationAccumulated;
    private long visibleSince = -1;
    private final Runnable rotationTick = this::rotateNow;

    public StageView(Context context, Host host, Look look) {
        super(context);
        this.host = host;
        this.look = look;
        type = new Type(context.getAssets());
        marks = new Marks(context);
        homePainter = new HomePainter(gfx, type, marks);
        panelPainter = new PanelPainter(gfx, type, marks);
        tourPainter = new TourPainter(gfx, type);
        sfx.setTheme(look.soundTheme);
        sheet = new SheetPainter(gfx, type, marks, homePainter);
        setFocusable(true);
        setFocusableInTouchMode(true);
        setDefaultFocusHighlightEnabled(false);
        stack.add(S_HOME);
        loadScene(look.wallpaper, null);
    }

    // ------------------------------------------------------------------ public API

    public void setClock(String text) {
        night = look.night && Sun.isNight(System.currentTimeMillis(), 48.49, 9.21);
        if (text.equals(clock)) return;
        clock = text;
        invalidate();
    }

    /** Greeting under the clock; an empty text hides it. */
    public void setGreeting(String text) {
        if (text.equals(greeting)) return;
        greeting = text;
        invalidate();
    }

    /** Plugged-in HDMI inputs (id to label). Shows or hides the Inputs control next to All apps. */
    public void setConnectedInputs(Map<String, String> inputs) {
        if (connected.equals(inputs)) return;
        int[] before = utilKinds();
        int kind = before[Math.min(util, before.length - 1)];
        connected = new LinkedHashMap<>(inputs);
        int[] after = utilKinds();
        util = after.length - 1;
        for (int i = 0; i < after.length; i++) if (after[i] == kind) util = i;
        lens.jump(util);
        invalidate();
    }

    /** The song that is playing (null when none); its lines run along with the music. */
    void setSong(Lyrics now) {
        song = now;
        invalidate();
    }

    /** The song info or its words changed: refresh the status line when its page is open. */
    void songChanged() {
        if (top() == S_LYRICS) refreshPage();
        invalidate();
    }

    void diagChanged() {
        if (top() == S_DIAG) refreshPage();
    }

    /** Visible home controls: All apps, Inputs (only when plugged in), Settings. */
    private int[] utilKinds() {
        boolean inputs = showInputs(), net = look.netIcon;
        int[] kinds = new int[3 + (inputs ? 1 : 0) + (net ? 1 : 0)];
        int i = 0;
        kinds[i++] = HomePainter.UTIL_APPS;
        kinds[i++] = HomePainter.UTIL_SEARCH;
        if (inputs) kinds[i++] = HomePainter.UTIL_INPUTS;
        if (net) kinds[i++] = HomePainter.UTIL_NET;
        kinds[i] = HomePainter.UTIL_SETTINGS;
        return kinds;
    }

    /** Automatic: only with something plugged in (or a media app chosen). Always / never are manual. */
    private boolean showInputs() {
        if (Look.IN_NEVER.equals(look.inputsMode)) return false;
        if (Look.IN_ALWAYS.equals(look.inputsMode)) return true;
        return !connected.isEmpty() || look.mediaPackage() != null;
    }

    /** Folders open their own list; everything else starts. */
    private void openItem(HomeItem item) {
        if (item == null) return;
        host.launch(item);
    }

    private void openUtil() {
        int[] kinds = utilKinds();
        int kind = kinds[Math.min(util, kinds.length - 1)];
        if (kind == HomePainter.UTIL_SEARCH) { host.searchApps(); return; }
        if (kind == HomePainter.UTIL_NET) { host.openNetworkSettings(); return; }
        if (kind == HomePainter.UTIL_SETTINGS) { openPanel(); return; }
        push(kind == HomePainter.UTIL_APPS ? S_ALL : S_CONNECTED);
    }

    /** Date under the clock; an empty text hides it. */
    public void setDate(String text) {
        if (text.equals(date)) return;
        date = text;
        invalidate();
    }

    /** Called after the name was changed, so an open settings page shows the new value. */
    public void nameChanged() {
        refreshPage();
    }

    /** All launchable apps (alphabetical) plus the PS4 input, from the activity's worker. */
    public void setCatalog(List<HomeItem> items) {
        catalog = new ArrayList<>(items);
        byKey.clear();
        for (HomeItem item : items) byKey.put(item.key, item);
        rebuildHome();
        if (top() == S_APPS || top() == S_APPEDIT) refreshPage();
        if (top() == S_ALL) allFocus = Math.min(allFocus, Math.max(0, catalog.size() - 1));
        invalidate();
    }

    /** Home key or a fresh start: close every panel and show Home. */
    public void goHome() {
        if (edLifted) cancelLift();
        if (saverOn) stopSaver();
        stack.clear();
        stack.add(S_HOME);
        homeZone = homeItems.isEmpty() ? HomePainter.Z_UTIL : HomePainter.Z_APPS;
        homeIndex = 0;
        syncHomeScroll(false);
        candidate = null;
        candidateBackdrop = null;
        resumeRotation();
        invalidate();
    }

    public void setHomeVisible(boolean visible) {
        homeVisible = visible;
        if (visible) {
            lastInput = SystemClock.uptimeMillis();
            if (top() == S_HOME && !host.fromClassic() && look.tourDone() < TOUR_VERSION) startTour(Math.max(0, look.tourStep()));
            if (look.recentFirst && top() == S_HOME) { rebuildHome(); homeIndex = 0; syncHomeScroll(false); }
            resumeRotation();
            scheduleSaverCheck();
        } else {
            removeCallbacks(saverCheck);
            if (saverOn) stopSaver();
            pauseRotation();
        }
    }

    /** "Each time Home opens" advances once per launcher start. */
    public void onLauncherStart() {
        if (look.photo() && Look.ROT_OPEN.equals(look.rotation)) {
            String next = nextWallId(look.wallpaper);
            if (look.set("wallpaper", next)) loadScene(next, null);
        }
    }

    // ------------------------------------------------------------------ helpers

    private int top() { return stack.get(stack.size() - 1); }

    private void push(int screen) {
        if (top() == S_HOME) pauseRotation();
        stack.add(screen);
        pageAt = SystemClock.uptimeMillis();
        if (screen == S_EDITOR) enterEditor(null);
        if (screen == S_ALL) { allHead = false; allFocus = Math.min(allFocus, Math.max(0, catalog.size() - 1)); scrollAll(false); }
        if (screen == S_WALLPAPER) enterWallpaper();
        if (isPage(screen)) {
            page = buildPage(screen);
            if (!pageFocus.containsKey(screen)) pageFocus.put(screen, new int[]{firstEnabledRow(page), 0});
            fixPageFocus();
        }
        requestThumbs();
        invalidate();
    }

    private void pop() {
        if (top() == S_TOUR) {
            if (tourStep > 0) goStep(tourStep - 1); else closeTour();
            return;
        }
        if (stack.size() <= 1) return;
        int leaving = top();
        if (leaving == S_WALLPAPER) { candidate = null; candidateBackdrop = null; wallToken++; applyWhenLoaded = false; }
        if (leaving == S_EDITOR && edLifted) cancelLift();
        stack.remove(stack.size() - 1);
        if (isPage(top())) {
            page = buildPage(top());
            fixPageFocus();
        }
        if (top() == S_HOME && host.fromClassic()) {
            host.openClassic();
            return;
        }
        if (top() == S_HOME) resumeRotation();
        invalidate();
    }

    /** The full-screen settings, also used by the classic view. */
    void openSettings() {
        if (top() == S_HOME) push(S_SETTINGS);
    }

    private static boolean isPage(int screen) {
        return screen == S_BACKGROUND || screen == S_ROTATION || screen == S_LAYOUT || screen == S_TYPE
                || screen == S_FOCUS || screen == S_INPUTS || screen == S_CLOCK || screen == S_GREETING || screen == S_CONNECTED
                || screen == S_SLIDESHOW || screen == S_APPS || screen == S_APPEDIT || screen == S_SEARCH || screen == S_LANG || screen == S_STYLE
                || screen == S_UPDATE || screen == S_SETTINGS || screen == S_GENERAL || screen == S_FX || screen == S_NET
                || screen == S_ABOUT || screen == S_DISPLAY || screen == S_SOUNDS || screen == S_HOMEHUB || screen == S_LYRICS
                || screen == S_LICENSES || screen == S_DIAG || screen == S_LYRLOOK || screen == S_MIT;
    }

    private long dur(long ms) { return look.motion ? Math.round(ms * (look.animLevel == 0 ? .6 : look.animLevel == 2 ? 1.35 : 1.0)) : 0; }

    private String s(int id) { return getContext().getString(id); }

    private String s(int id, Object... args) { return getContext().getString(id, args); }

    // ------------------------------------------------------------------ Home items

    private void rebuildHome() {
        List<HomeItem> items = new ArrayList<>();
        for (String key : look.homeKeys()) {
            HomeItem item = byKey.get(key);
            if (item != null) items.add(item);
        }
        if (look.recentFirst) {
            final List<String> order = host.recents();
            items.sort((a, b) -> Integer.compare(recentRank(order, a.key), recentRank(order, b.key)));
        }
        homeItems = items;
        homeIndex = HomePainter.clampInt(homeIndex, 0, Math.max(0, items.size() - 1));
        if (items.isEmpty()) homeZone = HomePainter.Z_UTIL;
        syncHomeScroll(false);
    }

    private static int recentRank(List<String> order, String key) {
        int i = order.indexOf(key);
        return i < 0 ? Integer.MAX_VALUE : i;
    }

    private void syncHomeScroll(boolean animate) {
        int n = homeItems.size();
        long d = animate ? dur(180) : 0;
        if (look.dock()) {
            HomePainter.Geom geom = HomePainter.dock(look.apps, n, twoRows());
            float target = HomePainter.dockOffset(geom, n, homeIndex, dockOff.target());
            if (d == 0) dockOff.jump(target); else dockOff.to(target, d);
        } else {
            listFirst = HomePainter.listFirst(n, homeIndex, listFirst);
            float target = listFirst * HomePainter.PH_PITCH;
            if (d == 0) listOff.jump(target); else listOff.to(target, d);
        }
        boolean rows2 = twoRows();
        float col = rows2 ? homeIndex % 5 : homeIndex, row = rows2 ? homeIndex / 5 : 0;
        if (d == 0) {
            plate.jump(col);
            plateRow.jump(row);
        } else {
            plate.to(col, d);
            plateRow.to(row, d);
        }
    }

    /** Two dock rows of up to five apps, only in the dock layout and only when switched on. */
    private boolean twoRows() { return look.twoRows && look.dock() && homeItems.size() > 5; }

    private Set<String> homeKeySet() { return new HashSet<>(look.homeKeys()); }

    // ------------------------------------------------------------------ scenes

    private void loadScene(String wallId, Runnable then) {
        final Walls.Wall wall = Walls.get(wallId);
        loadingWall = wall.id;
        final Context context = getContext().getApplicationContext();
        host.work(() -> {
            Scene first = Scene.load(context, wall, false);
            // A photo that is gone (or not readable yet) falls back to the standard picture.
            final Scene loaded = first != null || wall.uri == null ? first : Scene.load(context, Walls.ALL[0], false);
            post(() -> {
                if (loaded == null || !wall.id.equals(look.wallpaper)) return;
                scene = loaded;
                loadingWall = null;
                backdropKey = null;
                ensureBackdrop();
                if (then != null) then.run();
                invalidate();
            });
        });
    }

    private void ensureBackdrop() {
        if (scene == null || !look.photo()) return;
        String key = scene.wall.id + "|" + look.layout + "|" + System.identityHashCode(scene);
        if (key.equals(backdropKey)) return;
        Bitmap previous = backdrop;
        backdrop = homePainter.composeBackdrop(scene, look);
        String wallId = scene.wall.id;
        if (look.fade && look.motion && previous != null && backdrop != null
                && backdropWall != null && !backdropWall.equals(wallId) && top() == S_HOME) {
            fadeFrom = previous;
            fadeStart = SystemClock.uptimeMillis();
        }
        backdropWall = wallId;
        backdropKey = key;
    }

    private void requestThumbs() {
        if (thumbsRequested || top() == S_HOME) return;
        thumbsRequested = true;
        final Context context = getContext().getApplicationContext();
        host.work(() -> {
            for (Walls.Wall wall : Walls.ALL) {
                Bitmap thumb = Scene.thumb(context, wall);
                if (thumb == null) continue;
                post(() -> {
                    thumbs.put(wall.id, thumb);
                    invalidate();
                });
            }
            final Walls.Wall own = Walls.isOwn(look.wallpaper) ? Walls.get(look.wallpaper) : null;
            Bitmap ownThumb = own == null ? null : Scene.thumb(context, own);
            if (ownThumb != null) post(() -> {
                thumbs.put(own.id, ownThumb);
                invalidate();
            });
        });
    }

    // ------------------------------------------------------------------ introduction

    /** Raise when the introduction changes and should be shown again. */
    private static final int TOUR_VERSION = 2;
    private static final int TOUR_STEPS = 15;
    private static final int T_VIEW = 2, T_PHOTOS = 6, T_INPUTS = 7, T_NET = 8, T_SOUND = 9, T_ANIM = 10, T_POPUPS = 11,
            T_LYRICS = 12, T_PANEL = 13;
    private static final int T_KEYS = 15;
    private static final int[] FULL_FLOW = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14};
    private static final int[] CLASSIC_FLOW = {0, 1, 4, 3, 5, 6, 7, 8, 11, 12, T_KEYS, 14};
    private boolean classicTour;

    private int[] flow() { return classicTour ? CLASSIC_FLOW : FULL_FLOW; }

    private int stepId() { return flow()[Math.max(0, Math.min(flow().length - 1, tourStep))]; }

    private int classicBody(int id) {
        return id == 0 ? R.string.tour_cb0 : id == T_PHOTOS ? R.string.tour_cb6 : id == T_POPUPS ? R.string.tour_cb11
                : id == 14 ? R.string.tour_cb14 : TOUR_BODIES[id];
    }

    void startClassicTour() {
        goHome();
        if (top() == S_TOUR) stack.remove(stack.size() - 1);
        tourStep = -1;
        classicTour = true;
        startTour(0);
    }

    private static final int[] TOUR_TITLES = {R.string.tour_t0, R.string.tour_t1, R.string.tour_t2, R.string.tour_t3,
            R.string.tour_t4, R.string.tour_t5, R.string.tour_t6, R.string.tour_t7, R.string.tour_t8, R.string.tour_t9,
            R.string.tour_t10, R.string.tour_t11, R.string.tour_t14, R.string.tour_t12, R.string.tour_t13, R.string.tour_t15};
    private static final int[] TOUR_BODIES = {R.string.tour_b0, R.string.tour_b1, R.string.tour_b2, R.string.tour_b3,
            R.string.tour_b4, R.string.tour_b5, R.string.tour_b6, R.string.tour_b7, R.string.tour_b8, R.string.tour_b9,
            R.string.tour_b10, R.string.tour_b11, R.string.tour_b14, R.string.tour_b12, R.string.tour_b13, R.string.tour_b15};

    private void startTour(int step) {
        if (top() == S_TOUR || tourStep >= 0) return;
        tourClassic = look.tourClassic();
        push(S_TOUR);
        goStep(Math.max(0, Math.min(TOUR_STEPS - 1, step)));
        if (look.sound) sfx.hop(look.soundVolume / 100f);
    }

    private void goStep(int step) {
        // The Play build has no lyrics, so its introduction skips that step.
        int[] steps = flow();
        int at = Math.max(0, Math.min(steps.length - 1, step));
        if (steps[at] == T_LYRICS && storeBuild()) at += at > tourStep ? 1 : -1;
        tourStep = Math.max(0, Math.min(steps.length - 1, at));
        tourAt = SystemClock.uptimeMillis();
        tourBlipAt = 0;
        tourFocus = -1;
        if (!classicTour) look.setTourStep(tourStep);
        invalidate();
    }

    /** Ends the introduction (finished or skipped) and remembers it; a chosen classic view starts now. */
    private void closeTour() {
        if (classicTour) {
            classicTour = false;
            look.setClassicTourDone();
            tourStep = -1;
            if (top() == S_TOUR) stack.remove(stack.size() - 1);
            invalidate();
            host.openClassic();
            return;
        }
        boolean classic = tourClassic;
        look.setTourDone(TOUR_VERSION);
        look.setTourStep(-1);
        look.setTourClassic(false);
        tourStep = -1;
        tourClassic = false;
        if (top() == S_TOUR) stack.remove(stack.size() - 1);
        if (isPage(top())) refreshPage();
        if (top() == S_HOME) {
            syncHomeScroll(false);
            resumeRotation();
        }
        invalidate();
        if (classic) host.openClassic();
    }

    private TourPainter.Option opt(String label, boolean on, Runnable action) {
        TourPainter.Option option = new TourPainter.Option();
        option.label = label;
        option.on = on;
        option.action = action;
        return option;
    }

    private List<TourPainter.Option> tourOptions(int step) {
        List<TourPainter.Option> list = new ArrayList<>();
        switch (step) {
            case 1:
                for (final String code : Look.LANGUAGES) {
                    list.add(opt(languageName(code), code.equals(look.language), () -> {
                        if (!code.equals(look.language) && look.setLanguage(code)) host.languageChanged();
                    }));
                }
                break;
            case T_VIEW:
                list.add(opt(s(R.string.tour_new_view), !tourClassic, () -> {
                    tourClassic = false;
                    look.setTourClassic(false);
                }));
                list.add(opt(s(R.string.st_classic), tourClassic, () -> {
                    tourClassic = true;
                    look.setTourClassic(true);
                }));
                break;
            case 3: {
                final boolean clear = look.glassUi && look.iconGlass;
                list.add(opt(s(R.string.st_clear), clear, () -> {
                    look.setGlassUi(true);
                    look.setIconGlass(true);
                }));
                list.add(opt(s(R.string.tour_color), !clear, () -> {
                    look.setGlassUi(false);
                    look.setIconGlass(false);
                }));
                break;
            }
            case 4:
                for (int i = 0; i < Look.ACCENTS.size(); i++) {
                    final String value = Look.ACCENTS.get(i);
                    list.add(opt(s(accentName(value)), value.equals(look.accent), () -> look.setAccent(value)));
                }
                break;
            case 5:
                list.add(opt(s(R.string.st_name_edit), false, host::editName));
                list.add(opt(s(R.string.st_birthday), false, host::editBirthday));
                break;
            case T_PHOTOS:
                list.add(opt(s(R.string.tour_next_photo), false, () -> showWallpaper(nextWallId(look.wallpaper))));
                list.add(opt(s(R.string.st_photos_pick), false, host::pickPhotos));
                if (!classicTour) list.add(opt(s(R.string.tour_slideshow), false, this::startSaverDemo));
                break;
            case T_INPUTS:
                list.add(opt(s(R.string.tour_show), !Look.IN_NEVER.equals(look.inputsMode), () -> look.setInputsMode(Look.IN_ALWAYS)));
                list.add(opt(s(R.string.tour_hide), Look.IN_NEVER.equals(look.inputsMode), () -> look.setInputsMode(Look.IN_NEVER)));
                break;
            case T_NET:
                list.add(opt(s(R.string.st_on), look.netIcon, () -> look.setNetIcon(true)));
                list.add(opt(s(R.string.st_greeting_off), !look.netIcon, () -> look.setNetIcon(false)));
                break;
            case T_SOUND:
                list.add(opt(s(R.string.st_on), look.sound, () -> look.setSound(true)));
                list.add(opt(s(R.string.st_greeting_off), !look.sound, () -> look.setSound(false)));
                list.add(opt(s(R.string.tour_theme, soundThemeName(look.soundTheme)), false, () -> {
                    String[] names = new String[Sfx.THEMES];
                    for (int i = 0; i < names.length; i++) names[i] = soundThemeName(i);
                    host.choose(s(R.string.st_sound_theme), names, look.soundTheme, which -> {
                        if (look.setSoundTheme(which)) {
                            sfx.setTheme(which);
                            sfx.pop(Math.max(.3f, look.soundVolume / 100f));
                            invalidate();
                        }
                    });
                }));
                break;
            case T_ANIM: {
                int[] names = {R.string.st_anim_calm, R.string.st_anim_normal, R.string.st_anim_ultra};
                for (int i = 0; i < 3; i++) {
                    final int level = i;
                    list.add(opt(s(names[i]), look.animLevel == i, () -> look.setAnimLevel(level)));
                }
                break;
            }
            case T_POPUPS:
                list.add(opt(s(R.string.st_on), look.popups, () -> look.setPopups(true)));
                list.add(opt(s(R.string.st_greeting_off), !look.popups, () -> look.setPopups(false)));
                if (!classicTour) list.add(opt(s(R.string.tour_key, keyName(look.popupKey)), false, () -> startCapture(CAP_POPUP)));
                break;
            case T_LYRICS:
                list.add(opt(s(R.string.st_on), look.lyricsOn, () -> look.setLyricsOn(true)));
                list.add(opt(s(R.string.st_greeting_off), !look.lyricsOn, () -> look.setLyricsOn(false)));
                break;
            case T_PANEL:
                list.add(opt(s(R.string.tour_key, keyName(look.panelKey)), false, () -> startCapture(CAP_PANEL)));
                break;
            default:
                break;
        }
        if (tourStep == flow().length - 1) {
            TourPainter.Option done = opt(s(R.string.tour_finish), false, this::closeTour);
            done.nav = true;
            list.add(done);
        } else {
            TourPainter.Option next = opt(s(R.string.tour_next), false, () -> goStep(tourStep + 1));
            TourPainter.Option skip = opt(s(R.string.tour_skip), false, this::closeTour);
            next.nav = true;
            skip.nav = true;
            list.add(next);
            list.add(skip);
        }
        return list;
    }

    private static int firstNav(List<TourPainter.Option> options) {
        for (int i = 0; i < options.size(); i++) if (options.get(i).nav) return i;
        return 0;
    }

    private void drawTour(Canvas c, long now) {
        if (tourStep < 0) return;
        ensureBackdrop();
        sheet.background(c, look, scene);
        c.drawColor(0x66000000);
        List<TourPainter.Option> options = tourOptions(stepId());
        tourPainter.layout(look, options);
        if (tourFocus < 0 || tourFocus >= options.size()) tourFocus = firstNav(options);
        int id = stepId();
        String title = s(classicTour && id == 0 ? R.string.tour_ct0 : TOUR_TITLES[id]);
        String body = s(classicTour ? classicBody(id) : TOUR_BODIES[id]);
        int total = title.length() + body.length();
        long since = now - tourAt;
        int shown = look.motion ? (int) Math.min(total, Math.max(0, (since - 350) / 26)) : total;
        if (shown > tourBlipAt) {
            if (look.sound && shown % 3 == 0 && shown < total) sfx.blip(look.soundVolume / 100f, shown / 3);
            tourBlipAt = shown;
        }
        // The real Home, small, on the right: it follows every choice at once.
        HomePainter.Frame frame = homeFrame(HomePainter.Z_NONE, scene, backdrop, now);
        if (stepId() == T_INPUTS || stepId() == T_NET) {
            int want = stepId() == T_INPUTS ? HomePainter.UTIL_INPUTS : HomePainter.UTIL_NET;
            for (int i = 0; i < frame.utilKinds.length; i++) {
                if (frame.utilKinds[i] == want) {
                    frame.zone = HomePainter.Z_UTIL;
                    frame.util = i;
                }
            }
        }
        if (stepId() == T_LYRICS && look.lyricsOn) {
            frame.lyricTitle = look.lyricsTitle ? "\u266a " + s(R.string.tour_sample_title) : null;
            frame.lyricPrev = s(R.string.tour_sample_prev);
            frame.lyricCur = s(R.string.tour_sample_cur);
            frame.lyricSung = (now % 3200) / 3000f * frame.lyricCur.length();
            frame.lyricNow = now;
            frame.lyricNext = s(R.string.tour_sample_next);
        }
        final long tourNow = now;
        android.text.TextPaint caption = gfx.font(type.home(look.font, Type.PRIMARY), 24, 0f, 0xB3F6F1E7);
        c.drawText(s(R.string.tour_preview), 960, gfx.baseline(caption, 238, 32), caption);
        sheet.preview(c, SheetPainter.Ink.of(look), frame, 960, 287, 900f / 1920f, canvas -> tourOverlay(canvas, tourNow));
        tourPainter.draw(c, look, now, since, title, body, shown, shown < total, options, tourFocus, tourStep, flow().length);
        postInvalidateOnAnimation();
    }

    /** Things drawn on top of the small Home: the classic sketch, the panel, a device card. */
    private void tourOverlay(Canvas c, long now) {
        long since = now - tourAt;
        if (classicTour) {
            drawClassicSketch(c);
            if (stepId() == T_POPUPS && look.popups) {
                drawCard(c, "usb", s(R.string.st_pop_usb), s(R.string.st_overlay_hint), 1f, 1920 - 40 - 600, 36);
            }
            return;
        }
        if (stepId() == T_VIEW && tourClassic) {
            drawClassicSketch(c);
        } else if (stepId() == T_ANIM) {
            int level = look.motion ? look.animLevel : 0;
            float duration = level == 0 ? 180f : level == 2 ? 420f : 300f;
            long phase = (now - tourAt) % 3600;
            boolean closing = phase >= 2800;
            float t = closing ? 1f - (phase - 2800) / 300f : Math.min(1f, phase / duration);
            drawPanelAt(c, closing ? 99999 : phase, level, Math.max(0f, t), easeFor(level, t));
        } else if (stepId() == T_PANEL) {
            int level = look.motion ? look.animLevel : 0;
            float duration = level == 0 ? 180f : level == 2 ? 420f : 300f;
            float t = Math.min(1f, since / duration);
            drawPanelAt(c, since, level, t, easeFor(level, t));
        } else if (stepId() == T_POPUPS && look.popups) {
            drawCard(c, "usb", s(R.string.st_pop_usb), s(R.string.st_pop_hint_key, keyName(look.popupKey)), 1f, 1920 - 40 - 600, 36);
        }
    }

    private static float easeFor(int level, float t) {
        return level == 2 ? easeOutBack(t) : 1f - (1f - t) * (1f - t) * (1f - t);
    }

    private void drawPanelAt(Canvas c, long since, int level, float shade, float ease) {
        List<PanelPainter.Tile> tiles = panelTiles();
        PanelPainter.layout(tiles);
        panelPainter.draw(c, look, tiles, -1, 1920f - PanelPainter.W * ease, Math.min(1f, shade * 1.2f), since, level, clock, date, -1, 1f);
    }

    /** A rough sketch of the classic view, so the choice is not made blind. */
    private void drawClassicSketch(Canvas c) {
        android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        c.drawColor(0xFF15120F);
        if (scene != null && scene.picture != null) {
            c.drawBitmap(scene.picture, null, new android.graphics.RectF(0, 0, 1920, 1080), paint);
            c.drawColor(0x73000000);
        }
        int accent = look.accentOn() ? look.accentColor(false) : 0xFFF1E7D3;
        boolean glass = look.iconGlass;
        int step = tourStep >= 0 ? stepId() : -1;
        android.text.TextPaint title = gfx.font(type.home(look.font, Type.CLOCK), 76, 0f, accent);
        c.drawText(clock, 120, gfx.baseline(title, 70, 92), title);
        if (look.dateOn) {
            android.text.TextPaint small = gfx.font(type.home(look.font, Type.PRIMARY), 30, 0f, accent);
            c.drawText(date, 120, gfx.baseline(small, 166, 40), small);
        }
        if (step == T_LYRICS && look.lyricsOn) {
            android.text.TextPaint words = gfx.font(type.home(look.font, Type.PRIMARY), 38, 0f, look.lyricsInk(false));
            c.drawText(s(R.string.tour_sample_cur), 560, gfx.baseline(words, 110, 48), words);
        }
        // The buttons at the top right, the one being explained on the accent colour.
        List<String> buttons = new ArrayList<>();
        buttons.add("settings");
        if (look.netIcon) buttons.add("wifi");
        if (!Look.IN_NEVER.equals(look.inputsMode)) buttons.add("inputs");
        for (int i = 0; i < buttons.size(); i++) {
            String glyph = buttons.get(i);
            float cx = 1780 - i * 110, cy = 116;
            boolean marked = step == T_KEYS && glyph.equals("settings") || step == T_INPUTS && glyph.equals("inputs")
                    || step == T_NET && glyph.equals("wifi");
            paint.setColor(marked ? accent : 0x40000000);
            c.drawCircle(cx, cy, 44, paint);
            marks.glyph(c, glyph, cx - 28, cy - 28, 56, marked ? 0xFF15120F : accent);
        }
        List<HomeItem> apps = new ArrayList<>(homeItems);
        for (HomeItem item : byKey.values()) {
            if (apps.size() < 18 && !apps.contains(item) && !item.key.startsWith(Look.INPUT_PREFIX)) apps.add(item);
        }
        for (int row = 0; row < 3; row++) {
            float y = 280 + row * 262;
            paint.setColor(accent);
            c.drawRoundRect(120, y, 360, y + 14, 7, 7, paint);
            for (int i = 0; i < 6; i++) {
                int n = row * 6 + i;
                if (n >= apps.size()) break;
                HomeItem item = apps.get(n);
                float x = 120 + i * 282;
                if (n == 0) {
                    paint.setColor(accent);
                    c.drawRoundRect(x - 7, y + 33, x + 265, y + 209, 24, 24, paint);
                }
                paint.setColor(glass ? 0x3DFFFFFF : 0xFF221E1A);
                c.drawRoundRect(x, y + 40, x + 258, y + 202, 18, 18, paint);
                if (!glass && item.color != null) {
                    c.drawBitmap(item.color, null, new android.graphics.RectF(x + 81, y + 53, x + 177, y + 149), paint);
                } else {
                    marks.item(c, item, x + 81, y + 53, 96, 96, 80, 0xFFF6F1E7, true,
                            gfx.font(type.home(look.font, Type.PRIMARY), 36, 0f, 0xFFF6F1E7));
                }
                android.text.TextPaint name = gfx.font(type.home(look.font, Type.PRIMARY), 24, 0f, accent);
                c.drawText(gfx.ellipsize(item.label == null ? "" : item.label, 232), x + 13, gfx.baseline(name, y + 158, 34), name);
            }
        }
    }

    private void tourKey(int key) {
        if (tourStep < 0) return;
        List<TourPainter.Option> options = tourOptions(stepId());
        tourPainter.layout(look, options);
        if (tourFocus < 0 || tourFocus >= options.size()) tourFocus = firstNav(options);
        if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
            TourPainter.Option option = options.get(tourFocus);
            if (look.sound) sfx.pop(look.soundVolume / 100f);
            if (option.action != null) option.action.run();
            invalidate();
            return;
        }
        TourPainter.Option cur = options.get(tourFocus);
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < options.size(); i++) {
            if (i == tourFocus) continue;
            TourPainter.Option o = options.get(i);
            float dx = o.x - cur.x, dy = o.y - cur.y, score;
            boolean fits;
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) { fits = dy > 20; score = dy + Math.abs(dx) * 1.2f; }
            else if (key == KeyEvent.KEYCODE_DPAD_UP) { fits = dy < -20; score = -dy + Math.abs(dx) * 1.2f; }
            else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) { fits = Math.abs(dy) < 20 && dx > 0; score = dx; }
            else if (key == KeyEvent.KEYCODE_DPAD_LEFT) { fits = Math.abs(dy) < 20 && dx < 0; score = -dx; }
            else { fits = false; score = 0; }
            if (fits && score < bestScore) { bestScore = score; best = i; }
        }
        if (best < 0 && key == KeyEvent.KEYCODE_DPAD_RIGHT && tourFocus < options.size() - 1) best = tourFocus + 1;
        if (best < 0 && key == KeyEvent.KEYCODE_DPAD_LEFT && tourFocus > 0) best = tourFocus - 1;
        if (best >= 0) {
            tourFocus = best;
            invalidate();
        }
    }

    // ------------------------------------------------------------------ keys chosen by the person

    private void startCapture(int mode) {
        capture = mode;
        captureWarn = false;
        invalidate();
    }

    /** Keys the person cannot give away: they move, confirm or leave, or the TV handles them itself. */
    private static boolean assignable(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: case KeyEvent.KEYCODE_BUTTON_A: case KeyEvent.KEYCODE_BUTTON_B:
            case KeyEvent.KEYCODE_ESCAPE: case KeyEvent.KEYCODE_BACK: case KeyEvent.KEYCODE_HOME:
            case KeyEvent.KEYCODE_VOLUME_UP: case KeyEvent.KEYCODE_VOLUME_DOWN: case KeyEvent.KEYCODE_VOLUME_MUTE:
            case KeyEvent.KEYCODE_POWER: case KeyEvent.KEYCODE_TV_POWER: case KeyEvent.KEYCODE_TV_INPUT:
            case KeyEvent.KEYCODE_UNKNOWN:
                return false;
            default:
                return true;
        }
    }

    private void captureKey(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || event.getRepeatCount() != 0) return;
        int code = event.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK) {
            capture = CAP_NONE;
            swallowKey = code;
        } else if (!assignable(code)) {
            captureWarn = true;
        } else {
            boolean saved = capture == CAP_POPUP ? look.setPopupKey(code) : look.setPanelKey(code);
            capture = CAP_NONE;
            swallowKey = code;
            host.toast(saved ? s(R.string.st_key_saved, keyName(code)) : s(R.string.st_save_failed));
            refreshPage();
        }
        invalidate();
    }

    private void drawCapture(Canvas c, long now) {
        c.drawColor(0xB8000000);
        float w = 940, h = 320, x = (1920 - w) / 2, y = (1080 - h) / 2;
        gfx.round(c, x, y, w, h, 40, 0xF21B1D24);
        gfx.hairline(c, x, y, w, h, 40, 0x30FFFFFF);
        android.text.TextPaint tp = gfx.font(type.home(look.font, Type.PRIMARY), 46, 0f, 0xFFF6F1E7);
        c.drawText(gfx.ellipsize(s(R.string.st_key_press), w - 96), x + 48, gfx.baseline(tp, y + 52, 62), tp);
        android.text.TextPaint sp = gfx.font(type.home(look.font, Type.PRIMARY), 28, 0f, 0xB3F6F1E7);
        c.drawText(gfx.ellipsize(s(R.string.st_key_cancel), w - 96), x + 48, gfx.baseline(sp, y + 140, 40), sp);
        if (captureWarn) {
            android.text.TextPaint wp = gfx.font(type.home(look.font, Type.PRIMARY), 28, 0f, 0xFFFF9A7A);
            c.drawText(gfx.ellipsize(s(R.string.st_key_bad), w - 96), x + 48, gfx.baseline(wp, y + 212, 40), wp);
        }
    }

    // ------------------------------------------------------------------ device popup

    /** A card in the top right corner ("USB connected"), open with the red button or OK. */
    private boolean storeBuild() { return getResources().getBoolean(R.bool.store_build); }

    public void showPopup(String glyph, String title, String sub, Runnable action) {
        popupGlyph = glyph;
        popupTitle = title;
        popupSub = sub;
        popupAction = action;
        popupAt = SystemClock.uptimeMillis();
        if (look.sound) sfx.hop(look.soundVolume / 100f);
        invalidate();
    }

    /** Opens the media app chosen for USB and network, or the inputs list. */
    public void openMedia() {
        String pkg = look.mediaPackage();
        HomeItem media = pkg == null ? null : byKey.get(pkg);
        if (media != null) host.launch(media); else push(S_CONNECTED);
    }

    private void drawPopup(Canvas c, long now) {
        if (popupTitle == null || saverOn) return;
        long age = now - popupAt;
        if (age > POPUP_MS + 350) {
            popupTitle = null;
            return;
        }
        float in = Math.min(1f, age / 320f);
        float easeIn = 1f - (1f - in) * (1f - in) * (1f - in);
        float out = age > POPUP_MS ? Math.min(1f, (age - POPUP_MS) / 350f) : 0f;
        float alpha = easeIn * (1f - out);
        int save = c.save();
        c.scale(getWidth() / 1920f, getHeight() / 1080f);
        drawCard(c, popupGlyph, popupTitle, popupSub, alpha, 1920 - 40 - 600, 36 - (1f - easeIn) * 150f);
        c.restoreToCount(save);
        postInvalidateOnAnimation();
    }

    /** The device card in the top right corner (also used for the sample in the introduction). */
    private void drawCard(Canvas c, String glyph, String title, String sub, float alpha, float x, float y) {
        float w = 600, h = 124;
        int save = c.save();
        gfx.round(c, x, y, w, h, 30, Color2.fade(0xFF1A1C22, .94f * alpha));
        gfx.hairline(c, x, y, w, h, 30, Color2.fade(0x38FFFFFF, alpha));
        marks.glyph(c, glyph, x + 30, y + 30, 64, Color2.fade(look.accentOn() ? look.accentColor(false) : 0xFFF6F1E7, alpha));
        android.text.TextPaint tp = gfx.font(type.home(look.font, Type.PRIMARY), 30, 0f, Color2.fade(0xFFF6F1E7, alpha));
        c.drawText(gfx.ellipsize(title, w - 150), x + 118, gfx.baseline(tp, y + 24, 40), tp);
        android.text.TextPaint sp = gfx.font(type.home(look.font, Type.PRIMARY), 22, 0f, Color2.fade(0xFFF6F1E7, .72f * alpha));
        c.drawText(gfx.ellipsize(sub, w - 150), x + 118, gfx.baseline(sp, y + 70, 30), sp);
        c.restoreToCount(save);
    }

    // ------------------------------------------------------------------ quick panel and network

    /** Called by the activity: kind 0 none, 1 Wi-Fi, 2 cable, 3 other; online = internet works. */
    public void setNetwork(int kind, boolean online) {
        if (kind == netKind && online == netOnline) return;
        netKind = kind;
        netOnline = online;
        invalidate();
    }

    private String netGlyph() {
        if (netKind == 0) return "wifi_off";
        if (netKind == 2) return "ethernet";
        return netOnline ? "wifi" : "wifi_off";
    }

    private String netTitle() {
        if (netKind == 0) return s(R.string.st_net_none);
        if (!netOnline) return s(R.string.st_net_nointernet);
        return netKind == 2 ? s(R.string.st_net_cable) : netKind == 1 ? s(R.string.st_net_wifi) : s(R.string.st_net_other);
    }

    private String onOff(boolean on) { return s(on ? R.string.st_on : R.string.st_greeting_off); }

    private void openPanel() {
        panelFocus = 0;
        panelOpenedAt = SystemClock.uptimeMillis();
        popIndex = -1;
        host.refreshWeather();
        push(S_PANEL);
        if (look.sound) sfx.hop(look.soundVolume / 100f);
    }

    private void closePanel() {
        if (top() != S_PANEL) return;
        pop();
        if (look.sound) sfx.back(look.soundVolume / 100f);
    }

    private PanelPainter.Tile tile(String glyph, String label, String value, boolean on, Runnable action) {
        PanelPainter.Tile tile = new PanelPainter.Tile();
        tile.glyph = glyph;
        tile.label = label;
        tile.value = value;
        tile.on = on;
        tile.action = action;
        return tile;
    }

    private List<PanelPainter.Tile> panelTiles() {
        List<PanelPainter.Tile> tiles = new ArrayList<>();
        tiles.add(tile(netGlyph(), netTitle(), netOnline ? s(R.string.st_net_online) : s(R.string.st_net_offline),
                netOnline, host::openNetworkSettings));
        tiles.add(tile("bluetooth", "Bluetooth", s(R.string.st_tile_open), false, host::openBluetoothSettings));
        final boolean clear = look.glassUi && look.iconGlass;
        tiles.add(tile("drop", s(R.string.st_clear), onOff(clear), clear, () -> {
            look.setGlassUi(!clear);
            look.setIconGlass(!clear);
        }));
        tiles.add(tile("moon", s(R.string.st_night_short), onOff(look.night), look.night, () -> {
            look.setNight(!look.night);
            updateNight();
        }));
        tiles.add(tile("sound", s(R.string.st_sound), onOff(look.sound), look.sound, () -> look.setSound(!look.sound)));
        final boolean saver = look.saverMinutes > 0;
        tiles.add(tile("tv", s(R.string.st_saver_short),
                saver ? s(R.string.st_minutes_long, look.saverMinutes) : s(R.string.st_greeting_off), saver, this::chooseSaver));
        tiles.add(tile("globe", s(R.string.st_language), languageName(look.language), false, this::chooseLanguage));
        tiles.add(tile("apps", s(R.string.st_view), s(R.string.st_view_value), false, host::openClassic));
        String weather = host.weatherText();
        PanelPainter.Tile weatherTile = tile("cloud", weather.isEmpty() ? s(R.string.st_weather) : weather,
                look.weatherCity.isEmpty() ? s(R.string.st_weather_auto_city) : look.weatherCity, false, host::refreshWeatherNow);
        weatherTile.wide = true;
        tiles.add(weatherTile);
        PanelPainter.Tile bar = tile("settings", s(R.string.st_settings), "", false, () -> push(S_SETTINGS));
        bar.bar = true;
        tiles.add(bar);
        return tiles;
    }

    /** A list of the screensaver times; it keeps the last time when it is switched off and on again. */
    private String shiftText(int ms) {
        return String.format(java.util.Locale.getDefault(), "%+.1f s", ms / 1000f);
    }

    private void chooseShift() {
        if (song == null) return;
        final int[] values = {-5000, -3000, -2000, -1000, -500, 0, 500, 1000, 2000, 3000, 5000};
        String[] names = new String[values.length];
        int checked = 5;
        for (int i = 0; i < values.length; i++) {
            names[i] = shiftText(values[i]);
            if (values[i] == song.userShift) checked = i;
        }
        host.choose(s(R.string.st_lyr_shift_title), names, checked, which -> {
            if (song != null) host.shiftLyrics(values[which] - (int) song.userShift);
            refreshPage();
        });
    }

    /** The notice the MIT licence asks to ship with copies of the software. */
    private static final String[] MIT_TEXT = {
            "Copyright (c) 2026 Hamid (Hamido212), Luma TV", "Copyright (c) 2026 Ansub Khan, TV Detox",
            "Copyright (c) 2026 Nathan Clark, CleanFrame", "Custom Brand Icons, Copyright (c) 2026", "",
            "Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated",
            "documentation files (the \"Software\"), to deal in the Software without restriction, including without limitation",
            "the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and",
            "to permit persons to whom the Software is furnished to do so, subject to the following conditions:", "",
            "The above copyright notice and this permission notice shall be included in all copies or substantial portions",
            "of the Software.", "",
            "THE SOFTWARE IS PROVIDED \"AS IS\", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT",
            "LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT",
            "SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION",
            "OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER",
            "DEALINGS IN THE SOFTWARE."};

    // ------------------------------------------------------------------ moving and timing the lyrics

    private static final int ADJ_NONE = 0, ADJ_PLACE = 1, ADJ_TIME = 2;
    private int adjust, adjustOldX, adjustOldY, syncLine;
    private boolean adjustOk;

    private void startAdjust(int mode) {
        adjust = mode;
        adjustOk = false;
        adjustOldX = look.lyricsX;
        adjustOldY = look.lyricsY;
        if (mode == ADJ_TIME && song != null && song.hasLines()) syncLine = song.nextIndex();
        invalidate();
    }

    private void adjustKey(KeyEvent event) {
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (code == KeyEvent.KEYCODE_BACK) {
            if (down) {
                if (adjust == ADJ_PLACE) look.setLyricsPosition(adjustOldX, adjustOldY);
                adjust = ADJ_NONE;
                swallowKey = code;
                refreshPage();
            }
            invalidate();
            return;
        }
        boolean ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER;
        if (ok && down) adjustOk = true;
        boolean confirm = ok && !down && adjustOk;
        if (adjust == ADJ_PLACE) {
            if (confirm) {
                adjust = ADJ_NONE;
                host.toast(s(R.string.st_place_saved));
            } else if (down) {
                // Small steps; holding the key moves faster.
                int step = event.getRepeatCount() > 6 ? 12 : 2;
                int dx = code == KeyEvent.KEYCODE_DPAD_LEFT ? -step : code == KeyEvent.KEYCODE_DPAD_RIGHT ? step : 0;
                int dy = code == KeyEvent.KEYCODE_DPAD_UP ? -step : code == KeyEvent.KEYCODE_DPAD_DOWN ? step : 0;
                if (dx != 0 || dy != 0) look.setLyricsPosition(look.lyricsX + dx, look.lyricsY + dy);
            }
        } else if (song != null && song.hasLines()) {
            if (confirm) {
                song.align(syncLine);
                host.shiftLyrics(0);
                adjust = ADJ_NONE;
                host.toast(s(R.string.st_time_saved, shiftText((int) song.userShift)));
            } else if (down) {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) host.shiftLyrics(-100);
                else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) host.shiftLyrics(100);
                else if (code == KeyEvent.KEYCODE_DPAD_UP) syncLine = Math.max(0, syncLine - 1);
                else if (code == KeyEvent.KEYCODE_DPAD_DOWN) syncLine = Math.min(song.lineCount() - 1, syncLine + 1);
            }
        } else if (down) {
            adjust = ADJ_NONE;
        }
        if (adjust == ADJ_NONE) refreshPage();
        invalidate();
    }

    private void drawAdjust(Canvas c, long now) {
        ensureBackdrop();
        HomePainter.Frame f = homeFrame(HomePainter.Z_NONE, scene, backdrop, now);
        if (f.lyricCur == null && !f.lyricNotes) {
            f.lyricTitle = "\u266a " + s(R.string.tour_sample_title);
            f.lyricPrev = s(R.string.tour_sample_prev);
            f.lyricCur = s(R.string.tour_sample_cur);
            f.lyricNext = s(R.string.tour_sample_next);
            f.lyricSung = f.lyricCur.length() / 2f;
        }
        if (host.fromClassic()) {
            drawClassicSketch(c);
            float x = 120 + look.lyricsX, y = 236 + look.lyricsY;
            android.text.TextPaint small = gfx.font(type.home(look.font, Type.PRIMARY), 30, 0f, Color2.fade(look.lyricsInk(false), .7f));
            if (f.lyricPrev != null) c.drawText(f.lyricPrev, x, gfx.baseline(small, y, 44), small);
            android.text.TextPaint big = gfx.font(type.home(look.font, Type.PRIMARY), 44, 0f, look.lyricsInk(false));
            if (f.lyricCur != null) c.drawText(f.lyricCur, x, gfx.baseline(big, y + 44, 62), big);
            small = gfx.font(type.home(look.font, Type.PRIMARY), 30, 0f, Color2.fade(look.lyricsInk(false), .6f));
            if (f.lyricNext != null) c.drawText(f.lyricNext, x, gfx.baseline(small, y + 106, 44), small);
        } else {
            homePainter.draw(c, f);
        }
        float x = 360, w = 1200, y = adjust == ADJ_TIME ? 760 : 940, h = adjust == ADJ_TIME ? 280 : 100;
        gfx.round(c, x, y, w, h, 34, 0xEE15171D);
        android.text.TextPaint hint = gfx.font(type.home(look.font, Type.PRIMARY), 28, 0f, 0xCCF6F1E7);
        if (adjust == ADJ_PLACE) {
            c.drawText(gfx.ellipsize(s(R.string.st_place_keys), w - 80), x + 40, gfx.baseline(hint, y + 30, 40), hint);
        } else if (song != null && song.hasLines()) {
            c.drawText(gfx.ellipsize(s(R.string.st_time_pick), w - 80), x + 40, gfx.baseline(hint, y + 24, 40), hint);
            android.text.TextPaint big = gfx.font(type.home(look.font, Type.PRIMARY), 48, 0f, look.accentOn() ? look.accentColor(false) : 0xFFFFFFFF);
            String line = song.lineText(syncLine).isEmpty() ? "\u266a" : song.lineText(syncLine);
            c.drawText(gfx.ellipsize(line, w - 80), x + 40, gfx.baseline(big, y + 80, 70), big);
            android.text.TextPaint keys = gfx.font(type.home(look.font, Type.PRIMARY), 26, 0f, 0xA6F6F1E7);
            c.drawText(gfx.ellipsize(s(R.string.st_time_keys, shiftText((int) song.userShift)), w - 80), x + 40,
                    gfx.baseline(keys, y + 180, 36), keys);
        }
        postInvalidateDelayed(33);
    }

    /** Takes over the settings after switching between the views. */
    void lookReloaded() {
        updateNight();
        rebuildHome();
        loadScene(look.wallpaper, null);
        invalidate();
    }

    private void chooseSaver() {
        final int[] values = Look.SAVER_CHOICES;
        String[] names = new String[values.length];
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            names[i] = values[i] == 0 ? s(R.string.st_greeting_off) : s(R.string.st_minutes_long, values[i]);
            if (values[i] == (look.saverMinutes > 0 ? look.saverMinutes : look.saverLast())) checked = i;
        }
        host.choose(s(R.string.st_saver_short), names, checked, which -> {
            look.setSaverMinutes(values[which]);
            scheduleSaverCheck();
            refreshPage();
        });
    }

    private void chooseLanguage() {
        String[] names = new String[Look.LANGUAGES.size()];
        for (int i = 0; i < names.length; i++) names[i] = languageName(Look.LANGUAGES.get(i));
        host.choose(s(R.string.st_language), names, Look.LANGUAGES.indexOf(look.language), which -> {
            if (look.setLanguage(Look.LANGUAGES.get(which))) host.languageChanged();
        });
    }

    private static float easeOutBack(float t) {
        float c1 = 1.70158f, c3 = c1 + 1, p = t - 1;
        return 1 + c3 * p * p * p + c1 * p * p;
    }

    private void drawPanel(Canvas c, long now) {
        List<PanelPainter.Tile> tiles = panelTiles();
        PanelPainter.layout(tiles);
        long since = now - panelOpenedAt;
        int level = look.motion ? look.animLevel : 0;
        float duration = level == 0 ? 180f : level == 2 ? 420f : 300f;
        float t = look.motion ? Math.max(0f, Math.min(1f, since / duration)) : 1f;
        float ease = !look.motion ? 1f : level == 2 ? easeOutBack(t) : 1f - (1f - t) * (1f - t) * (1f - t);
        float popT = popIndex < 0 ? 1f : Math.min(1f, (now - popAt) / 260f);
        panelPainter.draw(c, look, tiles, Math.min(panelFocus, tiles.size() - 1), 1920f - PanelPainter.W * ease,
                Math.min(1f, t * 1.2f), since, level, clock, date, popIndex, popT);
        if (since < 1500 || popT < 1f) postInvalidateOnAnimation();
    }

    private void panelKey(int key) {
        List<PanelPainter.Tile> tiles = panelTiles();
        PanelPainter.layout(tiles);
        panelFocus = Math.max(0, Math.min(panelFocus, tiles.size() - 1));
        if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
            PanelPainter.Tile tile = tiles.get(panelFocus);
            popIndex = panelFocus;
            popAt = SystemClock.uptimeMillis();
            if (look.sound) sfx.pop(look.soundVolume / 100f);
            if (tile.action != null) tile.action.run();
            invalidate();
            return;
        }
        PanelPainter.Tile cur = tiles.get(panelFocus);
        float cx = cur.x + cur.w / 2, cy = cur.y + cur.h / 2;
        int best = -1;
        float bestScore = Float.MAX_VALUE;
        for (int i = 0; i < tiles.size(); i++) {
            if (i == panelFocus) continue;
            PanelPainter.Tile o = tiles.get(i);
            float dx = o.x + o.w / 2 - cx, dy = o.y + o.h / 2 - cy;
            boolean fits;
            float score;
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) { fits = dy > 20; score = Math.abs(dy) + Math.abs(dx) * 1.5f; }
            else if (key == KeyEvent.KEYCODE_DPAD_UP) { fits = dy < -20; score = Math.abs(dy) + Math.abs(dx) * 1.5f; }
            else if (key == KeyEvent.KEYCODE_DPAD_LEFT) { fits = dx < -20 && Math.abs(dy) < 60; score = Math.abs(dx) + Math.abs(dy) * 3; }
            else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) { fits = dx > 20 && Math.abs(dy) < 60; score = Math.abs(dx) + Math.abs(dy) * 3; }
            else { fits = false; score = 0; }
            if (fits && score < bestScore) { bestScore = score; best = i; }
        }
        if (best >= 0) {
            panelFocus = best;
            invalidate();
        }
    }

    // ------------------------------------------------------------------ photos, search, screensaver

    /** Photos allowed by the chosen source; falls back to the built-in ones when no own photo exists. */
    private List<String> wallPool() {
        List<String> pool = new ArrayList<>();
        List<String> mine = Walls.ownIds();
        boolean own = !Look.SRC_BUILTIN.equals(look.photoSource) && !mine.isEmpty();
        boolean builtin = !Look.SRC_OWN.equals(look.photoSource) || mine.isEmpty();
        if (builtin) for (Walls.Wall wall : Walls.ALL) pool.add(wall.id);
        if (own) pool.addAll(mine);
        return pool;
    }

    private String nextWallId(String current) {
        List<String> pool = wallPool();
        if (pool.isEmpty()) return current;
        if (pool.size() == 1) return pool.get(0);
        if (look.shuffle) {
            String pick = current;
            for (int tries = 0; tries < 10 && pick.equals(current); tries++) pick = pool.get(random.nextInt(pool.size()));
            return pick;
        }
        int i = pool.indexOf(current);
        return pool.get((i + 1) % pool.size());
    }

    /** Shows one of the own photos as the Home background right away. */
    public void showWallpaper(String id) {
        if (look.set("wallpaper", id)) loadScene(id, null);
    }

    /** One chosen photo becomes the background for good: the change stays on "fixed". */
    public void useOwnPhoto(String id) {
        look.set("rotation", Look.ROT_FIXED);
        restartRotation();
        showWallpaper(id);
        refreshPage();
    }

    /** Called after the photo list was read. */
    public void photosChanged() {
        if (isPage(top())) refreshPage();
        invalidate();
    }

    /** Installed apps (no HDMI inputs), for the media app list. */
    public List<HomeItem> apps() {
        List<HomeItem> out = new ArrayList<>();
        for (HomeItem item : catalog) if (item.app != null) out.add(item);
        return out;
    }

    /** Shows the search results for the given text. */
    public void showSearch(String query) {
        searchQuery = query == null ? "" : query;
        if (top() == S_SEARCH) refreshPage(); else push(S_SEARCH);
    }

    private void scheduleSaverCheck() {
        removeCallbacks(saverCheck);
        if (look.saverMinutes > 0 && !saverOn && homeVisible && isAttachedToWindow()) postDelayed(saverCheck, SAVER_CHECK_MS);
    }

    private void checkSaver() {
        if (look.saverMinutes <= 0 || !homeVisible || saverOn) return;
        boolean idle = SystemClock.uptimeMillis() - lastInput >= look.saverMinutes * 60000L;
        if (idle && top() == S_HOME) startSaver(); else scheduleSaverCheck();
    }

    private void startSaver() {
        saverOn = true;
        saverCur = null;
        saverNext = null;
        saverId = null;
        pauseRotation();
        saverAdvance();
        invalidate();
    }

    private void stopSaver() {
        saverOn = false;
        saverDemo = false;
        saverToken++;
        removeCallbacks(saverTick);
        saverCur = null;
        saverNext = null;
        lastInput = SystemClock.uptimeMillis();
        resumeRotation();
        scheduleSaverCheck();
        invalidate();
    }

    /** A short sample of the slideshow for the introduction: a few pictures, then back. */
    private void startSaverDemo() {
        saverDemo = true;
        saverDemoLeft = 4;
        startSaver();
    }

    private void saverAdvance() {
        removeCallbacks(saverTick);
        if (!saverOn) return;
        if (saverDemo && saverDemoLeft-- <= 0) {
            stopSaver();
            return;
        }
        final int token = ++saverToken;
        final String id = nextWallId(saverId == null ? look.wallpaper : saverId);
        saverId = id;
        final Walls.Wall wall = Walls.get(id);
        final Context context = getContext().getApplicationContext();
        host.work(() -> {
            Bitmap picture = Scene.photo(context, wall);
            post(() -> {
                if (!saverOn || token != saverToken) return;
                if (picture != null) {
                    saverCount++;
                    long shown = SystemClock.uptimeMillis();
                    if (saverCur == null) {
                        saverCur = picture;
                        saverCurStart = shown;
                    } else {
                        saverNext = picture;
                        saverFadeStart = shown;
                        saverNextStart = shown;
                    }
                }
                postDelayed(saverTick, saverDemo ? 2800 : SAVER_SLIDE_MS);
                invalidate();
            });
        });
    }

    private void drawSaver(Canvas c, long now) {
        c.drawColor(0xFF000000);
        if (saverCur != null) {
            saverPaint.setAlpha(255);
            drawCover(c, saverCur, now - saverCurStart);
        }
        if (saverNext != null) {
            float fade = Math.min(1f, (now - saverFadeStart) / (float) SAVER_FADE_MS);
            saverPaint.setAlpha((int) (255 * fade));
            drawCover(c, saverNext, now - saverNextStart);
            saverPaint.setAlpha(255);
            if (fade >= 1f) {
                saverCur = saverNext;
                saverCurStart = saverNextStart;
                saverNext = null;
            }
        }
        // The clock moves to another corner with every picture.
        int corner = saverCount % 4;
        boolean right = corner == 1 || corner == 3, bottom = corner < 2;
        saverText.setTypeface(type.home(look.font, Type.CLOCK));
        saverText.setTextSize(88);
        saverText.setColor(0xF2FFFFFF);
        saverText.setShadowLayer(14, 0, 3, 0x99000000);
        saverText.setTextAlign(right ? android.graphics.Paint.Align.RIGHT : android.graphics.Paint.Align.LEFT);
        c.drawText(clock, right ? 1800 : 120, bottom ? 975 : 160, saverText);
        postInvalidateOnAnimation();
    }

    /** Fills the screen with the picture and zooms in very slowly (Ken Burns). */
    private void drawCover(Canvas c, Bitmap b, long age) {
        int bw = b.getWidth(), bh = b.getHeight();
        if (bw <= 0 || bh <= 0) return;
        float scale = Math.max(1920f / bw, 1080f / bh);
        int sw = Math.min(bw, Math.round(1920f / scale)), sh = Math.min(bh, Math.round(1080f / scale));
        int sx = (bw - sw) / 2, sy = (bh - sh) / 2;
        saverSrc.set(sx, sy, sx + sw, sy + sh);
        float zoom = 1f + .07f * Math.min(1f, Math.max(0, age) / (float) (SAVER_SLIDE_MS + SAVER_FADE_MS));
        int save = c.save();
        c.scale(zoom, zoom, saverCount % 2 == 0 ? 800 : 1120, 540);
        c.drawBitmap(b, saverSrc, saverDst, saverPaint);
        c.restoreToCount(save);
    }

    // ------------------------------------------------------------------ rotation

    private long rotationMinutes() {
        switch (look.rotation) {
            case Look.ROT_5: return 5;
            case Look.ROT_15: return 15;
            case Look.ROT_60: return 60;
            default: return 0;
        }
    }

    private void resumeRotation() {
        removeCallbacks(rotationTick);
        long minutes = rotationMinutes();
        if (minutes == 0 || !look.photo() || top() != S_HOME || !isAttachedToWindow()) { visibleSince = -1; return; }
        visibleSince = SystemClock.uptimeMillis();
        long remaining = Math.max(1000, minutes * 60000 - rotationAccumulated);
        postDelayed(rotationTick, remaining);
    }

    private void pauseRotation() {
        removeCallbacks(rotationTick);
        if (visibleSince >= 0) rotationAccumulated += SystemClock.uptimeMillis() - visibleSince;
        visibleSince = -1;
    }

    private void rotateNow() {
        rotationAccumulated = 0;
        visibleSince = -1;
        String next = nextWallId(look.wallpaper);
        if (look.set("wallpaper", next)) loadScene(next, null);
        resumeRotation();
    }

    private void restartRotation() {
        pauseRotation();
        rotationAccumulated = 0;
        if (top() == S_HOME) resumeRotation();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestFocus();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(rotationTick);
        removeCallbacks(saverCheck);
        removeCallbacks(saverTick);
        super.onDetachedFromWindow();
    }

    // ------------------------------------------------------------------ drawing

    @Override protected void onDraw(Canvas canvas) {
        long now = SystemClock.uptimeMillis();
        int save = canvas.save();
        canvas.scale(getWidth() / 1920f, getHeight() / 1080f);
        int screen = top();
        if (saverOn) {
            drawSaver(canvas, now);
        } else if (screen == S_TOUR) {
            drawTour(canvas, now);
        } else if (screen == S_HOME || screen == S_PANEL) {
            ensureBackdrop();
            homePainter.draw(canvas, homeFrame(screen == S_HOME ? homeZone : HomePainter.Z_NONE, scene, backdrop, now));
            if (screen == S_PANEL) drawPanel(canvas, now);
        } else {
            float enter = look.motion ? Math.min(1f, (now - pageAt) / Math.max(1f, dur(240))) : 1f;
            if (enter < 1f) {
                float ease = 1f - (1f - enter) * (1f - enter) * (1f - enter);
                int layer = canvas.saveLayerAlpha(0, 0, 1920, 1080, Math.round(255 * ease));
                canvas.translate((1f - ease) * 56f, 0);
                drawSheet(canvas, screen, now);
                canvas.restoreToCount(layer);
                postInvalidateOnAnimation();
            } else {
                drawSheet(canvas, screen, now);
            }
        }
        if (capture != CAP_NONE) drawCapture(canvas, now);
        if (adjust != ADJ_NONE) drawAdjust(canvas, now);
        canvas.restoreToCount(save);
        drawPopup(canvas, now);
        // The line being sung changes with the music: redraw four times a second while it shows.
        if (song != null && song.hasLines() && look.lyricsOn && !saverOn && (screen == S_HOME || screen == S_PANEL)) {
            postInvalidateDelayed(song.playing() ? 33 : 250);
        }
        if (dockOff.running(now) || plate.running(now) || plateRow.running(now) || listOff.running(now) || lens.running(now)
                || allFirst.running(now) || wallFirst.running(now) || edRightFirst.running(now) || fadeFrom != null) {
            postInvalidateOnAnimation();
        }
    }

    private HomePainter.Frame homeFrame(int zone, Scene sc, Bitmap bd, long now) {
        HomePainter.Frame f = new HomePainter.Frame();
        f.look = look;
        f.scene = sc;
        f.backdrop = bd;
        f.date = date;
        f.night = night;
        if (fadeFrom != null) {
            long elapsed = now - fadeStart;
            if (elapsed < FADE_MS) {
                f.fadeFrom = fadeFrom;
                f.fade = elapsed / (float) FADE_MS;
            } else {
                fadeFrom = null;
            }
        }
        f.items = homeItems;
        f.anchor = homeIndex;
        f.rows2 = twoRows();
        f.plateRow = plateRow.value(now);
        f.zone = homeItems.isEmpty() && zone == HomePainter.Z_APPS ? HomePainter.Z_UTIL : zone;
        int[] kinds = utilKinds();
        f.utilKinds = kinds;
        f.util = Math.min(util, kinds.length - 1);
        f.off = look.dock() ? dockOff.value(now) : listOff.value(now);
        f.plate = plate.value(now);
        f.lens = lens.value(now);
        f.clock = clock;
        f.greeting = greeting;
        f.utilLabels = new String[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            f.utilLabels[i] = kinds[i] == HomePainter.UTIL_APPS ? s(R.string.st_all_apps)
                    : kinds[i] == HomePainter.UTIL_SEARCH ? s(R.string.st_search)
                    : kinds[i] == HomePainter.UTIL_NET ? netTitle()
                    : kinds[i] == HomePainter.UTIL_INPUTS ? s(R.string.st_inputs) : s(R.string.st_panel);
        }
        f.emptyText = s(R.string.st_home_empty);
        f.netGlyph = netGlyph();
        if (look.lyricsOn && song != null && !storeBuild()) {
            if (look.lyricsTitle) f.lyricTitle = "\u266a " + song.title + (song.artist.isEmpty() ? "" : " \u2013 " + song.artist);
            Lyrics.Moment m = song.moment();
            if (m != null) {
                f.lyricCur = m.cur;
                f.lyricPrev = m.prev;
                f.lyricNext = m.next;
                f.lyricSung = m.sung;
                f.lyricAge = m.age;
                f.lyricNow = m.at;
                f.lyricNotes = m.notes;
                if (song.state == Lyrics.UNTIMED && f.lyricTitle != null) f.lyricTitle += " \u00b7 " + s(R.string.st_lyr_untimed_short);
            } else {
                int why = song.state == Lyrics.NO_INTERNET ? R.string.st_lyr_h_nonet
                        : song.state == Lyrics.SEARCHING ? R.string.st_lyr_h_search
                        : song.state == Lyrics.OFFLINE ? R.string.st_lyr_h_offline : R.string.st_lyr_h_missing;
                f.lyricTitle = (f.lyricTitle == null ? "\u266a" : f.lyricTitle) + " \u00b7 " + s(why);
            }
        }
        return f;
    }

    private void drawSheet(Canvas c, int screen, long now) {
        SheetPainter.Ink k = SheetPainter.Ink.of(look);
        sheet.background(c, look, scene);
        switch (screen) {
            case S_WALLPAPER:
                drawWallpaperPage(c, k, now);
                break;
            case S_ALL:
                sheet.titleWithCount(c, k, s(R.string.st_all_apps), String.valueOf(catalog.size()));
                sheet.headButton(c, look, k, scene, s(R.string.st_edit_home), "home", allHead, false);
                sheet.allApps(c, look, k, catalog, homeKeySet(), allFocus, allHead, allFirst.value(now), s(R.string.st_on_home));
                sheet.hint(c, k, "OK", s(R.string.st_all_hint));
                break;
            case S_EDITOR:
                drawEditor(c, k, now);
                break;
            default:
                if (page != null) {
                    int[] pf = pageFocus.get(screen);
                    sheet.page(c, k, page, pf[0], pf[1], thumbs);
                    if (page.preview) {
                        ensureBackdrop();
                        sheet.preview(c, k, homeFrame(HomePainter.Z_PREVIEW, scene, backdrop, now));
                    }
                }
                break;
        }
    }

    private void drawWallpaperPage(Canvas c, SheetPainter.Ink k, long now) {
        int n = Walls.ALL.length;
        String[] names = new String[n], ids = new String[n];
        for (int i = 0; i < n; i++) { names[i] = s(Walls.ALL[i].name); ids[i] = Walls.ALL[i].id; }
        int applied = Walls.isOwn(look.wallpaper) ? -1 : Walls.indexOf(look.wallpaper);
        Walls.Wall shown = Walls.ALL[wallFocus];
        String state;
        boolean candidateReady = candidate != null && candidate.wall.id.equals(shown.id);
        if (wallFocus == applied) state = s(R.string.st_wall_current);
        else if (!candidateReady) state = s(R.string.st_wall_loading, names[wallFocus]);
        else state = s(R.string.st_wall_preview);
        sheet.wallpapers(c, k, s(R.string.st_background), s(R.string.st_wallpaper), names, ids, applied, wallFocus,
                wallFirst.value(now), wallBack, thumbs, names[wallFocus], s(R.string.st_count_of, wallFocus + 1, n), state,
                s(R.string.st_hint_photo));
        Scene sc = candidate != null ? candidate : scene;
        Bitmap bd = candidate != null ? candidateBackdrop : backdrop;
        Look shownLook = look;
        HomePainter.Frame frame = homeFrame(HomePainter.Z_PREVIEW, sc, bd, now);
        frame.look = shownLook;
        sheet.preview(c, k, frame);
    }

    private void drawEditor(Canvas c, SheetPainter.Ink k, long now) {
        sheet.title(c, k, s(R.string.st_group_apps), 72, 64);
        sheet.sub(c, edMessageWarn ? k.warn : k.mute, edMessage != null ? edMessage : s(R.string.st_editor_hint));
        sheet.headButton(c, look, k, scene, s(R.string.st_done), null, edZone == ED_HEAD, false);
        List<HomeItem> right = editorRight();
        sheet.editor(c, look, k, homeItems, right, edZone, edLeft, edRight, edLifted, edRightFirst.value(now),
                s(R.string.st_on_home), s(R.string.st_not_on_home), s(R.string.st_remove), s(R.string.st_add),
                s(R.string.st_count_of, homeItems.size(), Look.HOME_MAX));
    }

    // ------------------------------------------------------------------ settings model

    private String inputName(String id, String systemLabel) {
        HomeItem item = byKey.get(Look.INPUT_PREFIX + id);
        return item != null && item.label != null && !item.label.isEmpty() ? item.label : systemLabel;
    }

    /** Short name of a remote key for the settings and the hint card. */
    String keyName(int code) {
        switch (code) {
            case 0: return s(R.string.st_key_none);
            case KeyEvent.KEYCODE_PROG_RED: return s(R.string.st_key_red);
            case KeyEvent.KEYCODE_PROG_GREEN: return s(R.string.st_key_green);
            case KeyEvent.KEYCODE_PROG_YELLOW: return s(R.string.st_key_yellow);
            case KeyEvent.KEYCODE_PROG_BLUE: return s(R.string.st_key_blue);
            case KeyEvent.KEYCODE_MENU: return s(R.string.st_key_menu);
            case KeyEvent.KEYCODE_INFO: return "Info";
            case KeyEvent.KEYCODE_GUIDE: return "Guide";
            case KeyEvent.KEYCODE_CHANNEL_UP: return s(R.string.st_key_ch_up);
            case KeyEvent.KEYCODE_CHANNEL_DOWN: return s(R.string.st_key_ch_down);
            default:
                if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) return String.valueOf(code - KeyEvent.KEYCODE_0);
                String raw = KeyEvent.keyCodeToString(code);
                return raw.startsWith("KEYCODE_") ? raw.substring(8) : raw;
        }
    }

    private String showName(String v) {
        return Look.SHOW_TEXT.equals(v) ? s(R.string.st_show_text) : Look.SHOW_ICONS.equals(v) ? s(R.string.st_show_icons) : s(R.string.st_show_both);
    }

    private String materialName(String v) {
        return Look.MAT_FROST.equals(v) ? s(R.string.st_mat_frost) : Look.MAT_CLEAR.equals(v) ? s(R.string.st_mat_clear) : s(R.string.st_mat_soft);
    }

    private String fontName(String v) {
        if (Look.FONT_GEIST.equals(v)) return "Geist";
        if (Look.FONT_NEWSREADER.equals(v)) return "Newsreader";
        if (Look.FONT_ROBOTO.equals(v)) return "Roboto";
        if (Look.FONT_CONDENSED.equals(v)) return "Roboto Condensed";
        if (Look.FONT_SERIF.equals(v)) return "Noto Serif";
        return "Manrope";
    }

    /** A section with the two choices On and Off. */
    private Page.Section toggleSection(Page p, String label, boolean value, java.util.function.Predicate<Boolean> setter) {
        Page.Section sec = p.section(label, true);
        Page.Opt on = sec.add(new Page.Opt(s(R.string.st_on), () -> {
            if (setter.test(true)) refreshPage(); else host.toast(s(R.string.st_save_failed));
        }));
        on.checked = value;
        Page.Opt off = sec.add(new Page.Opt(s(R.string.st_greeting_off), () -> {
            if (setter.test(false)) refreshPage(); else host.toast(s(R.string.st_save_failed));
        }));
        off.checked = !value;
        return sec;
    }

    private Page.Opt link(Page.Section sec, String label, int target) {
        Page.Opt o = sec.add(new Page.Opt(label, () -> push(target)));
        o.forward = true;
        return o;
    }

    /** A page the full width: settings lists without a preview. */
    private Page wide(int screen, String back, String title) {
        Page p = new Page(screen, back, title, false);
        p.width = 1400;
        p.top = 212;
        p.rowHeight = 66;
        p.descHeight = 96;
        p.sectionGap = 24;
        return p;
    }

    private void updateNight() {
        night = look.night && Sun.isNight(System.currentTimeMillis(), 48.49, 9.21);
        invalidate();
    }

    private String soundThemeName(int theme) {
        int[] names = {R.string.st_snd_pop, R.string.st_snd_glass, R.string.st_snd_marimba, R.string.st_snd_retro, R.string.st_snd_soft,
                R.string.st_snd_kalimba, R.string.st_snd_musicbox, R.string.st_snd_bowl, R.string.st_snd_bird, R.string.st_snd_piano,
                R.string.st_snd_drop, R.string.st_snd_cloud};
        return s(names[Math.max(0, Math.min(names.length - 1, theme))]);
    }

    private static int accentName(String value) {
        int[] names = {R.string.st_accent_white, R.string.st_accent_gold, R.string.st_accent_coral,
                R.string.st_accent_mint, R.string.st_accent_sky, R.string.st_accent_lavender};
        return names[Math.max(0, Look.ACCENTS.indexOf(value))];
    }

    private String languageName(String code) {
        if ("de".equals(code)) return "Deutsch";
        if ("en".equals(code)) return "English";
        if ("ru".equals(code)) return "\u0420\u0443\u0441\u0441\u043a\u0438\u0439";
        return s(R.string.st_lang_system);
    }

    private String clockName(int mode) {
        return mode == 1 ? s(R.string.st_clock_24) : mode == 2 ? s(R.string.st_clock_12) : s(R.string.st_clock_system);
    }

    private String rotationName(String v) {
        switch (v) {
            case Look.ROT_OPEN: return s(R.string.st_rot_open);
            case Look.ROT_5: return s(R.string.st_rot_5);
            case Look.ROT_15: return s(R.string.st_rot_15);
            case Look.ROT_60: return s(R.string.st_rot_60);
            default: return s(R.string.st_rot_fixed);
        }
    }

    private Page buildPage(int screen) {
        Page p;
        switch (screen) {
            case S_BACKGROUND: {
                p = new Page(screen, s(R.string.st_settings), s(R.string.st_background), true);
                Page.Section wall = p.section(s(R.string.st_wallpaper), false);
                Page.Opt w = wall.add(new Page.Opt(s(Walls.get(look.wallpaper).name), () -> push(S_WALLPAPER)));
                w.swatch = Page.SW_THUMB;
                w.thumb = look.wallpaper;
                w.forward = true;
                w.enabled = look.photo();
                if (!host.fromClassic()) {
                Page.Section rot = p.section(s(R.string.st_rotation), false);
                Page.Opt r = rot.add(new Page.Opt(rotationName(look.rotation), () -> push(S_ROTATION)));
                r.forward = true;
                r.alignWithSwatch = true;
                r.enabled = look.photo();
                Page.Opt show = rot.add(new Page.Opt(s(R.string.st_slideshow), () -> push(S_SLIDESHOW)));
                show.forward = true;
                show.alignWithSwatch = true;
                }
                Page.Opt own = p.section(null, false).add(new Page.Opt(s(R.string.st_own_bg), host::pickWallpaperPhoto));
                own.description = s(R.string.st_own_bg_desc);
                own.forward = true;
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_ROTATION: {
                p = new Page(screen, s(R.string.st_background), s(R.string.st_rotation), true);
                p.top = 260;
                p.rowHeight = 88;
                Page.Section sec = p.section(null, false);
                for (String v : Look.ROTATIONS) {
                    Page.Opt o = sec.add(new Page.Opt(rotationName(v), () -> {
                        if (apply("rotation", v)) restartRotation();
                    }));
                    o.checked = v.equals(look.rotation);
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_LAYOUT: {
                p = new Page(screen, s(R.string.st_settings), s(R.string.st_layout), true);
                p.sectionGap = 64;
                Page.Section l = p.section(s(R.string.st_layout), true);
                for (String v : Look.LAYOUTS) {
                    Page.Opt o = l.add(new Page.Opt(Look.LAYOUT_DOCK.equals(v) ? s(R.string.st_layout_dock) : s(R.string.st_layout_list), () -> apply("layout", v)));
                    o.checked = v.equals(look.layout);
                }
                Page.Section a = p.section(s(R.string.st_app_display), true);
                for (String v : Look.SHOWS) {
                    Page.Opt o = a.add(new Page.Opt(showName(v), () -> apply("apps", v)));
                    o.checked = v.equals(look.apps);
                }
                Page.Section u = p.section(s(R.string.st_controls), true);
                for (String v : Look.SHOWS) {
                    Page.Opt o = u.add(new Page.Opt(showName(v), () -> apply("controls", v)));
                    o.checked = v.equals(look.controls);
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_TYPE: {
                p = new Page(screen, s(R.string.st_settings), s(R.string.st_typography), true);
                p.top = 212;
                p.descHeight = 92;
                Page.Section sec = p.section(null, false);
                int[] desc = {R.string.st_font_manrope, R.string.st_font_geist, R.string.st_font_newsreader,
                        R.string.st_font_roboto, R.string.st_font_condensed, R.string.st_font_serif};
                for (int i = 0; i < Look.FONTS.size(); i++) {
                    String v = Look.FONTS.get(i);
                    Page.Opt o = sec.add(new Page.Opt(fontName(v), () -> apply("font", v)));
                    o.checked = v.equals(look.font);
                    o.description = s(desc[i]);
                    o.face = type.home(v, Type.UI);
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_FOCUS: {
                p = new Page(screen, s(R.string.st_settings), s(R.string.st_focus), true);
                p.sectionGap = 32;
                Page.Section f = p.section(s(R.string.st_focus), true);
                for (String v : Look.FOCUSES) {
                    Page.Opt o = f.add(new Page.Opt(Look.FOCUS_GLASS.equals(v) ? s(R.string.st_focus_glass) : s(R.string.st_focus_type), () -> apply("focus", v)));
                    o.checked = v.equals(look.focus);
                }
                Page.Section m = p.section(s(R.string.st_material), true);
                boolean on = look.materialApplies();
                for (String v : Look.MATERIALS) {
                    Page.Opt o = m.add(new Page.Opt(materialName(v), () -> apply("material", v)));
                    o.checked = v.equals(look.material);
                    o.enabled = on;
                }
                if (!on) m.reason = s(R.string.st_material_off);
                Page.Section mo = p.section(s(R.string.st_motion), true);
                Page.Opt smooth = mo.add(new Page.Opt(s(R.string.st_motion_on), () -> { if (look.setMotion(true)) refreshPage(); }));
                smooth.checked = look.motion;
                Page.Opt instant = mo.add(new Page.Opt(s(R.string.st_motion_off), () -> { if (look.setMotion(false)) refreshPage(); }));
                instant.checked = !look.motion;
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_SETTINGS: {
                p = wide(screen, s(R.string.menu_title), s(host.fromClassic() ? R.string.st_settings_classic : R.string.st_settings));
                p.rowHeight = 68;
                Page.Section sec = p.section(null, false);
                int[] titles = {R.string.st_cat_general, R.string.st_cat_display, R.string.st_cat_background,
                        R.string.st_cat_home, R.string.st_cat_lyrics, R.string.st_cat_devices, R.string.st_cat_network,
                        R.string.st_cat_fx, R.string.st_update_title, R.string.st_cat_about};
                int[] targets = {S_GENERAL, S_DISPLAY, S_BACKGROUND, S_HOMEHUB, S_LYRICS, S_INPUTS, S_NET, S_FX, S_UPDATE, S_ABOUT};
                if (host.fromClassic()) p.rowHeight = 62;
                for (int i = 0; i < titles.length; i++) {
                    if (storeBuild() && targets[i] == S_LYRICS) continue;
                    // The classic view has no dock, panel or animations to set up.
                    if (host.fromClassic() && (targets[i] == S_HOMEHUB || targets[i] == S_FX)) continue;
                    String title = storeBuild() && targets[i] == S_UPDATE ? s(R.string.st_backup_title) : s(titles[i]);
                    link(sec, title, host.fromClassic() && targets[i] == S_DISPLAY ? S_STYLE : targets[i]);
                }
                if (host.fromClassic()) sec.add(new Page.Opt(s(R.string.st_classic_options), host::openClassicOptions)).forward = true;
                p.hint = s(R.string.st_hint_open);
                break;
            }
            case S_GENERAL: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_general));
                Page.Section sec = p.section(null, false);
                link(sec, s(R.string.st_language), S_LANG).description = languageName(look.language);
                link(sec, s(R.string.st_clock), S_CLOCK);
                link(sec, s(R.string.st_greeting), S_GREETING).description = !look.greetingOn() ? s(R.string.st_greeting_off)
                        : look.userName().isEmpty() ? s(R.string.st_name_none) : look.userName();
                if (host.fromClassic()) sec.add(new Page.Opt(s(R.string.st_juke_view), host::openNewView));
                else sec.add(new Page.Opt(s(R.string.st_classic), host::openClassic));
                sec.add(new Page.Opt(s(R.string.st_tv_settings), host::openTvSettings));
                if (!host.fromClassic()) {
                Page.Opt key = sec.add(new Page.Opt(s(R.string.st_panel_key), () -> startCapture(CAP_PANEL)));
                key.description = look.panelKey == 0 ? s(R.string.st_key_menu_only) : s(R.string.st_key_current, keyName(look.panelKey));
                key.forward = true;
                if (look.panelKey != 0) {
                    sec.add(new Page.Opt(s(R.string.st_key_reset), () -> {
                        if (look.setPanelKey(0)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                    }));
                }
                }
                Page.Opt again = sec.add(new Page.Opt(s(R.string.st_tour_again), () -> {
                    if (host.fromClassic()) {
                        startClassicTour();
                        return;
                    }
                    look.setTourDone(0);
                    startTour(0);
                }));
                again.forward = true;
                p.hint = s(R.string.st_hint_select);
                break;
            }
            case S_DISPLAY: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_display));
                Page.Section sec = p.section(null, false);
                boolean clear = look.glassUi && look.iconGlass;
                link(sec, s(R.string.st_style), S_STYLE).description = (clear ? s(R.string.st_clear) : s(R.string.tour_color))
                        + " \u00b7 " + s(accentName(look.accent));
                link(sec, s(R.string.st_layout), S_LAYOUT).description = (look.dock() ? s(R.string.st_layout_dock) : s(R.string.st_layout_list))
                        + " \u00b7 " + showName(look.apps);
                link(sec, s(R.string.st_typography), S_TYPE).description = fontName(look.font);
                link(sec, s(R.string.st_focus), S_FOCUS).description = look.glass() ? s(R.string.st_focus_glass) : s(R.string.st_focus_type);
                p.hint = s(R.string.st_hint_open);
                break;
            }
            case S_HOMEHUB: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_home));
                Page.Section sec = p.section(null, false);
                int n = homeItems.size();
                link(sec, s(R.string.st_sort_home), S_EDITOR).description = getResources().getQuantityString(R.plurals.st_apps_count, n, n);
                link(sec, s(R.string.st_names_icons), S_APPS);
                toggleSection(p, s(R.string.st_recent_first), look.recentFirst, v -> {
                    boolean saved = look.setRecentFirst(v);
                    rebuildHome();
                    return saved;
                });
                p.hint = s(R.string.st_hint_select);
                break;
            }
            case S_FX: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_fx));
                Page.Section an = p.section(s(R.string.st_anim_level), true);
                int[] levelNames = {R.string.st_anim_calm, R.string.st_anim_normal, R.string.st_anim_ultra};
                for (int i = 0; i < 3; i++) {
                    final int level = i;
                    Page.Opt o = an.add(new Page.Opt(s(levelNames[i]), () -> {
                        if (look.setAnimLevel(level)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = look.animLevel == i;
                }
                toggleSection(p, s(R.string.st_sound), look.sound, v -> look.setSound(v));
                link(p.section(null, false), s(R.string.st_sound_theme) + ": " + soundThemeName(look.soundTheme), S_SOUNDS);
                Page.Section vol = p.section(s(R.string.st_volume), true);
                int[] volumes = {25, 50, 75, 100};
                for (int percent : volumes) {
                    final int value = percent;
                    Page.Opt o = vol.add(new Page.Opt(percent + " %", () -> {
                        if (look.setSoundVolume(value)) {
                            if (look.sound) sfx.pop(value / 100f);
                            refreshPage();
                        } else {
                            host.toast(s(R.string.st_save_failed));
                        }
                    }));
                    o.checked = look.soundVolume == percent;
                }
                toggleSection(p, s(R.string.st_navsound), look.navSound, v -> look.setNavSound(v));
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_SOUNDS: {
                p = wide(screen, s(R.string.st_cat_fx), s(R.string.st_sound_theme));
                p.rowHeight = 76;
                p.sectionGap = 16;
                for (int row = 0; row < 3; row++) {
                    Page.Section sec = p.section(null, true);
                    for (int i = row * 4; i < row * 4 + 4; i++) {
                        final int theme = i;
                        Page.Opt o = sec.add(new Page.Opt(soundThemeName(i), () -> {
                            if (look.setSoundTheme(theme)) {
                                sfx.setTheme(theme);
                                sfx.pop(Math.max(.3f, look.soundVolume / 100f));
                                refreshPage();
                            } else {
                                host.toast(s(R.string.st_save_failed));
                            }
                        }));
                        o.checked = look.soundTheme == i;
                    }
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_NET: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_network));
                toggleSection(p, s(R.string.st_net_icon), look.netIcon, v -> look.setNetIcon(v));
                Page.Section sec = p.section(null, false);
                Page.Opt status = sec.add(new Page.Opt(netTitle(), null));
                status.description = netOnline ? s(R.string.st_net_online) : s(R.string.st_net_offline);
                status.enabled = false;
                sec.add(new Page.Opt(s(R.string.st_net_settings), host::openNetworkSettings));
                if (!host.fromClassic()) {
                toggleSection(p, s(R.string.st_weather_auto), look.weatherAuto, v -> {
                    boolean saved = look.setWeatherAuto(v);
                    if (saved) host.weatherAutoChanged();
                    return saved;
                });
                Page.Section wsec = p.section(null, false);
                Page.Opt city = wsec.add(new Page.Opt(s(R.string.st_weather_city), host::searchCity));
                city.description = look.weatherCity.isEmpty() ? s(R.string.st_weather_auto_city) : look.weatherCity;
                city.forward = true;
                Page.Opt refresh = wsec.add(new Page.Opt(s(R.string.st_weather_refresh), host::refreshWeatherNow));
                String weatherNow = host.weatherText();
                refresh.description = weatherNow.isEmpty() ? s(R.string.st_weather_none) : weatherNow;
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_ABOUT: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_about));
                Page.Section sec = p.section(null, false);
                Page.Opt name = sec.add(new Page.Opt(s(R.string.menu_title), null));
                name.description = host.versionText();
                name.enabled = false;
                link(sec, s(R.string.st_licenses), S_LICENSES);
                link(sec, s(R.string.st_diag), S_DIAG);
                sec.add(new Page.Opt(s(R.string.st_test_popup), host::testPopup));
                Page.Opt usb = sec.add(new Page.Opt(s(R.string.st_storage_access), host::openStorageAccess));
                usb.description = s(host.storageAccess() ? R.string.st_lyrics_access_on : R.string.st_lyrics_access_off);
                link(sec, s(R.string.st_mit), S_MIT);
                p.footnote = s(R.string.st_credits);
                p.hint = s(R.string.st_hint_select);
                break;
            }
            case S_LICENSES: {
                p = wide(screen, s(R.string.st_cat_about), s(R.string.st_licenses));
                int[][] cards = {{R.string.st_lic1_t, R.string.st_lic1_b}, {R.string.st_lic2_t, R.string.st_lic2_b},
                        {R.string.st_lic3_t, R.string.st_lic3_b}, {R.string.st_lic4_t, R.string.st_lic4_b},
                        {R.string.st_lic5_t, R.string.st_lic5_b}, {R.string.st_lic6_t, R.string.st_lic6_b},
                        {R.string.st_lic7_t, R.string.st_lic7_b}, {R.string.st_lic8_t, R.string.st_lic8_b}};
                p.cards = new ArrayList<>();
                for (int[] card : cards) p.cards.add(new String[]{s(card[0]), s(card[1])});
                p.hint = s(R.string.st_hint_back);
                break;
            }
            case S_MIT: {
                p = wide(screen, s(R.string.st_cat_about), s(R.string.st_mit));
                p.lines = java.util.Arrays.asList(MIT_TEXT);
                p.hint = s(R.string.st_hint_back);
                break;
            }
            case S_DIAG: {
                p = wide(screen, s(R.string.st_cat_about), s(R.string.st_diag));
                p.lines = new ArrayList<>(host.diagLines());
                if (p.lines.isEmpty()) p.lines.add(s(R.string.st_diag_empty));
                p.footnote = null;
                p.hint = s(R.string.st_diag_hint);
                break;
            }
            case S_LYRICS: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_lyrics));
                p.sectionGap = 16;
                toggleSection(p, s(R.string.st_lyrics_show), look.lyricsOn, v -> {
                    boolean saved = look.setLyricsOn(v);
                    host.musicChanged();
                    return saved;
                });
                toggleSection(p, s(R.string.st_lyrics_net), look.lyricsNet, v -> {
                    boolean saved = look.setLyricsNet(v);
                    host.musicChanged();
                    return saved;
                }).reason = s(R.string.st_lyrics_net_hint);
                Page.Section sec = p.section(null, false);
                Page.Opt access = sec.add(new Page.Opt(s(R.string.st_lyrics_access), host::openNotificationAccess));
                access.description = host.notificationAccess() ? host.songInfo() : s(R.string.st_lyrics_access_off);
                access.forward = true;
                link(sec, s(R.string.st_lyrics_look), S_LYRLOOK);
                Page.Section tune = p.section(null, true);
                Page.Opt time = tune.add(new Page.Opt(s(R.string.st_time_adjust), () -> startAdjust(ADJ_TIME)));
                time.enabled = song != null && song.hasLines();
                tune.add(new Page.Opt(s(R.string.st_place_adjust), () -> startAdjust(ADJ_PLACE)));
                p.rowHeight = 62;
                p.descHeight = 90;
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_LYRLOOK: {
                p = wide(screen, s(R.string.st_cat_lyrics), s(R.string.st_lyrics_look));
                p.sectionGap = 16;
                Page.Section size = p.section(s(R.string.st_lyr_size), true);
                int[] sizeNames = {R.string.st_lyr_small, R.string.st_lyr_medium, R.string.st_lyr_large, R.string.st_lyr_xl};
                for (int i = 0; i < 4; i++) {
                    final int v = i;
                    Page.Opt o = size.add(new Page.Opt(s(sizeNames[i]), () -> {
                        if (look.setLyricsSize(v)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = look.lyricsSize == i;
                }
                Page.Section lines = p.section(s(R.string.st_lyr_lines), true);
                int[] lineValues = {1, 3};
                int[] lineNames = {R.string.st_lyr_one, R.string.st_lyr_three};
                for (int i = 0; i < 2; i++) {
                    final int v = lineValues[i];
                    Page.Opt o = lines.add(new Page.Opt(s(lineNames[i]), () -> {
                        if (look.setLyricsLines(v)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = look.lyricsLines == v;
                }
                for (int group = 0; group < 2; group++) {
                    Page.Section ac = p.section(group == 0 ? s(R.string.st_lyr_color) : null, true);
                    for (int i = group * 3; i < group * 3 + 3; i++) {
                        final String v = Look.ACCENTS.get(i);
                        Page.Opt o = ac.add(new Page.Opt(s(accentName(v)), () -> {
                            if (look.setLyricsColor(v)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                        }));
                        o.checked = v.equals(look.lyricsColor);
                    }
                }
                toggleSection(p, s(R.string.st_lyr_title), look.lyricsTitle, v -> look.setLyricsTitle(v));
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_UPDATE: {
                p = new Page(screen, s(R.string.st_settings), s(storeBuild() ? R.string.st_backup_title : R.string.st_update_title), false);
                p.width = 1400;
                p.top = 212;
                p.rowHeight = 76;
                p.descHeight = 100;
                p.sectionGap = 24;
                if (!storeBuild()) toggleSection(p, s(R.string.st_update_auto), look.autoUpdate, v -> look.setAutoUpdate(v));
                Page.Section sec = p.section(null, false);
                if (!storeBuild()) {
                    Page.Opt check = sec.add(new Page.Opt(s(R.string.st_update_check), () -> host.checkUpdate(true)));
                    check.description = host.updateStatus();
                    Page.Opt install = sec.add(new Page.Opt(s(R.string.st_update_install), host::installUpdate));
                    install.enabled = host.updateReady();
                }
                sec.add(new Page.Opt(s(R.string.st_backup_export), host::exportSettings));
                sec.add(new Page.Opt(s(R.string.st_backup_import), host::importSettings));
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_STYLE: {
                p = wide(screen, s(R.string.st_cat_display), s(R.string.st_style));
                p.rowHeight = 68;
                p.sectionGap = 16;
                final boolean clear = look.glassUi && look.iconGlass;
                toggleSection(p, s(R.string.st_clear), clear, v -> {
                    boolean glass = look.setGlassUi(v), icons = look.setIconGlass(v);
                    return glass && icons;
                }).reason = s(R.string.st_clear_desc);
                toggleSection(p, s(R.string.st_night), look.night, v -> {
                    boolean saved = look.setNight(v);
                    updateNight();
                    return saved;
                });
                for (int group = 0; group < 2; group++) {
                    Page.Section ac = p.section(group == 0 ? s(R.string.st_accent) : null, true);
                    for (int i = group * 3; i < group * 3 + 3; i++) {
                        final String v = Look.ACCENTS.get(i);
                        Page.Opt o = ac.add(new Page.Opt(s(accentName(v)), () -> {
                            if (look.setAccent(v)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                        }));
                        o.checked = v.equals(look.accent);
                    }
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_LANG: {
                p = new Page(screen, s(R.string.st_settings), s(R.string.st_language), false);
                p.width = 1400;
                p.top = 260;
                p.rowHeight = 88;
                Page.Section sec = p.section(null, false);
                for (String code : Look.LANGUAGES) {
                    final String v = code;
                    Page.Opt o = sec.add(new Page.Opt(languageName(v), () -> {
                        if (v.equals(look.language)) return;
                        if (look.setLanguage(v)) host.languageChanged(); else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = v.equals(look.language);
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_INPUTS: {
                p = wide(screen, s(R.string.st_settings), s(R.string.st_cat_devices));
                Map<String, String> inputLabels = host.inputs();
                if (inputLabels.isEmpty()) {
                    Page.Opt none = p.section(null, false).add(new Page.Opt(s(R.string.inputs_none), null));
                    none.enabled = false;
                } else {
                    List<Map.Entry<String, String>> entries = new ArrayList<>(inputLabels.entrySet());
                    for (int from = 0; from < entries.size(); from += 4) {
                        Page.Section row = p.section(from == 0 ? s(R.string.st_inputs) : null, true);
                        for (int i = from; i < Math.min(entries.size(), from + 4); i++) {
                            final String id = entries.get(i).getKey();
                            row.add(new Page.Opt(inputName(id, entries.get(i).getValue()), () -> host.openInput(id)));
                        }
                    }
                }
                Page.Section mode = p.section(s(R.string.st_inputs_show), true);
                String[] modeValues = {Look.IN_ALWAYS, Look.IN_AUTO, Look.IN_NEVER};
                int[] modeNames = {R.string.st_in_always, R.string.st_in_auto, R.string.st_in_never};
                for (int i = 0; i < modeValues.length; i++) {
                    final String v = modeValues[i];
                    Page.Opt o = mode.add(new Page.Opt(s(modeNames[i]), () -> {
                        if (look.setInputsMode(v)) { host.catalogChanged(); refreshPage(); }
                        else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = v.equals(look.inputsMode);
                }
                Page.Section med = p.section(null, false);
                Page.Opt mediaOpt = med.add(new Page.Opt(s(R.string.st_media), host::pickMediaApp));
                HomeItem chosen = look.mediaPackage() == null ? null : byKey.get(look.mediaPackage());
                mediaOpt.description = chosen != null ? chosen.label : s(R.string.st_media_none);
                mediaOpt.forward = true;
                if (!host.fromClassic()) {
                Page.Opt popKey = med.add(new Page.Opt(s(R.string.st_popup_key), () -> startCapture(CAP_POPUP)));
                popKey.description = look.popupKey == 0 ? s(R.string.st_key_none) : keyName(look.popupKey);
                popKey.forward = true;
                }
                Page.Opt popups = med.add(new Page.Opt(s(R.string.st_popups), () -> {
                    if (look.setPopups(!look.popups)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                }));
                popups.description = s(look.popups ? R.string.st_on : R.string.st_greeting_off);
                Page.Opt overlay = med.add(new Page.Opt(s(R.string.st_overlay), host::openOverlayAccess));
                overlay.description = s(host.overlayAllowed() ? R.string.st_lyrics_access_on : R.string.st_lyrics_access_off);
                overlay.forward = true;
                p.rowHeight = 62;
                p.descHeight = 84;
                p.hint = s(R.string.st_hint_input);
                break;
            }
            case S_CLOCK: {
                p = new Page(screen, s(R.string.st_settings), s(R.string.st_clock), false);
                p.width = 1400;
                p.top = 260;
                p.rowHeight = 88;
                Page.Section sec = p.section(null, false);
                for (int i = 0; i < 3; i++) {
                    final int mode = i;
                    Page.Opt o = sec.add(new Page.Opt(clockName(i), () -> {
                        if (look.setClockMode(mode)) { host.catalogChanged(); refreshPage(); }
                    }));
                    o.checked = look.clockMode() == i;
                }
                Page.Section sz = p.section(s(R.string.st_clock_size), true);
                int[] szNames = {R.string.st_size_normal, R.string.st_size_large, R.string.st_size_xl};
                for (int i = 0; i < 3; i++) {
                    final int size = i;
                    Page.Opt o = sz.add(new Page.Opt(s(szNames[i]), () -> {
                        if (look.setClockSize(size)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = look.clockSize == i;
                }
                Page.Section dt = p.section(s(R.string.st_date), true);
                Page.Opt dateYes = dt.add(new Page.Opt(s(R.string.st_on), () -> {
                    if (look.setDateOn(true)) { host.catalogChanged(); refreshPage(); }
                }));
                dateYes.checked = look.dateOn;
                Page.Opt dateNo = dt.add(new Page.Opt(s(R.string.st_greeting_off), () -> {
                    if (look.setDateOn(false)) { host.catalogChanged(); refreshPage(); }
                }));
                dateNo.checked = !look.dateOn;
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_CONNECTED: {
                p = new Page(screen, s(R.string.menu_title), s(R.string.st_inputs), false);
                p.width = 1400;
                p.top = 260;
                Page.Section sec = p.section(null, false);
                Map<String, String> list = Look.IN_ALWAYS.equals(look.inputsMode) ? host.inputs() : connected;
                for (Map.Entry<String, String> e : list.entrySet()) {
                    final String id = e.getKey();
                    sec.add(new Page.Opt(e.getValue(), () -> host.openInput(id)));
                }
                String mediaPkg = look.mediaPackage();
                final HomeItem media = mediaPkg == null ? null : byKey.get(mediaPkg);
                if (media != null) {
                    Page.Opt m = sec.add(new Page.Opt(media.label, () -> openItem(media)));
                    m.description = s(R.string.st_media_row_desc);
                }
                if (list.isEmpty() && media == null) {
                    Page.Opt none = sec.add(new Page.Opt(s(R.string.inputs_none), null));
                    none.enabled = false;
                }
                p.hint = s(R.string.st_hint_input);
                break;
            }
            case S_SLIDESHOW: {
                p = new Page(screen, s(R.string.st_background), s(R.string.st_slideshow), false);
                p.width = 1400;
                p.top = 212;
                p.rowHeight = 76;
                p.descHeight = 100;
                p.sectionGap = 16;
                Page.Section src = p.section(s(R.string.st_photo_source), true);
                int[] srcNames = {R.string.st_src_builtin, R.string.st_src_own, R.string.st_src_both};
                for (int i = 0; i < Look.SOURCES.size(); i++) {
                    final String v = Look.SOURCES.get(i);
                    Page.Opt o = src.add(new Page.Opt(s(srcNames[i]), () -> {
                        if (look.setPhotoSource(v)) refreshPage(); else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = v.equals(look.photoSource);
                }
                Page.Section ord = p.section(s(R.string.st_order), true);
                Page.Opt seq = ord.add(new Page.Opt(s(R.string.st_order_seq), () -> {
                    if (look.setShuffle(false)) refreshPage();
                }));
                seq.checked = !look.shuffle;
                Page.Opt shuf = ord.add(new Page.Opt(s(R.string.st_order_shuffle), () -> {
                    if (look.setShuffle(true)) refreshPage();
                }));
                shuf.checked = look.shuffle;
                Page.Section fd = p.section(s(R.string.st_fade), true);
                Page.Opt fadeOn = fd.add(new Page.Opt(s(R.string.st_on), () -> { if (look.setFade(true)) refreshPage(); }));
                fadeOn.checked = look.fade;
                Page.Opt fadeOff = fd.add(new Page.Opt(s(R.string.st_greeting_off), () -> { if (look.setFade(false)) refreshPage(); }));
                fadeOff.checked = !look.fade;
                Page.Section sav = p.section(s(R.string.st_saver), true);
                for (int minutes : Look.SAVER_CHOICES) {
                    final int m = minutes;
                    Page.Opt o = sav.add(new Page.Opt(m == 0 ? s(R.string.st_greeting_off) : s(R.string.st_minutes, m), () -> {
                        if (look.setSaverMinutes(m)) { scheduleSaverCheck(); refreshPage(); }
                        else host.toast(s(R.string.st_save_failed));
                    }));
                    o.checked = look.saverMinutes == m;
                }
                Page.Section own = p.section(null, false);
                Page.Opt folderOpt = own.add(new Page.Opt(s(R.string.st_photos_pick), host::pickPhotos));
                int count = Walls.ownIds().size();
                int pickedCount = look.pickedPhotos().size();
                List<String> chosenFolders = look.photoFolders();
                String folderText = chosenFolders.isEmpty() ? s(R.string.st_folders_all) : s(R.string.st_folders_n, chosenFolders.size());
                folderOpt.description = pickedCount > 0 ? s(R.string.st_picked_n, pickedCount)
                        : (count > 0 ? s(R.string.st_own_found, count) : s(R.string.st_own_none)) + " \u00b7 " + folderText;
                folderOpt.forward = true;
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_APPS: {
                p = new Page(screen, s(R.string.st_cat_home), s(R.string.st_names_icons), false);
                p.width = 1400;
                p.top = 212;
                p.rowHeight = 62;
                Page.Section sec = p.section(null, false);
                for (HomeItem item : homeItems) {
                    final String key = item.key;
                    Page.Opt o = sec.add(new Page.Opt(item.label, () -> { editKey = key; push(S_APPEDIT); }));
                    o.forward = true;
                }
                if (homeItems.isEmpty()) {
                    Page.Opt none = sec.add(new Page.Opt(s(R.string.st_home_empty), null));
                    none.enabled = false;
                }
                p.hint = s(R.string.st_hint_select);
                break;
            }
            case S_APPEDIT: {
                final HomeItem item = editKey == null ? null : byKey.get(editKey);
                p = new Page(screen, s(R.string.st_names_icons), item != null ? item.label : "", false);
                p.width = 1400;
                p.top = 260;
                Page.Section sec = p.section(null, false);
                if (item != null) {
                    final String key = item.key;
                    Page.Opt rename = sec.add(new Page.Opt(s(R.string.st_rename), () -> host.editLabel(key, item.label)));
                    rename.description = item.label;
                    Page.Opt unname = sec.add(new Page.Opt(s(R.string.st_rename_reset), () -> {
                        if (look.setCustomLabel(key, "")) host.catalogChanged();
                    }));
                    unname.enabled = look.customLabel(key) != null;
                    String mk = look.customMark(key);
                    Page.Opt icon = sec.add(new Page.Opt(s(R.string.st_icon_change), () -> host.chooseMark(key)));
                    icon.description = mk != null ? mk : s(R.string.st_icon_default);
                    Page.Opt unicon = sec.add(new Page.Opt(s(R.string.st_icon_reset), () -> {
                        if (look.setCustomMark(key, "")) host.catalogChanged();
                    }));
                    unicon.enabled = mk != null;
                }
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            case S_SEARCH: {
                p = new Page(screen, s(R.string.menu_title), s(R.string.st_search_title), false);
                p.width = 1400;
                p.top = 212;
                p.rowHeight = 72;
                Page.Section sec = p.section(null, false);
                sec.add(new Page.Opt(s(R.string.st_search_new), host::searchApps));
                String q = searchQuery.toLowerCase();
                int shown = 0;
                for (HomeItem item : catalog) {
                    if (shown >= 7) break;
                    if (!item.label.toLowerCase().contains(q)) continue;
                    final HomeItem hit = item;
                    sec.add(new Page.Opt(item.label, () -> openItem(hit)));
                    shown++;
                }
                if (shown == 0) {
                    Page.Opt none = sec.add(new Page.Opt(s(R.string.st_search_none), null));
                    none.enabled = false;
                }
                p.hint = s(R.string.st_hint_select);
                break;
            }
            case S_GREETING: {
                p = new Page(screen, s(R.string.st_settings), s(R.string.st_greeting), false);
                p.width = 1400;
                p.top = 260;
                p.rowHeight = 88;
                Page.Section sec = p.section(null, false);
                Page.Opt on = sec.add(new Page.Opt(s(R.string.st_greeting_on), () -> {
                    if (look.setGreetingOn(true)) { host.catalogChanged(); refreshPage(); }
                    else host.toast(s(R.string.st_save_failed));
                }));
                on.checked = look.greetingOn();
                Page.Opt off = sec.add(new Page.Opt(s(R.string.st_greeting_off), () -> {
                    if (look.setGreetingOn(false)) { host.catalogChanged(); refreshPage(); }
                    else host.toast(s(R.string.st_save_failed));
                }));
                off.checked = !look.greetingOn();
                Page.Section nm = p.section(s(R.string.st_name_section), false);
                Page.Opt name = nm.add(new Page.Opt(s(R.string.st_name_edit), host::editName));
                name.description = look.userName().isEmpty() ? s(R.string.st_name_none) : look.userName();
                Page.Opt birth = nm.add(new Page.Opt(s(R.string.st_birthday), host::editBirthday));
                birth.description = look.birthdaySet()
                        ? String.format(java.util.Locale.ROOT, "%02d.%02d.", look.birthDay, look.birthMonth)
                        : s(R.string.st_birthday_none);
                p.hint = s(R.string.st_hint_apply);
                break;
            }
            default:
                p = new Page(screen, "", "", false);
        }
        return p;
    }

    /** Saves one appearance axis; storage failure keeps the previous look. */
    private boolean apply(String key, String value) {
        String before = currentValue(key);
        if (value.equals(before)) return true;
        if (!look.set(key, value)) {
            host.toast(s(R.string.st_save_failed));
            return false;
        }
        if ("layout".equals(key) || "bg".equals(key) || "apps".equals(key)) {
            backdropKey = null;
            syncHomeScroll(false);
        }
        if ("bg".equals(key)) restartRotation();
        refreshPage();
        return true;
    }

    private String currentValue(String key) {
        switch (key) {
            case "bg": return look.bg;
            case "layout": return look.layout;
            case "apps": return look.apps;
            case "controls": return look.controls;
            case "focus": return look.focus;
            case "material": return look.material;
            case "font": return look.font;
            case "rotation": return look.rotation;
            case "wallpaper": return look.wallpaper;
            default: return null;
        }
    }

    private void refreshPage() {
        if (isPage(top())) {
            page = buildPage(top());
            fixPageFocus();
        }
        invalidate();
    }

    private int firstEnabledRow(Page p) {
        List<Page.Row> rows = p.rows();
        for (int i = 0; i < rows.size(); i++) if (rowEnabled(rows.get(i))) return i;
        return -1;
    }

    private static boolean rowEnabled(Page.Row row) {
        if (row.index >= 0) return row.section.opts.get(row.index).enabled;
        for (Page.Opt o : row.section.opts) if (o.enabled) return true;
        return false;
    }

    private void fixPageFocus() {
        int[] pf = pageFocus.get(top());
        if (pf == null || page == null) return;
        List<Page.Row> rows = page.rows();
        if (pf[0] >= rows.size()) pf[0] = rows.size() - 1;
        if (pf[0] >= 0 && !rowEnabled(rows.get(pf[0]))) {
            int next = -1;
            for (int i = pf[0]; i < rows.size(); i++) if (rowEnabled(rows.get(i))) { next = i; break; }
            if (next < 0) for (int i = pf[0]; i >= 0; i--) if (rowEnabled(rows.get(i))) { next = i; break; }
            pf[0] = next;
        }
        if (pf[0] >= 0) {
            Page.Row row = rows.get(pf[0]);
            if (row.index < 0) {
                List<Page.Opt> opts = row.section.opts;
                pf[1] = HomePainter.clampInt(pf[1], 0, opts.size() - 1);
                if (!opts.get(pf[1]).enabled) for (int i = 0; i < opts.size(); i++) if (opts.get(i).enabled) { pf[1] = i; break; }
            }
        }
    }

    // ------------------------------------------------------------------ wallpaper gallery

    private void enterWallpaper() {
        wallFocus = Walls.isOwn(look.wallpaper) ? 0 : Walls.indexOf(look.wallpaper);
        wallBack = false;
        int first = HomePainter.clampInt(wallFocus - 2, 0, Math.max(0, Walls.ALL.length - 6));
        wallFirst.jump(first);
        candidate = null;
        candidateBackdrop = null;
        applyWhenLoaded = false;
        // With an own photo as background no gallery picture is "current": load the first one to show.
        if (Walls.isOwn(look.wallpaper)) loadCandidate(Walls.ALL[wallFocus], ++wallToken, 0);
    }

    private void loadCandidate(final Walls.Wall wall, final int token, long delay) {
        final Context context = getContext().getApplicationContext();
        postDelayed(() -> {
            if (token != wallToken) return;
            host.work(() -> {
                Scene loaded = Scene.load(context, wall, true);
                post(() -> {
                    if (token != wallToken || loaded == null) return;
                    candidate = loaded;
                    candidateBackdrop = homePainter.composeBackdrop(loaded, look);
                    if (applyWhenLoaded) applyCandidate();
                    invalidate();
                });
            });
        }, delay);
    }

    private void moveWallpaper(int delta) {
        int next = HomePainter.clampInt(wallFocus + delta, 0, Walls.ALL.length - 1);
        if (next == wallFocus) return;
        wallFocus = next;
        applyWhenLoaded = false;
        float first = wallFirst.target();
        if (wallFocus < first) first = wallFocus;
        if (wallFocus > first + 5) first = wallFocus - 5;
        wallFirst.to(first, dur(160));
        final int token = ++wallToken;
        final Walls.Wall wall = Walls.ALL[wallFocus];
        if (wall.id.equals(look.wallpaper)) {
            candidate = null;
            candidateBackdrop = null;
            invalidate();
            return;
        }
        loadCandidate(wall, token, WALL_DELAY);
        invalidate();
    }

    private void applyCandidate() {
        Walls.Wall wall = Walls.ALL[wallFocus];
        if (wall.id.equals(look.wallpaper)) return;
        if (candidate == null || !candidate.wall.id.equals(wall.id)) {
            applyWhenLoaded = true;
            return;
        }
        applyWhenLoaded = false;
        if (!look.set("wallpaper", wall.id)) { host.toast(s(R.string.st_save_failed)); return; }
        // Show the preview-resolution scene immediately, then swap in the full picture.
        scene = candidate;
        backdrop = candidateBackdrop;
        backdropKey = scene.wall.id + "|" + look.layout + "|" + System.identityHashCode(scene);
        candidate = null;
        candidateBackdrop = null;
        restartRotation();
        loadScene(wall.id, null);
        invalidate();
    }

    // ------------------------------------------------------------------ All apps

    private void scrollAll(boolean animate) {
        int row = allFocus / SheetPainter.GRID_COLS;
        if (row < allFirstRow) allFirstRow = row;
        if (row > allFirstRow + 2) allFirstRow = row - 2;
        if (animate) allFirst.to(allFirstRow, dur(220)); else allFirst.jump(allFirstRow);
    }

    private void toggleOnHome(HomeItem item) {
        List<String> keys = look.homeKeys();
        if (keys.contains(item.key)) {
            if (keys.size() <= 1) { host.toast(s(R.string.st_home_last)); return; }
            host.confirm(s(R.string.st_confirm_remove, item.label), () -> {
                List<String> now = look.homeKeys();
                now.remove(item.key);
                if (!look.saveHomeKeys(now)) { host.toast(s(R.string.st_save_failed)); return; }
                rebuildHome();
                invalidate();
            });
            return;
        } else {
            if (keys.size() >= Look.HOME_MAX) { host.toast(s(R.string.st_home_full)); return; }
            keys.add(item.key);
        }
        if (!look.saveHomeKeys(keys)) { host.toast(s(R.string.st_save_failed)); return; }
        rebuildHome();
        invalidate();
    }

    // ------------------------------------------------------------------ editor

    private List<HomeItem> editorRight() {
        Set<String> on = homeKeySet();
        List<HomeItem> right = new ArrayList<>();
        for (HomeItem item : catalog) if (!on.contains(item.key)) right.add(item);
        return right;
    }

    private void enterEditor(String focusKey) {
        edLifted = false;
        edMessage = null;
        edZone = homeItems.isEmpty() ? ED_RIGHT : ED_LEFT;
        edLeft = 0;
        if (focusKey != null) for (int i = 0; i < homeItems.size(); i++) if (homeItems.get(i).key.equals(focusKey)) edLeft = i;
        edRight = 0;
        edRightFirstRow = 0;
        edRightFirst.jump(0);
    }

    private boolean saveOrder(List<HomeItem> items) {
        List<String> keys = new ArrayList<>();
        for (HomeItem item : items) keys.add(item.key);
        // Keep stored keys of apps that are temporarily missing at the end.
        for (String key : look.homeKeys()) if (!keys.contains(key) && !byKey.containsKey(key)) keys.add(key);
        return look.saveHomeKeys(keys);
    }

    private void cancelLift() {
        if (edBeforeLift != null) look.saveHomeKeys(edBeforeLift);
        edLifted = false;
        edBeforeLift = null;
        rebuildHome();
    }

    private void scrollEditorRight(int size) {
        if (edRight < edRightFirstRow) edRightFirstRow = edRight;
        if (edRight > edRightFirstRow + 8) edRightFirstRow = edRight - 8;
        edRightFirstRow = HomePainter.clampInt(edRightFirstRow, 0, Math.max(0, size - 9));
        edRightFirst.to(edRightFirstRow, dur(180));
    }

    private void editorKey(int key) {
        List<HomeItem> right = editorRight();
        int n = homeItems.size();
        switch (edZone) {
            case ED_HEAD:
                if (key == KeyEvent.KEYCODE_DPAD_DOWN) edZone = n > 0 ? ED_LEFT : ED_RIGHT;
                else if (key == KeyEvent.KEYCODE_DPAD_CENTER) pop();
                break;
            case ED_LEFT:
                if (edLifted) {
                    if (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                        int to = edLeft + (key == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                        if (to >= 0 && to < n) {
                            List<HomeItem> items = new ArrayList<>(homeItems);
                            HomeItem moving = items.remove(edLeft);
                            items.add(to, moving);
                            homeItems = items;
                            edLeft = to;
                        }
                    } else if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
                        if (saveOrder(homeItems)) {
                            edLifted = false;
                            edBeforeLift = null;
                            edMessage = null;
                            rebuildHome();
                        } else {
                            edMessage = s(R.string.st_save_failed);
                            edMessageWarn = true;
                        }
                    }
                    break;
                }
                if (key == KeyEvent.KEYCODE_DPAD_UP) { if (edLeft > 0) edLeft--; else edZone = ED_HEAD; }
                else if (key == KeyEvent.KEYCODE_DPAD_DOWN) { if (edLeft < n - 1) edLeft++; }
                else if (key == KeyEvent.KEYCODE_DPAD_RIGHT) edZone = ED_REMOVE;
                else if (key == KeyEvent.KEYCODE_DPAD_CENTER && n > 1) {
                    edBeforeLift = look.homeKeys();
                    edLifted = true;
                    edMessage = s(R.string.st_editor_lifted);
                    edMessageWarn = false;
                }
                break;
            case ED_REMOVE:
                if (key == KeyEvent.KEYCODE_DPAD_LEFT) edZone = ED_LEFT;
                else if (key == KeyEvent.KEYCODE_DPAD_RIGHT && !right.isEmpty()) {
                    edZone = ED_RIGHT;
                    edRight = HomePainter.clampInt(edLeft + edRightFirstRow, 0, right.size() - 1);
                    scrollEditorRight(right.size());
                } else if (key == KeyEvent.KEYCODE_DPAD_UP && edLeft > 0) edLeft--;
                else if (key == KeyEvent.KEYCODE_DPAD_DOWN && edLeft < n - 1) edLeft++;
                else if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
                    if (n <= 1) { edMessage = s(R.string.st_home_last); edMessageWarn = true; break; }
                    final HomeItem leaving = homeItems.get(edLeft);
                    host.confirm(s(R.string.st_confirm_remove, leaving.label), () -> {
                        List<HomeItem> items = new ArrayList<>(homeItems);
                        items.remove(leaving);
                        if (saveOrder(items)) {
                            rebuildHome();
                            edLeft = Math.max(0, Math.min(edLeft, homeItems.size() - 1));
                            edMessage = null;
                            invalidate();
                        }
                    });
                }
                break;
            case ED_RIGHT:
                if (key == KeyEvent.KEYCODE_DPAD_UP) { if (edRight > 0) edRight--; else edZone = ED_HEAD; }
                else if (key == KeyEvent.KEYCODE_DPAD_DOWN) { if (edRight < right.size() - 1) edRight++; }
                else if (key == KeyEvent.KEYCODE_DPAD_LEFT && n > 0) {
                    edZone = ED_LEFT;
                    edLeft = HomePainter.clampInt(edRight - edRightFirstRow, 0, n - 1);
                } else if (key == KeyEvent.KEYCODE_DPAD_CENTER && !right.isEmpty()) {
                    if (n >= Look.HOME_MAX) { edMessage = s(R.string.st_home_full); edMessageWarn = true; break; }
                    List<HomeItem> items = new ArrayList<>(homeItems);
                    items.add(right.get(edRight));
                    if (saveOrder(items)) {
                        rebuildHome();
                        edMessage = null;
                        List<HomeItem> after = editorRight();
                        if (after.isEmpty()) { edZone = ED_LEFT; edLeft = homeItems.size() - 1; }
                        else edRight = Math.min(edRight, after.size() - 1);
                    }
                }
                scrollEditorRight(editorRight().size());
                break;
            default:
                break;
        }
        invalidate();
    }

    // ------------------------------------------------------------------ keys

    private static int normalize(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                return KeyEvent.KEYCODE_DPAD_CENTER;
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                return KeyEvent.KEYCODE_BACK;
            default:
                return keyCode;
        }
    }

    private static boolean handled(int key) {
        return key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN || key == KeyEvent.KEYCODE_DPAD_LEFT
                || key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_BACK
                || key == KeyEvent.KEYCODE_MENU;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = normalize(event.getKeyCode());
        lastInput = SystemClock.uptimeMillis();
        if (saverOn) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) { swallowKey = event.getKeyCode(); stopSaver(); }
            return true;
        }
        if (capture != CAP_NONE) {
            captureKey(event);
            return true;
        }
        if (adjust != ADJ_NONE) {
            adjustKey(event);
            return true;
        }
        if (popupTitle != null && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                && SystemClock.uptimeMillis() - popupAt < POPUP_MS
                && ((look.popupKey != 0 && event.getKeyCode() == look.popupKey)
                || (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER && top() == S_HOME))) {
            Runnable action = popupAction;
            popupTitle = null;
            if (look.sound) sfx.pop(look.soundVolume / 100f);
            if (action != null) action.run();
            invalidate();
            return true;
        }
        if (swallowKey == event.getKeyCode()) {
            if (event.getAction() == KeyEvent.ACTION_UP) swallowKey = -1;
            return true;
        }
        // Channel up and down move the words of the current song earlier or later.
        int channel = event.getKeyCode() == KeyEvent.KEYCODE_CHANNEL_UP ? -500
                : event.getKeyCode() == KeyEvent.KEYCODE_CHANNEL_DOWN ? 500 : 0;
        if (channel != 0 && top() == S_HOME && song != null && song.hasLines()) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                host.shiftLyrics(channel);
                host.toast(s(R.string.st_lyr_shift_now, shiftText((int) song.userShift)));
            }
            return true;
        }
        if (look.panelKey != 0 && event.getKeyCode() == look.panelKey && (top() == S_HOME || top() == S_PANEL)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                if (top() == S_HOME) openPanel(); else closePanel();
            }
            return true;
        }
        if (look.sound && look.navSound && event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0
                && (key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN
                || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
                || key == KeyEvent.KEYCODE_DPAD_CENTER)) {
            sfx.tick(look.soundVolume / 100f);
        }
        if (!handled(key)) return super.dispatchKeyEvent(event);
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_BACK) {
            // OK and Back act once per press; a held OK becomes the long action.
            if (down) {
                if (event.getRepeatCount() == 0) {
                    heldKey = key;
                    longFired = false;
                } else if (key == KeyEvent.KEYCODE_DPAD_CENTER && heldKey == key && !longFired && event.getRepeatCount() >= 2) {
                    longFired = true;
                    onLong();
                }
                return true;
            }
            if (heldKey != key) return true;
            heldKey = -1;
            if (longFired) return true;
            if (key == KeyEvent.KEYCODE_BACK) onBack(); else onKey(KeyEvent.KEYCODE_DPAD_CENTER);
            return true;
        }
        if (!down) return true;
        if (key == KeyEvent.KEYCODE_MENU) {
            if (event.getRepeatCount() == 0) {
                if (top() == S_HOME) openPanel();
                else if (top() == S_PANEL) closePanel();
                else onLong();
            }
            return true;
        }
        onKey(key);
        return true;
    }

    private void onBack() {
        int screen = top();
        if (screen == S_HOME) {
            if (homeZone == HomePainter.Z_UTIL && !homeItems.isEmpty()) {
                homeZone = HomePainter.Z_APPS;
                invalidate();
            } else if (!host.homeVariant()) {
                host.leave();
            }
            return;
        }
        if (screen == S_EDITOR && edLifted) {
            cancelLift();
            edMessage = null;
            invalidate();
            return;
        }
        pop();
    }

    /** Held OK or the Menu key. */
    private void onLong() {
        int screen = top();
        if (screen == S_HOME && homeZone == HomePainter.Z_APPS && !homeItems.isEmpty()) {
            String focusKey = homeItems.get(homeIndex).key;
            push(S_EDITOR);
            enterEditor(focusKey);
            invalidate();
        } else if (screen == S_ALL && !allHead && !catalog.isEmpty()) {
            toggleOnHome(catalog.get(allFocus));
        }
    }

    private void onKey(int key) {
        switch (top()) {
            case S_HOME: homeKey(key); break;
            case S_PANEL: panelKey(key); break;
            case S_TOUR: tourKey(key); break;
            case S_WALLPAPER: wallpaperKey(key); break;
            case S_ALL: allKey(key); break;
            case S_EDITOR: editorKey(key); break;
            default: pageKey(key); break;
        }
    }

    private void homeKey(int key) {
        int n = homeItems.size();
        boolean dock = look.dock();
        if (homeZone == HomePainter.Z_APPS && n > 0) {
            if (twoRows()) {
                if (key == KeyEvent.KEYCODE_DPAD_DOWN && homeIndex < 5) {
                    homeIndex = Math.min(n - 1, homeIndex + 5);
                    syncHomeScroll(true);
                    invalidate();
                    return;
                }
                if (key == KeyEvent.KEYCODE_DPAD_UP && homeIndex >= 5) {
                    homeIndex -= 5;
                    syncHomeScroll(true);
                    invalidate();
                    return;
                }
            }
            int prev = dock ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_UP;
            int next = dock ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_DOWN;
            int toUtil = dock ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_RIGHT;
            if (key == prev && homeIndex > 0) { homeIndex--; syncHomeScroll(true); }
            else if (key == next && homeIndex < n - 1) { homeIndex++; syncHomeScroll(true); }
            else if (key == toUtil) { homeZone = HomePainter.Z_UTIL; lens.jump(util); }
            else if (key == KeyEvent.KEYCODE_DPAD_CENTER) openItem(homeItems.get(homeIndex));
        } else {
            homeZone = HomePainter.Z_UTIL;
            int prev = dock ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_UP;
            int next = dock ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_DOWN;
            int toApps = dock ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_LEFT;
            if (key == prev && util > 0) { util--; lens.to(util, dur(140)); }
            else if (key == next && util < utilKinds().length - 1) { util++; lens.to(util, dur(140)); }
            else if (key == toApps && n > 0) homeZone = HomePainter.Z_APPS;
            else if (key == KeyEvent.KEYCODE_DPAD_CENTER) openUtil();
        }
        invalidate();
    }

    private void pageKey(int key) {
        if (page == null) return;
        int[] pf = pageFocus.get(top());
        List<Page.Row> rows = page.rows();
        if (key == KeyEvent.KEYCODE_DPAD_UP) {
            int r = pf[0] - 1;
            while (r >= 0 && !rowEnabled(rows.get(r))) r--;
            pf[0] = Math.max(-1, r);
            enterRow(pf, rows);
        } else if (key == KeyEvent.KEYCODE_DPAD_DOWN) {
            int r = pf[0] + 1;
            while (r < rows.size() && !rowEnabled(rows.get(r))) r++;
            if (r < rows.size()) { pf[0] = r; enterRow(pf, rows); }
        } else if ((key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) && pf[0] >= 0) {
            Page.Row row = rows.get(pf[0]);
            if (row.index < 0) {
                int d = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
                int c = pf[1] + d;
                while (c >= 0 && c < row.section.opts.size() && !row.section.opts.get(c).enabled) c += d;
                if (c >= 0 && c < row.section.opts.size()) pf[1] = c;
            }
        } else if (key == KeyEvent.KEYCODE_DPAD_CENTER) {
            if (pf[0] < 0) { pop(); return; }
            Page.Row row = rows.get(pf[0]);
            Page.Opt opt = row.index >= 0 ? row.section.opts.get(row.index) : row.section.opts.get(pf[1]);
            if (opt.enabled && opt.action != null) opt.action.run();
        }
        invalidate();
    }

    private void enterRow(int[] pf, List<Page.Row> rows) {
        if (pf[0] < 0) return;
        Page.Row row = rows.get(pf[0]);
        if (row.index >= 0) return;
        for (int i = 0; i < row.section.opts.size(); i++) if (row.section.opts.get(i).checked && row.section.opts.get(i).enabled) { pf[1] = i; return; }
        pf[1] = 0;
    }

    private void wallpaperKey(int key) {
        if (wallBack) {
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) wallBack = false;
            else if (key == KeyEvent.KEYCODE_DPAD_CENTER) pop();
            invalidate();
            return;
        }
        if (key == KeyEvent.KEYCODE_DPAD_UP) {
            if (wallFocus == 0) { wallBack = true; invalidate(); } else moveWallpaper(-1);
        } else if (key == KeyEvent.KEYCODE_DPAD_DOWN) moveWallpaper(1);
        else if (key == KeyEvent.KEYCODE_DPAD_CENTER) applyCandidate();
        invalidate();
    }

    private void allKey(int key) {
        int n = catalog.size();
        int cols = SheetPainter.GRID_COLS;
        if (allHead) {
            if (key == KeyEvent.KEYCODE_DPAD_DOWN && n > 0) allHead = false;
            else if (key == KeyEvent.KEYCODE_DPAD_CENTER) push(S_EDITOR);
            invalidate();
            return;
        }
        int col = allFocus % cols;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT && col > 0) allFocus--;
        else if (key == KeyEvent.KEYCODE_DPAD_RIGHT && col < cols - 1 && allFocus < n - 1) allFocus++;
        else if (key == KeyEvent.KEYCODE_DPAD_UP) { if (allFocus >= cols) allFocus -= cols; else allHead = true; }
        else if (key == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (allFocus + cols < n) allFocus += cols;
            else if (allFocus / cols < (n - 1) / cols) allFocus = n - 1;
        } else if (key == KeyEvent.KEYCODE_DPAD_CENTER && n > 0) openItem(catalog.get(allFocus));
        scrollAll(true);
        invalidate();
    }

    /** Kept for the activity: the inputs map changed (HDMI labels or PS4). */
    public void inputsChanged() {
        if (isPage(top())) refreshPage();
    }

    /** For tests and the activity: a readable summary of where focus is. */
    public String where() {
        LinkedHashMap<String, Object> m = new LinkedHashMap<>();
        m.put("screen", top());
        m.put("homeIndex", homeIndex);
        m.put("zone", homeZone);
        return m.toString();
    }
}
