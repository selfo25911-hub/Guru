package com.example.longpresscopy; // <-- change this to your package if needed

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.util.Log;
import android.view.ActionMode;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.WeakHashMap;

/**
 * LongPressCopyHelper
 *
 * Reusable helper to enable long-press -> copy behavior for TextView/EditText.
 *
 * Usage:
 *   LongPressCopyHelper.enable(textView); // default toast "Copied"
 *   LongPressCopyHelper.enable(textView, "Copied");
 *   LongPressCopyHelper.disable(textView); // to remove helper and restore previous listeners/callbacks
 *
 * Features:
 * - Preserves existing OnLongClickListener when possible (uses reflection to read it; if not available, we still set our wrapper but saved prior).
 * - For selectable TextViews / EditText, installs a custom selection ActionMode callback that shows a toast when "Copy" is pressed; delegates actual copy to TextView's default handler.
 * - For non-selectable TextViews, shows a small PopupMenu with a "Copy" option, and copies the entire text.
 * - Safe for null/empty text. Works on Android 7.0+ (minSdk 24).
 */
public final class LongPressCopyHelper {

    private static final String TAG = "LongPressCopyHelper";

    // Map to keep helper state per TextView (weak references so views can be GC'ed)
    private static final WeakHashMap<TextView, HelperData> INSTANCES = new WeakHashMap<>();

    private LongPressCopyHelper() { /* no instances */ }

    /**
     * Enable helper with default toast text "Copied".
     */
    public static void enable(final TextView textView) {
        enable(textView, "Copied");
    }

    /**
     * Enable helper with custom toast text.
     */
    public static void enable(final TextView textView, final String toastText) {
        if (textView == null) return;

        // If already enabled, update toast text and return
        HelperData existing = INSTANCES.get(textView);
        if (existing != null) {
            existing.toastText = toastText;
            return;
        }

        final Context ctx = textView.getContext();
        final boolean selectable = textView.isTextSelectable() || (textView instanceof EditText);

        final HelperData data = new HelperData();
        data.toastText = toastText;
        data.isSelectable = selectable;
        INSTANCES.put(textView, data);

        if (selectable) {
            // INSTALL selection ActionMode callback that shows a toast when "Copy" is used.
            // Preserve any existing custom callback if possible.
            ActionMode.Callback prior = getExistingSelectionCallback(textView);
            data.originalSelectionCallback = prior;

            ActionMode.Callback wrapper = new ActionMode.Callback() {
                @Override
                public boolean onCreateActionMode(ActionMode mode, android.view.Menu menu) {
                    if (prior != null) {
                        return prior.onCreateActionMode(mode, menu);
                    }
                    return true;
                }

                @Override
                public boolean onPrepareActionMode(ActionMode mode, android.view.Menu menu) {
                    if (prior != null) {
                        return prior.onPrepareActionMode(mode, menu);
                    }
                    return true;
                }

                @Override
                public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
                    int id = item.getItemId();
                    if (id == android.R.id.copy) {
                        boolean handled = textView.onTextContextMenuItem(android.R.id.copy);
                        if (handled) {
                            showToast(ctx, toastText);
                        } else {
                            // Fallback: copy entire text if default copy didn't work
                            CharSequence sel = textView.getText();
                            if (sel != null) {
                                copyToClipboard(ctx, sel.toString());
                                showToast(ctx, toastText);
                            }
                        }
                        mode.finish();
                        return true;
                    }

                    if (prior != null) {
                        boolean ret = prior.onActionItemClicked(mode, item);
                        if (ret) mode.finish();
                        return ret;
                    } else {
                        boolean ret = textView.onTextContextMenuItem(id);
                        if (ret) mode.finish();
                        return ret;
                    }
                }

                @Override
                public void onDestroyActionMode(ActionMode mode) {
                    if (prior != null) prior.onDestroyActionMode(mode);
                }
            };

            textView.setCustomSelectionActionModeCallback(wrapper);
            data.ourSelectionCallback = wrapper;

            // Preserve any existing OnLongClickListener (so disable can restore). We don't override long-click for selectable.
            View.OnLongClickListener priorLong = getExistingOnLongClickListener(textView);
            data.originalLongClickListener = priorLong;
            return;
        }

        // Non-selectable textView: wrap existing OnLongClickListener (if any) so we can chain.
        final View.OnLongClickListener priorLong = getExistingOnLongClickListener(textView);
        data.originalLongClickListener = priorLong;

