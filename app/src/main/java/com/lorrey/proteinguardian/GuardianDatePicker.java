package com.lorrey.proteinguardian;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

final class GuardianDatePicker {
    static final int FIRST_YEAR = 1990;
    private static final int YEARS_PER_PAGE = 12;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy年M月d日");
    private enum Level { YEAR, MONTH, DAY }

    static GuardianSheet chooseMonth(Activity activity, YearMonth initial, Consumer<YearMonth> receive) {
        return new GuardianDatePicker(activity, initial.atDay(1), null, true)
                .show((start, end) -> receive.accept(YearMonth.from(start)), null);
    }

    static GuardianSheet chooseDay(Activity activity, LocalDate initial, Consumer<LocalDate> receive) {
        return new GuardianDatePicker(activity, initial, null, false)
                .show((start, end) -> receive.accept(start), null);
    }

    static GuardianSheet chooseRange(Activity activity, LocalDate start, LocalDate end,
                                     BiConsumer<LocalDate, LocalDate> receive, Runnable cancelled) {
        return new GuardianDatePicker(activity, start, end, false).show(receive, cancelled);
    }

    private final Activity activity;
    private final GuardianTheme.Palette palette;
    private final GuardianButtons buttons;
    private final LocalDate today = LocalDate.now();
    private final LocalDate earliest = LocalDate.of(FIRST_YEAR, 1, 1);
    private final YearMonth currentMonth = YearMonth.from(today);
    private final boolean monthOnly;
    private final GuardianSheet sheet;
    private LocalDate start;
    private LocalDate end;
    private boolean pickingEnd;
    private YearMonth shown;
    private YearMonth monthChoice;
    private int monthYear;
    private int yearChoice;
    private int yearPage;
    private Level level;
    private boolean listDays;
    private BiConsumer<LocalDate, LocalDate> receive;

    private GuardianDatePicker(Activity activity, LocalDate start, LocalDate end, boolean monthOnly) {
        this.activity = activity;
        palette = GuardianTheme.Palette.from(activity);
        buttons = new GuardianButtons(activity, palette);
        this.start = bound(start);
        this.end = end == null ? null : bound(end);
        this.monthOnly = monthOnly;
        shown = YearMonth.from(this.start);
        monthChoice = shown;
        monthYear = shown.getYear();
        level = monthOnly ? Level.MONTH : Level.DAY;
        sheet = new GuardianSheet(activity, title());
    }

    private GuardianSheet show(BiConsumer<LocalDate, LocalDate> receive, Runnable cancelled) {
        this.receive = receive;
        if (cancelled != null) sheet.setOnCancelListener(window -> cancelled.run());
        render();
        sheet.show();
        return sheet;
    }

    private String title() {
        return switch (level) {
            case YEAR -> "选择年份";
            case MONTH -> "选择月份";
            case DAY -> end == null ? "选择日期" : "选择日期范围";
        };
    }

    private void render() {
        sheet.heading(title());
        switch (level) {
            case YEAR -> sheet.frame(438, 6);
            case MONTH -> sheet.frame(466, 6);
            case DAY -> sheet.frame(end == null ? 590 : 650, 13);
        }
        sheet.content.removeAllViews();
        sheet.actions.removeAllViews();
        sheet.scrollToTop();
        sheet.onCancelRequest(level == Level.YEAR || level == Level.MONTH && !monthOnly || listDays
                ? this::back : null);
        if (level == Level.DAY && end != null) {
            space(sheet.content, 28);
            endpoints();
            space(sheet.content, 12);
        }
        navigation();
        switch (level) {
            case YEAR -> years();
            case MONTH -> months();
            case DAY -> days();
        }

        String shortcut = switch (level) {
            case YEAR -> "回到本年";
            case MONTH -> "回到本月";
            case DAY -> "回到今天";
        };
        String confirm = level == Level.DAY ? end == null ? "确定日期" : "确定范围" : "确定";
        buttons.full(sheet.actions, shortcut, GuardianButtons.Style.TEXT, this::backToCurrent);
        MaterialButton apply = buttons.full(sheet.actions, confirm, GuardianButtons.Style.PRIMARY, this::confirm);
        LinearLayout.LayoutParams applySpace = (LinearLayout.LayoutParams) apply.getLayoutParams();
        applySpace.topMargin = dp(16);
        apply.setLayoutParams(applySpace);
        apply.setEnabled(switch (level) {
            case YEAR -> yearChoice >= yearPageStart(yearPage) && yearChoice < yearPageStart(yearPage) + YEARS_PER_PAGE;
            case MONTH -> monthChoice.getYear() == monthYear;
            case DAY -> end == null || !start.isAfter(end);
        });
    }

