package com.example.geckobrowser;

import android.app.AlertDialog;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Extensions the user installs: from addons.mozilla.org or from a file, and their list. */
final class Extensions {

    private static final String ADDONS_SITE = "https://addons.mozilla.org/android/";

    private final MainActivity activity;
    private final GeckoRuntime runtime;
    private final WebExtensionController controller;
    /** Installed extensions (not the browser's own), by id; kept up to date from Gecko's list. */
    private static final Map<String, WebExtension> installed = new HashMap<>();
    private static final Map<String, WebExtension.Action> actions = new HashMap<>();
    /** What is being installed right now, for the question to the user; 0 = nothing. */
    private int installSource;
    private Dialog popup;

    Extensions(MainActivity activity, GeckoRuntime runtime) {
        this.activity = activity;
        this.runtime = runtime;
        this.controller = runtime.getWebExtensionController();
        controller.setPromptDelegate(new Prompts());
        controller.setExtensionProcessDelegate(
                new WebExtensionController.ExtensionProcessDelegate() {
            @Override
            public void onDisabledProcessSpawning() {
                // Gecko gives up after a few crashes; the site rules live there too.
                controller.enableExtensionProcessSpawning();
            }
        });
        refresh(null);
    }

    /**
     * Extensions normally run inside the browser's main process. A 32-bit process on Android 4
     * has under 2 GB of addresses, and Dalvik reserves up to a third of them: a big extension
     * (uBlock Origin) then makes memory mapping fail and the browser breaks. So they get their
     * own process, but only when there are any, as it costs memory. Takes effect at start.
     */
    static boolean needOwnProcess(Context context) {
        File[] profiles = new File(context.getFilesDir(), "mozilla").listFiles();
        for (File profile : profiles == null ? new File[0] : profiles) {
            String[] packages = new File(profile, "extensions").list();
            for (String name : packages == null ? new String[0] : packages) {
                if (name.endsWith(".xpi")) {
                    return true;
                }
            }
        }
        return false;
    }

    /* ---------------- Installing ---------------- */

    private interface Source {
        File fetch(File target) throws IOException;
    }

    void installFromSite(final String slug) {
        install(R.string.ext_from_site,
                target -> ExtensionPackage.download(runtime, slug, target));
    }

    void installFromFile(final Uri uri) {
        final Context context = activity.getApplicationContext();
        install(R.string.ext_from_file, target -> {
            InputStream in = context.getContentResolver().openInputStream(uri);
            if (in == null) {
                throw new IOException("cannot read " + uri);
            }
            ExtensionPackage.save(in, target);
            return target;
        });
    }

