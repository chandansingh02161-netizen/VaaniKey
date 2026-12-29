package in.vaanikey.ime;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Manages long-form continuous voice dictation safely:
 * - Tracks live partial text and rescues it if a session drops/times out/stops
 * - Deduplicates overlapping boundary words between consecutive chunks
 * - Detects incomplete sentence endings (postpositions / conjunctions / articles)
 *   so mid-sentence pauses do NOT get cut with a premature full stop / purna viram
 * - Never double-commits already committed text
 */
public final class DictationSessionBuffer {

    private static final Set<String> HI_INCOMPLETE_ENDINGS = new HashSet<>(Arrays.asList(
            "के", "की", "का", "में", "पर", "से", "को", "ने", "पे",
            "और", "या", "तो", "जो", "कि", "तथा", "एवं", "व",
            "लेकिन", "परंतु", "मगर", "क्योंकि", "इसलिए", "जबकि", "अगर", "यदि",
            "एक", "यह", "वह", "ये", "वे", "इस", "उस", "इन", "उन",
            "मेरे", "मेरी", "मेरा", "अपने", "अपनी", "अपना", "आपके", "आपकी", "आपका",
            "हमारे", "हमारी", "हमारा", "उसके", "उसकी", "उसका", "जिसके", "जिसकी", "जिसका",
            "वाला", "वाली", "वाले", "रहा", "रही", "रहे", "बहुत", "थोड़ा", "थोड़ी", "थोड़े",
            "कुछ", "कोई", "हर", "सब", "भी", "ही", "तक", "लिए", "साथ", "बिना", "द्वारा",
            "जैसा", "जैसी", "जैसे", "यानी", "मतलब"
    ));

    private static final Set<String> EN_INCOMPLETE_ENDINGS = new HashSet<>(Arrays.asList(
            "a", "an", "the", "to", "of", "in", "on", "at", "by", "for", "from", "with",
            "about", "into", "through", "during", "before", "after", "under", "between",
            "and", "or", "but", "nor", "so", "yet", "because", "although", "though",
            "if", "unless", "until", "while", "when", "where", "that", "which", "who",
            "is", "are", "was", "were", "be", "been", "being", "have", "has", "had",
            "do", "does", "did", "can", "could", "will", "would", "shall", "should", "may",
            "might", "must", "my", "your", "his", "her", "its", "our", "their", "this", "these", "those",
            "very", "really", "also", "just"
    ));

    private String lastCommittedTail = "";
    private String currentPartial = "";
    private boolean partialCommitted = false;

    public void resetSession() {
        lastCommittedTail = "";
        currentPartial = "";
        partialCommitted = false;
    }

    public void startNextUtterance() {
        currentPartial = "";
        partialCommitted = false;
    }

    public void updatePartial(String partial) {
        if (partial == null) return;
        String clean = partial.trim();
        if (!clean.isEmpty()) {
            currentPartial = clean;
            partialCommitted = false;
        }
    }

    public String getCurrentPartial() {
        return currentPartial;
    }

    public boolean hasUncommittedPartial() {
        return !partialCommitted && !currentPartial.isEmpty();
    }

    /**
     * Consumes and returns the uncommitted partial transcript (if any) so it can
     * be rescued on session timeout, network drop, or manual Stop.
     */
    public String consumePartialForRescue() {
        if (partialCommitted || currentPartial.isEmpty()) {
            return "";
        }
        String rescued = currentPartial;
        partialCommitted = true;
        currentPartial = "";
        return rescued;
    }

    /**
     * Marks the current utterance as finalized and stores its tail words
     * for boundary overlap deduplication with the next chunk.
     */
    public String deduplicateAndRecord(String newChunk) {
        partialCommitted = true;
        currentPartial = "";
        if (newChunk == null || newChunk.trim().isEmpty()) {
            return "";
        }
        String deduped = removeLeadingOverlap(lastCommittedTail, newChunk.trim());
        if (!deduped.isEmpty()) {
            updateTail(deduped);
        }
        return deduped;
    }