    private void endpoints() {
        LinearLayout endpoints = row(sheet.content);
        addWeighted(endpoints, endpoint("开始日期", start, !pickingEnd, () -> showEndpoint(false)), 64, 0);
        endpoints.addView(new View(activity), new LinearLayout.LayoutParams(dp(10), 1));
        addWeighted(endpoints, endpoint("结束日期", end, pickingEnd, () -> showEndpoint(true)), 64, 0);
        if (start.isAfter(end)) {
            TextView error = label("结束日期不能早于开始日期", 12, palette.error(), false);
            error.setPadding(0, dp(6), 0, 0);
            error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            sheet.content.addView(error, new LinearLayout.LayoutParams(-1, -2));
        }
    }

    private LinearLayout endpoint(String name, LocalDate date, boolean selected, Runnable action) {
        LinearLayout result = new LinearLayout(activity);
        result.setOrientation(LinearLayout.VERTICAL);
        result.setGravity(Gravity.CENTER_VERTICAL);
        result.setPadding(dp(12), dp(7), dp(12), dp(7));
        result.setBackground(buttons.ripple(selected ? palette.soft() : palette.fieldSurface(), 12,
                selected ? palette.focus() : palette.outline()));
        result.setContentDescription(name + " " + date);
        result.setSelected(selected);
        result.setFocusable(true);
        result.setOnClickListener(view -> action.run());
        TextView label = label(name, 12, palette.muted(), false);
        TextView value = label(date.toString(), 14, palette.ink(), true);
        label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        value.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        result.addView(label, new LinearLayout.LayoutParams(-1, -2));
        result.addView(value, new LinearLayout.LayoutParams(-1, -2));
        return result;
    }

    private void navigation() {
        LinearLayout navigation = row(sheet.content);
        buttons.arrow(navigation, arrowLabel(false), false, () -> advance(-1)).setEnabled(canAdvance(-1));
        switch (level) {
            case YEAR -> {
                int first = yearPageStart(yearPage);
                TextView years = label(first + "–" + (first + YEARS_PER_PAGE - 1), 16, palette.ink(), true);
                years.setGravity(Gravity.CENTER);
                addWeighted(navigation, years, 48, 0);
            }
            case MONTH -> addWeighted(navigation, titleButton(monthYear + "年", "选择年份", () -> {
                yearChoice = monthYear;
                yearPage = pageOf(monthYear);
                level = Level.YEAR;
                render();
            }), 48, 0);
            case DAY -> addWeighted(navigation, titleButton(shown.getYear() + "年" + shown.getMonthValue() + "月",
                    "选择月份", () -> {
                        monthChoice = shown;
                        monthYear = shown.getYear();
                        listDays = false;
                        level = Level.MONTH;
                        render();
                    }), 48, 0);
        }
        buttons.arrow(navigation, arrowLabel(true), true, () -> advance(1)).setEnabled(canAdvance(1));
    }

    private MaterialButton titleButton(String title, String action, Runnable click) {
        MaterialButton button = buttons.create(title, GuardianButtons.Style.TEXT, click);
        button.setContentDescription(action + "，当前 " + title);
        button.setPaddingRelative(0, button.getPaddingTop(), 0, button.getPaddingBottom());
        button.setTextColor(palette.ink());
        return button;
    }

