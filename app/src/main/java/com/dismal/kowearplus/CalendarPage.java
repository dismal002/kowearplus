package com.dismal.kowearplus;

import android.Manifest;
import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import android.text.InputType;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.TimePicker;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Calendar page.
 *
 * <p>Three linked screens: a month grid that marks the days which have events, a list of the
 * events of one day, and a sheet with the details of one event. The layout and the code are
 * original; only the general idea of a watch calendar is shared with other apps.
 */
final class CalendarPage extends FrameLayout {

    private static final String[] INSTANCE_COLUMNS = {
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.CALENDAR_COLOR,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.DISPLAY_COLOR
    };

    /** Colours for the events of the watch calendar. Chosen so they read well on black. */
    static final int[] EVENT_COLOURS = {
            0xFF8AB4F8, // blue
            0xFF81C995, // green
            0xFFF28B82, // coral
            0xFFC58AF9, // purple
            0xFFFDD663, // amber
            0xFF78D9EC  // teal
    };
    private static final String COLOUR_INDEX = "event_colour_index";

    private static final int PERMISSION_REQUEST = 71;
    /** Local account that owns the watch calendar. It has no password and never syncs. */
    private static final String LOCAL_ACCOUNT_NAME = "KoWear";
    private static final String LOCAL_ACCOUNT_TYPE = "com.dismal.kowearplus.local";

    private final Activity activity;
    private final boolean square;
    private final MonthView monthView;
    private final ScrollView agendaScroller;
    private final LinearLayout agendaList;
    private final View agendaHeader;
    private final TextView agendaTitle;
    private boolean accessAsked;
    private boolean agendaVisible;
    private Calendar shownDay;
    private int pollRounds;
    private final Runnable accessPoll = new Runnable() {
        @Override
        public void run() {
            if (!isShown()) {
                return;
            }
            if (hasAccess()) {
                CalendarPage.this.monthView.invalidate();
                reloadMonth();
                return;
            }
            CalendarPage.this.pollRounds++;
            if (CalendarPage.this.pollRounds < 60) {
                postDelayed(this, 700L);
            }
        }
    };

    CalendarPage(Activity activity, boolean square) {
        super(activity);
        this.activity = activity;
        this.square = square;
        setBackgroundColor(WearStyle.BACKGROUND);
        this.monthView = new MonthView();
        addView(this.monthView, new FrameLayout.LayoutParams(-1, -1));
        this.agendaScroller = new ScrollView(activity);
        this.agendaScroller.setVerticalScrollBarEnabled(false);
        this.agendaScroller.setOverScrollMode(2);
        this.agendaScroller.setFillViewport(true);
        this.agendaList = new LinearLayout(activity);
        this.agendaList.setOrientation(LinearLayout.VERTICAL);
        this.agendaScroller.addView(this.agendaList, new FrameLayout.LayoutParams(-1, -2));
        addView(this.agendaScroller, new FrameLayout.LayoutParams(-1, -1));
        this.agendaTitle = label("", WearStyle.TEXT_PRIMARY, true, 0.058f);
        this.agendaHeader = buildAgendaHeader();
        addView(this.agendaHeader, new FrameLayout.LayoutParams(-1, -1));
        setAgendaVisible(false);
    }

    private int side() {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        return Math.min(metrics.widthPixels, metrics.heightPixels);
    }

    private int px(float fraction) {
        return Math.round(side() * fraction);
    }

    // ------------------------------------------------------------------ access

