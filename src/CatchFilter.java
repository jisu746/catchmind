import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class CatchFilter {
    private static final String[] BLOCKED_WORDS = {
        "시발", "씨발", "ㅅㅂ", "병신", "개새끼", "지랄", "좆", "염병",
        "fuck", "shit"
    };

    private CatchFilter() { }

    public static String filter(String message) {
        if (message == null || message.isEmpty()) return message;
        String filtered = message;
        for (String word : BLOCKED_WORDS) {
            Pattern pattern = Pattern.compile(Pattern.quote(word),
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            Matcher matcher = pattern.matcher(filtered);
            filtered = matcher.replaceAll(Matcher.quoteReplacement("*".repeat(word.length())));
        }
        return filtered;
    }
}