    private void install(final int source, final Source from) {
        if (installSource != 0) {
            return;
        }
        installSource = source;
        final ProgressDialog progress = ProgressDialog.show(activity, null,
                activity.getString(R.string.ext_working), true, false);
        final File downloaded = new File(activity.getCacheDir(), "extension.xpi");
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            File ready = null;
            int problem = R.string.ext_error;
            try {
                ready = from.fetch(downloaded);
                ExtensionPackage.check(ready);
            } catch (ExtensionPackage.Problem e) {
                ready = null;
                problem = e.text;
            } catch (Exception e) {
                ready = null;
                Log.w("GeckoBrowser", "Extension not fetched", e);
            }
            final File file = ready;
            final int text = problem;
            main.post(() -> {
                if (file == null) {
                    finish(progress, downloaded);
                    toast(activity.getString(text));
                    return;
                }
                dismiss(progress); // Gecko asks through Prompts now
                controller.install(Uri.fromFile(file).toString()).accept(extension -> {
                    finish(progress, downloaded);
                    refresh(null);
                    if (Boolean.TRUE.equals(runtime.getSettings().getExtensionsProcessEnabled())) {
                        toast(activity.getString(R.string.ext_installed, name(extension)));
                    } else {
                        offerRestart(name(extension));
                    }
                }, error -> {
                    finish(progress, downloaded);
                    int code = error instanceof WebExtension.InstallException
                            ? ((WebExtension.InstallException) error).code : 0;
                    if (code != WebExtension.InstallException.ErrorCodes.ERROR_USER_CANCELED) {
                        Log.w("GeckoBrowser", "Extension not installed", error);
                        toast(activity.getString(
                                code == WebExtension.InstallException.ErrorCodes.ERROR_INCOMPATIBLE
                                        ? R.string.ext_error_version
                                : code == WebExtension.InstallException.ErrorCodes
                                        .ERROR_SIGNEDSTATE_REQUIRED
                                        ? R.string.ext_error_unsigned : R.string.ext_error));
                    }
                });
            });
        }, "extension").start();
    }

    /** The first extension: its own process only comes with a new start. */
    private void offerRestart(String name) {
        new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(activity.getString(R.string.ext_installed, name))
                .setMessage(R.string.ext_restart_text)
                .setPositiveButton(R.string.ext_restart, (d, w) -> activity.restartBrowser())
                .setNegativeButton(R.string.ext_later, null)
                .show();
    }

    private void finish(ProgressDialog progress, File file) {
        installSource = 0;
        dismiss(progress);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    /* ---------------- Extensions from GeckoView 118 ---------------- */

    /** Extensions being replaced; the user has agreed to them when installing them. */
    private static final java.util.Set<String> replacing = new java.util.HashSet<>();

    /**
     * uBlock Origin builds its filters in memory and holds every page until they are ready. One of
     * its standard lists (malicious addresses) has grown to about 36 MB of text: on phones with
     * little memory uBlock then cannot even save the result and starts over at each launch. The
     * list is the user's choice, so only tell them, once.
     */
    private void adviseUblock(final WebExtension extension) {
        final android.content.SharedPreferences data =
                activity.getSharedPreferences("dataPrefs", Context.MODE_PRIVATE);
        final String options = extension.metaData.optionsPageUrl;
        if (data.getBoolean("ublockAdvice", false) || options == null
                || !MainActivity.isSmallPhone(activity) || activity.isFinishing()) {
            return;
        }
        data.edit().putBoolean("ublockAdvice", true).apply();
        new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(R.string.ublock_slow_title)
                .setMessage(R.string.ublock_slow_message)
                .setPositiveButton(R.string.ublock_slow_open,
                        (d, w) -> activity.openInNewTab(options + "#3p-filters.html"))
                .setNegativeButton(R.string.dialog_ok, null)
                .show();
    }

    /**
     * Versions up to 0.8 had to repack extensions, which removed Mozilla's signature, and this
     * engine switches those off. Puts the signed version in their place; same id, so settings
     * and data stay.
     */
    private void replaceUnsigned(final WebExtension extension) {
        final android.content.SharedPreferences data =
                activity.getSharedPreferences("dataPrefs", Context.MODE_PRIVATE);
        final String told = "extNotReplaced:" + extension.id;
        if (data.getBoolean(told, false) || !replacing.add(extension.id)) {
            return;
        }
        final String name = name(extension);
        final File file = new File(activity.getCacheDir(),
                "replace-" + Integer.toHexString(extension.id.hashCode()) + ".xpi");
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                ExtensionPackage.download(runtime, extension.id, file);
                main.post(() -> controller.install(Uri.fromFile(file).toString()).accept(done -> {
                    replaced(extension.id, file);
                    toast(activity.getString(R.string.ext_replaced, name));
                    refresh(null);
                }, error -> {
                    Log.w("GeckoBrowser", "Extension not replaced: " + extension.id, error);
                    replaced(extension.id, file); // next try at the next start
                }));
            } catch (ExtensionPackage.Problem e) {
                main.post(() -> {
                    replaced(extension.id, file);
                    data.edit().putBoolean(told, true).apply();
                    toast(activity.getString(R.string.ext_not_replaced, name));
                });
            } catch (IOException e) {
                Log.w("GeckoBrowser", "Signed extension not fetched: " + extension.id, e);
                main.post(() -> replaced(extension.id, file));
            }
        }, "extension-replace").start();
    }

    private static void replaced(String id, File file) {
        replacing.remove(id);
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static void dismiss(Dialog dialog) {
        try {
            dialog.dismiss();
        } catch (IllegalArgumentException ignored) {
            // the activity went away meanwhile
        }
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }

    private final class Prompts implements WebExtensionController.PromptDelegate {
        @Override
        public GeckoResult<WebExtension.PermissionPromptResponse> onInstallPromptRequest(
                WebExtension extension, String[] permissions, String[] origins,
                String[] dataCollection) {
            return askInstall(extension, permissions, origins).map(answer ->
                    new WebExtension.PermissionPromptResponse(
                            answer == AllowOrDeny.ALLOW, false, false));
        }

        private GeckoResult<AllowOrDeny> askInstall(WebExtension extension,
                String[] permissions, String[] origins) {
            if (MainActivity.UBLOCK_ID.equals(extension.id) && installSource == 0) {
                return GeckoResult.allow(); // the ad blocker switched on in settings
            }
            if (replacing.contains(extension.id)) {
                return GeckoResult.allow();
            }
            if (installSource == 0) {
                return GeckoResult.deny(); // web pages cannot install anything themselves
            }
            StringBuilder text = new StringBuilder(activity.getString(installSource));
            text.append("\n\n").append(permissions(permissions, origins));
            return ask(activity.getString(R.string.ext_install_title, name(extension)),
                    text.toString(), R.string.ext_install);
        }

        @Override
        public GeckoResult<AllowOrDeny> onUpdatePrompt(WebExtension updated,
                String[] newPermissions, String[] newOrigins, String[] newDataCollection) {
            return ask(activity.getString(R.string.ext_install_title, name(updated)),
                    permissions(newPermissions, newOrigins), R.string.ext_install);
        }

        @Override
        public GeckoResult<AllowOrDeny> onOptionalPrompt(WebExtension extension,
                String[] permissions, String[] origins, String[] dataCollection) {
            return ask(name(extension), permissions(permissions, origins), R.string.ext_allow);
        }
    }

    private GeckoResult<AllowOrDeny> ask(String title, String message, int yes) {
        final GeckoResult<AllowOrDeny> result = new GeckoResult<>();
        final boolean[] allowed = {false};
        AlertDialog dialog = new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(yes, (d, w) -> allowed[0] = true)
                .setNegativeButton(R.string.dialog_cancel, null)
                .create();
        dialog.setOnDismissListener(d -> result.complete(
                        allowed[0] ? AllowOrDeny.ALLOW : AllowOrDeny.DENY)); // the builder has it only from Android 4.2
        dialog.show();
        return result;
    }

    private String permissions(String[] permissions, String[] origins) {
        StringBuilder list = new StringBuilder();
        boolean everywhere = false;
        StringBuilder sites = new StringBuilder();
        for (String origin : origins == null ? new String[0] : origins) {
            everywhere |= origin.equals("<all_urls>") || origin.matches("(\\*|https?)://\\*/.*");
            sites.append(sites.length() > 0 ? ", " : "").append(origin);
        }
        if (everywhere) {
            list.append("• ").append(activity.getString(R.string.ext_all_sites)).append('\n');
        } else if (sites.length() > 0) {
            list.append("• ").append(activity.getString(R.string.ext_some_sites, sites)).append('\n');
        }
        for (String permission : permissions == null ? new String[0] : permissions) {
            list.append("• ").append(permission).append('\n');
        }
        return list.length() == 0 ? activity.getString(R.string.ext_no_permissions)
                : activity.getString(R.string.ext_permissions) + "\n" + list.toString().trim();
    }

    /* ---------------- Installed extensions ---------------- */

    private static String name(WebExtension extension) {
        return extension.metaData.name == null ? extension.id : extension.metaData.name;
    }

    /** Reads the list from Gecko and connects buttons and tabs of every extension. */
    void refresh(final Runnable done) {
        controller.list().accept(extensions -> {
            installed.clear();
            for (WebExtension extension : extensions == null
                    ? new ArrayList<WebExtension>() : extensions) {
                if (!extension.isBuiltIn) {
                    installed.put(extension.id, extension);
                    extension.setActionDelegate(new Actions());
                    extension.setTabDelegate(new Tabs());
                    if ((extension.metaData.disabledFlags
                            & WebExtension.DisabledFlags.SIGNATURE) != 0) {
                        replaceUnsigned(extension);
                    } else if (MainActivity.UBLOCK_ID.equals(extension.id)
                            && extension.metaData.enabled) {
                        adviseUblock(extension);
                    }
                }
            }
            for (GeckoSession session : activity.openSessions()) {
                connect(session);
            }
            if (done != null) {
                done.run();
            }
        }, error -> Log.w("GeckoBrowser", "No list of extensions", error));
    }

    /** Lets extensions close and change this tab. */
    void connect(GeckoSession session) {
        for (WebExtension extension : installed.values()) {
            session.getWebExtensionController().setTabDelegate(extension,
                    new WebExtension.SessionTabDelegate() {
                @Override
                public GeckoResult<AllowOrDeny> onCloseTab(WebExtension source,
                        GeckoSession closing) {
                    return activity.closeTabOf(closing) ? GeckoResult.allow() : GeckoResult.deny();
                }

                @Override
                public GeckoResult<AllowOrDeny> onUpdateTab(WebExtension source,
                        GeckoSession updated, WebExtension.UpdateTabDetails details) {
                    return GeckoResult.allow();
                }
            });
        }
    }

    private final class Tabs implements WebExtension.TabDelegate {
        @Override
        public GeckoResult<GeckoSession> onNewTab(WebExtension source,
                WebExtension.CreateTabDetails details) {
            closePopup();
            return activity.openNewWindow(details.url);
        }

        @Override
        public void onOpenOptionsPage(WebExtension source) {
            closePopup();
            activity.openInNewTab(source.metaData.optionsPageUrl);
        }
    }

    private final class Actions implements WebExtension.ActionDelegate {
        @Override
        public void onBrowserAction(WebExtension extension, GeckoSession session,
                WebExtension.Action action) {
            if (session == null) {
                actions.put(extension.id, action);
            }
        }

        @Override
        public GeckoResult<GeckoSession> onTogglePopup(WebExtension extension,
                WebExtension.Action action) {
            return showPopup(extension);
        }

        @Override
        public GeckoResult<GeckoSession> onOpenPopup(WebExtension extension,
                WebExtension.Action action) {
            return showPopup(extension);
        }
    }

    private void closePopup() {
        if (popup != null) {
            dismiss(popup);
        }
    }

    /** The window behind an extension's toolbar button. */
    private GeckoResult<GeckoSession> showPopup(WebExtension extension) {
        closePopup();
        final GeckoSession session = new GeckoSession();
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onCloseRequest(GeckoSession closing) {
                closePopup();
            }
        });
        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession opener, String uri) {
                closePopup();
                activity.openInNewTab(uri);
                return null;
            }
        });
        session.open(runtime);
        final GeckoView view = new GeckoView(activity);
        view.setSession(session);
        boolean dark = UiTheme.current(activity).dark;
        final Dialog dialog = new Dialog(activity, dark
                ? android.R.style.Theme_DeviceDefault_Dialog
                : android.R.style.Theme_DeviceDefault_Light_Dialog);
        dialog.setTitle(name(extension));
        // The page is drawn below the window, so dimming would darken it as well.
        dialog.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        dialog.setContentView(view, new android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT));
        android.util.DisplayMetrics metrics = activity.getResources().getDisplayMetrics();
        dialog.getWindow().setLayout(metrics.widthPixels * 19 / 20, metrics.heightPixels * 4 / 5);
        dialog.setOnDismissListener(d -> {
            if (popup == dialog) {
                popup = null;
            }
            view.releaseSession();
            session.close();
        });
        popup = dialog;
        dialog.show();
        return GeckoResult.fromValue(session);
    }

    /* ---------------- The "Extensions" screen ---------------- */

    void showList() {
        refresh(this::showLoadedList);
    }

    private void showLoadedList() {
        final List<WebExtension> list = new ArrayList<>(installed.values());
        java.util.Collections.sort(list, (a, b) -> name(a).compareToIgnoreCase(name(b)));
        AlertDialog.Builder builder = new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(R.string.menu_extensions)
                .setPositiveButton(R.string.ext_find, (d, w) -> activity.openInNewTab(ADDONS_SITE))
                .setNeutralButton(R.string.ext_file, (d, w) -> activity.pickExtensionFile())
                .setNegativeButton(R.string.dialog_cancel, null);
        if (list.isEmpty()) {
            builder.setMessage(R.string.ext_empty);
        } else {
            String[] rows = new String[list.size()];
            for (int i = 0; i < rows.length; i++) {
                WebExtension extension = list.get(i);
                rows[i] = name(extension) + "\n" + extension.metaData.version
                        + (extension.metaData.enabled ? ""
                        : " – " + activity.getString(R.string.ext_off));
            }
            builder.setItems(rows, (d, which) -> showExtension(list.get(which)));
        }
        builder.show();
    }

    private void showExtension(final WebExtension extension) {
        final List<String> names = new ArrayList<>();
        final List<Runnable> steps = new ArrayList<>();
        final WebExtension.Action action = actions.get(extension.id);
        final boolean on = extension.metaData.enabled;
        if (on && action != null && !Boolean.FALSE.equals(action.enabled)) {
            add(names, steps, R.string.ext_open, action::click);
        }
        final String options = extension.metaData.optionsPageUrl;
        if (on && options != null && !options.isEmpty()) {
            add(names, steps, R.string.ext_options, () -> activity.openInNewTab(options));
        }
        add(names, steps, on ? R.string.ext_turn_off : R.string.ext_turn_on, () -> {
            actions.remove(extension.id);
            change(on ? controller.disable(extension, WebExtensionController.EnableSource.USER)
                    : controller.enable(extension, WebExtensionController.EnableSource.USER));
        });
        final boolean inPrivate = extension.metaData.allowedInPrivateBrowsing;
        add(names, steps, inPrivate ? R.string.ext_private_off : R.string.ext_private_on,
                () -> change(controller.setAllowedInPrivateBrowsing(extension, !inPrivate)));
        add(names, steps, R.string.ext_remove, () -> new AlertDialog.Builder(activity,
                activity.dialogTheme())
                .setMessage(activity.getString(R.string.ext_remove_confirm, name(extension)))
                .setPositiveButton(R.string.ext_remove, (d, w) -> {
                    actions.remove(extension.id);
                    controller.uninstall(extension).accept(
                            ignored -> refresh(null), this::failed);
                })
                .setNegativeButton(R.string.dialog_cancel, null)
                .show());
        new AlertDialog.Builder(activity, activity.dialogTheme())
                .setTitle(name(extension))
                .setItems(names.toArray(new String[0]), (d, which) -> steps.get(which).run())
                .show();
    }

    private void add(List<String> names, List<Runnable> steps, int text, Runnable step) {
        names.add(activity.getString(text));
        steps.add(step);
    }

    private void change(GeckoResult<WebExtension> result) {
        result.accept(extension -> showList(), this::failed);
    }

    private void failed(Throwable error) {
        Log.w("GeckoBrowser", "Extension change failed", error);
        toast(activity.getString(R.string.ext_error));
    }
}