    private void years() {
        int first = yearPageStart(yearPage);
        for (int week = 0; week < YEARS_PER_PAGE; week += 4) {
            LinearLayout row = row(sheet.content);
            row.setPadding(0, dp(3), 0, dp(3));
            for (int column = 0; column < 4; column++) {
                int year = first + week + column;
                addWeighted(row, tile(Integer.toString(year), year + "年", year == yearChoice,
                        year <= today.getYear(), false, () -> {
                            yearChoice = year;
                            render();
                        }), 48, 3);
            }
        }
    }

    private void months() {
        for (int first = 1; first <= 12; first += 3) {
            LinearLayout row = row(sheet.content);
            row.setPadding(0, dp(3), 0, dp(3));
            for (int month = first; month < first + 3; month++) {
                YearMonth value = YearMonth.of(monthYear, month);
                addWeighted(row, tile(month + "月", monthYear + "年" + month + "月", value.equals(monthChoice),
                        !value.isAfter(currentMonth), false, () -> {
                            monthChoice = value;
                            render();
                        }), 48, 3);
            }
        }
    }

    private void days() {
        if (listDays) {
            for (int day = 1; day <= shown.lengthOfMonth(); day++) {
                LocalDate date = shown.atDay(day);
                if (date.isAfter(today)) break;
                TextView item = day(date, DATE.format(date));
                item.setMinHeight(dp(48));
                sheet.content.addView(item, new LinearLayout.LayoutParams(-1, -2));
            }
            return;
        }
        LinearLayout weekdays = row(sheet.content);
        for (String name : new String[]{"一", "二", "三", "四", "五", "六", "日"}) {
            TextView label = label(name, 12, palette.muted(), false);
            label.setGravity(Gravity.CENTER);
            addWeighted(weekdays, label, 32, 0);
        }
        int offset = shown.atDay(1).getDayOfWeek().getValue() - 1;
        int cells = offset + shown.lengthOfMonth();
        for (int first = 0; first < cells; first += 7) {
            LinearLayout week = row(sheet.content);
            for (int index = first; index < first + 7; index++) {
                int number = index - offset + 1;
                if (number < 1 || number > shown.lengthOfMonth()) {
                    addWeighted(week, new View(activity), 48, 0);
                } else addWeighted(week, day(shown.atDay(number), Integer.toString(number)), 48, 0);
            }
        }
        if (activity.getResources().getConfiguration().screenWidthDp < 7 * 48 + 40) {
            buttons.full(sheet.content, "按天选择", GuardianButtons.Style.TEXT, () -> {
                listDays = true;
                render();
            });
        }
    }

    private TextView day(LocalDate date, String title) {
        boolean edge = date.equals(start) || date.equals(end);
        boolean inside = end != null && date.isAfter(start) && date.isBefore(end);
        String description = DATE.format(date) + (date.equals(today) ? "，今天" : "");
        TextView item = tile(title, description, edge, !date.isAfter(today), true, () -> {
            if (pickingEnd) end = date;
            else {
                start = date;
                pickingEnd = end != null;
            }
            listDays = false;
            render();
        });
        if (listDays) return item;
        int column = (activity.getResources().getConfiguration().screenWidthDp - 40) / 7;
        int inset = dp(Math.max(0, (column - 36) / 2));
        int fill = edge ? palette.primary() : inside ? palette.soft() : Color.TRANSPARENT;
        int border = !edge && date.equals(today) ? palette.primary() : Color.TRANSPARENT;
        item.setBackground(new InsetDrawable(buttons.ripple(fill, 18, border), inset, dp(6), inset, dp(6)));
        return item;
    }

    private void confirm() {
        switch (level) {
            case YEAR -> {
                monthYear = yearChoice;
                monthChoice = clampMonth(YearMonth.of(yearChoice, monthChoice.getMonthValue()));
                level = Level.MONTH;
                render();
            }
            case MONTH -> {
                if (monthOnly) complete(monthChoice.atDay(1));
                else {
                    shown = monthChoice;
                    level = Level.DAY;
                    render();
                }
            }
            case DAY -> {
                if (end == null || !start.isAfter(end)) complete(start);
            }
        }
    }

