package com.example.geckobrowser;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Collections;
import java.util.List;

/** Dialogs of the password manager: create / unlock the vault and the list of logins. */
final class PasswordUi {

    private static final long CLIPBOARD_CLEAR_MS = 45 * 1000L;

    private PasswordUi() {
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static EditText passwordField(Activity activity, int hint) {
        EditText field = new EditText(activity);
        field.setSingleLine(true); // before the input type: it resets the masking
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        field.setTransformationMethod(
                android.text.method.PasswordTransformationMethod.getInstance());
        field.setHint(hint);
        return field;
    }

    private static LinearLayout box(Activity activity, String message) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 20);
        box.setPadding(pad, pad / 2, pad, 0);
        if (message != null) {
            TextView text = new TextView(activity);
            text.setText(message);
            text.setPadding(0, 0, 0, pad / 2);
            box.addView(text);
        }
        return box;
    }

    private static void keyboard(AlertDialog dialog) {
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
    }

    private static void hideKeyboard(Activity activity, EditText field) {
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) activity.getSystemService(
                        Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(field.getWindowToken(), 0);
        }
    }

    /** Key derivation takes ~1 s on old phones: run it off the UI thread with a spinner. */
    private static void inBackground(final Activity activity, final Work work,
            final Done done) {
        final ProgressDialog progress = ProgressDialog.show(activity, null,
                activity.getString(R.string.pw_working), true, false);
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok;
            try {
                ok = work.run();
            } catch (Exception e) {
                Log.w("GeckoBrowser", "Password vault error", e);
                ok = false;
            }
            final boolean result = ok;
            main.post(() -> {
                try {
                    progress.dismiss();
                } catch (IllegalArgumentException ignored) {
                    // activity went away meanwhile
                }
                done.run(result);
            });
        }, "password-vault").start();
    }

    private interface Work {
        boolean run() throws Exception;
    }

    private interface Done {
        void run(boolean ok);
    }

    /**
     * Runs onReady with an unlocked vault: creates it (asking for a new master password)
     * when there is none yet, or asks for the master password when it is locked.
     */
    static void ensureUnlocked(final Activity activity, final String reason,
            final Runnable onReady, final Runnable onCancel) {
        if (PasswordVault.isUnlocked()) {
            onReady.run();
        } else if (!PasswordVault.exists(activity)) {
            askCreate(activity, onReady, onCancel);
        } else {
            askUnlock(activity, reason, onReady, onCancel);
        }
    }

    private static void askCreate(final Activity activity, final Runnable onReady,
            final Runnable onCancel) {
        LinearLayout box = box(activity, activity.getString(R.string.pw_create_text));
        final EditText first = passwordField(activity, R.string.pw_master_hint);
        final EditText second = passwordField(activity, R.string.pw_master_repeat);
        box.addView(first);
        box.addView(second);
        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.pw_create_title)
                .setView(box)
                .setPositiveButton(R.string.dialog_ok, null)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
        final boolean[] done = {false};
        dialog.setOnShowListener(d -> {
            Button ok = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            ok.setOnClickListener(v -> {
                final String master = first.getText().toString();
                if (master.length() < PasswordVault.MIN_MASTER_LENGTH) {
                    Toast.makeText(activity, R.string.pw_too_short, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!master.equals(second.getText().toString())) {
                    Toast.makeText(activity, R.string.pw_mismatch, Toast.LENGTH_SHORT).show();
                    second.setText("");
                    return;
                }
                done[0] = true;
                hideKeyboard(activity, first);
                dialog.dismiss();
                inBackground(activity, () -> {
                    PasswordVault.create(activity, master);
                    return true;
                }, created -> {
                    if (created) {
                        onReady.run();
                    } else {
                        Toast.makeText(activity, R.string.pw_error, Toast.LENGTH_LONG).show();
                        if (onCancel != null) {
                            onCancel.run();
                        }
                    }
                });
            });
        });
        dialog.setOnDismissListener(d -> {
            hideKeyboard(activity, first);
            if (!done[0] && onCancel != null) {
                onCancel.run();
            }
        });
        keyboard(dialog);
        dialog.show();
    }

    private static void askUnlock(final Activity activity, final String reason,
            final Runnable onReady, final Runnable onCancel) {
        LinearLayout box = box(activity, reason);
        final EditText field = passwordField(activity, R.string.pw_unlock_hint);
        box.addView(field);
        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.pw_unlock_title)
                .setView(box)
                .setPositiveButton(R.string.dialog_ok, null)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
        final boolean[] done = {false};
        dialog.setOnShowListener(d -> {
            Button ok = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            ok.setOnClickListener(v -> {
                final String master = field.getText().toString();
                done[0] = true;
                hideKeyboard(activity, field);
                dialog.dismiss();
                inBackground(activity, () -> PasswordVault.unlock(activity, master), unlocked -> {
                    if (unlocked) {
                        onReady.run();
                    } else {
                        Toast.makeText(activity, R.string.pw_wrong, Toast.LENGTH_SHORT).show();
                        askUnlock(activity, reason, onReady, onCancel);
                    }
                });
            });
        });
        dialog.setOnDismissListener(d -> {
            hideKeyboard(activity, field);
            if (!done[0] && onCancel != null) {
                onCancel.run();
            }
        });
        keyboard(dialog);
        dialog.show();
    }

    private static void copy(Activity activity, String label, final String text) {
        final ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) {
            return;
        }
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text));
        Toast.makeText(activity, R.string.pw_copied, Toast.LENGTH_SHORT).show();
        // Other apps can read the clipboard on old Android: clear it again soon.
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            ClipData clip = clipboard.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null
                    && text.contentEquals(clip.getItemAt(0).getText())) {
                clipboard.setPrimaryClip(ClipData.newPlainText("", ""));
            }
        }, CLIPBOARD_CLEAR_MS);
    }

    /** The "Passwords" screen from the menu. */
    static void showManager(final Activity activity, final int theme) {
        ensureUnlocked(activity, null, () -> showList(activity, theme), null);
    }

    private static void showList(final Activity activity, final int theme) {
        final List<PasswordVault.Login> logins = PasswordVault.all();
        Collections.sort(logins, (a, b) -> a.host().compareTo(b.host()));
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, theme)
                .setTitle(R.string.pw_list_title)
                .setNeutralButton(R.string.pw_lock, (d, w) -> {
                    PasswordVault.lock();
                    Toast.makeText(activity, R.string.pw_locked, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.pw_delete_all, (d, w) -> confirmDeleteAll(activity, theme))
                .setPositiveButton(R.string.dialog_ok, null);
        if (logins.isEmpty()) {
            builder.setMessage(R.string.pw_empty);
        } else {
            String[] rows = new String[logins.size()];
            for (int i = 0; i < rows.length; i++) {
                PasswordVault.Login l = logins.get(i);
                rows[i] = l.host() + "\n" + (l.username.isEmpty()
                        ? activity.getString(R.string.pw_no_username) : l.username);
            }
            builder.setItems(rows, (d, which) -> showLogin(activity, theme, logins.get(which)));
        }
        builder.show();
    }

    private static void showLogin(final Activity activity, final int theme,
            final PasswordVault.Login login) {
        String[] actions = {activity.getString(R.string.pw_show),
                activity.getString(R.string.pw_copy_user), activity.getString(R.string.pw_copy_pass),
                activity.getString(R.string.pw_delete)};
        new AlertDialog.Builder(activity, theme)
                .setTitle(login.host() + (login.username.isEmpty() ? "" : " – " + login.username))
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        TextView text = new TextView(activity);
                        text.setText(login.password);
                        text.setTextSize(20);
                        text.setTextIsSelectable(true);
                        int pad = dp(activity, 24);
                        text.setPadding(pad, pad, pad, pad);
                        new AlertDialog.Builder(activity, theme)
                                .setTitle(login.host())
                                .setView(text)
                                .setPositiveButton(R.string.dialog_ok, null)
                                .show();
                    } else if (which == 1) {
                        copy(activity, "username", login.username);
                    } else if (which == 2) {
                        copy(activity, "password", login.password);
                    } else {
                        new AlertDialog.Builder(activity, theme)
                                .setMessage(activity.getString(R.string.pw_delete_confirm, login.host()))
                                .setPositiveButton(R.string.pw_delete, (d2, w2) -> {
                                    try {
                                        PasswordVault.remove(activity, login.guid);
                                    } catch (Exception e) {
                                        Toast.makeText(activity, R.string.pw_error, Toast.LENGTH_LONG).show();
                                    }
                                    showManager(activity, theme);
                                })
                                .setNegativeButton(R.string.dialog_cancel, null)
                                .show();
                    }
                })
                .show();
    }

    private static void confirmDeleteAll(final Activity activity, final int theme) {
        new AlertDialog.Builder(activity, theme)
                .setTitle(R.string.pw_delete_all)
                .setMessage(R.string.pw_delete_all_confirm)
                .setPositiveButton(R.string.pw_delete, (d, w) -> {
                    PasswordVault.delete(activity);
                    Toast.makeText(activity, R.string.pw_deleted_all, Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show();
    }
}
