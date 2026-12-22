package app.mobilkrofon;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class TranscriptTest {
    @Test public void searchHandlesTurkishAndEnglishIWithoutOffsetDrift() {
        assertEquals(Transcript.searchKey("İZMİR IŞIK SHOPPING LIST"),
                Transcript.searchKey("İzmir ışık shopping list"));
        assertEquals(5, Transcript.searchKey("İşte I need milk").indexOf("i need"));
    }

    @Test public void dictionaryCorrectsWholeTurkishWordsAndPhrasesOnly() {
        Transcript t = new Transcript("  izmir = İzmir  \r\nışık=Işık\nses kaydı=Ses Kaydı\n"
                + "eksik kural\n=boş\nİzmirli=");
        t.accept("İZMİR, İZMİRLİ IŞIK ışıklar ses kaydı!", 1000);
        assertEquals("İzmir, İZMİRLİ Işık ışıklar Ses Kaydı!", t.text);
    }

    @Test public void dictionaryTreatsRegexAndReplacementSymbolsAsPlainText() {
        Transcript t = new Transcript("c++=C++\nfiyat=$5\\gün\nörnek=x=y");
        t.accept("c++ fiyat örnek", 1000);
        assertEquals("C++ $5\\gün x=y", t.text);
    }

    @Test public void partialResultsReplaceOnlyTheChangedSuffix() {
        Transcript t = new Transcript("pazar=Pazar");
        assertTrue(t.accept("bugün salı", 1600));
        List<Long> original = List.copyOf(t.times);
        assertFalse(t.accept("bugün salı", 2100));
        assertEquals(original, t.times);

        assertTrue(t.accept("bugün pazar sabahı", 2400));
        assertEquals("bugün Pazar sabahı", t.text);
        assertEquals(original, t.times.subList(0, 2));
        assertTrue(t.times.get(2) >= t.times.get(1));

        t.accept("bugün", 2600);
        assertEquals(List.of("bugün"), t.words);
        assertEquals(List.of(original.get(0)), t.times);
        t.accept("bugün  hava\nçok\tgüzel", 3200);
        assertEquals("bugün hava çok güzel", t.text);
        assertEquals(t.words.size(), t.times.size());
        assertEquals(original.get(0), t.times.get(0));
    }

    @Test public void withdrawnResultClearsAllTimedText() {
        Transcript t = new Transcript("");
        t.accept("yanlış algılama", 500);
        t.accept("", 800);
        assertTrue(t.words.isEmpty());
        assertTrue(t.times.isEmpty());
        assertEquals("", t.text);
        assertEquals("", t.export("SRT", 800));
        assertEquals("WEBVTT\n\n", t.export("VTT", 800));
    }

    @Test public void aPauseEndsTheCaptionWithoutFillingTheEntireSilence() {
        Transcript t = withPause();
        assertEquals(List.of(
                new Transcript.Cue(0, 2700, "ilk cümle"),
                new Transcript.Cue(3000, 4200, "ikinci cümle")
        ), t.cues(4200));
    }

    @Test public void continuousSpeechSegmentsKeepEveryWordAndDoNotOverlap() {
        Transcript t = new Transcript("");
        t.accept("bir iki üç dört beş altı yedi sekiz", 1000);
        List<Transcript.Cue> cues = t.cues(1250);
        assertEquals(2, cues.size());
        assertEquals("bir iki üç dört beş altı", cues.get(0).text());
        assertEquals("yedi sekiz", cues.get(1).text());
        assertEquals(cues.get(0).end(), cues.get(1).ms());
        assertEquals(1250, cues.get(1).end());
    }

    @Test public void timeBoundarySplitsBeforeTheWordLimit() {
        Transcript t = new Transcript("");
        t.accept("bir", 1000);
        t.accept("bir iki", 2000);
        t.accept("bir iki üç", 3000);
        t.accept("bir iki üç dört", 4000);
        t.accept("bir iki üç dört beş", 5000);
        assertEquals(List.of(
                new Transcript.Cue(0, 4000, "bir iki üç dört"),
                new Transcript.Cue(4000, 5100, "beş")
        ), t.cues(5100));
    }

    @Test public void txtHasNoSubtitleMetadata() {
        assertEquals("ilk cümle ikinci cümle\n", withPause().export("TXT", 4200));
    }

    @Test public void subRipNumbersCaptionsAndUsesCommas() {
        assertEquals("1\n00:00:00,000 --> 00:00:02,700\nilk cümle\n\n"
                + "2\n00:00:03,000 --> 00:00:04,200\nikinci cümle\n\n",
                withPause().export("SRT", 4200));
    }

    @Test public void webVttStartsWithHeaderAndUsesDecimalPoints() {
        assertEquals("WEBVTT\n\n00:00:00.000 --> 00:00:02.700\nilk cümle\n\n"
                + "00:00:03.000 --> 00:00:04.200\nikinci cümle\n\n",
                withPause().export("VTT", 4200));
    }

    @Test public void timestampDoesNotWrapAtMidnight() {
        assertEquals("25:02:03,004", Transcript.clock(90_123_004L, ','));
    }

    private static Transcript withPause() {
        Transcript t = new Transcript("");
        t.accept("ilk cümle", 1000);
        t.accept("ilk cümle ikinci cümle", 4000);
        return t;
    }
}