    private void complete(LocalDate selected) {
        sheet.dismiss();
        receive.accept(selected, end);
    }

    private void back() {
        if (listDays) listDays = false;
        else level = level == Level.YEAR ? Level.MONTH : Level.DAY;
        render();
    }

    private void backToCurrent() {
        switch (level) {
            case YEAR -> {
                yearChoice = today.getYear();
                yearPage = pageOf(yearChoice);
            }
            case MONTH -> {
                monthYear = today.getYear();
                monthChoice = currentMonth;
            }
            case DAY -> shown = currentMonth;
        }
        render();
    }

    private void showEndpoint(boolean editEnd) {
        pickingEnd = editEnd;
        shown = YearMonth.from(editEnd ? end : start);
        listDays = false;
        render();
    }

    private int pageOf(int year) {
        int page = lastYearPage();
        while (page > 0 && yearPageStart(page) > year) page--;
        return page;
    }

    private int lastYearPage() {
        return (today.getYear() - FIRST_YEAR) / YEARS_PER_PAGE;
    }

    private int yearPageStart(int page) {
        int lastPage = lastYearPage();
        if (lastPage == 0) return FIRST_YEAR;
        return FIRST_YEAR + (today.getYear() - FIRST_YEAR - YEARS_PER_PAGE + 1) * page / lastPage;
    }

    private String arrowLabel(boolean next) {
        String prefix = next ? "下一" : "上一";
        return switch (level) {
            case YEAR -> prefix + "组年份";
            case MONTH -> prefix + "年";
            case DAY -> prefix + "个月";
        };
    }

    private boolean canAdvance(int step) {
        return switch (level) {
            case YEAR -> step < 0 ? yearPage > 0 : yearPage < lastYearPage();
            case MONTH -> step < 0 ? monthYear > FIRST_YEAR : monthYear < today.getYear();
            case DAY -> step < 0 ? shown.isAfter(YearMonth.from(earliest)) : shown.isBefore(currentMonth);
        };
    }

    private void advance(int step) {
        switch (level) {
            case YEAR -> yearPage += step;
            case MONTH -> monthYear += step;
            case DAY -> shown = shown.plusMonths(step);
        }
        render();
    }

    private LocalDate bound(LocalDate date) {
        if (date.isAfter(today)) return today;
        return date.isBefore(earliest) ? earliest : date;
    }

    private YearMonth clampMonth(YearMonth month) {
        return month.isAfter(currentMonth) ? currentMonth : month;
    }

    private TextView tile(String name, String description, boolean selected,
                          boolean enabled, boolean day, Runnable click) {
        int fill = selected ? day ? palette.primary() : palette.soft() : Color.TRANSPARENT;
        int ink = !enabled ? palette.disabledText()
                : selected ? day ? palette.onPrimary() : palette.onSoft() : palette.ink();
        TextView item = day && !listDays ? GuardianTypography.dayNumber(activity, name, ink, selected)
                : label(name, 14, ink, selected);
        item.setGravity(Gravity.CENTER);
        item.setContentDescription(description);
        item.setBackground(buttons.ripple(fill, 12, selected && !day ? palette.focus() : Color.TRANSPARENT));
        item.setSelected(selected);
        item.setEnabled(enabled);
        if (enabled) {
            item.setFocusable(true);
            item.setOnClickListener(view -> click.run());
        }
        return item;
    }

    private void space(LinearLayout parent, int size) {
        parent.addView(new View(activity), new LinearLayout.LayoutParams(1, dp(size)));
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void addWeighted(LinearLayout row, View item, int minHeight, int margin) {
        item.setMinimumHeight(Math.max(item.getMinimumHeight(), dp(minHeight)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(margin), 0, dp(margin), 0);
        row.addView(item, params);
    }

    private TextView label(String value, int size, int color, boolean bold) {
        TextView result = new TextView(activity);
        result.setText(value);
        GuardianTypography.apply(result, size, bold);
        result.setTextColor(color);
        return result;
    }

    private int dp(int size) {
        return Math.round(size * activity.getResources().getDisplayMetrics().density);
    }
}

