package app.mobilkrofon;

import android.text.InputType;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import app.mobilkrofon.DictationService.Field;
import app.mobilkrofon.DictationService.Result;
import app.mobilkrofon.DictationService.Target;

import static org.junit.Assert.*;

public class DictationServiceTest {
    private final List<String> submissions = new ArrayList<>();
    private final Object session = new Object();
    private final Field editor = new Field(session, InputType.TYPE_CLASS_TEXT, submissions::add);

    @Test public void commitsOnceToTheSameTextSession() {
        Target target = new Target(editor);
        Field current = new Field(session, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                submissions::add);
        assertEquals(Result.SUBMITTED, target.insert("İyi günler\nGood morning", current));
        assertEquals(Result.FAILED, target.insert("again", current));
        assertEquals(List.of("İyi günler Good morning"), submissions);
    }

    @Test public void neverRetargetsAfterFocusChangeOrDisconnection() {
        Field next = new Field(new Object(), InputType.TYPE_CLASS_TEXT, submissions::add);
        assertEquals(Result.CHANGED, new Target(editor).insert("test", next));
        assertEquals(Result.CHANGED, new Target(editor).insert("test", new Field(Result.NO_FIELD)));
        assertEquals(Result.CHANGED, new Target(editor).insert("test", new Field(Result.DISABLED)));
        assertEquals(Result.DISABLED, new Target(new Field(Result.DISABLED)).insert("test", editor));
        assertEquals(Result.NO_FIELD, new Target(new Field(Result.NO_FIELD)).insert("test", editor));
        assertTrue(submissions.isEmpty());
    }

    @Test public void passwordAtEitherEndPreventsSubmission() {
        for (int type : new int[] {
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD }) {
            Field password = new Field(session, type | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
                    submissions::add);
            assertEquals(Result.PROTECTED, new Target(editor).insert("test", password));
            assertEquals(Result.PROTECTED, new Target(password).insert("test", editor));
        }
        assertTrue(submissions.isEmpty());
    }

    @Test public void refusesNonTextInputsAndEmptyResults() {
        for (int type : new int[] { InputType.TYPE_NULL, InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME }) {
            Field other = new Field(session, type, submissions::add);
            assertEquals(Result.NO_FIELD, new Target(other).insert("test", other));
        }
        assertEquals(Result.FAILED, new Target(editor).insert("  \n", editor));
        assertTrue(submissions.isEmpty());
    }

    @Test public void editorFailureDoesNotRetry() {
        Target target = new Target(editor);
        Field broken = new Field(session, InputType.TYPE_CLASS_TEXT, s -> { throw new IllegalStateException(); });
        assertEquals(Result.FAILED, target.insert("test", broken));
        assertEquals(Result.FAILED, target.insert("test", editor));
        assertTrue(submissions.isEmpty());
    }
}
