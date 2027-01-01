package in.vaanikey.ime;

import java.util.List;
import java.util.Map;

/**
 * Pure-Java multi-candidate reranker for SpeechRecognizer results (up to 5 hypotheses).
 * Picks the best candidate using confidence scores, completeness, fewer accidental
 * repeated-word stutters, and mixed-script English vocabulary alignment.
 */
public final class CandidateReranker {

    private static final float CONFIDENCE_WINDOW = 0.14f;

    private CandidateReranker() {
    }

    public static String pickBest(
            List<String> candidates,
            float[] confidenceScores,
            String activeLanguageId,
            ScriptSeparatorEngine.ScriptMode mode,
            Map<String, String> customDictionary) {
        if (candidates == null || candidates.isEmpty()) {
            return "";
        }
        String top = safeTrim(candidates.get(0));
        if (candidates.size() == 1) {
            return top;
        }

        float topConf = (confidenceScores != null && confidenceScores.length > 0 && confidenceScores[0] >= 0f)
                ? confidenceScores[0]
                : -1f;

        String bestRaw = top;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (int i = 0; i < candidates.size(); i++) {
            String raw = safeTrim(candidates.get(i));
            if (raw.isEmpty()) continue;

            float conf = (confidenceScores != null && i < confidenceScores.length)
                    ? confidenceScores[i]
                    : -1f;

            // Never override a high-confidence #0 with a low-confidence hypothesis
            if (i > 0 && topConf >= 0f && conf >= 0f && (topConf - conf) > CONFIDENCE_WINDOW) {
                continue;
            }

            double score = scoreCandidate(raw, conf, i, activeLanguageId, mode, customDictionary);
            if (score > bestScore) {
                bestScore = score;
                bestRaw = raw;
            }
        }
        return bestRaw;
    }

    static double scoreCandidate(
            String raw,
            float conf,
            int rankIndex,
            String activeLanguageId,
            ScriptSeparatorEngine.ScriptMode mode,
            Map<String, String> customDictionary) {
        double score = 0.0;
        if (conf >= 0f) {
            score += conf * 100.0;
        } else {
            // Slight rank prior when recognizer doesn't supply confidence scores
            score += Math.max(0, 10 - rankIndex * 2);
        }

        String[] rawTokens = raw.split("\\s+");
        // Prefer slightly fuller sentences when confidence is tied (avoids dropped auxiliaries like "will")
        score += Math.min(rawTokens.length, 30) * 0.35;

        // Penalize adjacent duplicate-word ASR stutters ("हिंदी हिंदी", "अंग्रेजी अंग्रेजी")
        int stutters = 0;
        for (int i = 1; i < rawTokens.length; i++) {
            if (rawTokens[i].equalsIgnoreCase(rawTokens[i - 1])) {
                stutters++;
            }
        }
        score -= stutters * 4.5;

        // Reward clean English/mixed-script conversion hits in MIXED mode
        if (mode == ScriptSeparatorEngine.ScriptMode.MIXED) {
            String separated = ScriptSeparatorEngine.process(
                    raw, activeLanguageId, mode, customDictionary, true, false);
            int asciiWords = 0;
            for (String tok : separated.split("\\s+")) {
                if (isPureAsciiWord(tok)) {
                    asciiWords++;
                }
            }
            score += Math.min(asciiWords, 12) * 0.6;
        }

        return score;
    }

    private static boolean isPureAsciiWord(String s) {
        if (s == null || s.isEmpty()) return false;
        boolean hasLetter = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) {
                hasLetter = true;
            } else if (c > 127) {
                return false;
            }
        }
        return hasLetter;
    }

    private static String safeTrim(String s) {
        return s != null ? s.trim() : "";
    }
}
