package com.example.geckobrowser;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputFilter;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

/** PIN prompts shared by the settings screen and the "blocked page" screen. */
final class ParentalDialogs {

    private ParentalDialogs() {
    }

    private static EditText pinField(Activity activity, int hint) {
        EditText field = new EditText(activity);
        // setSingleLine() swaps the transformation method, so it must come first or the
        // PIN is shown in clear text.
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        field.setTransformationMethod(
                android.text.method.PasswordTransformationMethod.getInstance());
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(16)});
        field.setHint(hint);
        return field;
    }

    private static LinearLayout box(Activity activity) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * activity.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        return box;
    }

    private static void showKeyboard(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    private static void hideKeyboard(Activity activity, EditText field) {
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                        Activity.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        }
    }

    /** Asks for a new PIN twice; calls onDone after parental control was turned on. */
    static void askNewPin(final Activity activity, final Runnable onDone, final Runnable onCancel) {
        LinearLayout box = box(activity);
        final EditText first = pinField(activity, R.string.parental_pin_hint);
        final EditText second = pinField(activity, R.string.parental_pin_repeat_hint);
        box.addView(first);
        box.addView(second);
        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.parental_set_pin_title)
                .setView(box)
                .setPositiveButton(R.string.dialog_ok, null)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
        final boolean[] done = {false};
        dialog.setOnShowListener(d -> {
            Button ok = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            ok.setOnClickListener(v -> {
                String pin = first.getText().toString();
                if (!ParentalControl.isValidNewPin(pin)) {
                    Toast.makeText(activity, R.string.parental_pin_too_short, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!pin.equals(second.getText().toString())) {
                    Toast.makeText(activity, R.string.parental_pin_mismatch, Toast.LENGTH_SHORT).show();
                    second.setText("");
                    return;
                }
                ParentalControl.enable(activity, pin);
                done[0] = true;
                hideKeyboard(activity, first);
                dialog.dismiss();
                Toast.makeText(activity, R.string.parental_enabled, Toast.LENGTH_SHORT).show();
                onDone.run();
            });
        });
        dialog.setOnDismissListener(d -> {
            hideKeyboard(activity, first);
            if (!done[0] && onCancel != null) {
                onCancel.run();
            }
        });
        showKeyboard(dialog);
        dialog.show();
    }

    /** Asks for the parent's PIN; calls onOk when it is right, onCancel otherwise. */
    static void askPin(final Activity activity, final Runnable onOk, final Runnable onCancel) {
        long locked = ParentalControl.lockoutSecondsLeft();
        if (locked > 0) {
            Toast.makeText(activity, activity.getString(R.string.parental_locked, locked),
                    Toast.LENGTH_LONG).show();
            if (onCancel != null) {
                onCancel.run();
            }
            return;
        }
        LinearLayout box = box(activity);
        final EditText field = pinField(activity, R.string.parental_enter_pin_hint);
        box.addView(field);
        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.parental_enter_pin_title)
                .setView(box)
                .setPositiveButton(R.string.dialog_ok, null)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
        final boolean[] done = {false};
        dialog.setOnShowListener(d -> {
            Button ok = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            ok.setOnClickListener(v -> {
                if (ParentalControl.checkPin(activity, field.getText().toString())) {
                    done[0] = true;
                    hideKeyboard(activity, field);
                    dialog.dismiss();
                    onOk.run();
                    return;
                }
                field.setText("");
                long left = ParentalControl.lockoutSecondsLeft();
                if (left > 0) {
                    Toast.makeText(activity, activity.getString(R.string.parental_locked, left),
                            Toast.LENGTH_LONG).show();
                    dialog.dismiss();
                } else {
                    Toast.makeText(activity, R.string.parental_wrong_pin, Toast.LENGTH_SHORT).show();
                }
            });
        });
        dialog.setOnDismissListener(d -> {
            hideKeyboard(activity, field);
            if (!done[0] && onCancel != null) {
                onCancel.run();
            }
        });
        showKeyboard(dialog);
        dialog.show();
    }
}