        View.OnLongClickListener wrapperLong = new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(final View v) {
                // Call prior first; if it consumed, do not proceed
                if (priorLong != null) {
                    try {
                        boolean consumed = priorLong.onLongClick(v);
                        if (consumed) {
                            return true;
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "priorOnLongClick threw", t);
                    }
                }

                CharSequence cs = textView.getText();
                final String fullText = (cs == null) ? "" : cs.toString();
                if (fullText.length() == 0) {
                    // Nothing to copy; consume the event
                    return true;
                }

                PopupMenu popup = new PopupMenu(textView.getContext(), v);
                popup.getMenu().add(Menu.NONE, 1, 1, "Copy");
                popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
                    @Override
                    public boolean onMenuItemClick(MenuItem item) {
                        if (item.getItemId() == 1) {
                            copyToClipboard(textView.getContext(), fullText);
                            showToast(textView.getContext(), toastText);
                            return true;
                        }
                        return false;
                    }
                });
                popup.show();
                return true;
            }
        };

        data.ourLongClickListener = wrapperLong;
        // Set our wrapper (we saved prior above)
        textView.setOnLongClickListener(wrapperLong);
    }

    /**
     * Disable helper for the given TextView and attempt to restore previous listeners/callbacks.
     */
    public static void disable(final TextView textView) {
        if (textView == null) return;
        HelperData data = INSTANCES.remove(textView);
        if (data == null) return;

        try {
            if (data.isSelectable) {
                textView.setCustomSelectionActionModeCallback(data.originalSelectionCallback);
                if (data.originalLongClickListener != null) {
                    textView.setOnLongClickListener(data.originalLongClickListener);
                } else {
                    if (data.ourLongClickListener != null) {
                        textView.setOnLongClickListener(null);
                    }
                }
            } else {
                if (data.originalLongClickListener != null) {
                    textView.setOnLongClickListener(data.originalLongClickListener);
                } else {
                    textView.setOnLongClickListener(null);
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to restore listeners: " + t);
        }
    }

    // =============================================================================================
    // Internals
    // =============================================================================================

    private static class HelperData {
        String toastText;
        boolean isSelectable;
        View.OnLongClickListener originalLongClickListener;
        View.OnLongClickListener ourLongClickListener;
        ActionMode.Callback originalSelectionCallback;
        ActionMode.Callback ourSelectionCallback;
    }

    private static void copyToClipboard(Context ctx, String text) {
        if (ctx == null || text == null) return;
        try {
            ClipboardManager clipboard = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) return;
            ClipData clip = ClipData.newPlainText("text", text);
            clipboard.setPrimaryClip(clip);
        } catch (Throwable t) {
            Log.w(TAG, "copyToClipboard failed", t);
        }
    }

    private static void showToast(Context ctx, String toastText) {
        if (ctx == null || toastText == null) return;
        Toast.makeText(ctx, toastText, Toast.LENGTH_SHORT).show();
    }

    /**
     * Try to extract any existing OnLongClickListener via reflection.
     * Returns null if not available or on error.
     */
    private static View.OnLongClickListener getExistingOnLongClickListener(View v) {
        if (v == null) return null;
        try {
            Field listenerInfoField = View.class.getDeclaredField("mListenerInfo");
            listenerInfoField.setAccessible(true);
            Object listenerInfo = listenerInfoField.get(v);
            if (listenerInfo == null) {
                return null;
            }
            Field onLongClickField = listenerInfo.getClass().getDeclaredField("mOnLongClickListener");
            onLongClickField.setAccessible(true);
            Object listener = onLongClickField.get(listenerInfo);
            if (listener instanceof View.OnLongClickListener) {
                return (View.OnLongClickListener) listener;
            }
        } catch (Throwable t) {
            // Reflection may fail; that's OK.
            Log.d(TAG, "Could not read existing OnLongClickListener via reflection: " + t);
        }
        return null;
    }

    /**
     * Try to get the current custom selection ActionMode callback if set.
     */
    private static ActionMode.Callback getExistingSelectionCallback(TextView tv) {
        if (tv == null) return null;
        try {
            Method m = TextView.class.getMethod("getCustomSelectionActionModeCallback");
            Object obj = m.invoke(tv);
            if (obj instanceof ActionMode.Callback) {
                return (ActionMode.Callback) obj;
            }
        } catch (Throwable t) {
            // Not available or failed; ignore.
            Log.d(TAG, "getExistingSelectionCallback reflection failed: " + t);
        }
        return null;
    }
}
