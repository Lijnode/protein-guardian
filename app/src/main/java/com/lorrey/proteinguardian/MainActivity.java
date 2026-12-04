package com.lorrey.proteinguardian;

import android.content.ClipData;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.provider.Settings;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.graphics.ColorUtils;
import androidx.core.graphics.Insets;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.lorrey.proteinguardian.GuardianButtons.Style;
import com.lorrey.proteinguardian.GuardianFields.NumberField;
import com.lorrey.proteinguardian.databinding.ActivityMainBinding;
import com.lorrey.proteinguardian.databinding.FragmentPageBinding;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public final class MainActivity extends AppCompatActivity {
    private static final int RECORD_MARK_WIDTH_DP = 6;
    private static final int RECORD_MARK_HEIGHT_DP = 2;
    private static final String[] FEELS = {"较难", "一般", "较好"};
    private static final String[] FEEL_CODES = {"DIFFICULT", "NORMAL", "GOOD"};
    private static final DateTimeFormatter RECORD_DATE = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA);
    private static final DateTimeFormatter RECORD_TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA);
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("yyyy年M月", Locale.CHINA);

    private static final String[] TIPS = {
        "结束后留一小段时间，记下自己当时的感受。",
        "挑一段不易被打断的时间，按自己的节奏记录。",
        "同一项活动每天的感受可能不同，如实记录就够了。",
        "今天没用计时器，也可以日后选个日期补记。"
    };

    private enum Page { HOME, CALENDAR, HISTORY, SETTINGS, THEMES, TIMER, FORM, DETAIL }
    private ActivityMainBinding ui;
    private FragmentPageBinding body;
    private NavController navigation;
    private final EnumMap<Page, Tab> tabs = new EnumMap<>(Page.class);
    private final EnumMap<Page, Integer> scrollPositions = new EnumMap<>(Page.class);
    private Page renderedPage;
    private int pageGutter;
    private Insets safeInsets = Insets.NONE;
    private int keyboardBottom;
    private GuardianModel model;
    private GuardianTheme theme;
    private GuardianTheme.Palette palette;
    private GuardianButtons buttons;
    private GuardianFields formFields;
    private Page page = Page.HOME, origin = Page.HOME;
    private Page historyOrigin = Page.CALENDAR;
    private int trendDays = 30;
    private boolean longestTrend;
    private LocalDate trendDate;
    private LocalDate selected = LocalDate.now();
    private YearMonth month = YearMonth.from(selected);
    private YearMonth historyMonth = YearMonth.from(selected);
    private boolean filterHistory;
    private LogRecord detail;
    private Form form;
    private boolean visible, writing;
    private LinearLayout monthPanel;
    private float swipeX, swipeY;
    private boolean swipingMonth;
    private TextView timerTotal, timerSegment, timerLongest;
    private TimerRing activeTimerRing;
    private final Choreographer.FrameCallback ringFrame = this::drawTimerRing;
    private AlertDialog dialog;
    private GuardianSheet sheet;
    private ExportDraft exportDraft;
    private boolean exporting;
    private final Handler handler = new Handler(android.os.Looper.getMainLooper());
    private final ExecutorService exportWorker = Executors.newSingleThreadExecutor();
    private final ActivityResultLauncher<String> notificationPermission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), allowed -> {});
    private final ActivityResultLauncher<String[]> pickWorkbook = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::previewImport);
    private ExportFiles.Request pendingExport;
    private final ActivityResultLauncher<Intent> saveFile = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                ExportFiles.Request request = pendingExport;
                pendingExport = null;
                if (request != null && result.getResultCode() == RESULT_OK && result.getData() != null) {
                    Uri target = result.getData().getData();
                    if (target != null) export(request, target);
                }
            });

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (!visible || page != Page.TIMER || timerTotal == null) return;
            SessionTimer t = model.timer;
            long segment = t.segment(SystemClock.elapsedRealtime());
            setTimerTime(timerTotal, t.total + segment);
            if (t.state == SessionTimer.State.PAUSED) timerSegment.setText("— —");
            else setTimerTime(timerSegment, segment);
            setTimerTime(timerLongest, Math.max(segment, t.longest));
            if (t.state == SessionTimer.State.RUNNING) handler.postDelayed(this, 200);
        }
    };

    private static void setTimerTime(TextView view, long millis) {
        String value = time(millis);
        if (!value.contentEquals(view.getText())) view.setText(value);
    }

    @Override protected void onCreate(Bundle state) {
        theme = GuardianTheme.applySaved(this);
        super.onCreate(state);
        palette = GuardianTheme.Palette.from(this);
        buttons = new GuardianButtons(this, palette);
        formFields = new GuardianFields(this, palette);
        if (state != null) {
            String savedPage = state.getString("primary_page", Page.HOME.name());
            page = Page.valueOf(savedPage);
            selected = LocalDate.parse(state.getString("selected_date", selected.toString()));
            month = YearMonth.from(selected);
            historyMonth = YearMonth.parse(state.getString("history_month", historyMonth.toString()));
            filterHistory = state.getBoolean("filter_history");
            historyOrigin = Page.valueOf(state.getString("history_origin", Page.CALENDAR.name()));
            for (Page entry : Page.values()) scrollPositions.put(entry, state.getInt("scroll_" + entry.name()));
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        pendingExport = ExportFiles.Request.fromState(state);
        exportWorker.execute(() -> ExportProvider.purgeExpired(getApplicationContext()));
        ui = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(ui.getRoot());
        addTab("首页", Page.HOME, R.drawable.ic_home);
        addTab("日历", Page.CALENDAR, R.drawable.ic_calendar);
        addTab("我的", Page.SETTINGS, R.drawable.ic_user);
        theme.applySystemBars(this, ui.getRoot(), palette);
        ViewCompat.setOnApplyWindowInsetsListener(ui.getRoot(), (view, window) -> {
            int previousTop = safeInsets.top;
            safeInsets = window.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            keyboardBottom = window.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            applyInsets();
            if (previousTop != safeInsets.top && renderedPage == Page.CALENDAR) view.post(this::render);
            return window;
        });
        model = GuardianModel.shared(getApplication());
        NavHostFragment host = (NavHostFragment) getSupportFragmentManager().findFragmentById(R.id.page_host);
        navigation = java.util.Objects.requireNonNull(host).getNavController();
        navigation.setGraph(R.navigation.guardian_pages);
        model.ready.observe(this, ready -> {
            if (openFromNotice()) return;
            if (model.timer != null && page == Page.TIMER && model.timer.state == SessionTimer.State.REVIEW) {
                openForm(null, true);
            } else render();
        });
        model.error.observe(this, message -> {
            if (message != null) {
                toast(message);
                if (model.timer == null) render();
            }
        });
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { back(); }
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        Page restored = switch (page) {
            case HOME, CALENDAR, HISTORY, SETTINGS, THEMES -> page;
            default -> origin;
        };
        state.putString("primary_page", restored.name());
        state.putString("selected_date", selected.toString());
        state.putString("history_month", historyMonth.toString());
        state.putBoolean("filter_history", filterHistory);
        state.putString("history_origin", historyOrigin.name());
        if (body != null && renderedPage != null) {
            scrollPositions.put(renderedPage, body.scroll.getScrollY());
        }
        scrollPositions.forEach((key, position) -> state.putInt("scroll_" + key.name(), position));
        if (pendingExport != null) pendingExport.saveState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        if (!openFromNotice()) render();
    }

    @Override protected void onPause() {
        visible = false;
        captureForm();
        if (model.timer != null && model.timer.state == SessionTimer.State.RUNNING) {
            model.draft();
        }
        if (dialog != null) dialog.dismiss();
        handler.removeCallbacks(ticker);
        stopRingProgress();
        super.onPause();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(ticker);
        stopRingProgress();
        if (sheet != null) sheet.dismiss();
        exportWorker.shutdown();
        super.onDestroy();
    }

    @Override public void onConfigurationChanged(Configuration configuration) {
        super.onConfigurationChanged(configuration);
        captureForm();
        render();
    }

    void attachPage(FragmentPageBinding binding) {
        body = binding;
        if (model != null && navigation != null) render();
    }

    private void render() {
        if (!visible) return;
        handler.removeCallbacks(ticker);
        stopRingProgress();
        updateTabs();
        int destination = switch (page) {
            case HOME -> R.id.home_page;
            case CALENDAR -> R.id.calendar_page;
            case HISTORY -> R.id.history_page;
            case SETTINGS -> R.id.settings_page;
            case THEMES -> R.id.themes_page;
            case TIMER -> R.id.timer_page;
            case FORM -> R.id.form_page;
            case DETAIL -> R.id.detail_page;
        };
        if (navigation.getCurrentDestination() == null) return;
        if (body != null && renderedPage != null) {
            scrollPositions.put(renderedPage, body.scroll.getScrollY());
        }
        if (navigation.getCurrentDestination().getId() != destination) {
            if (getSupportFragmentManager().isStateSaved()) return;
            renderedPage = null;
            body = null;
            navigation.navigate(destination, null, new NavOptions.Builder()
                    .setPopUpTo(R.id.guardian_pages, false).setLaunchSingleTop(true).build());
        }
        if (body == null) return;
        renderedPage = null;
        body.content.removeAllViews();
        body.toolbar.removeAllViews();
        body.actions.removeAllViews();
        body.toolbar.setVisibility(View.GONE);
        body.actions.setVisibility(View.GONE);
        applyPageGutter();
        body.scroll.setBackground(page == Page.HOME && theme != GuardianTheme.DARK
                ? gradient(0, palette.background(), ColorUtils.blendARGB(palette.background(), palette.soft(), .30f))
                : null);
        if (model.timer == null) {
            heading(model.error.getValue() == null ? "正在读取记录…" : model.error.getValue());
            return;
        }
        switch (page) {
            case HOME -> home();
            case CALENDAR -> calendar();
            case HISTORY -> history();
            case SETTINGS -> preferences();
            case THEMES -> themePage();
            case TIMER -> timerPage();
            case FORM -> formPage();
            case DETAIL -> detailPage();
        }
        renderedPage = page;
        ScrollView scroll = body.scroll;
        int position = scrollPositions.getOrDefault(page, 0);
        scroll.post(() -> scroll.scrollTo(0, position));
    }

    private void applyPageGutter() {
        int width = dp(getResources().getConfiguration().screenWidthDp);
        int gutter = width < dp(360) ? R.dimen.pg_page_gutter_compact : R.dimen.pg_page_gutter;
        pageGutter = Math.max(dimension(gutter), (width - dimension(R.dimen.pg_content_max)) / 2);
        int top = tabs.containsKey(page) ? 8 : page == Page.TIMER ? 28 : 16;
        int bottom = switch (page) {
            case CALENDAR -> 10;
            case HISTORY -> 16;
            case TIMER -> 30;
            case FORM -> 32;
            case DETAIL -> 20;
            default -> 8;
        };
        body.content.setPadding(pageGutter, dp(top), pageGutter, dp(8));
        body.actions.setPadding(pageGutter, dp(8), pageGutter, keyboardBottom > safeInsets.bottom ? dp(8) : dp(bottom));
        body.toolbar.setPadding(Math.max(0, pageGutter - dp(12)), 0, pageGutter, 0);
    }

    private record Tab(LinearLayout root, FrameLayout pill, ImageView icon, TextView label) {}

    private void addTab(String label, Page target, int drawable) {
        LinearLayout tab = new LinearLayout(this);
        tab.setOrientation(LinearLayout.VERTICAL);
        tab.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        tab.setMinimumHeight(dimension(R.dimen.pg_nav_height));
        tab.setPadding(0, dp(10), 0, dp(2));
        tab.setBackground(buttons.ripple(Color.TRANSPARENT, 14, Color.TRANSPARENT));
        tab.setContentDescription(label);
        tab.setFocusable(true);
        tab.setOnClickListener(v -> go(target));
        FrameLayout pill = new FrameLayout(this);
        tab.addView(pill, new LinearLayout.LayoutParams(dp(82), dp(34)));
        ImageView itemIcon = icon(drawable, palette.muted());
        pill.addView(itemIcon, new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER));
        TextView text = label(label, 12, palette.muted(), false);
        text.setGravity(Gravity.CENTER);
        text.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        text.setPadding(0, dp(2), 0, 0);
        tab.addView(text, new LinearLayout.LayoutParams(-1, -2));
        ui.navigation.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
        tabs.put(target, new Tab(tab, pill, itemIcon, text));
    }

    private void updateTabs() {
        boolean show = visible && model.timer != null && tabs.containsKey(page);
        ui.navigation.setVisibility(show ? View.VISIBLE : View.GONE);
        ui.navigationDivider.setVisibility(View.GONE);
        if (show) {
            GradientDrawable bar = shape(ColorUtils.blendARGB(palette.surface(), palette.background(), .22f), 0, palette.outline());
            float radius = dp(24);
            bar.setCornerRadii(new float[]{radius,radius,radius,radius,0,0,0,0});
            ui.navigation.setBackground(bar);
        }
        applyInsets();
        if (!show) return;
        tabs.forEach((destination, tab) -> {
            boolean selected = page == destination;
            int color = selected ? palette.onSoft() : palette.muted();
            tab.root().setSelected(selected);
            tab.pill().setBackground(shape(selected ? palette.soft() : Color.TRANSPARENT, 16, Color.TRANSPARENT));
            if (destination == Page.HOME) tab.icon().setImageResource(selected ? R.drawable.ic_home_fill : R.drawable.ic_home);
            tab.icon().setImageTintList(ColorStateList.valueOf(color));
            tab.label().setTextColor(color);
            tab.label().setTypeface(selected ? GuardianTypography.EMPHASIS : Typeface.DEFAULT);
        });
    }

    private void applyInsets() {
        boolean bottomBar = ui.navigation.getVisibility() == View.VISIBLE;
        int bottom = Math.max(safeInsets.bottom, keyboardBottom);
        ui.getRoot().setPadding(safeInsets.left, safeInsets.top, safeInsets.right,
                bottomBar ? 0 : bottom);
        ui.navigation.setPadding(0, 0, 0, bottom);
        if (body != null && page == Page.FORM) {
            body.actions.setPadding(pageGutter, dp(8), pageGutter, dp(keyboardBottom > safeInsets.bottom ? 8 : 32));
        }
    }

    private void go(Page target) {
        if (writing) return;
        if (target == Page.TIMER && model.timer.state == SessionTimer.State.REVIEW) {
            openForm(null, true);
            return;
        }
        page = target;
        render();
    }

    private void home() {
        LinearLayout brand = row(body.content);
        ImageView sign = new ImageView(this);
        sign.setImageResource(R.drawable.ic_guardian_v2_mark);
        sign.setPadding(dp(2), dp(2), dp(2), dp(2));
        brand.addView(sign, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout name = new LinearLayout(this);
        name.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams nameSpace = new LinearLayout.LayoutParams(0, -2, 1);
        nameSpace.setMarginStart(dp(12));
        brand.addView(name, nameSpace);
        text(name, getString(R.string.app_name), 19, palette.ink(), true);
        text(name, "科学训练 · 避免过度 · 循序提升", 12, palette.muted(), false);
        FrameLayout bell = new FrameLayout(this);
        bell.setContentDescription("通知设置");
        bell.setFocusable(true);
        bell.setBackground(buttons.ripple(Color.TRANSPARENT, 14, Color.TRANSPARENT));
        bell.setOnClickListener(view -> openNotificationSettings());
        bell.addView(icon(R.drawable.ic_bell, palette.ink()),
                new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            View dot = new View(this);
            dot.setBackground(shape(palette.error(), 6, palette.surface()));
            FrameLayout.LayoutParams marker = new FrameLayout.LayoutParams(dp(10), dp(10), Gravity.TOP | Gravity.END);
            marker.topMargin = dp(7);
            marker.setMarginEnd(dp(7));
            bell.addView(dot, marker);
        }
        brand.addView(bell, new LinearLayout.LayoutParams(dp(48), dp(48)));

        space(body.content, 11);
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        hero.setMinimumHeight(dp(116));
        hero.setPadding(dp(4), dp(8), dp(10), dp(16));
        hero.setBackground(new HomeArt(palette));
        body.content.addView(hero, new LinearLayout.LayoutParams(-1, -2));
        int hour = java.time.LocalTime.now().getHour();
        String greeting = hour < 11 ? "早上好" : hour < 14 ? "中午好" : hour < 19 ? "下午好" : "晚上好";
        text(hero, greeting, 25, palette.ink(), true);
        space(hero, 4);
        text(hero, "坚持一点，今天也在向更好的自己靠近。", 14, palette.muted(), false);

        LinearLayout week = homeCard(22, 20);
        LinearLayout title = row(week);
        title.addView(icon(R.drawable.ic_calendar, palette.primary()), new LinearLayout.LayoutParams(dp(21), dp(21)));
        TextView weekTitle = label("本周训练", 18, palette.ink(), true);
        weekTitle.setPadding(dp(8), 0, 0, 0);
        weighted(title, weekTitle);
        MaterialButton recordsLink = buttons.create("查看记录 ›", Style.TEXT, () -> openHistory(Page.HOME));
        GuardianTypography.apply(recordsLink, 13, false);
        recordsLink.setPadding(dp(4), 0, 0, 0);
        title.addView(recordsLink, new LinearLayout.LayoutParams(-2, dp(42)));

        LocalDate today = LocalDate.now();
        LocalDate monday = today.minusDays(today.getDayOfWeek().getValue() - 1L);
        long[] daily = new long[7];
        long total = 0, longest = 0;
        int count = 0;
        for (LogRecord record : model.records) {
            LocalDate date = LocalDate.parse(record.date());
            if (date.isBefore(monday) || date.isAfter(today)) continue;
            int day = (int)(date.toEpochDay() - monday.toEpochDay());
            daily[day] += Math.min(record.total(), Long.MAX_VALUE - daily[day]);
            total += Math.min(record.total(), Long.MAX_VALUE - total);
            longest = Math.max(longest, record.longest());
            count++;
        }
        LinearLayout metrics = row(week);
        metrics.setGravity(Gravity.CENTER_VERTICAL);
        weekMetric(metrics, count + " 次", "训练次数");
        weekDivider(metrics);
        weekMetric(metrics, total < 60_000 ? total / 1000 + " 秒" : total / 60_000 + " 分钟", "有效时长");
        weekDivider(metrics);
        weekMetric(metrics, longest < 60_000 ? longest / 1000 + " 秒"
                : longest / 60_000 + " 分 " + longest / 1000 % 60 + " 秒", "最长持续");

        if (count == 0) {
            TextView noData = label("本周还没有记录 · 查看趋势", 13, palette.muted(), false);
            noData.setGravity(Gravity.CENTER);
            noData.setFocusable(true);
            noData.setOnClickListener(view -> showTrend());
            week.addView(noData, new LinearLayout.LayoutParams(-1, dp(68)));
        } else {
            HomeArt.WeekLine line = new HomeArt.WeekLine(this, daily, today.getDayOfWeek().getValue(), palette);
            line.setContentDescription("查看记录趋势");
            line.setFocusable(true);
            line.setOnClickListener(view -> showTrend());
            week.addView(line, new LinearLayout.LayoutParams(-1, dp(68)));
        }
        String buttonLabel = switch (model.timer.state) {
            case IDLE -> "开始训练";
            case RUNNING -> "返回计时";
            case PAUSED -> "继续训练";
            case REVIEW -> "继续填写记录";
        };
        MaterialButton start = buttons.full(week, buttonLabel, Style.PRIMARY, () -> {
            origin = Page.HOME;
            go(Page.TIMER);
        });
        GuardianTypography.apply(start, 18, true);
        start.setMinHeight(dp(58));
        start.setIconResource(model.timer.state == SessionTimer.State.REVIEW ? R.drawable.ic_record : R.drawable.ic_play);
        start.setIconSize(dp(22));
        start.setBackgroundTintList(null);
        int startColor = theme == GuardianTheme.LAVENDER ? 0xff986bf5 : ColorUtils.blendARGB(palette.primary(), palette.soft(), .23f);
        int endColor = theme == GuardianTheme.LAVENDER ? 0xff5739ce : palette.primary();
        start.setBackground(new RippleDrawable(ColorStateList.valueOf(0x30ffffff),
                gradient(28, startColor, endColor), null));
        start.setElevation(dp(3));

        LinearLayout shortcuts = row(body.content);
        homeShortcut(shortcuts, R.drawable.ic_edit, "手动记录", () -> {
            origin = Page.HOME;
            openForm(null, false);
        });
        homeShortcut(shortcuts, R.drawable.ic_history, "历史记录", () -> openHistory(Page.HOME));
        homeShortcut(shortcuts, R.drawable.ic_download, "导出记录", this::exportOptions);
        homeShortcut(shortcuts, R.drawable.ic_settings, "训练设置", this::showTrainingSettings);
        space(body.content, 14);

        LinearLayout tip = homeCard(18, 16);
        LinearLayout tipRow = row(tip);
        tipRow.setGravity(Gravity.TOP);
        FrameLayout symbol = new FrameLayout(this);
        symbol.setBackground(shape(palette.soft(), 10, Color.TRANSPARENT));
        symbol.addView(icon(R.drawable.ic_tip, palette.primary()),
                new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        tipRow.addView(symbol, new LinearLayout.LayoutParams(dp(35), dp(35)));
        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams copySpace = new LinearLayout.LayoutParams(0, -2, 1);
        copySpace.setMarginStart(dp(10));
        tipRow.addView(copy, copySpace);
        text(copy, "今日小贴士", 16, palette.ink(), true);
        space(copy, 3);
        String advice = dailyTip();
        text(copy, advice, 14, palette.muted(), false);
        ImageView chevron = icon(R.drawable.ic_chevron_left, palette.ink());
        chevron.setRotation(180);
        LinearLayout.LayoutParams arrowSpace = new LinearLayout.LayoutParams(dp(16), dp(16));
        arrowSpace.gravity = Gravity.CENTER_VERTICAL;
        tipRow.addView(chevron, arrowSpace);
        tip.setFocusable(true);
        tip.setOnClickListener(view -> {
            GuardianSheet detail = new GuardianSheet(this, "今日小贴士");
            text(detail.content, advice, 16, palette.ink(), false);
            showSheet(detail);
        });
    }

    private LinearLayout homeCard(int radius, int padding) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(padding), dp(padding), dp(padding), dp(padding));
        card.setBackground(shape(ColorUtils.blendARGB(palette.surface(), palette.background(), .34f),
                radius, palette.surface()));
        card.setElevation(dp(2));
        LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(-1, -2);
        dimensions.bottomMargin = dp(14);
        body.content.addView(card, dimensions);
        return card;
    }

    private GradientDrawable gradient(int radius, int start, int end) {
        GradientDrawable background = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
        background.setCornerRadius(dp(radius));
        return background;
    }

    private void weekMetric(LinearLayout parent, String value, String title) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setMinimumHeight(dp(75));
        weighted(parent, column);
        TextView number = text(column, value, 22, palette.ink(), true);
        SpannableString formatted = new SpannableString(value);
        for (int i = 0; i < value.length(); i++) {
            if (!Character.isDigit(value.charAt(i))) formatted.setSpan(new RelativeSizeSpan(.62f),
                    i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        number.setText(formatted);
        number.setGravity(Gravity.CENTER);
        text(column, title, 12, palette.muted(), false).setGravity(Gravity.CENTER);
    }

    private void weekDivider(LinearLayout parent) {
        View bar = new View(this);
        bar.setBackgroundColor(palette.outline());
        parent.addView(bar, new LinearLayout.LayoutParams(dp(1), dp(30)));
    }

    private void homeShortcut(LinearLayout parent, int image, String title, Runnable open) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setMinimumHeight(dp(88));
        tile.setPadding(dp(2), dp(7), dp(2), dp(7));
        tile.setBackground(buttons.ripple(palette.surface(), 16, palette.outline()));
        tile.setContentDescription(title);
        tile.setFocusable(true);
        tile.setOnClickListener(view -> open.run());
        tile.addView(icon(image, palette.primary()), new LinearLayout.LayoutParams(dp(23), dp(23)));
        space(tile, 5);
        TextView caption = text(tile, title, 12, palette.ink(), true);
        caption.setGravity(Gravity.CENTER);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams dimensions = new LinearLayout.LayoutParams(0, -2, 1);
        if (parent.getChildCount() > 0) dimensions.setMarginStart(dp(8));
        parent.addView(tile, dimensions);
    }

    private void openHistory(Page from) {
        historyOrigin = from;
        filterHistory = false;
        go(Page.HISTORY);
    }

    private void openNotificationSettings() {
        Intent settings = android.os.Build.VERSION.SDK_INT >= 26
                ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
        startActivity(settings);
    }

    private void showTrainingSettings() {
        if (sheetShowing()) return;
        GuardianSheet options = new GuardianSheet(this, "训练设置");
        buttons.full(options.content, "计时小指南", Style.TONAL, () -> {
            options.dismiss();
            showGuide();
        }).setIconResource(R.drawable.ic_tip);
        buttons.full(options.content, "通知设置", Style.TONAL, () -> {
            options.dismiss();
            openNotificationSettings();
        }).setIconResource(R.drawable.ic_bell);
        buttons.full(options.content, "主题外观", Style.TONAL, () -> {
            options.dismiss();
            go(Page.THEMES);
        }).setIconResource(R.drawable.ic_palette);
        showSheet(options);
    }

    private void showTrend() {
        if (sheetShowing()) return;
        GuardianSheet trend = new GuardianSheet(this, "记录趋势");
        showTrendData(trend.content);
        showSheet(trend);
    }

    private void showTrendData(LinearLayout stats) {
        stats.removeAllViews();
        buttons.segmented(stats, "近 7 天", "近 30 天", trendDays == 30, longRange -> {
            trendDays = longRange ? 30 : 7;
            showTrendData(stats);
        });
        space(stats, 12);
        buttons.segmented(stats, "有效时长", "最长连续", longestTrend, longest -> {
            longestTrend = longest;
            showTrendData(stats);
        });
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(trendDays - 1L);
        Map<String, List<LogRecord>> grouped = new HashMap<>();
        List<LogRecord> recent = new ArrayList<>();
        for (LogRecord record : model.records) {
            if (record.date().compareTo(from.toString()) < 0 || record.date().compareTo(today.toString()) > 0) continue;
            recent.add(record);
            grouped.computeIfAbsent(record.date(), ignored -> new ArrayList<>()).add(record);
        }
        LinearLayout summary = row(stats);
        timerMetric(summary, "记录次数").setText(recent.size() + " 次");
        timerMetric(summary, "单次有效时长中位数").setText(recent.isEmpty() ? "—" :
                time(median(recent.stream().mapToLong(LogRecord::total).sorted().toArray())));
        if (recent.isEmpty()) {
            text(stats, "这个区间还没有记录。", 14, palette.muted(), false);
        } else {
            List<GuardianTrend.Day> points = new ArrayList<>();
            int active = -1, latest = 0;
            for (int i = 0; i < trendDays; i++) {
                LocalDate date = from.plusDays(i);
                List<LogRecord> rows = grouped.getOrDefault(date.toString(), java.util.Collections.emptyList());
                if (!rows.isEmpty()) latest = i;
                if (date.equals(trendDate)) active = i;
                points.add(new GuardianTrend.Day(date,
                        median(rows.stream().mapToLong(r -> longestTrend ? r.longest() : r.total()).sorted().toArray()), rows.size()));
            }
            TextView selection = label("", 13, palette.muted(), false);
            selection.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            GuardianTrend chart = new GuardianTrend(this, points, active < 0 ? latest : active, palette, position -> {
                GuardianTrend.Day point = points.get(position);
                trendDate = point.date();
                String data = point.count() == 0 ? "没有记录" : time(point.millis()) + " · " + point.count() + " 条记录";
                selection.setText(point.date().format(RECORD_DATE) + " · " + data);
            });
            stats.addView(chart, new LinearLayout.LayoutParams(-1, dp(166)));
            LinearLayout detailRow = row(stats);
            weighted(detailRow, selection);
            buttons.arrow(detailRow, "前一天", false,
                    () -> chart.select((int)(trendDate.toEpochDay() - from.toEpochDay()) - 1))
                    .setIconResource(R.drawable.ic_chevron_left);
            buttons.arrow(detailRow, "后一天", true,
                    () -> chart.select((int)(trendDate.toEpochDay() - from.toEpochDay()) + 1))
                    .setIconResource(R.drawable.ic_chevron_left);
            chart.select(active < 0 ? latest : active);
        }
    }

    private String dailyTip() {
        String day = LocalDate.now().toString();
        var prefs = getPreferences(MODE_PRIVATE);
        int index = prefs.getInt("tip_index", -1);
        if (!day.equals(prefs.getString("tip_day", "")) || index < 0 || index >= TIPS.length) {
            index = java.util.concurrent.ThreadLocalRandom.current().nextInt(TIPS.length);
            prefs.edit().putString("tip_day", day).putInt("tip_index", index).apply();
        }
        return TIPS[index];
    }

    private static long median(long[] sorted) {
        if (sorted.length == 0) return 0;
        int middle = sorted.length / 2;
        return sorted.length % 2 == 1 ? sorted[middle]
                : sorted[middle - 1] + (sorted[middle] - sorted[middle - 1]) / 2;
    }

    private void showGuide() {
        if (sheetShowing()) return;
        GuardianSheet guide = new GuardianSheet(this, "计时小指南");
        text(guide.content, "观察自己的感受，想放慢时主动暂停。", 14, palette.ink(), false);
        guide.content.addView(new TrainingGuide(this, palette), new LinearLayout.LayoutParams(-1, dp(156)));
        text(guide.content, "等感受回到可控区，缓下来后再继续。阅读指南时保持当前计时状态。", 14, palette.muted(), false);
        buttons.full(guide.actions, "关闭指南", Style.PRIMARY, guide::dismiss);
        showSheet(guide);
    }

    private void timerNotice() {
        if (model.timer.state == SessionTimer.State.IDLE) return;
        TimerNotice.show(this);
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                && !getPreferences(MODE_PRIVATE).getBoolean("notification_requested", false)) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("notification_requested", true).apply();
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    private boolean openFromNotice() {
        if (!visible || model == null || model.timer == null || writing) return false;
        String action = getIntent().getAction();
        boolean timer = TimerNotice.OPEN_TIMER.equals(action);
        boolean saved = GuardianNotices.OPEN_RECORD.equals(action);
        if (!timer && !saved && !GuardianNotices.OPEN_EXPORT.equals(action)) return false;
        getIntent().setAction(null);
        if (page == Page.FORM) {
            if (renderedPage == Page.FORM) captureForm();
            render();
        } else if (timer) {
            origin = Page.HOME;
            go(Page.TIMER);
        } else if (saved) {
            String id = getIntent().getStringExtra(GuardianNotices.RECORD_ID);
            for (LogRecord record : model.records) {
                if (!record.id().equals(id)) continue;
                detail = record;
                origin = Page.CALENDAR;
                selected = LocalDate.parse(record.date());
                month = YearMonth.from(selected);
                go(Page.DETAIL);
                return true;
            }
            openHistory(Page.HOME);
        } else {
            go(Page.SETTINGS);
            exportOptions();
        }
        return true;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        openFromNotice();
    }

    private void calendar() {
        LinearLayout title = row(body.content);
        weighted(title, label("日历", 24, palette.ink(), true));
        title.addView(buttons.create("全部记录", Style.TEXT, () -> openHistory(Page.CALENDAR)));
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(-1, -2);
        int insetDp = Math.round(safeInsets.top / getResources().getDisplayMetrics().density);
        int extraTop = Math.max(0, Math.min(16, insetDp - 26));
        panelParams.topMargin = dp(16 - Math.min(10, extraTop));
        body.content.addView(panel, panelParams);
        monthPanel = panel;
        LinearLayout bar = row(panel);
        LocalDate today = LocalDate.now();
        YearMonth currentMonth = YearMonth.from(today);
        MaterialButton monthTitle = buttons.create(month.getYear() + "年" + month.getMonthValue() + "月", Style.TEXT,
                () -> pickMonth(month, this::switchMonth));
        monthTitle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        monthTitle.setPaddingRelative(0, monthTitle.getPaddingTop(), 0, monthTitle.getPaddingBottom());
        monthTitle.setTextColor(palette.ink());
        monthTitle.setIconTint(ColorStateList.valueOf(palette.muted()));
        monthTitle.setIconResource(R.drawable.ic_chevron_down);
        monthTitle.setIconSize(dp(24));
        monthTitle.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_END);
        GuardianTypography.apply(monthTitle, 20, true);
        weighted(bar, monthTitle);
        buttons.arrow(bar, "上个月", false, () -> switchMonth(month.minusMonths(1)))
                .setEnabled(month.isAfter(YearMonth.of(GuardianDatePicker.FIRST_YEAR, 1)));
        bar.addView(new View(this), new LinearLayout.LayoutParams(dp(16), 1));
        buttons.arrow(bar, "下个月", true, () -> switchMonth(month.plusMonths(1)))
                .setEnabled(month.isBefore(currentMonth));
        LinearLayout weekdays = row(panel);
        for (String day : new String[]{"一", "二", "三", "四", "五", "六", "日"}) {
            TextView cell = label(day, 12, palette.muted(), false);
            cell.setMinHeight(dp(40 - Math.max(0, extraTop - 10)));
            cell.setGravity(Gravity.CENTER);
            weighted(weekdays, cell);
        }
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        LinearLayout week = null;
        for (int i = 0; i < offset + month.lengthOfMonth(); i++) {
            if (i % 7 == 0) week = row(panel);
            if (i < offset) {
                blankDay(week);
                continue;
            }
            LocalDate date = month.atDay(i - offset + 1);
            boolean has = model.records.stream().anyMatch(r -> r.date().equals(date.toString()));
            boolean available = !date.isAfter(today);
            boolean current = date.equals(today);
            boolean chosen = date.equals(selected);
            int dayColor = !available ? palette.disabledText()
                    : current ? palette.onPrimary() : chosen ? palette.primary() : palette.ink();
            TextView cell = GuardianTypography.dayNumber(this, Integer.toString(date.getDayOfMonth()),
                    dayColor, current || chosen);
            if (current || chosen) {
                int fill = current ? palette.primary() : Color.TRANSPARENT;
                int border = current ? Color.TRANSPARENT : palette.primary();
                cell.setBackground(shape(fill, 10, border));
            }
            FrameLayout day = new FrameLayout(this);
            day.setMinimumHeight(dimension(R.dimen.pg_touch_min));
            day.setBackground(buttons.ripple(Color.TRANSPARENT, 18, Color.TRANSPARENT));
            day.addView(cell, new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER));
            day.setContentDescription(date + (current ? " 今天" : "") + (has ? " 已记录" : ""));
            day.setSelected(chosen);
            day.setEnabled(available);
            if (day.isEnabled()) {
                day.setFocusable(true);
                day.setOnClickListener(v -> selectDate(date));
            }
            cell.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            if (has) {
                View mark = calendarMark(current ? palette.onPrimary() : palette.primary(), false);
                FrameLayout.LayoutParams markPosition = new FrameLayout.LayoutParams(
                        dp(RECORD_MARK_WIDTH_DP), dp(RECORD_MARK_HEIGHT_DP), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                markPosition.bottomMargin = dp(9);
                day.addView(mark, markPosition);
            }
            weighted(week, day);
            if (i == offset + month.lengthOfMonth() - 1) {
                for (int blank = i % 7; blank < 6; blank++) blankDay(week);
            }
        }
        LinearLayout legend = row(panel);
        LinearLayout markers = new LinearLayout(this);
        markers.setGravity(Gravity.CENTER_VERTICAL);
        weighted(legend, markers);
        addLegendMarker(markers, "已记录", false);
        addLegendMarker(markers, "今天", true);
        MaterialButton todayAction = buttons.create("回到今天", Style.TEXT, () -> selectDate(LocalDate.now()));
        GuardianTypography.apply(todayAction, 14, true);
        todayAction.setMinWidth(0);
        todayAction.setMinimumWidth(0);
        todayAction.setPaddingRelative(0, todayAction.getPaddingTop(), 0, todayAction.getPaddingBottom());
        legend.addView(todayAction);
        if (dp(getResources().getConfiguration().screenWidthDp) - 2 * pageGutter < dp(7 * 48)) {
            buttons.full(panel, "按天选择", Style.TEXT, this::chooseDayFromList);
        }
        divider(body.content, 2, 0);
        LinearLayout dateHeader = row(body.content);
        spaceBefore(dateHeader, 12);
        weighted(dateHeader, label(selected.format(DateTimeFormatter.ofPattern("M月d日 · EEEE", Locale.CHINA)),
                18, palette.ink(), true));
        if (selected.equals(today)) dateHeader.addView(label("今天", 12, palette.muted(), false));
        space(body.content, 16);
        boolean any = false;
        for (LogRecord r : model.records) {
            if (r.date().equals(selected.toString())) { recordCard(r); any = true; }
        }
        if (!any) {
            LinearLayout empty = card(body.content);
            empty.setMinimumHeight(dp(84));
            empty.setOrientation(LinearLayout.HORIZONTAL);
            empty.setBackground(shape(palette.soft(), 16, Color.TRANSPARENT));
            empty.setGravity(Gravity.CENTER_VERTICAL);
            empty.addView(icon(R.drawable.ic_calendar, palette.onSoft()),
                    new LinearLayout.LayoutParams(dp(24), dp(24)));
            LinearLayout copy = settingsText(empty);
            LinearLayout.LayoutParams copySpace = (LinearLayout.LayoutParams) copy.getLayoutParams();
            copySpace.setMarginStart(dp(17));
            copy.setLayoutParams(copySpace);
            text(copy, selected.equals(today) ? "今天还没有记录" : "这一天还没有记录", 16, palette.onSoft(), true);
            text(copy, "随时开始，也可以手动补录。", 12, palette.onSoft(), false);
        }
        MaterialButton manual = buttons.full(actions(), "手动记录", Style.TEXT, () -> {
            origin = page;
            openForm(null, false);
        });
        manual.setIconResource(R.drawable.ic_add);
    }

    private void addLegendMarker(LinearLayout legend, String title, boolean today) {
        View marker = calendarMark(palette.primary(), today);
        LinearLayout.LayoutParams markSpace = new LinearLayout.LayoutParams(
                dp(today ? 12 : RECORD_MARK_WIDTH_DP), dp(today ? 12 : RECORD_MARK_HEIGHT_DP));
        markSpace.setMarginStart(legend.getChildCount() == 0 ? 0 : dp(12));
        markSpace.setMarginEnd(dp(6));
        legend.addView(marker, markSpace);
        legend.addView(label(title, 12, palette.muted(), false));
    }

    private View calendarMark(int color, boolean today) {
        View marker = new View(this);
        marker.setBackground(shape(color, today ? 3 : 1, Color.TRANSPARENT));
        marker.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return marker;
    }

    private void chooseDayFromList() {
        LocalDate today = LocalDate.now();
        int days = month.equals(YearMonth.from(today)) ? today.getDayOfMonth() : month.lengthOfMonth();
        String[] labels = new String[days];
        for (int day = 1; day <= days; day++) labels[day - 1] = month.getMonthValue() + "月" + day + "日";
        show(new MaterialAlertDialogBuilder(this).setTitle("选择日期").setItems(labels,
                (window, index) -> selectDate(month.atDay(index + 1))).setNegativeButton("取消", null));
    }

    private void selectDate(LocalDate date) {
        selected = date;
        month = YearMonth.from(date);
        render();
    }

    private void switchMonth(YearMonth target) {
        if (target.getYear() >= GuardianDatePicker.FIRST_YEAR && !target.isAfter(YearMonth.now())) {
            selectDate(target.equals(YearMonth.now()) ? LocalDate.now() : target.atDay(1));
        }
    }

    private void history() {
        heading("历史记录");
        space(body.content, 26);
        buttons.segmented(body.content, "全部记录", "按月份筛选", filterHistory, monthly -> {
            filterHistory = monthly;
            refreshHistoryFilter();
        });
        if (filterHistory) {
            MaterialButton monthRow = buttons.full(body.content, historyMonth.format(MONTH_LABEL) + " · 更改",
                    Style.TEXT, () -> pickMonth(historyMonth, value -> {
                        historyMonth = value;
                        refreshHistoryFilter();
                    }));
            monthRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            monthRow.setIconResource(R.drawable.ic_calendar);
        }
        String selectedMonth = filterHistory ? historyMonth.toString() : null;
        String last = null;
        for (LogRecord record : model.records) {
            if (selectedMonth != null && !record.date().startsWith(selectedMonth)) continue;
            if (!record.date().equals(last)) {
                space(body.content, last == null ? 24 : 12);
                TextView date = text(body.content, LocalDate.parse(record.date()).format(RECORD_DATE),
                        16, palette.ink(), true);
                space(body.content, 14);
                ViewCompat.setAccessibilityHeading(date, true);
            }
            last = record.date();
            recordCard(record);
        }
        if (last == null) empty("暂无记录");
        buttons.full(actions(), "添加记录", Style.PRIMARY, () -> {
            origin = page;
            openForm(null, false);
        }).setIconResource(R.drawable.ic_add);
    }

    private void refreshHistoryFilter() {
        body.scroll.scrollTo(0, 0);
        render();
    }

    private void pickMonth(YearMonth initial, java.util.function.Consumer<YearMonth> receive) {
        if (sheetShowing()) return;
        sheet = GuardianDatePicker.chooseMonth(this, initial, receive);
    }

    private void recordCard(LogRecord record) {
        LinearLayout card = card(body.content);
        card.setMinimumHeight(dp(112));
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(buttons.ripple(palette.surface(), 16, Color.TRANSPARENT));
        LinearLayout metadata = row(card);
        weighted(metadata, label(recordTime(record) + " · " + recordSource(record)
                + (record.edited() ? " · 已编辑" : ""), 14, palette.muted(), false));
        TextView feeling = label(record.feelingLabel(), 12, palette.onSoft(), false);
        feeling.setGravity(Gravity.CENTER);
        feeling.setMinHeight(dp(26));
        feeling.setPadding(dp(12), 0, dp(12), 0);
        feeling.setBackground(shape(palette.soft(), 13, Color.TRANSPARENT));
        metadata.addView(feeling, new LinearLayout.LayoutParams(-2, -2));
        ImageView arrow = icon(R.drawable.ic_chevron_left, palette.muted());
        arrow.setRotation(180);
        LinearLayout.LayoutParams arrowSpace = new LinearLayout.LayoutParams(dp(20), dp(20));
        arrowSpace.setMarginStart(dp(8));
        metadata.addView(arrow, arrowSpace);
        space(card, 6);
        metrics(card, record.total(), record.longest(), record.pauses());
        card.setFocusable(true);
        card.setOnClickListener(v -> { origin = page; detail = record; go(Page.DETAIL); });
    }

    private void metrics(LinearLayout parent, long total, long longest, int pauses) {
        LinearLayout strip = row(parent);
        metric(strip, "有效时长", time(total));
        metricDivider(strip);
        metric(strip, "最长连续", time(longest));
        metricDivider(strip);
        metric(strip, "暂停次数", getString(R.string.pause_count, pauses));
    }

    private void metricDivider(LinearLayout strip) {
        View separator = new View(this);
        separator.setBackgroundColor(palette.outline());
        strip.addView(separator, new LinearLayout.LayoutParams(dp(1), dp(44)));
    }

    private void metric(LinearLayout row, String title, String value) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        weighted(row, column);
        text(column, title, 12, palette.muted(), false).setGravity(Gravity.CENTER);
        TextView number = text(column, value, 22, palette.ink(), true);
        number.setGravity(Gravity.CENTER);
        number.setFontFeatureSettings("tnum");
    }

    private static String recordTime(LogRecord record) {
        return RECORD_TIME.format(Instant.ofEpochMilli(record.created()).atZone(ZoneId.systemDefault()));
    }

    private static String recordSource(LogRecord record) {
        return switch (record.source()) {
            case "TIMER" -> "计时";
            case "IMPORT" -> "导入";
            default -> "手动";
        };
    }

    private void timerPage() {
        SessionTimer timer = model.timer;
        heading("训练计时");
        body.toolbar.addView(buttons.create("小指南", Style.TEXT, this::showGuide));
        LinearLayout clocks = new LinearLayout(this);
        clocks.setOrientation(LinearLayout.VERTICAL);
        body.content.addView(clocks, new LinearLayout.LayoutParams(-1, -2));
        clocks.setGravity(Gravity.CENTER_HORIZONTAL);
        text(clocks, "有效总时长", 14, palette.muted(), false).setGravity(Gravity.CENTER);
        timerTotal = text(clocks, "", 34, palette.ink(), true);
        timerTotal.setGravity(Gravity.CENTER);
        timerTotal.setFontFeatureSettings("tnum");
        LinearLayout dial = new LinearLayout(this);
        dial.setOrientation(LinearLayout.VERTICAL);
        dial.setGravity(Gravity.CENTER);
        Configuration configuration = getResources().getConfiguration();
        boolean compact = configuration.screenHeightDp < 690 || configuration.orientation == Configuration.ORIENTATION_LANDSCAPE;
        boolean largeText = configuration.fontScale >= 1.3f;
        int diameter = dp(compact ? 192 : 232);
        dial.setMinimumHeight(largeText ? 0 : diameter);
        TimerRing ring = largeText ? null : new TimerRing(palette, dp(4));
        if (ring != null) dial.setBackground(ring);
        LinearLayout.LayoutParams dialParams = new LinearLayout.LayoutParams(largeText ? -1 : diameter, -2);
        dialParams.topMargin = dp(compact ? 24 : 52);
        dialParams.bottomMargin = dp(compact ? 20 : 34);
        clocks.addView(dial, dialParams);
        text(dial, "当前连续时长", 14, palette.muted(), false).setGravity(Gravity.CENTER);
        timerSegment = text(dial, "", 56, palette.ink(), true);
        timerSegment.setGravity(Gravity.CENTER);
        timerSegment.setFontFeatureSettings("tnum");
        space(dial, 24);
        TextView status = label("", 12, palette.onSoft(), true);
        status.setGravity(Gravity.CENTER);
        status.setMinWidth(dp(104));
        status.setMinHeight(dp(30));
        status.setPadding(dp(12), 0, dp(12), 0);
        status.setBackground(shape(palette.soft(), 14, Color.TRANSPARENT));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        dial.addView(status, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout stats = row(clocks);
        timerLongest = timerMetric(stats, "最长连续");
        View gap = new View(this);
        stats.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
        TextView pauses = timerMetric(stats, "暂停次数");

        MaterialButton control = buttons.create("", Style.LARGE);
        LinearLayout.LayoutParams controlParams = new LinearLayout.LayoutParams(-1, -2);
        actions().addView(control, controlParams);

        MaterialButton finish = buttons.full(actions(), "结束训练", Style.OUTLINE, this::finishTraining);
        finish.setIconResource(R.drawable.ic_stop);
        spaceBefore(finish, 12);

        space(body.content, compact ? 16 : 24);
        text(body.content, "休息不计入有效时长", 14, palette.muted(), false).setGravity(Gravity.CENTER);
        TextView interrupted = text(body.content, "计时已自动暂停，已保留结算时间。", 14, palette.muted(), false);
        interrupted.setGravity(Gravity.CENTER);
        Runnable updateControls = () -> {
            updateRingProgress(ring, timer.state == SessionTimer.State.RUNNING);
            timerSegment.setTranslationY(timer.state == SessionTimer.State.PAUSED ? -dp(14) : 0);
            timerSegment.setTextScaleX(timer.state == SessionTimer.State.PAUSED ? 1.12f : 1f);
            status.setText(switch (timer.state) {
                case IDLE -> "准备开始";
                case RUNNING -> "计时中";
                case PAUSED -> "已暂停";
                case REVIEW -> "待保存";
            });
            control.setText(switch (timer.state) {
                case RUNNING -> "暂停";
                case PAUSED -> "继续";
                case IDLE, REVIEW -> "开始";
            });
            control.setIconResource(timer.state == SessionTimer.State.RUNNING ? R.drawable.ic_pause : R.drawable.ic_play);
            finish.setVisibility(timer.state == SessionTimer.State.RUNNING || timer.state == SessionTimer.State.PAUSED
                    ? View.VISIBLE : View.INVISIBLE);
            interrupted.setVisibility(timer.interrupted ? View.VISIBLE : View.GONE);
            pauses.setText(getString(R.string.pause_count, timer.pauses));
            handler.removeCallbacks(ticker);
            ticker.run();
        };
        control.setOnClickListener(view -> {
            long now = SystemClock.elapsedRealtime();
            if (timer.state == SessionTimer.State.RUNNING) timer.pause(now);
            else timer.start(now, LocalDate.now().toString(), UUID.randomUUID().toString());
            model.draft();
            timerNotice();
            updateControls.run();
        });
        updateControls.run();
    }

    private void updateRingProgress(TimerRing ring, boolean running) {
        stopRingProgress();
        if (ring == null) return;
        if (!running || Settings.Global.getFloat(
                getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return;

        activeTimerRing = ring;
        Choreographer.getInstance().postFrameCallback(ringFrame);
    }

    private void drawTimerRing(long frameTimeNanos) {
        if (activeTimerRing == null) return;
        long segment = model.timer.segment(SystemClock.elapsedRealtime());
        activeTimerRing.setElapsedTime(segment);
        Choreographer.getInstance().postFrameCallback(ringFrame);
    }

    private void stopRingProgress() {
        if (activeTimerRing == null) return;
        Choreographer.getInstance().removeFrameCallback(ringFrame);
        activeTimerRing.setSweep(0f);
        activeTimerRing = null;
    }

    private static final class TimerRing extends GradientDrawable {
        private static final long MINUTE_MILLIS = 60_000L;
        private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float sweep;

        TimerRing(GuardianTheme.Palette palette, int width) {
            setShape(OVAL);
            setColor(palette.background());
            setStroke(width, palette.outline());
            highlight.setColor(palette.primary());
            highlight.setStyle(Paint.Style.STROKE);
            highlight.setStrokeWidth(width);
            highlight.setStrokeCap(Paint.Cap.ROUND);
        }

        void setElapsedTime(long elapsed) {
            long elapsedInMinute = elapsed % MINUTE_MILLIS;
            setSweep(elapsedInMinute * (360f / MINUTE_MILLIS));
        }

        void setSweep(float degrees) {
            if (sweep == degrees) return;
            sweep = degrees;
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            super.draw(canvas);
            if (sweep <= 0f) return;
            Rect bounds = getBounds();
            float inset = highlight.getStrokeWidth() / 2f;
            float left = bounds.left + inset;
            float top = bounds.top + inset;
            float right = bounds.right - inset;
            float bottom = bounds.bottom - inset;
            canvas.drawArc(left, top, right, bottom, -90f, sweep, false, highlight);
        }
    }

    private void finishTraining() {
        if (!model.timer.finish(SystemClock.elapsedRealtime())) {
            toast("请至少连续训练 1 秒后再结束。");
            return;
        }
        model.draft();
        timerNotice();
        openForm(null, true);
    }

    private TextView timerMetric(LinearLayout row, String title) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setMinimumHeight(dp(84));
        tile.setPadding(dp(8), dp(9), dp(8), dp(9));
        tile.setBackground(shape(palette.surface(), 16, Color.TRANSPARENT));
        weighted(row, tile);
        text(tile, title, 12, palette.muted(), false).setGravity(Gravity.CENTER);
        space(tile, 5);
        TextView value = text(tile, "", 24, palette.ink(), true);
        value.setGravity(Gravity.CENTER);
        value.setFontFeatureSettings("tnum");
        return value;
    }

    private static final class Form {
        LocalDate date;
        Instant manualCreated;
        String total, longest, pauses, feeling, saveId;
        LogRecord previous;
        Metrics timerMetrics;

        boolean timed() { return timerMetrics != null; }
    }
    private record Metrics(long total, long longest, int pauses) {}
    private NumberField totalInput, longestInput, pausesInput;

    private static final class InvalidMetrics extends IllegalArgumentException {
        final int index;

        InvalidMetrics(int index, String message) {
            super(message);
            this.index = index;
        }
    }

    private void openForm(LogRecord previous, boolean timer) {
        form = new Form();
        form.previous = previous;
        if (previous == null && !timer) form.manualCreated = Instant.now();
        if (timer) form.timerMetrics = originalTimerMetrics();
        form.saveId = previous == null ? (timer ? model.timer.id : UUID.randomUUID().toString()) : previous.id();
        form.date = previous != null ? LocalDate.parse(previous.date())
                : timer ? LocalDate.parse(model.timer.date)
                : origin == Page.CALENDAR ? selected : LocalDate.now();
        form.total = previous == null ? "" : Long.toString(previous.total() / 1000);
        form.longest = previous == null ? "" : Long.toString(previous.longest() / 1000);
        form.pauses = previous == null ? "" : Integer.toString(previous.pauses());
        form.feeling = previous == null ? null : previous.feeling();
        totalInput = longestInput = pausesInput = null;
        go(Page.FORM);
    }

    private void formPage() {
        heading(form.previous != null ? "编辑记录" : form.timed() ? "确认记录" : "手动记录");
        totalInput = longestInput = pausesInput = null;
        String dateLabel = form.date.toString();
        if (form.manualCreated != null) {
            dateLabel += " " + RECORD_TIME.format(form.manualCreated.atZone(ZoneId.systemDefault()));
        }
        dateRow(body.content, dateLabel, "日期 " + dateLabel, palette.surface(), false, 56,
                () -> pick(form.date, date -> {
                    captureForm();
                    form.date = date;
                    if (form.manualCreated != null) form.manualCreated = Instant.now();
                    render();
                }));
        space(body.content, form.timed() ? 16 : 10);
        if (form.timed()) {
            LinearLayout fields = card(body.content);
            fields.setMinimumHeight(dp(132));
            fields.setPadding(dp(16), dp(16), dp(16), 0);
            Metrics values = form.timerMetrics;
            metrics(fields, values.total(), values.longest(), values.pauses());
            divider(fields, 12, 0);
            buttons.full(fields, "修改计时数据", Style.TEXT, this::editTiming).setIconResource(R.drawable.ic_edit);
            space(body.content, 14);
        } else {
            totalInput = formFields.number(body.content, "有效总时长（秒）", form.total);
            longestInput = formFields.number(body.content, "最长连续时长（秒）", form.longest);
            pausesInput = formFields.number(body.content, "暂停次数（次）", form.pauses);
            space(body.content, 18);
        }
        text(body.content, "控制感受", 18, palette.ink(), true);
        space(body.content, 16);
        RadioGroup choices = new RadioGroup(this);
        Configuration config = getResources().getConfiguration();
        boolean stackChoices = config.fontScale >= 1.3f || config.screenWidthDp < 360;
        choices.setOrientation(stackChoices ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        body.content.addView(choices);
        for (int i = 0; i < FEELS.length; i++) {
            RadioButton choice = buttons.choice(FEELS[i]);
            choice.setId(View.generateViewId());
            choice.setTag(FEEL_CODES[i]);
            RadioGroup.LayoutParams params = new RadioGroup.LayoutParams(stackChoices ? -1 : 0, -2,
                    stackChoices ? 0 : 1);
            if (i > 0) {
                if (stackChoices) params.topMargin = dp(8);
                else params.setMarginStart(dp(10));
            }
            choices.addView(choice, params);
            if (FEEL_CODES[i].equals(form.feeling)) choices.check(choice.getId());
        }
        space(body.content, 12);
        text(body.content, "按本次整体感受选择。", 12, palette.muted(), false);
        MaterialButton save = buttons.full(actions(), "保存记录", Style.PRIMARY, this::save);
        save.setIconResource(R.drawable.ic_check);
        save.setMinHeight(dp(48));
        save.setMinimumHeight(dp(48));
        Runnable validate = () -> {
            boolean valid = form.timed() || checkedMetrics(totalInput, longestInput, pausesInput,
                    metricsOf(form.previous), false) != null;
            save.setEnabled(!writing && form.feeling != null && valid);
        };
        choices.setOnCheckedChangeListener((group, id) -> {
            View checked = group.findViewById(id);
            form.feeling = checked == null ? null : (String) checked.getTag();
            validate.run();
        });
        if (!form.timed()) {
            totalInput.watch(validate);
            longestInput.watch(validate);
            pausesInput.watch(validate);
        }
        validate.run();
    }

    private Metrics originalTimerMetrics() {
        SessionTimer timer = model.timer;
        return new Metrics(timer.total, timer.longest, timer.pauses);
    }

    private void editTiming() {
        if (writing || sheetShowing()) return;
        Metrics current = form.timerMetrics;
        GuardianSheet editor = new GuardianSheet(this, "修改计时数据");
        editor.frame(462, 16);
        String initialTotal = Long.toString(current.total() / 1000);
        String initialLongest = Long.toString(current.longest() / 1000);
        String initialPauses = Integer.toString(current.pauses());
        NumberField total = formFields.number(editor.content, "有效总时长（秒）", initialTotal);
        NumberField longest = formFields.number(editor.content, "最长连续时长（秒）", initialLongest);
        NumberField pauses = formFields.number(editor.content, "暂停次数（次）", initialPauses);
        editor.onCancelRequest(() -> {
            boolean changed = !total.value().equals(initialTotal) || !longest.value().equals(initialLongest)
                    || !pauses.value().equals(initialPauses);
            if (!changed) editor.dismiss();
            else if (dialog == null || !dialog.isShowing()) {
                show(new MaterialAlertDialogBuilder(this).setTitle("放弃未应用的修改？")
                        .setNegativeButton("继续编辑", null)
                        .setPositiveButton("放弃修改", (window, item) -> editor.dismiss()));
            }
        });
        buttons.full(editor.actions, "应用", Style.PRIMARY, () -> {
            Metrics validated = checkedMetrics(total, longest, pauses, originalTimerMetrics(), true);
            if (validated == null) return;
            form.timerMetrics = validated;
            editor.dismiss();
            render();
        });
        showSheet(editor);
    }

    private void captureForm() {
        if (page != Page.FORM || form == null || form.timed() || totalInput == null) return;
        form.total = totalInput.value();
        form.longest = longestInput.value();
        form.pauses = pausesInput.value();
    }

    private void save() {
        if (writing) return;
        captureForm();
        if (form.date.isAfter(LocalDate.now())) { toast("日期不能晚于今天。"); return; }
        if (form.feeling == null) { toast("请选择控制感受。"); return; }
        LogRecord previous = form.previous;
        Metrics original = metricsOf(previous);
        boolean timed = form.timed();
        Metrics values = timed ? form.timerMetrics
                : checkedMetrics(totalInput, longestInput, pausesInput, original, true);
        if (values == null) return;
        long now = System.currentTimeMillis();
        boolean metricsEdited = !values.equals(timed ? originalTimerMetrics() : original);
        boolean edited = previous != null
                ? previous.edited() || metricsEdited && previous.source().equals("TIMER")
                : timed && metricsEdited;
        long created = previous != null ? previous.created()
                : form.manualCreated != null ? form.manualCreated.toEpochMilli() : now;
        LogRecord record = new LogRecord(form.saveId, form.date.toString(), values.total(), values.longest(),
                values.pauses(), form.feeling, previous == null ? (timed ? "TIMER" : "MANUAL") : previous.source(),
                created, now,
                edited);
        writing = true;
        render();
        model.write(record, false, timed, () -> {
            writing = false;
            form = null;
            if (previous != null) { detail = record; go(Page.DETAIL); }
            else {
                if (timed) origin = Page.CALENDAR;
                selected = LocalDate.parse(record.date());
                month = YearMonth.from(selected);
                go(origin);
            }
            toast("已保存");
            if (timed) GuardianNotices.trainingSaved(this, record);
        }, this::writeFailed);
    }

    private static Metrics metricsOf(LogRecord record) {
        return record == null ? null : new Metrics(record.total(), record.longest(), record.pauses());
    }

    private static Metrics checkedMetrics(NumberField total, NumberField longest, NumberField pauses,
                                          Metrics original, boolean showEmptyErrors) {
        NumberField[] fields = {total, longest, pauses};
        InvalidMetrics error = null;
        Metrics metrics = null;
        try {
            metrics = parseMetrics(total.value(), longest.value(), pauses.value(), original);
        } catch (InvalidMetrics invalid) {
            error = invalid;
        }
        for (int index = 0; index < fields.length; index++) {
            NumberField field = fields[index];
            boolean show = error != null && error.index == index && (showEmptyErrors || !field.value().isEmpty());
            field.error(show ? error.getMessage() : null);
            if (show && showEmptyErrors) field.input().requestFocus();
        }
        return metrics;
    }

    private static Metrics parseMetrics(String totalValue, String longestValue, String pausesValue, Metrics original) {
        long total = millis(totalValue, 0);
        long longest = millis(longestValue, 1);
        int pauses;
        try {
            pauses = Integer.parseInt(pausesValue);
            if (pauses < 0) throw new NumberFormatException();
        } catch (NumberFormatException invalid) {
            throw new InvalidMetrics(2, "请输入 0 或正整数");
        }
        if (longest > total) throw new InvalidMetrics(1, "最长连续时长不能超过有效总时长");
        if (original != null) {
            if (total / 1000 == original.total() / 1000) total = original.total();
            if (longest / 1000 == original.longest() / 1000 && original.longest() <= total) longest = original.longest();
        }
        return new Metrics(total, longest, pauses);
    }

    private static long millis(String value, int index) {
        try {
            long seconds = Long.parseLong(value);
            if (seconds < 1 || seconds > Long.MAX_VALUE / 1000) throw new NumberFormatException();
            return seconds * 1000;
        } catch (NumberFormatException invalid) {
            throw new InvalidMetrics(index, "请输入大于 0 的整数秒数");
        }
    }

    private void detailPage() {
        heading("记录详情");
        text(body.content, LocalDate.parse(detail.date()).format(RECORD_DATE), 24, palette.ink(), true);
        space(body.content, 8);
        text(body.content, recordTime(detail) + " · " + recordSource(detail) + "记录",
                14, palette.muted(), false);
        space(body.content, 26);
        LinearLayout fields = card(body.content);
        fields.setMinimumHeight(dp(148));
        fields.setPadding(dp(16), dp(18), dp(16), dp(14));
        metrics(fields, detail.total(), detail.longest(), detail.pauses());
        divider(fields, 24, 12);
        LinearLayout feeling = row(fields);
        weighted(feeling, label("控制感受", 14, palette.muted(), false));
        feeling.addView(label(detail.feelingLabel(), 14, palette.ink(), true));
        buttons.full(actions(), "编辑记录", Style.PRIMARY, () -> openForm(detail, false))
                .setIconResource(R.drawable.ic_edit);
        MaterialButton delete = buttons.full(actions(), "删除记录", Style.DESTRUCTIVE, () -> {
            if (writing) return;
            show(new MaterialAlertDialogBuilder(this).setTitle("删除这条记录？")
                    .setMessage("删除后无法恢复。").setNegativeButton("取消", null)
                    .setPositiveButton("删除", (d, w) -> {
                        writing = true;
                        model.write(detail, true, false, () -> {
                            writing = false;
                            detail = null;
                            go(origin);
                        }, this::writeFailed);
                    }));
        });
        delete.setIconResource(R.drawable.ic_delete);
        delete.setEnabled(!writing);
    }

    private void writeFailed() {
        writing = false;
        render();
        toast("记录写入失败，请重试。");
    }

    private void previewImport(Uri file) {
        if (file == null || writing) return;
        exportWorker.execute(() -> {
            try {
                String name = workbookName(file);
                WorkbookImport.Preview preview = WorkbookImport.read(getCacheDir(), name,
                        getContentResolver().openInputStream(file));
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) showImport(preview);
                });
            } catch (Exception failure) {
                String message = failure instanceof WorkbookImport.FormatError
                        ? failure.getMessage() : "请选择本 App 导出的 XLSX 文件。";
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) toast(message);
                });
            }
        });
    }

    private String workbookName(Uri file) {
        try (android.database.Cursor result = getContentResolver().query(file,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (result != null && result.moveToFirst() && !result.isNull(0)) return result.getString(0);
        } catch (RuntimeException ignored) {
            // Some document providers expose the stream without display metadata.
        }
        return "训练记录.xlsx";
    }

    private void showImport(WorkbookImport.Preview preview) {
        if (model.records == null || sheetShowing()) return;
        GuardianSheet review = new GuardianSheet(this, "确认导入");
        int added = WorkbookImport.additions(preview.records(), model.records).size();
        int skipped = preview.records().size() - added;
        text(review.content, preview.name(), 15, palette.ink(), true);
        text(review.content, "新增 " + added + " 条 · 跳过重复 " + skipped + " 条", 14, palette.ink(), false);
        if (!preview.records().isEmpty()) {
            String first = preview.records().get(0).date(), last = first;
            for (LogRecord row : preview.records()) {
                if (row.date().compareTo(first) < 0) first = row.date();
                if (row.date().compareTo(last) > 0) last = row.date();
            }
            text(review.content, "日期范围 · " + first + " 至 " + last, 13, palette.muted(), false);
        }
        if (!preview.invalidRows().isEmpty()) {
            List<Integer> invalid = preview.invalidRows();
            text(review.content, "有问题的行 · " + invalid.subList(0, Math.min(10, invalid.size()))
                    + (invalid.size() > 10 ? " 等共 " + invalid.size() + " 行" : ""), 13, palette.muted(), false);
        }
        if (added == 0) text(review.content, "没有需要新增的记录。", 14, palette.muted(), false);
        if (added > 0) {
            MaterialButton confirm = buttons.full(review.actions, "确认导入本机", Style.PRIMARY, () -> {});
            confirm.setOnClickListener(view -> {
                if (writing) return;
                writing = true;
                confirm.setEnabled(false);
                review.setCancelable(false);
                model.importRecords(preview.records(), count -> {
                    writing = false;
                    review.dismiss();
                    if (isFinishing() || isDestroyed()) return;
                    GuardianSheet finished = new GuardianSheet(this, "导入完成");
                    text(finished.content, "已添加 " + count + " 条记录。", 15, palette.ink(), false);
                    buttons.full(finished.actions, "查看全部记录", Style.PRIMARY, () -> {
                        finished.dismiss();
                        openHistory(Page.SETTINGS);
                    });
                    render();
                    showSheet(finished);
                }, () -> {
                    writing = false;
                    review.setCancelable(true);
                    confirm.setEnabled(true);
                    toast("导入失败，请重试。");
                });
            });
        }
        buttons.full(review.actions, added == 0 ? "关闭" : "取消", Style.TONAL, () -> {
            if (!writing) review.dismiss();
        });
        showSheet(review);
    }

    private void preferences() {
        LinearLayout header = row(body.content);
        weighted(header, label("我的", 26, palette.ink(), true));
        ImageView leaf = icon(R.drawable.ic_leaf_outline, palette.primary());
        leaf.setAlpha(.28f);
        header.addView(leaf, new LinearLayout.LayoutParams(dp(48), dp(42)));
        space(body.content, 18);
        LinearLayout identity = row(body.content);
        identity.setMinimumHeight(dp(72));
        identity.setPadding(dp(14), dp(10), dp(14), dp(10));
        identity.setBackground(shape(palette.surface(), 16, Color.TRANSPARENT));
        addBrand(identity, 48, "我的训练", "已记录 " + model.records.size() + " 次训练");

        settingRow("数据管理", 24, R.drawable.ic_download, "导出记录", "XLSX · 全部或指定日期范围",
                this::exportOptions);
        settingRow(null, 6, R.drawable.ic_download, "导入记录", "选择本 App 导出的 XLSX 文件",
                () -> pickWorkbook.launch(new String[]{ExportFiles.MIME}));
        settingRow("个性化", 14, R.drawable.ic_palette, "主题外观", theme.label, () -> go(Page.THEMES));
        String version = getString(R.string.settings_version, BuildConfig.VERSION_NAME);
        settingRow("关于", 14, R.drawable.ic_info, "关于应用", version, () -> showAbout(version));
    }

    private void addBrand(LinearLayout parent, int size, String title, String subtitle) {
        ImageView badge = new ImageView(this);
        badge.setImageResource(R.mipmap.ic_guardian_v2);
        badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        parent.addView(badge, new LinearLayout.LayoutParams(dp(size), dp(size)));
        LinearLayout words = settingsText(parent);
        words.addView(label(title, 16, palette.ink(), true));
        words.addView(label(subtitle, 12, palette.muted(), false));
    }

    private void showAbout(String version) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(20), dp(20), dp(20), dp(10));
        panel.setMinimumHeight(dp(208));
        addBrand(row(panel), 44, getString(R.string.app_name), "Protein Guardian");
        space(panel, 18);
        text(panel, version, 14, palette.ink(), false);
        space(panel, 6);
        text(panel, "训练记录加密保存在本机。", 14, palette.muted(), false);
        space(panel, 16);
        LinearLayout footer = row(panel);
        footer.setGravity(Gravity.END);
        MaterialButton close = buttons.create("确定", Style.TEXT, () -> dialog.dismiss());
        GuardianButtons.styleDialogAction(close);
        footer.addView(close, new LinearLayout.LayoutParams(-2, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(panel);
        show(new MaterialAlertDialogBuilder(this).setView(scroll).setBackgroundInsetStart(0)
                .setBackgroundInsetEnd(0).setBackgroundInsetTop(0).setBackgroundInsetBottom(0));
        if (dialog.getWindow() != null) {
            int width = getResources().getConfiguration().screenWidthDp;
            var window = dialog.getWindow();
            window.setLayout(dp(Math.min(width - 64, 360)), -2);
            window.setElevation(dp(6));
            var attributes = window.getAttributes();
            attributes.y = -dp(22);
            window.setAttributes(attributes);
        }
    }

    private void themePage() {
        heading("主题外观");
        text(body.content, "选择适合自己的界面风格", 14, palette.muted(), false);
        space(body.content, 20);
        for (GuardianTheme option : GuardianTheme.values()) {
            boolean chosen = option == theme;
            GuardianTheme.Palette sample = option.preview(this);
            LinearLayout card = card(body.content);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setMinimumHeight(dp(114));
            card.setPadding(dp(12), dp(12), dp(12), dp(12));
            LinearLayout.LayoutParams spacing = (LinearLayout.LayoutParams) card.getLayoutParams();
            spacing.bottomMargin = dp(16);
            card.setLayoutParams(spacing);
            GradientDrawable outline = shape(palette.surface(), 16, Color.TRANSPARENT);
            outline.setStroke(dp(chosen ? 2 : 1), chosen ? palette.focus() : palette.outline());
            card.setBackground(outline);
            card.setForeground(buttons.ripple(Color.TRANSPARENT, 16, Color.TRANSPARENT));
            card.setSelected(chosen);
            card.setContentDescription(option.label + "，" + option.description);
            card.setFocusable(true);
            card.setOnClickListener(view -> {
                if (!chosen) option.select(this);
            });
            ViewCompat.setAccessibilityDelegate(card, new AccessibilityDelegateCompat() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfoCompat node) {
                    super.onInitializeAccessibilityNodeInfo(host, node);
                    node.setClassName(RadioButton.class.getName());
                    node.setCheckable(true);
                    node.setChecked(chosen);
                }
            });

            card.addView(themeThumbnail(sample), new LinearLayout.LayoutParams(dp(88), dp(90)));

            LinearLayout words = settingsText(card);
            words.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            words.addView(label(option.label, 17, palette.ink(), true));
            space(words, 4);
            words.addView(label(option.description, 13, palette.muted(), false));
            FrameLayout indicator = new FrameLayout(this);
            indicator.setBackground(shape(Color.TRANSPARENT, 10, chosen ? palette.primary() : palette.muted()));
            if (chosen) indicator.addView(icon(R.drawable.ic_check, palette.primary()),
                    new FrameLayout.LayoutParams(dp(15), dp(15), Gravity.CENTER));
            indicator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            card.addView(indicator, new LinearLayout.LayoutParams(dp(20), dp(20)));
        }
    }

    private FrameLayout themeThumbnail(GuardianTheme.Palette sample) {
        FrameLayout preview = new FrameLayout(this);
        preview.setBackground(shape(sample.background(), 12, sample.outline()));
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        swatch(preview, sample.ink(), 52, 6, 10, 10, 3);
        swatch(preview, sample.surface(), 68, 32, 10, 24, 6);
        swatch(preview, sample.soft(), 16, 16, 15, 32, 8);
        swatch(preview, sample.muted(), 32, 6, 37, 35, 3);
        swatch(preview, sample.primary(), 68, 12, 10, 64, 5);
        return preview;
    }

    private void swatch(FrameLayout parent, int color, int width, int height, int left, int top, int radius) {
        View swatch = new View(this);
        swatch.setBackground(shape(color, radius, Color.TRANSPARENT));
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(dp(width), dp(height));
        position.leftMargin = dp(left);
        position.topMargin = dp(top);
        parent.addView(swatch, position);
    }

    private LinearLayout settingsText(LinearLayout parent) {
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginStart(dp(12));
        parent.addView(labels, params);
        return labels;
    }

    private void settingRow(String section, int topMargin, int drawable, String title, String subtitle,
                            Runnable action) {
        space(body.content, topMargin);
        if (section != null) {
            text(body.content, section, 12, palette.muted(), false);
            space(body.content, 12);
        }
        LinearLayout item = row(body.content);
        item.setMinimumHeight(dp(64));
        item.setPadding(dp(16), dp(8), dp(16), dp(8));
        item.setBackground(buttons.ripple(palette.surface(), 16, Color.TRANSPARENT));
        item.setFocusable(true);
        item.setOnClickListener(view -> action.run());
        item.addView(icon(drawable, palette.primary()), new LinearLayout.LayoutParams(dp(20), dp(20)));
        LinearLayout labels = settingsText(item);
        labels.addView(label(title, 16, palette.ink(), true));
        labels.addView(label(subtitle, 12, palette.muted(), false));
        ImageView arrow = icon(R.drawable.ic_chevron_left, palette.muted());
        arrow.setRotation(180);
        item.addView(arrow, new LinearLayout.LayoutParams(dp(20), dp(20)));
    }

    private static final class ExportDraft {
        boolean limited;
        LocalDate start;
        LocalDate end;

        ExportDraft(LocalDate today) {
            start = end = today;
        }
    }

    private void exportOptions() {
        if (sheetShowing() || exporting || pendingExport != null) return;
        if (exportDraft == null) exportDraft = new ExportDraft(LocalDate.now());
        showExportOptions(exportDraft);
    }

    private void showExportOptions(ExportDraft draft) {
        if (!visible || (page != Page.SETTINGS && page != Page.HOME)) return;
        GuardianSheet options = new GuardianSheet(this, "导出记录");
        options.frame(437, 32);
        LinearLayout format = row(options.content);
        weighted(format, label("文件格式", 14, palette.muted(), false));
        format.addView(label("Excel (.xlsx)", 14, palette.ink(), true));
        space(options.content, 16);
        text(options.content, "时间范围", 14, palette.ink(), true);
        space(options.content, 10);

        String range = getString(R.string.export_range_value, draft.start, draft.end);
        LinearLayout dateContainer = new LinearLayout(this);
        dateContainer.setOrientation(LinearLayout.VERTICAL);
        buttons.segmented(options.content, "全部记录", "指定日期范围", draft.limited, limited -> {
            draft.limited = limited;
            dateContainer.setVisibility(limited ? View.VISIBLE : View.GONE);
        });
        options.content.addView(dateContainer, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout dates = dateRow(dateContainer, range, range, palette.fieldSurface(), true, 52, () -> {
            options.dismiss();
            sheet = GuardianDatePicker.chooseRange(this, draft.start, draft.end, (start, end) -> {
                draft.start = start;
                draft.end = end;
                showExportOptions(draft);
            }, () -> showExportOptions(draft));
        });
        spaceBefore(dates, 12);
        dateContainer.setVisibility(draft.limited ? View.VISIBLE : View.GONE);
        space(options.content, 12);
        text(options.content, "文件为明文，请确认保存位置和分享对象。", 12, palette.muted(), false);
        buttons.full(options.actions, "保存到文件", Style.PRIMARY, () -> confirmExport(options, draft, true))
                .setIconResource(R.drawable.ic_download);
        buttons.full(options.actions, "分享", Style.TONAL, () -> confirmExport(options, draft, false))
                .setIconResource(R.drawable.ic_share);
        showSheet(options);
    }

    private void confirmExport(GuardianSheet window, ExportDraft draft, boolean save) {
        if (exporting || pendingExport != null || !window.isShowing()) return;
        if (draft.limited && draft.start.isAfter(draft.end)) {
            toast("结束日期不能早于开始日期。");
            return;
        }
        ExportFiles.Request request = new ExportFiles.Request(
                draft.limited ? draft.start.toString() : null, draft.limited ? draft.end.toString() : null);
        window.dismiss();
        if (save) {
            pendingExport = request;
            saveFile.launch(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(request.mime()).putExtra(Intent.EXTRA_TITLE, request.name()));
        } else export(request, null);
    }

    private void export(ExportFiles.Request request, Uri output) {
        if (model.records == null) {
            pendingExport = request;
            model.ready.observe(this, ready -> {
                if (Boolean.TRUE.equals(ready) && pendingExport == request) {
                    pendingExport = null;
                    export(request, output);
                }
            });
            return;
        }
        if (exporting) return;
        exporting = true;
        List<LogRecord> rows = new ArrayList<>(model.records);
        exportWorker.execute(() -> {
            try {
                Uri uri = output == null ? ExportProvider.create(this, request, rows) : output;
                if (output != null) {
                    try (java.io.OutputStream stream = getContentResolver().openOutputStream(output, "wt")) {
                        if (stream == null) throw new java.io.IOException("Output unavailable");
                        ExportFiles.write(stream, request, rows);
                    }
                }
                String savedName = output == null ? null : workbookName(output);
                runOnUiThread(() -> {
                    exporting = false;
                    if (output != null) GuardianNotices.exportSaved(this, output, savedName);
                    if (isFinishing() || isDestroyed()) return;
                    if (output != null) toast("已导出");
                    else if (visible) {
                        Intent share = new Intent(Intent.ACTION_SEND).setType(request.mime())
                                .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        share.setClipData(ClipData.newRawUri(request.name(), uri));
                        startActivity(Intent.createChooser(share, "分享记录"));
                    }
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    exporting = false;
                    GuardianNotices.exportFailed(this);
                    if (!isFinishing() && !isDestroyed()) toast("导出失败，请重试。");
                });
            }
        });
    }

    private void back() {
        if (writing) return;
        switch (page) {
            case FORM -> {
                if (formChanged()) {
                    show(new MaterialAlertDialogBuilder(this).setTitle("放弃未保存的修改？")
                            .setNegativeButton("继续编辑", null)
                            .setPositiveButton("放弃修改", (window, item) -> closeForm()));
                } else closeForm();
            }
            case TIMER -> {
                if (model.timer.state == SessionTimer.State.RUNNING) {
                    show(new MaterialAlertDialogBuilder(this).setTitle("计时仍在进行")
                            .setNegativeButton("继续计时", null)
                            .setNeutralButton("暂停并返回", (d, w) -> {
                                model.timer.pause(SystemClock.elapsedRealtime());
                                model.draft();
                                timerNotice();
                                go(origin);
                            })
                            .setPositiveButton("结束训练", (d, w) -> finishTraining()));
                } else {
                    go(origin);
                }
            }
            case DETAIL -> go(origin);
            case THEMES -> go(Page.SETTINGS);
            case HISTORY -> go(historyOrigin);
            case CALENDAR, SETTINGS -> go(Page.HOME);
            case HOME -> finish();
        }
    }

    private boolean formChanged() {
        captureForm();
        if (form.timed()) {
            return form.feeling != null || !form.date.toString().equals(model.timer.date)
                    || !form.timerMetrics.equals(originalTimerMetrics());
        }
        LogRecord previous = form.previous;
        if (previous == null) {
            LocalDate initialDate = origin == Page.CALENDAR ? selected : LocalDate.now();
            return form.feeling != null || !form.date.equals(initialDate)
                    || !form.total.isEmpty() || !form.longest.isEmpty() || !form.pauses.isEmpty();
        }
        return !form.date.toString().equals(previous.date()) || !previous.feeling().equals(form.feeling)
                || !form.total.equals(Long.toString(previous.total() / 1000))
                || !form.longest.equals(Long.toString(previous.longest() / 1000))
                || !form.pauses.equals(Integer.toString(previous.pauses()));
    }

    private void closeForm() {
        Page target = form.previous == null ? origin : Page.DETAIL;
        form = null;
        go(target);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swipeX = event.getRawX();
            swipeY = event.getRawY();
            android.graphics.Rect bounds = new android.graphics.Rect();
            swipingMonth = visible && page == Page.CALENDAR && monthPanel != null
                    && monthPanel.getGlobalVisibleRect(bounds)
                    && bounds.contains((int) swipeX, (int) swipeY);
        } else if (event.getActionMasked() == MotionEvent.ACTION_UP && swipingMonth) {
            swipingMonth = false;
            float dx = event.getRawX() - swipeX;
            float dy = event.getRawY() - swipeY;
            if (Math.abs(dx) > dp(64) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                switchMonth(month.plusMonths(dx < 0 ? 1 : -1));
                return true;
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private void pick(LocalDate initial, java.util.function.Consumer<LocalDate> receive) {
        if (sheetShowing()) return;
        sheet = GuardianDatePicker.chooseDay(this, initial, receive);
    }

    private boolean sheetShowing() {
        return sheet != null && sheet.isShowing();
    }

    private void showSheet(GuardianSheet next) {
        sheet = next;
        next.show();
    }

    private void show(AlertDialog.Builder builder) {
        dialog = GuardianTheme.showDialog(builder);
    }
    private LinearLayout actions() {
        body.actions.setVisibility(View.VISIBLE);
        return body.actions;
    }

    private void heading(String title) {
        if (tabs.containsKey(page)) {
            text(body.content, title, 24, palette.ink(), true);
            return;
        }
        body.toolbar.setVisibility(View.VISIBLE);
        MaterialButton back = buttons.arrow(body.toolbar, "返回", false, this::back);
        back.setIconResource(R.drawable.ic_chevron_left);
        weighted(body.toolbar, label(title, 20, palette.ink(), true));
    }

    private void empty(String title) {
        LinearLayout empty = card(body.content);
        empty.setGravity(Gravity.CENTER);
        empty.setMinimumHeight(dp(116));
        empty.addView(icon(R.drawable.ic_record, palette.primary()), new LinearLayout.LayoutParams(dp(26), dp(26)));
        text(empty, title, 15, palette.muted(), false).setGravity(Gravity.CENTER);
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        int padding = getResources().getDimensionPixelSize(R.dimen.pg_card_padding);
        card.setPadding(padding, padding, padding, padding);
        card.setBackground(shape(palette.surface(), 16, Color.TRANSPARENT));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        parent.addView(card, params);
        return card;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void weighted(LinearLayout row, View cell) {
        row.addView(cell, new LinearLayout.LayoutParams(0, -2, 1));
    }

    private void blankDay(LinearLayout week) {
        week.addView(new View(this), new LinearLayout.LayoutParams(0, 0, 1));
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(value);
        GuardianTypography.apply(label, size, bold);
        label.setTextColor(color);
        label.setGravity(Gravity.CENTER_VERTICAL);
        return label;
    }

    private TextView text(LinearLayout parent, String value, int size, int color, boolean bold) {
        TextView label = label(value, size, color, bold);
        parent.addView(label, new LinearLayout.LayoutParams(-1, -2));
        return label;
    }

    private void space(LinearLayout parent, int height) {
        parent.addView(new View(this), new LinearLayout.LayoutParams(1, dp(height)));
    }

    private void spaceBefore(View view, int height) {
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) view.getLayoutParams();
        params.topMargin = dp(height);
        view.setLayoutParams(params);
    }

    private void divider(LinearLayout parent, int top, int bottom) {
        View divider = new View(this);
        divider.setBackgroundColor(palette.outline());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(1));
        params.setMargins(0, dp(top), 0, dp(bottom));
        parent.addView(divider, params);
    }

    private LinearLayout dateRow(LinearLayout parent, String value, String description, int fill,
                                 boolean outlined, int height, Runnable action) {
        LinearLayout row = row(parent);
        row.setMinimumHeight(dp(height));
        row.setPaddingRelative(dp(16), dp(6), dp(16), dp(6));
        row.setBackground(buttons.ripple(fill, outlined ? 12 : 16, outlined ? palette.outline() : Color.TRANSPARENT));
        row.setFocusable(true);
        row.setContentDescription(description);
        row.setOnClickListener(view -> action.run());
        row.addView(icon(R.drawable.ic_calendar, palette.primary()), new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = label(value, outlined ? 14 : 16, palette.ink(), !outlined);
        label.setPaddingRelative(dp(8), 0, dp(8), 0);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        weighted(row, label);
        ImageView chevron = icon(R.drawable.ic_chevron_left, palette.muted());
        chevron.setRotation(180);
        row.addView(chevron, new LinearLayout.LayoutParams(dp(20), dp(20)));
        return row;
    }

    private GradientDrawable shape(int color, int radius, int border) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radius));
        if (border != Color.TRANSPARENT) background.setStroke(dp(1), border);
        return background;
    }

    private ImageView icon(int resource, int tint) {
        ImageView view = new ImageView(this);
        view.setImageResource(resource);
        view.setImageTintList(ColorStateList.valueOf(tint));
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    static String time(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60);
    }

    private int dimension(int id) { return getResources().getDimensionPixelSize(id); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void toast(String message) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); }
}
