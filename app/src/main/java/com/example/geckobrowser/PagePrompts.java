package com.example.geckobrowser;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import androidx.appcompat.app.AlertDialog;
import java.util.Calendar;
import java.util.Locale;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession.PromptDelegate;
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PromptResponse;

/**
 * The questions of pages: alert(), confirm(), prompt(), sign-in of a server or a proxy, leaving a
 * page with unsaved text, dates, times and colors. Without an answer the engine takes each of them
 * as cancelled. One object asks one question.
 */
final class PagePrompts {
    private final Activity activity;
    private final int theme;
    private final GeckoResult<PromptResponse> result = new GeckoResult<>();
    private boolean answered;

    PagePrompts(Activity activity, int theme) {
        this.activity = activity;
        this.theme = theme;
    }

    private void answer(PromptResponse response) {
        if (!answered) {
            answered = true;
            result.complete(response);
        }
    }

    private AlertDialog.Builder builder(String title, String message) {
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, theme);
        if (title != null && !title.isEmpty()) {
            builder.setTitle(title);
        }
        if (message != null && !message.isEmpty()) {
            builder.setMessage(message);
        }
        return builder;
    }

    /** Closing the dialog in any other way than by its buttons is the answer "cancelled". */
    private GeckoResult<PromptResponse> show(final android.app.Dialog dialog,
            PromptDelegate.BasePrompt prompt) {
        dialog.setOnDismissListener(d -> {
            if (!prompt.isComplete()) {
                answer(prompt.dismiss());
            }
        });
        // The page can take its question back, for example when it is closed.
        prompt.setDelegate(new PromptDelegate.PromptInstanceDelegate() {
            @Override
            public void onPromptDismiss(PromptDelegate.BasePrompt gone) {
                dialog.dismiss();
            }
        });
        try {
            dialog.show();
        } catch (android.view.WindowManager.BadTokenException e) {
            answer(prompt.dismiss()); // the activity is being closed
        }
        return result;
    }

    GeckoResult<PromptResponse> alert(PromptDelegate.AlertPrompt prompt) {
        return show(builder(prompt.title, prompt.message)
                .setPositiveButton(R.string.dialog_ok, null).create(), prompt);
    }

    GeckoResult<PromptResponse> confirm(PromptDelegate.ButtonPrompt prompt) {
        return show(builder(prompt.title, prompt.message)
                .setPositiveButton(R.string.dialog_ok, (d, which) -> answer(
                        prompt.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE)))
                .setNegativeButton(R.string.dialog_cancel, (d, which) -> answer(
                        prompt.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE)))
                .create(), prompt);
    }

    GeckoResult<PromptResponse> text(PromptDelegate.TextPrompt prompt) {
        final EditText field = field(0, InputType.TYPE_CLASS_TEXT);
        field.setText(prompt.defaultValue);
        field.setSelectAllOnFocus(true);
        return show(builder(prompt.title, prompt.message).setView(column(field))
                .setPositiveButton(R.string.dialog_ok, (d, which) -> answer(
                        prompt.confirm(field.getText().toString())))
                .setNegativeButton(R.string.dialog_cancel, null).create(), prompt);
    }

    GeckoResult<PromptResponse> login(PromptDelegate.AuthPrompt prompt) {
        PromptDelegate.AuthPrompt.AuthOptions options = prompt.authOptions;
        boolean onlyPassword = (options.flags
                & PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD) != 0;
        boolean proxy = (options.flags
                & PromptDelegate.AuthPrompt.AuthOptions.Flags.PROXY) != 0;
        final EditText user = field(R.string.page_login_user, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        user.setText(options.username);
        final EditText password = field(R.string.page_login_password, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setText(options.password);
        String message = proxy ? activity.getString(R.string.page_login_proxy) : prompt.message;
        if (!proxy && options.uri != null && options.uri.startsWith("http:")) {
            message = (message == null ? "" : message + "\n\n")
                    + activity.getString(R.string.page_login_plain);
        }
        return show(builder(activity.getString(R.string.page_login), message)
                .setView(onlyPassword ? column(password) : column(user, password))
                .setPositiveButton(R.string.page_login, (d, which) -> answer(onlyPassword
                        ? prompt.confirm(password.getText().toString())
                        : prompt.confirm(user.getText().toString(),
                                password.getText().toString())))
                .setNegativeButton(R.string.dialog_cancel, null).create(), prompt);
    }

    GeckoResult<PromptResponse> leave(PromptDelegate.BeforeUnloadPrompt prompt) {
        return show(builder(activity.getString(R.string.page_leave),
                activity.getString(R.string.page_leave_text))
                .setPositiveButton(R.string.page_leave_yes, (d, which) -> answer(
                        prompt.confirm(AllowOrDeny.ALLOW)))
                .setNegativeButton(R.string.page_leave_no, (d, which) -> answer(
                        prompt.confirm(AllowOrDeny.DENY))).create(), prompt);
    }

    GeckoResult<PromptResponse> sendAgain(PromptDelegate.RepostConfirmPrompt prompt) {
        return show(builder(activity.getString(R.string.page_send_again),
                activity.getString(R.string.page_send_again_text))
                .setPositiveButton(R.string.page_send_again_yes, (d, which) -> answer(
                        prompt.confirm(AllowOrDeny.ALLOW)))
                .setNegativeButton(R.string.dialog_cancel, (d, which) -> answer(
                        prompt.confirm(AllowOrDeny.DENY))).create(), prompt);
    }

    GeckoResult<PromptResponse> dateTime(PromptDelegate.DateTimePrompt prompt) {
        final Calendar when = PageDates.parse(prompt.type, prompt.defaultValue);
        if (prompt.type == PromptDelegate.DateTimePrompt.Type.TIME) {
            return show(clock(prompt, when), prompt);
        }
        final boolean withTime =
                prompt.type == PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL;
        final boolean[] dateChosen = new boolean[1];
        DatePickerDialog dialog = new DatePickerDialog(activity, null, when.get(Calendar.YEAR),
                when.get(Calendar.MONTH), when.get(Calendar.DAY_OF_MONTH));
        // Android 4 also calls the picker's own listener when the dialog is cancelled.
        dialog.setButton(DialogInterface.BUTTON_POSITIVE, activity.getString(R.string.dialog_ok),
                (d, which) -> {
                    android.widget.DatePicker picker = dialog.getDatePicker();
                    picker.clearFocus(); // takes over a number that is still being typed
                    when.set(picker.getYear(), picker.getMonth(), picker.getDayOfMonth());
                    if (withTime) {
                        dateChosen[0] = true;
                    } else {
                        answer(prompt.confirm(PageDates.format(prompt.type, when)));
                    }
                });
        dialog.setButton(DialogInterface.BUTTON_NEGATIVE,
                activity.getString(R.string.dialog_cancel), (DialogInterface.OnClickListener) null);
        dialog.setButton(DialogInterface.BUTTON_NEUTRAL, activity.getString(R.string.page_clear),
                (d, which) -> answer(prompt.confirm("")));
        show(dialog, prompt);
        if (withTime) {
            dialog.setOnDismissListener(d -> {
                if (dateChosen[0]) {
                    show(clock(prompt, when), prompt);
                } else if (!prompt.isComplete()) {
                    answer(prompt.dismiss());
                }
            });
        }
        return result;
    }

    private TimePickerDialog clock(PromptDelegate.DateTimePrompt prompt, final Calendar when) {
        // The dialog does not hand out its picker, so the last time it told is kept.
        final TimePickerDialog dialog = new TimePickerDialog(activity, (picker, hour, minute) -> {
            when.set(Calendar.HOUR_OF_DAY, hour);
            when.set(Calendar.MINUTE, minute);
            // On Android 4 this also comes after Cancel, when the answer is there already.
            if (!prompt.isComplete()) {
                answer(prompt.confirm(PageDates.format(prompt.type, when)));
            }
        }, when.get(Calendar.HOUR_OF_DAY), when.get(Calendar.MINUTE),
                android.text.format.DateFormat.is24HourFormat(activity));
        dialog.setButton(DialogInterface.BUTTON_NEGATIVE,
                activity.getString(R.string.dialog_cancel), (d, which) -> {
                    if (!prompt.isComplete()) {
                        answer(prompt.dismiss());
                    }
                });
        dialog.setButton(DialogInterface.BUTTON_NEUTRAL, activity.getString(R.string.page_clear),
                (d, which) -> {
                    if (!prompt.isComplete()) {
                        answer(prompt.confirm(""));
                    }
                });
        return dialog;
    }

    private static final int[] COLORS = {
            0xFF000000, 0xFF5F5F5F, 0xFF9E9E9E, 0xFFFFFFFF, 0xFF795548,
            0xFFB71C1C, 0xFFF44336, 0xFFFF9800, 0xFFFFC107, 0xFFFFEB3B,
            0xFF1B5E20, 0xFF4CAF50, 0xFF8BC34A, 0xFF009688, 0xFF00BCD4,
            0xFF0D47A1, 0xFF2196F3, 0xFF3F51B5, 0xFF9C27B0, 0xFFE91E63,
    };

    /** A palette and a field for any other color. */
    GeckoResult<PromptResponse> color(PromptDelegate.ColorPrompt prompt) {
        final EditText code = field(0, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        code.setText(prompt.defaultValue);
        GridLayout palette = new GridLayout(activity);
        palette.setColumnCount(5);
        for (final int color : COLORS) {
            View square = new View(activity);
            android.graphics.drawable.GradientDrawable fill =
                    new android.graphics.drawable.GradientDrawable();
            fill.setColor(color);
            fill.setStroke(dp(1), Color.GRAY);
            square.setBackgroundDrawable(fill);
            final String name = String.format(Locale.ROOT, "#%06x", color & 0xFFFFFF);
            square.setContentDescription(name);
            square.setOnClickListener(view -> code.setText(name));
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = dp(40);
            params.height = dp(40);
            params.setMargins(dp(4), dp(4), dp(4), dp(4));
            palette.addView(square, params);
        }
        return show(builder(activity.getString(R.string.page_color), null)
                .setView(column(palette, code))
                .setPositiveButton(R.string.dialog_ok, (d, which) -> {
                    String value = code.getText().toString().trim();
                    answer(value.matches("#[0-9A-Fa-f]{6}") ? prompt.confirm(value)
                            : prompt.dismiss());
                })
                .setNegativeButton(R.string.dialog_cancel, null).create(), prompt);
    }

    private EditText field(int hint, int type) {
        EditText field = new EditText(new android.view.ContextThemeWrapper(activity, theme));
        if (hint != 0) {
            field.setHint(hint);
            // On some phones the theme draws hints like text that is already there.
            field.setHintTextColor(field.getCurrentTextColor() & 0x00FFFFFF | 0x80000000);
        }
        field.setInputType(type);
        field.setSingleLine(true);
        if ((type & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0) {
            // setSingleLine() makes the password readable again.
            field.setTransformationMethod(
                    android.text.method.PasswordTransformationMethod.getInstance());
        }
        return field;
    }

    private View column(View... views) {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(20), dp(8), dp(20), dp(4));
        for (View view : views) {
            column.addView(view);
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(column);
        return scroll;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