    private boolean hasAccess() {
        return Build.VERSION.SDK_INT < 23 || this.activity.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasWriteAccess() {
        return Build.VERSION.SDK_INT < 23 || this.activity.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED;
    }

    /** True when the change can go ahead. Otherwise it asks for the write permission. */
    private boolean ensureWriteAccess() {
        if (hasWriteAccess()) {
            return true;
        }
        if (Build.VERSION.SDK_INT >= 23) {
            try {
                this.activity.requestPermissions(new String[]{Manifest.permission.WRITE_CALENDAR}, PERMISSION_REQUEST + 1);
            } catch (RuntimeException unused) {
            }
        }
        return false;
    }

    /** Asks one time per showing. The request waits until the page is on screen. */
    private void askForAccess() {
        if (hasAccess() || this.accessAsked || Build.VERSION.SDK_INT < 23) {
            return;
        }
        this.accessAsked = true;
        this.pollRounds = 0;
        postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isShown()) {
                    return;
                }
                try {
                    CalendarPage.this.activity.requestPermissions(new String[]{
                            Manifest.permission.READ_CALENDAR,
                            Manifest.permission.WRITE_CALENDAR
                    }, PERMISSION_REQUEST);
                } catch (RuntimeException unused) {
                }
                startPoll();
            }
        }, 450L);
    }

    /** Used by the button on the month screen, for example after a "no" answer. */
    private void retryAccess() {
        if (hasAccess()) {
            reloadMonth();
            return;
        }
        this.accessAsked = false;
        this.monthView.invalidate();
        askForAccess();
    }

    private void startPoll() {
        this.pollRounds = 0;
        removeCallbacks(this.accessPoll);
        postDelayed(this.accessPoll, 700L);
    }

    // ------------------------------------------------------------------ visibility

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sync();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        sync();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        sync();
    }

    private void sync() {
        if (!isShown() || getWindowVisibility() != 0) {
            return;
        }
        if (hasAccess()) {
            reloadMonth();
            return;
        }
        askForAccess();
        this.monthView.invalidate();
    }

    // ------------------------------------------------------------------ data

    private void reloadMonth() {
        if (!hasAccess()) {
            return;
        }
        Calendar gridStart = (Calendar) this.monthView.shown.clone();
        gridStart.set(Calendar.DAY_OF_MONTH, 1);
        int offset = ((gridStart.get(Calendar.DAY_OF_WEEK) - firstWeekday()) + 7) % 7;
        gridStart.add(Calendar.DAY_OF_MONTH, -offset);
        long start = atStartOfDay(gridStart).getTimeInMillis();
        long end = start + (42L * 24L * 60L * 60L * 1000L);
        loadRange(start, end, new EventsCallback() {
            @Override
            public void onEvents(List<CalendarEvent> events) {
                CalendarPage.this.monthView.setEvents(events);
            }
        });
    }

    private void loadDay(Calendar day, EventsCallback callback) {
        if (!hasAccess()) {
            callback.onEvents(Collections.<CalendarEvent>emptyList());
            return;
        }
        Calendar startOfDay = atStartOfDay(day);
        long start = startOfDay.getTimeInMillis();
        Calendar nextDay = (Calendar) startOfDay.clone();
        nextDay.add(Calendar.DAY_OF_MONTH, 1);
        loadRange(start, nextDay.getTimeInMillis(), callback);
    }

    private void loadRange(final long start, final long end, final EventsCallback callback) {
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                final List<CalendarEvent> events = query(start, end);
                post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onEvents(events);
                    }
                });
            }
        }, "calendar-query");
        worker.start();
    }

    private List<CalendarEvent> query(long start, long end) {
        List<CalendarEvent> events = new ArrayList<>();
        Uri uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
                .appendPath(Long.toString(start))
                .appendPath(Long.toString(end))
                .build();
        Cursor cursor = null;
        try {
            cursor = this.activity.getContentResolver().query(uri, INSTANCE_COLUMNS, null, null, CalendarContract.Instances.BEGIN + " ASC");
            while (cursor != null && cursor.moveToNext()) {
                String title = cursor.getString(1);
                int shownColour = cursor.getInt(7);
                events.add(new CalendarEvent(
                        cursor.getLong(0),
                        title == null || title.length() == 0 ? this.activity.getString(R.string.calendar_untitled) : title,
                        cursor.getLong(2),
                        cursor.getLong(3),
                        cursor.getInt(4) != 0,
                        shownColour != 0 ? shownColour : cursor.getInt(5),
                        cursor.getString(6)));
            }
        } catch (RuntimeException unused) {
            // No calendar provider, no permission yet or a broken entry: show an empty page.
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (RuntimeException unused) {
                }
            }
        }
        return events;
    }

    // ------------------------------------------------------------------ agenda

    private View buildAgendaHeader() {
        FrameLayout header = new FrameLayout(this.activity);
        RoundChevron back = backChevron();
        back.setContentDescription(this.activity.getString(R.string.action_back));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                showMonth();
            }
        });
        int buttonSize = px(0.15f);
        FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(buttonSize, buttonSize, Gravity.TOP | Gravity.LEFT);
        backParams.leftMargin = px(this.square ? 0.05f : 0.115f);
        backParams.topMargin = px(0.08f);
        header.addView(back, backParams);
        this.agendaTitle.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(px(0.56f), px(0.16f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        titleParams.topMargin = px(0.065f);
        header.addView(this.agendaTitle, titleParams);
        PlusButton add = new PlusButton();
        add.setContentDescription(this.activity.getString(R.string.calendar_new_event));
        add.setFocusable(true);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                showNewEventSheet();
            }
        });
        FrameLayout.LayoutParams addParams = new FrameLayout.LayoutParams(px(0.15f), px(0.15f), Gravity.TOP | Gravity.RIGHT);
        addParams.rightMargin = px(this.square ? 0.05f : 0.115f);
        addParams.topMargin = px(0.08f);
        header.addView(add, addParams);
        return header;
    }

    private void showAgenda(final Calendar day) {
        this.shownDay = (Calendar) day.clone();
        this.agendaTitle.setText(dayTitle(day));
        this.agendaList.removeAllViews();
        this.agendaList.addView(loadingRow());
        setAgendaVisible(true);
        this.agendaScroller.scrollTo(0, 0);
        loadDay(day, new EventsCallback() {
            @Override
            public void onEvents(List<CalendarEvent> events) {
                if (!CalendarPage.this.agendaVisible) {
                    return;
                }
                fillAgenda(events);
            }
        });
    }

    private void fillAgenda(List<CalendarEvent> events) {
        int topPadding = px(0.25f);
        int sidePadding = px(this.square ? 0.06f : 0.12f);
        this.agendaList.setPadding(sidePadding, topPadding, sidePadding, px(0.12f));
        this.agendaList.removeAllViews();
        if (events.isEmpty()) {
            TextView empty = label(this.activity.getString(R.string.calendar_no_events), WearStyle.TEXT_SECONDARY, false, 0.055f);
            empty.setGravity(Gravity.CENTER);
            this.agendaList.addView(empty, new LinearLayout.LayoutParams(-1, px(0.24f)));
            return;
        }
        for (final CalendarEvent event : events) {
            this.agendaList.addView(eventRow(event), rowParams());
        }
    }

    private View loadingRow() {
        TextView loading = label("…", WearStyle.TEXT_SECONDARY, false, 0.055f);
        loading.setGravity(Gravity.CENTER);
        return loading;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, px(0.2f));
        params.bottomMargin = px(0.025f);
        return params;
    }

    private View eventRow(final CalendarEvent event) {
        LinearLayout row = new LinearLayout(this.activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(px(0.07f), 0, px(0.07f), 0);
        GradientDrawable background = pill(WearStyle.SURFACE_RAISED);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(WearStyle.RIPPLE), background, null));
        row.setFocusable(true);
        TextView title = label(event.title, vividColor(event.color), true, 0.056f);
        row.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView time = label(timeRange(event), WearStyle.TEXT_SECONDARY, false, 0.046f);
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(-1, -2);
        timeParams.topMargin = px(0.008f);
        row.addView(time, timeParams);
        row.setContentDescription(event.title + ", " + timeRange(event));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                showDetail(event);
            }
        });
        return row;
    }

    // ------------------------------------------------------------------ detail

    private void showDetail(final CalendarEvent event) {
        clearOverlays();
        FrameLayout detail = new FrameLayout(this.activity);
        detail.setBackgroundColor(WearStyle.BACKGROUND);
        detail.setClickable(true);
        int colour = vividColor(event.color);
        TextView band = label(event.title, readableOn(colour), true, 0.056f);
        band.setGravity(Gravity.CENTER);
        band.setPadding(px(0.1f), 0, px(0.1f), 0);
        GradientDrawable bandBackground = new GradientDrawable();
        bandBackground.setColor(colour);
        band.setBackground(bandBackground);
        detail.addView(band, new FrameLayout.LayoutParams(-1, px(0.26f), Gravity.TOP));
        LinearLayout rows = new LinearLayout(this.activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(px(0.13f), 0, px(0.13f), 0);
        TextView day = label(DateFormat.format("EEE, MMM d", event.begin), WearStyle.TEXT_PRIMARY, false, 0.05f);
        rows.addView(day, new LinearLayout.LayoutParams(-1, -2));
        TextView time = label(timeRange(event), WearStyle.TEXT_PRIMARY, true, 0.05f);
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(-1, -2);
        timeParams.topMargin = px(0.012f);
        rows.addView(time, timeParams);
        TextView calendarName = label(event.calendarName, WearStyle.TEXT_SECONDARY, false, 0.046f);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-1, -2);
        nameParams.topMargin = px(0.03f);
        rows.addView(calendarName, nameParams);
        FrameLayout.LayoutParams rowsParams = new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        rowsParams.topMargin = px(0.29f);
        detail.addView(rows, rowsParams);

        LinearLayout colours = colourRow(colour, new ColourListener() {
            @Override
            public void onColourPicked(int picked) {
                setEventColour(event, picked);
            }
        });
        FrameLayout.LayoutParams coloursParams = new FrameLayout.LayoutParams(-2, px(0.09f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        coloursParams.topMargin = px(0.49f);
        detail.addView(colours, coloursParams);
        TextView open = label(this.activity.getString(R.string.calendar_open_in_app), WearStyle.ACCENT, false, 0.042f);
        open.setGravity(Gravity.CENTER);
        open.setFocusable(true);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                openInCalendar(event);
            }
        });
        FrameLayout.LayoutParams openParams = new FrameLayout.LayoutParams(px(0.62f), px(0.08f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        openParams.topMargin = px(0.6f);
        detail.addView(open, openParams);

        LinearLayout actions = new LinearLayout(this.activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        TextView reschedule = actionButton(this.activity.getString(R.string.calendar_reschedule), WearStyle.ACCENT, WearStyle.ON_ACCENT);
        reschedule.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                askReschedule(event);
            }
        });
        LinearLayout.LayoutParams rescheduleParams = new LinearLayout.LayoutParams(px(0.33f), px(0.15f));
        rescheduleParams.rightMargin = px(0.04f);
        actions.addView(reschedule, rescheduleParams);
        TextView delete = actionButton(this.activity.getString(R.string.action_delete), WearStyle.SURFACE_RAISED, WearStyle.DANGER);
        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                confirmDelete(event);
            }
        });
        actions.addView(delete, new LinearLayout.LayoutParams(px(0.33f), px(0.15f)));
        FrameLayout.LayoutParams actionsParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        actionsParams.bottomMargin = px(0.15f);
        detail.addView(actions, actionsParams);

        RoundChevron back = new RoundChevron(false, Color.TRANSPARENT, readableOn(colour));
        back.setContentDescription(this.activity.getString(R.string.action_back));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                setAgendaVisible(true);
            }
        });
        FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(px(0.15f), px(0.15f), Gravity.TOP | Gravity.LEFT);
        backParams.leftMargin = px(this.square ? 0.05f : 0.115f);
        backParams.topMargin = px(0.08f);
        detail.addView(back, backParams);
        addView(detail, new FrameLayout.LayoutParams(-1, -1));
    }

    private TextView actionButton(String text, int backgroundColor, int textColor) {
        TextView button = label(text, textColor, true, 0.045f);
        button.setGravity(Gravity.CENTER);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(WearStyle.RIPPLE), pill(backgroundColor), null));
        button.setFocusable(true);
        return button;
    }

    /** One row of colour dots. The selected dot gets a ring. */
    private LinearLayout colourRow(int selectedColour, final ColourListener listener) {
        LinearLayout row = new LinearLayout(this.activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        for (final int colour : EVENT_COLOURS) {
            ColourDot dot = new ColourDot(colour, colour == selectedColour);
            dot.setContentDescription(this.activity.getString(R.string.calendar_colour));
            dot.setFocusable(true);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View clickedView) {
                    listener.onColourPicked(colour);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(px(0.075f), px(0.075f));
            params.leftMargin = px(0.012f);
            params.rightMargin = px(0.012f);
            row.addView(dot, params);
        }
        return row;
    }

    private int nextEventColour() {
        int index = this.activity.getPreferences(0).getInt(COLOUR_INDEX, 0);
        return EVENT_COLOURS[Math.abs(index) % EVENT_COLOURS.length];
    }

    private void rememberEventColour(int colour) {
        for (int index = 0; index < EVENT_COLOURS.length; index++) {
            if (EVENT_COLOURS[index] == colour) {
                this.activity.getPreferences(0).edit().putInt(COLOUR_INDEX, index + 1).apply();
                return;
            }
        }
    }

    private void setEventColour(final CalendarEvent event, int colour) {
        ContentValues values = new ContentValues();
        values.put(CalendarContract.Events.EVENT_COLOR, colour);
        applyChange(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId), values, R.string.calendar_colour_changed);
    }

    // ------------------------------------------------------------------ changes

    private void askReschedule(final CalendarEvent event) {
        final long[] shifts = event.allDay
                ? new long[]{86400000L}
                : new long[]{900000L, 1800000L, 3600000L, 86400000L};
        CharSequence[] items = event.allDay
                ? new CharSequence[]{this.activity.getString(R.string.calendar_shift_day)}
                : new CharSequence[]{
                        this.activity.getString(R.string.calendar_shift_15),
                        this.activity.getString(R.string.calendar_shift_30),
                        this.activity.getString(R.string.calendar_shift_hour),
                        this.activity.getString(R.string.calendar_shift_day),
                        this.activity.getString(R.string.calendar_set_time)
                };
        new AlertDialog.Builder(this.activity)
                .setTitle(R.string.calendar_reschedule)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (!event.allDay && which == shifts.length) {
                            pickTime(event);
                            return;
                        }
                        moveEvent(event, event.begin + shifts[which]);
                    }
                })
                .show();
    }

    private void pickTime(final CalendarEvent event) {
        Calendar current = Calendar.getInstance();
        current.setTimeInMillis(event.begin);
        TimePickerDialog timePickerDialog = new TimePickerDialog(this.activity, new TimePickerDialog.OnTimeSetListener() {
            @Override
            public void onTimeSet(TimePicker timePicker, int hourOfDay, int minute) {
                Calendar moved = Calendar.getInstance();
                moved.setTimeInMillis(event.begin);
                moved.set(Calendar.HOUR_OF_DAY, hourOfDay);
                moved.set(Calendar.MINUTE, minute);
                moveEvent(event, moved.getTimeInMillis());
            }
        }, current.get(Calendar.HOUR_OF_DAY), current.get(Calendar.MINUTE), DateFormat.is24HourFormat(this.activity));
        timePickerDialog.show();
    }

    private void confirmDelete(final CalendarEvent event) {
        new AlertDialog.Builder(this.activity)
                .setTitle(R.string.calendar_delete_title)
                .setNegativeButton(R.string.action_cancel, (DialogInterface.OnClickListener) null)
                .setPositiveButton(R.string.action_delete, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        applyChange(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId), null, R.string.calendar_deleted);
                    }
                })
                .show();
    }

    /** Moves one event to a new start time and keeps its length. */
    private void moveEvent(CalendarEvent event, long newStart) {
        long duration = Math.max(60000L, event.end - event.begin);
        ContentValues values = new ContentValues();
        values.put(CalendarContract.Events.DTSTART, newStart);
        values.put(CalendarContract.Events.DTEND, newStart + duration);
        applyChange(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId), values, R.string.calendar_moved);
    }

    /** Writes on a worker thread. A null value set means delete. */
    private void applyChange(final Uri uri, final ContentValues values, final int successMessage) {
        if (!ensureWriteAccess()) {
            return;
        }
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                boolean done;
                try {
                    if (values == null) {
                        done = CalendarPage.this.activity.getContentResolver().delete(uri, null, null) > 0;
                    } else {
                        done = CalendarPage.this.activity.getContentResolver().update(uri, values, null, null) > 0;
                    }
                } catch (RuntimeException unused) {
                    done = false;
                }
                final boolean changed = done;
                post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(CalendarPage.this.activity, changed ? successMessage : R.string.calendar_change_failed, Toast.LENGTH_SHORT).show();
                        if (changed) {
                            refreshAfterChange();
                        }
                    }
                });
            }
        }, "calendar-write");
        worker.start();
    }

    private void refreshAfterChange() {
        Calendar day = this.shownDay;
        showMonth();
        if (day != null) {
            showAgenda(day);
        }
    }

    // ------------------------------------------------------------------ new event

    private void showNewEventSheet() {
        clearOverlays();
        final Calendar start = defaultStart();
        final FrameLayout sheet = new FrameLayout(this.activity);
        sheet.setBackgroundColor(WearStyle.BACKGROUND);
        sheet.setClickable(true);

        TextView header = label(this.activity.getString(R.string.calendar_new_event), WearStyle.TEXT_PRIMARY, true, 0.05f);
        header.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(px(0.56f), px(0.1f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        headerParams.topMargin = px(0.115f);
        sheet.addView(header, headerParams);

        final EditText titleField = new EditText(this.activity);
        titleField.setSingleLine(true);
        titleField.setHint(R.string.calendar_new_title);
        titleField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        titleField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        titleField.setTextSize(TypedValue.COMPLEX_UNIT_PX, side() * 0.046f);
        titleField.setTextColor(WearStyle.TEXT_PRIMARY);
        titleField.setHintTextColor(WearStyle.TEXT_SECONDARY);
        titleField.setPadding(px(0.06f), 0, px(0.06f), 0);
        titleField.setBackground(pill(WearStyle.SURFACE_RAISED));
        FrameLayout.LayoutParams titleParams = new FrameLayout.LayoutParams(px(0.76f), px(0.15f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        titleParams.topMargin = px(0.2f);
        sheet.addView(titleField, titleParams);

        final TextView timeRow = label("", WearStyle.TEXT_PRIMARY, false, 0.044f);
        timeRow.setGravity(Gravity.CENTER);
        timeRow.setFocusable(true);
        timeRow.setBackground(new RippleDrawable(ColorStateList.valueOf(WearStyle.RIPPLE), pill(WearStyle.SURFACE_RAISED), null));
        updateStartLabel(timeRow, start);
        timeRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                hideKeyboard(titleField);
                Calendar current = Calendar.getInstance();
                current.setTimeInMillis(start.getTimeInMillis());
                new TimePickerDialog(CalendarPage.this.activity, new TimePickerDialog.OnTimeSetListener() {
                    @Override
                    public void onTimeSet(TimePicker timePicker, int hourOfDay, int minute) {
                        start.set(Calendar.HOUR_OF_DAY, hourOfDay);
                        start.set(Calendar.MINUTE, minute);
                        updateStartLabel(timeRow, start);
                    }
                }, current.get(Calendar.HOUR_OF_DAY), current.get(Calendar.MINUTE), DateFormat.is24HourFormat(CalendarPage.this.activity)).show();
            }
        });
        FrameLayout.LayoutParams timeParams = new FrameLayout.LayoutParams(px(0.76f), px(0.15f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        timeParams.topMargin = px(0.37f);
        sheet.addView(timeRow, timeParams);

        final int[] chosenColour = {nextEventColour()};
        LinearLayout colours = colourRow(chosenColour[0], new ColourListener() {
            @Override
            public void onColourPicked(int picked) {
                chosenColour[0] = picked;
            }
        });
        FrameLayout.LayoutParams coloursParams = new FrameLayout.LayoutParams(-2, px(0.09f), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        coloursParams.topMargin = px(0.55f);
        sheet.addView(colours, coloursParams);

        LinearLayout actions = new LinearLayout(this.activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER);
        TextView cancel = actionButton(this.activity.getString(R.string.action_cancel), WearStyle.SURFACE_RAISED, WearStyle.TEXT_PRIMARY);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                hideKeyboard(titleField);
                removeView(sheet);
            }
        });
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(px(0.33f), px(0.15f));
        cancelParams.rightMargin = px(0.04f);
        actions.addView(cancel, cancelParams);
        TextView save = actionButton(this.activity.getString(R.string.calendar_save), WearStyle.ACCENT, WearStyle.ON_ACCENT);
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                String title = titleField.getText().toString().trim();
                if (title.length() == 0) {
                    title = CalendarPage.this.activity.getString(R.string.calendar_new_event);
                }
                hideKeyboard(titleField);
                removeView(sheet);
                rememberEventColour(chosenColour[0]);
                insertEvent(title, start.getTimeInMillis(), 3600000L, chosenColour[0]);
            }
        });
        actions.addView(save, new LinearLayout.LayoutParams(px(0.33f), px(0.15f)));
        FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        actionParams.topMargin = px(0.68f);
        sheet.addView(actions, actionParams);

        RoundChevron back = backChevron();
        back.setContentDescription(this.activity.getString(R.string.action_cancel));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View clickedView) {
                hideKeyboard(titleField);
                removeView(sheet);
            }
        });
        FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(px(0.15f), px(0.15f), Gravity.TOP | Gravity.LEFT);
        backParams.leftMargin = px(this.square ? 0.05f : 0.115f);
        backParams.topMargin = px(0.08f);
        sheet.addView(back, backParams);

        addView(sheet, new FrameLayout.LayoutParams(-1, -1));
        titleField.requestFocus();
    }

    private void updateStartLabel(TextView label, Calendar start) {
        String day = DateFormat.format("EEE, MMM d", start).toString();
        String time = DateFormat.getTimeFormat(this.activity).format(new Date(start.getTimeInMillis()));
        label.setText(day + " · " + time);
    }

    private Calendar defaultStart() {
        Calendar start = this.shownDay != null ? (Calendar) this.shownDay.clone() : Calendar.getInstance();
        if (sameDay(start, Calendar.getInstance())) {
            start.setTimeInMillis(System.currentTimeMillis());
            start.set(Calendar.MINUTE, 0);
            start.set(Calendar.SECOND, 0);
            start.set(Calendar.MILLISECOND, 0);
            start.add(Calendar.HOUR_OF_DAY, 1);
            return start;
        }
        start.set(Calendar.HOUR_OF_DAY, 9);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        return start;
    }

    private void hideKeyboard(View view) {
        InputMethodManager keyboard = (InputMethodManager) this.activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if (keyboard != null) {
            keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
    }

    private void insertEvent(final String title, final long begin, final long duration, final int colour) {
        if (!ensureWriteAccess()) {
            return;
        }
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                int message = R.string.calendar_change_failed;
                try {
                    long calendarId = writableCalendarId();
                    if (calendarId <= 0) {
                        calendarId = createLocalCalendar();
                    }
                    if (calendarId <= 0) {
                        message = R.string.calendar_no_writable_calendar;
                    } else if (insertInto(calendarId, title, begin, duration, colour)) {
                        message = 0;
                    }
                } catch (RuntimeException unused) {
                    message = R.string.calendar_change_failed;
                }
                final int result = message;
                post(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(CalendarPage.this.activity, result == 0 ? R.string.calendar_added : result, Toast.LENGTH_SHORT).show();
                        if (result == 0) {
                            // Show the day of the new event, which can be the next day.
                            Calendar day = Calendar.getInstance();
                            day.setTimeInMillis(begin);
                            CalendarPage.this.shownDay = day;
                            refreshAfterChange();
                        }
                    }
                });
            }
        }, "calendar-insert");
        worker.start();
    }

    private boolean insertInto(long calendarId, String title, long begin, long duration, int colour) {
        ContentValues values = new ContentValues();
        values.put(CalendarContract.Events.CALENDAR_ID, calendarId);
        values.put(CalendarContract.Events.TITLE, title);
        values.put(CalendarContract.Events.DTSTART, begin);
        values.put(CalendarContract.Events.DTEND, begin + duration);
        values.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
        values.put(CalendarContract.Events.EVENT_COLOR, colour);
        values.put(CalendarContract.Events.HAS_ALARM, 0);
        return this.activity.getContentResolver().insert(CalendarContract.Events.CONTENT_URI, values) != null;
    }

    /**
     * Makes a calendar for this app when the watch has no calendar that takes new events.
     *
     * <p>The calendar provider only lets a sync adapter own a calendar, so the app registers a
     * local account and an empty sync adapter. Nothing leaves the watch.
     */
    private long createLocalCalendar() {
        try {
            Account account = new Account(LOCAL_ACCOUNT_NAME, LOCAL_ACCOUNT_TYPE);
            AccountManager accountManager = AccountManager.get(this.activity);
            accountManager.addAccountExplicitly(account, null, null);
            try {
                ContentResolver.setIsSyncable(account, CalendarContract.AUTHORITY, 1);
                ContentResolver.setSyncAutomatically(account, CalendarContract.AUTHORITY, true);
            } catch (SecurityException unused) {
                // The calendar still works without the sync flags.
            }
            Uri calendars = CalendarContract.Calendars.CONTENT_URI.buildUpon()
                    .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                    .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
                    .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, LOCAL_ACCOUNT_TYPE)
                    .build();
            ContentValues values = new ContentValues();
            values.put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME);
            values.put(CalendarContract.Calendars.ACCOUNT_TYPE, LOCAL_ACCOUNT_TYPE);
            values.put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME);
            values.put(CalendarContract.Calendars.NAME, LOCAL_ACCOUNT_NAME);
            values.put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, this.activity.getString(R.string.calendar_local_name));
            values.put(CalendarContract.Calendars.CALENDAR_COLOR, WearStyle.ACCENT);
            values.put(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL, CalendarContract.Calendars.CAL_ACCESS_OWNER);
            values.put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, TimeZone.getDefault().getID());
            values.put(CalendarContract.Calendars.VISIBLE, 1);
            values.put(CalendarContract.Calendars.SYNC_EVENTS, 1);
            Uri created = this.activity.getContentResolver().insert(calendars, values);
            return created != null ? ContentUris.parseId(created) : -1L;
        } catch (RuntimeException unused) {
            return -1L;
        }
    }

    /** First calendar that allows new events. */
    private long writableCalendarId() {
        Cursor cursor = null;
        try {
            cursor = this.activity.getContentResolver().query(
                    CalendarContract.Calendars.CONTENT_URI,
                    new String[]{CalendarContract.Calendars._ID},
                    CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " >= " + CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
                            + " AND " + CalendarContract.Calendars.VISIBLE + " = 1",
                    null,
                    CalendarContract.Calendars.IS_PRIMARY + " DESC, " + CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " DESC");
            if (cursor != null && cursor.moveToNext()) {
                return cursor.getLong(0);
            }
        } catch (RuntimeException unused) {
        } finally {
            if (cursor != null) {
                try {
                    cursor.close();
                } catch (RuntimeException unused) {
                }
            }
        }
        return -1L;
    }

    private void openInCalendar(CalendarEvent event) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.eventId));
        intent.putExtra("beginTime", event.begin);
        try {
            this.activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException unused) {
            Toast.makeText(this.activity, R.string.calendar_no_app, 0).show();
        }
    }

    // ------------------------------------------------------------------ screens

    private void setAgendaVisible(boolean visible) {
        this.agendaVisible = visible;
        clearOverlays();
        if (visible) {
            this.monthView.setVisibility(GONE);
            this.agendaHeader.setVisibility(VISIBLE);
            this.agendaScroller.setVisibility(VISIBLE);
            return;
        }
        clearOverlays();
        this.monthView.setVisibility(VISIBLE);
        this.agendaHeader.setVisibility(GONE);
        this.agendaScroller.setVisibility(GONE);
        reloadMonth();
    }

    private void showMonth() {
        setAgendaVisible(false);
    }

    // ------------------------------------------------------------------ helpers

    private TextView label(CharSequence text, int color, boolean bold, float textFraction) {
        TextView textView = new TextView(this.activity);
        textView.setText(text);
        textView.setTextColor(color);
        textView.setIncludeFontPadding(false);
        textView.setSingleLine(true);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_PX, side() * textFraction);
        if (bold) {
            textView.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return textView;
    }

    /** Plain chevron: a filled circle would be cut by the round bezel in the corner. */
    private RoundChevron backChevron() {
        return new RoundChevron(false, Color.TRANSPARENT, WearStyle.TEXT_SECONDARY);
    }

    /** Removes any open sheet, for example the event sheet or the new event sheet. */
    private void clearOverlays() {
        while (getChildCount() > 3) {
            removeViewAt(3);
        }
    }

    private GradientDrawable pill(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(px(0.5f));
        return drawable;
    }

    private String dayTitle(Calendar day) {
        Calendar today = Calendar.getInstance();
        String shortDate = DateFormat.format("MMM d", day).toString();
        if (sameDay(day, today)) {
            return this.activity.getString(R.string.calendar_today, shortDate);
        }
        return DateFormat.format("EEE, MMM d", day).toString();
    }

    private String timeRange(CalendarEvent event) {
        if (event.allDay) {
            return this.activity.getString(R.string.calendar_all_day);
        }
        String start = DateFormat.getTimeFormat(this.activity).format(new Date(event.begin));
        String end = DateFormat.getTimeFormat(this.activity).format(new Date(event.end));
        return start + " → " + end;
    }

    private static Calendar atStartOfDay(Calendar day) {
        Calendar start = (Calendar) day.clone();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        return start;
    }

    private static boolean sameDay(Calendar first, Calendar second) {
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
                && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR);
    }

    private static String dayKey(Calendar day) {
        return day.get(Calendar.YEAR) + "/" + day.get(Calendar.MONTH) + "/" + day.get(Calendar.DAY_OF_MONTH);
    }

    private static int firstWeekday() {
        if ("zh".equals(Locale.getDefault().getLanguage())) {
            return Calendar.MONDAY;
        }
        return Calendar.getInstance().getFirstDayOfWeek();
    }

    /** Lifts dark calendar colours so they stay readable on a black screen. */
    static int vividColor(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color == 0 ? WearStyle.ACCENT : color, hsv);
        hsv[2] = Math.max(0.82f, hsv[2]);
        hsv[1] = Math.min(1.0f, Math.max(0.35f, hsv[1]));
        int lifted = Color.HSVToColor(hsv);
        // Deep blue and other dark colours need extra white before they read as text.
        return luminance(lifted) < 0.5 ? lighten(lifted, 0.55f) : lifted;
    }

    private static double luminance(int color) {
        return ((0.299 * Color.red(color)) + (0.587 * Color.green(color)) + (0.114 * Color.blue(color))) / 255.0;
    }

    private static int lighten(int color, float amount) {
        int red = Math.round(Color.red(color) + ((255 - Color.red(color)) * amount));
        int green = Math.round(Color.green(color) + ((255 - Color.green(color)) * amount));
        int blue = Math.round(Color.blue(color) + ((255 - Color.blue(color)) * amount));
        return Color.rgb(red, green, blue);
    }

    static int readableOn(int color) {
        return luminance(color) > 0.5 ? 0xFF10161C : 0xFFFFFFFF;
    }

    private interface EventsCallback {
        void onEvents(List<CalendarEvent> events);
    }

    private interface ColourListener {
        void onColourPicked(int colour);
    }

    static final class CalendarEvent {
        final boolean allDay;
        final long begin;
        final String calendarName;
        final int color;
        final long end;
        final long eventId;
        final String title;

        CalendarEvent(long eventId, String title, long begin, long end, boolean allDay, int color, String calendarName) {
            this.eventId = eventId;
            this.title = title;
            this.begin = begin;
            this.end = end;
            this.allDay = allDay;
            this.color = color;
            this.calendarName = calendarName == null ? "" : calendarName;
        }
    }

    // ------------------------------------------------------------------ month grid

    private final class MonthView extends View {
        private final Path chevron = new Path();
        private final Map<String, List<CalendarEvent>> eventsByDay = new HashMap<>();
        private final Paint paint = new Paint(1);
        private final Calendar selected = Calendar.getInstance();
        private final Calendar shown = Calendar.getInstance();
        private final Calendar today = Calendar.getInstance();
        private final RectF bar = new RectF();

        MonthView() {
            super(CalendarPage.this.activity);
            this.shown.set(Calendar.DAY_OF_MONTH, 1);
            this.paint.setAntiAlias(true);
            setBackgroundColor(WearStyle.BACKGROUND);
            setContentDescription(DateFormat.format("MMMM yyyy", this.shown));
        }

        void setEvents(List<CalendarEvent> events) {
            this.today.setTimeInMillis(System.currentTimeMillis());
            this.eventsByDay.clear();
            for (CalendarEvent event : events) {
                Calendar start = Calendar.getInstance();
                start.setTimeInMillis(event.begin);
                String key = dayKey(start);
                List<CalendarEvent> list = this.eventsByDay.get(key);
                if (list == null) {
                    list = new ArrayList<>();
                    this.eventsByDay.put(key, list);
                }
                list.add(event);
            }
            invalidate();
        }

        private void refresh() {
            this.today.setTimeInMillis(System.currentTimeMillis());
            setContentDescription(DateFormat.format("MMMM yyyy", this.shown));
            invalidate();
            CalendarPage.this.reloadMonth();
        }

        private void shiftMonth(int delta) {
            this.shown.add(Calendar.MONTH, delta);
            refresh();
        }

        private void jumpToToday() {
            this.today.setTimeInMillis(System.currentTimeMillis());
            this.shown.setTimeInMillis(this.today.getTimeInMillis());
            this.shown.set(Calendar.DAY_OF_MONTH, 1);
            this.selected.setTimeInMillis(this.today.getTimeInMillis());
            refresh();
        }

        /** Number of week rows this month needs: 4, 5 or 6. */
        private int rowCount() {
            Calendar first = (Calendar) this.shown.clone();
            first.set(Calendar.DAY_OF_MONTH, 1);
            int offset = ((first.get(Calendar.DAY_OF_WEEK) - firstWeekday()) + 7) % 7;
            int days = first.getActualMaximum(Calendar.DAY_OF_MONTH);
            return (int) Math.ceil((offset + days) / 7.0);
        }

        private float cellHeightFor(float side) {
            return side * 0.1017f;
        }

        /** Keeps the whole grid inside the round screen, and centres short months. */
        private float gridTopFor(float side) {
            return side * (0.245f + ((6 - rowCount()) * 0.05085f));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float side = Math.min(getWidth(), getHeight());
            float centerX = getWidth() / 2.0f;
            float headerY = side * 0.155f;
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setTypeface(Typeface.DEFAULT_BOLD);
            this.paint.setTextAlign(Paint.Align.CENTER);
            this.paint.setTextSize(side * 0.056f);
            this.paint.setColor(WearStyle.TEXT_PRIMARY);
            canvas.drawText(DateFormat.format("MMMM yyyy", this.shown).toString(), centerX, baseline(headerY), this.paint);
            drawChevron(canvas, side * 0.18f, headerY, side * 0.023f, false);
            drawChevron(canvas, side * 0.82f, headerY, side * 0.023f, true);

            float gridLeft = side * 0.15f;
            float cellWidth = (side * 0.7f) / 7.0f;
            float cellHeight = cellHeightFor(side);
            float gridTop = gridTopFor(side);
            int firstWeekday = firstWeekday();
            Calendar weekCursor = (Calendar) this.shown.clone();
            weekCursor.add(Calendar.DAY_OF_MONTH, (-(((weekCursor.get(Calendar.DAY_OF_WEEK) - firstWeekday) + 7) % 7)));
            this.paint.setTypeface(Typeface.DEFAULT);
            this.paint.setTextSize(side * 0.04f);
            this.paint.setColor(WearStyle.TEXT_SECONDARY);
            int column = 0;
            while (column < 7) {
                canvas.drawText(DateFormat.format("EEEEE", weekCursor).toString(), gridLeft + ((column + 0.5f) * cellWidth), baseline(side * 0.212f), this.paint);
                weekCursor.add(Calendar.DAY_OF_YEAR, 1);
                column++;
            }

            Calendar cell = (Calendar) this.shown.clone();
            int offset = ((cell.get(Calendar.DAY_OF_WEEK) - firstWeekday) + 7) % 7;
            cell.add(Calendar.DAY_OF_MONTH, -offset);
            int rows = rowCount();
            int index = 0;
            while (index < rows * 7) {
                int row = index / 7;
                int columnIndex = index % 7;
                float cellCenterX = gridLeft + ((columnIndex + 0.5f) * cellWidth);
                float cellTop = gridTop + (row * cellHeight);
                drawDay(canvas, cell, side, cellCenterX, cellTop, cellWidth);
                cell.add(Calendar.DAY_OF_YEAR, 1);
                index++;
            }
            drawAccessHint(canvas, side);
        }

        /** Button that asks for calendar access when the permission is missing. */
        private void drawAccessHint(Canvas canvas, float side) {
            if (CalendarPage.this.hasAccess()) {
                return;
            }
            float centerX = getWidth() / 2.0f;
            float centerY = side * 0.9f;
            float width = side * 0.46f;
            float height = side * 0.07f;
            this.bar.set(centerX - (width / 2.0f), centerY - (height / 2.0f), centerX + (width / 2.0f), centerY + (height / 2.0f));
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(WearStyle.SURFACE_RAISED);
            canvas.drawRoundRect(this.bar, height / 2.0f, height / 2.0f, this.paint);
            this.paint.setTypeface(Typeface.DEFAULT_BOLD);
            this.paint.setTextSize(side * 0.034f);
            this.paint.setColor(WearStyle.ACCENT);
            canvas.drawText(CalendarPage.this.activity.getString(R.string.calendar_allow_access), centerX, baseline(centerY), this.paint);
        }

        private void drawDay(Canvas canvas, Calendar day, float side, float centerX, float top, float cellWidth) {
            boolean inMonth = day.get(Calendar.MONTH) == this.shown.get(Calendar.MONTH) && day.get(Calendar.YEAR) == this.shown.get(Calendar.YEAR);
            boolean isToday = sameDay(day, this.today);
            boolean isSelected = sameDay(day, this.selected);
            float numberCenterY = top + (side * 0.036f);
            float radius = side * 0.025f;
            if (isToday) {
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(WearStyle.ACCENT);
                canvas.drawCircle(centerX, numberCenterY, radius, this.paint);
            } else if (isSelected) {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(Math.max(2.0f, side * 0.004f));
                this.paint.setColor(WearStyle.ACCENT);
                canvas.drawCircle(centerX, numberCenterY, radius, this.paint);
                this.paint.setStyle(Paint.Style.FILL);
            }
            this.paint.setTypeface(Typeface.DEFAULT);
            this.paint.setTextSize(side * 0.044f);
            this.paint.setColor(isToday ? WearStyle.ON_ACCENT : inMonth ? WearStyle.TEXT_PRIMARY : 0xFF5F6368);
            canvas.drawText(String.valueOf(day.get(Calendar.DAY_OF_MONTH)), centerX, baseline(numberCenterY), this.paint);
            if (!inMonth) {
                return;
            }
            List<CalendarEvent> events = this.eventsByDay.get(dayKey(day));
            if (events == null || events.isEmpty()) {
                return;
            }
            float barWidth = cellWidth * 0.6f;
            float barHeight = side * 0.0105f;
            float gap = side * 0.003f;
            float barTop = top + (side * 0.063f);
            int drawn = 0;
            while (drawn < events.size() && drawn < 3) {
                float barY = barTop + (drawn * (barHeight + gap));
                this.bar.set(centerX - (barWidth / 2.0f), barY, centerX + (barWidth / 2.0f), barY + barHeight);
                this.paint.setStyle(Paint.Style.FILL);
                this.paint.setColor(vividColor(events.get(drawn).color));
                canvas.drawRoundRect(this.bar, barHeight / 2.0f, barHeight / 2.0f, this.paint);
                drawn++;
            }
        }

        private void drawChevron(Canvas canvas, float centerX, float centerY, float size, boolean forward) {
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(Math.max(2.0f, size * 0.3f));
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeJoin(Paint.Join.ROUND);
            this.paint.setTypeface(Typeface.DEFAULT);
            this.paint.setColor(WearStyle.TEXT_SECONDARY);
            this.chevron.reset();
            float tip = forward ? size * 0.5f : -size * 0.5f;
            this.chevron.moveTo(centerX - tip, centerY - size);
            this.chevron.lineTo(centerX + tip, centerY);
            this.chevron.lineTo(centerX - tip, centerY + size);
            canvas.drawPath(this.chevron, this.paint);
            this.paint.setStrokeCap(Paint.Cap.BUTT);
            this.paint.setStyle(Paint.Style.FILL);
        }

        private float baseline(float centerY) {
            return centerY - ((this.paint.ascent() + this.paint.descent()) / 2.0f);
        }

        @Override
        public boolean onTouchEvent(MotionEvent motionEvent) {
            int action = motionEvent.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                return true;
            }
            if (action != MotionEvent.ACTION_UP) {
                return true;
            }
            float side = Math.min(getWidth(), getHeight());
            float x = motionEvent.getX();
            float y = motionEvent.getY();
            if (!CalendarPage.this.hasAccess() && y > side * 0.86f) {
                CalendarPage.this.retryAccess();
                return true;
            }
            if (y < side * 0.2f) {
                if (x < side * 0.28f) {
                    shiftMonth(-1);
                    return true;
                }
                if (x > side * 0.72f) {
                    shiftMonth(1);
                    return true;
                }
                jumpToToday();
                return true;
            }
            float gridLeft = side * 0.15f;
            float cellWidth = (side * 0.7f) / 7.0f;
            float cellHeight = cellHeightFor(side);
            float gridTop = gridTopFor(side);
            int rows = rowCount();
            float gridBottom = gridTop + (rows * cellHeight);
            if (y < gridTop || y > gridBottom) {
                return true;
            }
            int column = (int) ((x - gridLeft) / cellWidth);
            int row = (int) ((y - gridTop) / cellHeight);
            if (column < 0 || column > 6 || row < 0 || row >= rows) {
                return true;
            }
            int firstWeekday = firstWeekday();
            Calendar cell = (Calendar) this.shown.clone();
            int offset = ((cell.get(Calendar.DAY_OF_WEEK) - firstWeekday) + 7) % 7;
            cell.add(Calendar.DAY_OF_MONTH, ((row * 7) + column) - offset);
            this.selected.setTimeInMillis(cell.getTimeInMillis());
            if (cell.get(Calendar.MONTH) != this.shown.get(Calendar.MONTH) || cell.get(Calendar.YEAR) != this.shown.get(Calendar.YEAR)) {
                this.shown.setTimeInMillis(cell.getTimeInMillis());
                this.shown.set(Calendar.DAY_OF_MONTH, 1);
                CalendarPage.this.reloadMonth();
            }
            invalidate();
            CalendarPage.this.showAgenda((Calendar) cell.clone());
            return true;
        }
    }

    // ------------------------------------------------------------------ colour dot

    private final class ColourDot extends View {
        private final int colour;
        private final Paint paint = new Paint(1);
        private final boolean selected;

        ColourDot(int colour, boolean selected) {
            super(CalendarPage.this.activity);
            this.colour = colour;
            this.selected = selected;
            setBackgroundColor(Color.TRANSPARENT);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float side = Math.min(getWidth(), getHeight());
            float centerX = getWidth() / 2.0f;
            float centerY = getHeight() / 2.0f;
            float radius = side * 0.34f;
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(this.colour);
            canvas.drawCircle(centerX, centerY, radius, this.paint);
            if (this.selected) {
                this.paint.setStyle(Paint.Style.STROKE);
                this.paint.setStrokeWidth(Math.max(2.0f, side * 0.06f));
                this.paint.setColor(WearStyle.TEXT_PRIMARY);
                canvas.drawCircle(centerX, centerY, radius + (side * 0.1f), this.paint);
            }
        }
    }

    // ------------------------------------------------------------------ plus button

    private final class PlusButton extends View {
        private final Paint paint = new Paint(1);

        PlusButton() {
            super(CalendarPage.this.activity);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setColor(WearStyle.TEXT_SECONDARY);
            setBackgroundColor(Color.TRANSPARENT);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float side = Math.min(getWidth(), getHeight());
            float centerX = getWidth() / 2.0f;
            float centerY = getHeight() / 2.0f;
            float arm = side * 0.22f;
            this.paint.setStrokeWidth(Math.max(2.0f, side * 0.06f));
            canvas.drawLine(centerX - arm, centerY, centerX + arm, centerY, this.paint);
            canvas.drawLine(centerX, centerY - arm, centerX, centerY + arm, this.paint);
        }
    }

    // ------------------------------------------------------------------ chevron button

    private final class RoundChevron extends View {
        private final int backgroundColour;
        private final Path chevron = new Path();
        private final int foregroundColour;
        private final boolean forward;
        private final Paint paint = new Paint(1);

        RoundChevron(boolean forward, int backgroundColour, int foregroundColour) {
            super(CalendarPage.this.activity);
            this.forward = forward;
            this.backgroundColour = backgroundColour;
            this.foregroundColour = foregroundColour;
            setBackgroundColor(Color.TRANSPARENT);
            this.paint.setAntiAlias(true);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float side = Math.min(getWidth(), getHeight());
            float centerX = getWidth() / 2.0f;
            float centerY = getHeight() / 2.0f;
            this.paint.setStyle(Paint.Style.FILL);
            this.paint.setColor(this.backgroundColour);
            canvas.drawCircle(centerX, centerY, side / 2.0f, this.paint);
            this.paint.setStyle(Paint.Style.STROKE);
            this.paint.setStrokeWidth(Math.max(2.0f, side * 0.055f));
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeJoin(Paint.Join.ROUND);
            this.paint.setColor(this.foregroundColour);
            float size = side * 0.16f;
            float tip = this.forward ? size * 0.5f : -size * 0.5f;
            this.chevron.reset();
            this.chevron.moveTo(centerX - tip, centerY - size);
            this.chevron.lineTo(centerX + tip, centerY);
            this.chevron.lineTo(centerX - tip, centerY + size);
            canvas.drawPath(this.chevron, this.paint);
        }
    }
}
