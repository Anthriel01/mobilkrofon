package app.mobilkrofon;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Partial hypotheses can change. Keep stable word times and replace the revised suffix. */
final class Transcript {
    final List<String> words = new ArrayList<>();
    final List<Long> times = new ArrayList<>();
    private final Map<Pattern,String> dictionary = new LinkedHashMap<>();
    private String raw = "";
    String text = "";

    Transcript(String replacements) {
        for (String line : replacements.split("\\R")) {
            String[] pair = line.split("=", 2);
            if (pair.length != 2 || pair[0].trim().isEmpty() || pair[1].trim().isEmpty()) continue;
            dictionary.put(Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(pair[0].trim())
                + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
                Matcher.quoteReplacement(pair[1].trim()));
        }
    }

    boolean accept(String result, long ms) {
        if (raw.equals(result)) return false;
        raw = result;
        for (Map.Entry<Pattern,String> rule : dictionary.entrySet())
            result = rule.getKey().matcher(result).replaceAll(rule.getValue());
        String[] next = result.trim().isEmpty() ? new String[0] : result.trim().split("\\s+");
        int common = 0;
        while (common < next.length && common < words.size() && next[common].equals(words.get(common))) common++;
        long from = common < times.size() ? times.get(common) : Math.max(0, ms-1000);
        words.subList(common, words.size()).clear();
        times.subList(common, times.size()).clear();
        if (common>0) from = Math.max(times.get(common-1), from);
        for (int i=common; i<next.length; ++i) {
            words.add(next[i]);
            times.add(from + Math.max(0, ms-from)*(i-common)/(next.length-common));
        }
        text = String.join(" ", words);
        return true;
    }

    // Both English I/i and Turkish I/ı, İ/i should match without shifting cue offsets.
    static String searchKey(String text) {
        char[] key = text.toCharArray();
        for (int i = 0; i < key.length; i++)
            key[i] = key[i] == 'ı' ? 'i' : Character.toLowerCase(key[i]);
        return new String(key);
    }

    static String clock(long ms, char separator) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d%c%03d", ms/3600000,
            ms/60000%60, ms/1000%60, separator, ms%1000);
    }

    record Cue(long ms, long end, String text) {}
    List<Cue> cues(long duration) {
        List<Cue> result = new ArrayList<>();
        for (int i=0;i<words.size();) {
            long start = times.get(i);
            int j=i+1;
            while (j<words.size() && (times.get(j)==start ||
                (j-i<6 && times.get(j)-start<4000 && times.get(j)-times.get(j-1)<1600))) j++;
            long end=Math.min(j==words.size()?duration:times.get(j), times.get(j-1)+2200);
            result.add(new Cue(start,Math.max(start+1,end),String.join(" ", words.subList(i,j))));
            i=j;
        }
        return result;
    }

    String export(String format, long duration) {
        if ("TXT".equals(format)) return text + "\n";
        boolean vtt = "VTT".equals(format);
        char sep = vtt ? '.' : ',';
        StringBuilder out = new StringBuilder(vtt ? "WEBVTT\n\n" : "");
        int n=0;
        for (Cue cue : cues(duration)) {
            if (!vtt) out.append(++n).append('\n');
            out.append(clock(cue.ms(),sep)).append(" --> ").append(clock(cue.end(),sep))
                .append('\n').append(cue.text()).append("\n\n");
        }
        return out.toString();
    }
}