    private void updateTail(String committedChunk) {
        String combined = (lastCommittedTail.isEmpty() ? "" : (lastCommittedTail + " ")) + committedChunk;
        String[] words = combined.trim().split("\\s+");
        int keep = Math.min(8, words.length);
        int start = words.length - keep;
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < words.length; i++) {
            if (i > start) sb.append(' ');
            sb.append(words[i]);
        }
        lastCommittedTail = sb.toString();
    }

    /**
     * Removes overlapping words at the start of `nextChunk` that repeat the end of `prevTail`.
     * Example: prevTail="मुझे एक अच्छा", nextChunk="अच्छा फोन चाहिए" -> "फोन चाहिए"
     * Also prevents exact full-chunk duplicate echoes from Samsung/MIUI recognizers.
     */
    public static String removeLeadingOverlap(String prevTail, String nextChunk) {
        if (prevTail == null || prevTail.trim().isEmpty()
                || nextChunk == null || nextChunk.trim().isEmpty()) {
            return nextChunk == null ? "" : nextChunk.trim();
        }
        String[] prevWords = prevTail.trim().split("\\s+");
        String[] nextWords = nextChunk.trim().split("\\s+");

        // Full duplicate echo check (ignoring trailing punctuation & case)
        if (nextWords.length <= prevWords.length) {
            int offset = prevWords.length - nextWords.length;
            boolean exactTailMatch = true;
            for (int i = 0; i < nextWords.length; i++) {
                if (!norm(prevWords[offset + i]).equals(norm(nextWords[i]))) {
                    exactTailMatch = false;
                    break;
                }
            }
            if (exactTailMatch) {
                return "";
            }
        }

        // Longest suffix-of-prev == prefix-of-next overlap (up to 6 words)
        int maxOverlap = Math.min(6, Math.min(prevWords.length, nextWords.length));
        int bestOverlap = 0;
        for (int k = maxOverlap; k >= 1; k--) {
            boolean match = true;
            for (int i = 0; i < k; i++) {
                if (!norm(prevWords[prevWords.length - k + i]).equals(norm(nextWords[i]))) {
                    match = false;
                    break;
                }
            }
            if (match) {
                bestOverlap = k;
                break;
            }
        }

        // Avoid stripping a single common connector word accidentally if chunk is short
        if (bestOverlap == 1 && nextWords.length >= 2) {
            String single = norm(nextWords[0]);
            if (single.length() <= 1 || isSafeSingleWordRepeat(single)) {
                bestOverlap = 0;
            }
        }

        if (bestOverlap == 0) {
            return nextChunk.trim();
        }
        if (bestOverlap >= nextWords.length) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = bestOverlap; i < nextWords.length; i++) {
            if (i > bestOverlap) sb.append(' ');
            sb.append(nextWords[i]);
        }
        return sb.toString();
    }

    private static boolean isSafeSingleWordRepeat(String w) {
        return w.equals("और") || w.equals("के") || w.equals("की") || w.equals("का")
                || w.equals("में") || w.equals("से") || w.equals("को") || w.equals("पर")
                || w.equals("the") || w.equals("a") || w.equals("and") || w.equals("to") || w.equals("of");
    }

    /**
     * Returns true when a dictation chunk ends on an obviously incomplete word
     * (like Hindi "में", "के", "और", "कि" or English "the", "and", "to", "because"),
     * meaning we should NOT insert a premature full stop / purna viram mid-sentence.
     */
    public static boolean endsIncomplete(String text) {
        if (text == null || text.trim().isEmpty()) return false;
        String trimmed = text.trim();
        char lastChar = trimmed.charAt(trimmed.length() - 1);
        if (lastChar == '.' || lastChar == '।' || lastChar == '?' || lastChar == '!'
                || lastChar == ',' || lastChar == ':' || lastChar == ';') {
            return false;
        }
        String[] words = trimmed.split("\\s+");
        if (words.length == 0) return false;
        String last = norm(words[words.length - 1]);
        return HI_INCOMPLETE_ENDINGS.contains(last) || EN_INCOMPLETE_ENDINGS.contains(last);
    }

    private static String norm(String token) {
        return token.replaceAll("[,.?!:;।॥\"'()\\[\\]،؟۔]+", "")
                .trim()
                .toLowerCase(Locale.ROOT);
    }
}
