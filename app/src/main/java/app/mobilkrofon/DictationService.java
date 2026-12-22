package app.mobilkrofon;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.InputMethod;
import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Build;
import android.text.InputType;
import android.view.accessibility.AccessibilityEvent;
import android.view.inputmethod.EditorInfo;

import androidx.annotation.MainThread;
import androidx.annotation.RequiresApi;

import java.lang.ref.WeakReference;
import java.util.function.Consumer;

/** Optional Android 13+ input bridge. All calls and lifecycle callbacks run on the main thread. */
public final class DictationService extends AccessibilityService {
    public enum Result { SUBMITTED, DISABLED, NO_FIELD, PROTECTED, CHANGED, FAILED }

    private static WeakReference<DictationService> active = new WeakReference<>(null);

    @Override protected void onServiceConnected() {
        active = new WeakReference<>(this);
    }

    @Override public boolean onUnbind(Intent intent) {
        if (active.get() == this) active.clear();
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if (active.get() == this) active.clear();
        super.onDestroy();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}
    @Override public void onInterrupt() {}

    @MainThread public static boolean available() {
        DictationService service = active.get();
        return Build.VERSION.SDK_INT >= 33 && service != null && Api33.ready(service);
    }

    /** Capture once on the first bubble tap, before microphone or model startup. */
    @MainThread public static Target capture() {
        return new Target(current());
    }

    private static Field current() {
        DictationService service = active.get();
        if (Build.VERSION.SDK_INT < 33 || service == null) return new Field(Result.DISABLED);
        try {
            return Api33.current(service);
        } catch (RuntimeException unavailable) {
            return new Field(Result.FAILED);
        }
    }

    @RequiresApi(33)
    private static final class Api33 {
        static boolean ready(DictationService service) {
            return service.getInputMethod() != null;
        }

        static Field current(DictationService service) {
            InputMethod ime = service.getInputMethod();
            if (ime == null) return new Field(Result.DISABLED);
            KeyguardManager lock = service.getSystemService(KeyguardManager.class);
            if (lock == null || lock.isKeyguardLocked()) return new Field(Result.PROTECTED);
            EditorInfo info = ime.getCurrentInputEditorInfo();
            if (!ime.getCurrentInputStarted() || info == null || info.packageName == null
                    || info.packageName.isEmpty()) return new Field(Result.NO_FIELD);
            InputMethod.AccessibilityInputConnection connection = ime.getCurrentInputConnection();
            if (connection == null) return new Field(Result.NO_FIELD);
            // Android creates a new connection wrapper on every getter call. EditorInfo belongs
            // to the input session and is replaced when the editor changes or restarts.
            return new Field(info, info.inputType, text -> connection.commitText(text, 1, null));
        }
    }

    /** Only holds the live input connection for the duration of capture or submission. */
    static final class Field {
        final Object session;
        final Result blocked;
        final Consumer<String> commit;

        Field(Result blocked) {
            this.blocked = blocked;
            session = null;
            commit = null;
        }

        Field(Object session, int type, Consumer<String> commit) {
            this.session = session;
            this.commit = commit;
            int kind = type & InputType.TYPE_MASK_CLASS;
            int variation = type & InputType.TYPE_MASK_VARIATION;
            if ((kind == InputType.TYPE_CLASS_TEXT &&
                    (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                     variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                     variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                    (kind == InputType.TYPE_CLASS_NUMBER &&
                     variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
                blocked = Result.PROTECTED;
            } else {
                blocked = kind == InputType.TYPE_CLASS_TEXT ? null : Result.NO_FIELD;
            }
        }
    }

    public static final class Target {
        // Never retain a connection or keep editor metadata alive after the field loses focus.
        private final WeakReference<Object> session;
        private final Result blocked;
        private boolean used;

        Target(Field start) {
            session = new WeakReference<>(start.session);
            blocked = start.blocked;
        }

        boolean protectedField() { return blocked == Result.PROTECTED; }
        boolean enabledAtStart() { return blocked != Result.DISABLED; }

        /** SUBMITTED means Android received a request. commitText has no delivery receipt. */
        @MainThread public Result insert(String text) {
            return insert(text, current());
        }

        Result insert(String text, Field end) {
            if (used) return Result.FAILED;
            used = true;
            if (blocked == Result.PROTECTED || end.blocked == Result.PROTECTED) return Result.PROTECTED;
            if (blocked != null) return blocked;
            Object start = session.get();
            if (start == null || start != end.session) return Result.CHANGED;
            if (end.blocked != null) return end.blocked;
            if (text == null || text.trim().isEmpty()) return Result.FAILED;
            try {
                end.commit.accept(text.replace('\r', ' ').replace('\n', ' '));
                return Result.SUBMITTED;
            } catch (RuntimeException disconnected) {
                return Result.FAILED;
            }
        }
    }
}
