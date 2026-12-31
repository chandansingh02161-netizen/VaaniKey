package in.vaanikey.ime;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Manages long-form continuous voice dictation safely:
 * - Tracks live partial text and rescues it if a session drops/times out/stops
 * - Holds incomplete mid-sentence chunks across premature engine splits so the
 *   full sentence is analyzed together for script separation and punctuation
 * - Deduplicates overlapping boundary words between consecutive chunks
 * - Detects incomplete sentence endings (postpositions / conjunctions / articles /
 *   unclosed conditionals) so mid-sentence pauses do NOT get cut prematurely
 * - Never double-commits already committed text
 */
public final class DictationSessionBuffer {

    private static final Set<String> HI_INCOMPLETE_ENDINGS = new HashSet<>(Arrays.asList(
            "के", "की", "का", "में", "पर", "से", "को", "ने", "पे",
            "और", "या", "तो", "जो", "कि", "तथा", "एवं", "व", "अथवा",
            "लेकिन", "परंतु", "मगर", "क्योंकि", "इसलिए", "जबकि", "अगर", "यदि", "चाहे",
            "बल्कि", "वरना", "अन्यथा", "ताकि", "जब", "जहाँ", "जहां", "जैसे", "हालांकि", "हालाँकि",
            "एक", "यह", "वह", "ये", "वे", "इस", "उस", "इन", "उन", "वो",
            "मैं", "हम", "तुम", "आप",
            "मेरे", "मेरी", "मेरा", "अपने", "अपनी", "अपना", "आपके", "आपकी", "आपका",
            "हमारे", "हमारी", "हमारा", "उसके", "उसकी", "उसका", "जिसके", "जिसकी", "जिसका",
            "उनके", "उनकी", "उनका", "इसके", "इसकी", "इसका",
            "वाला", "वाली", "वाले", "रहा", "रही", "रहे", "बहुत", "थोड़ा", "थोड़ी", "थोड़े",
            "कुछ", "कोई", "हर", "सब", "भी", "ही", "तक", "लिए", "साथ", "बिना", "द्वारा",
            "जैसा", "जैसी", "यानी", "मतलब",
            "करने", "होने", "जाने", "आने", "देने", "लेने", "बनाने", "लिखने",
            "बोलने", "पढ़ने", "सुनने", "देखने", "बताने", "करके", "होकर", "आकर", "जाकर",
            "क्या", "कब", "कहाँ", "कहां", "क्यों", "कैसे", "कौन", "किस", "कितना", "कितनी", "कितने"
    ));

    private static final Set<String> EN_INCOMPLETE_ENDINGS = new HashSet<>(Arrays.asList(
            "a", "an", "the", "to", "of", "in", "on", "at", "by", "for", "from", "with",
            "about", "into", "through", "during", "before", "after", "under", "between",
            "and", "or", "but", "nor", "so", "yet", "because", "although", "though",
            "if", "unless", "until", "while", "when", "where", "that", "which", "who",
            "is", "are", "was", "were", "be", "been", "being", "have", "has", "had",
            "do", "does", "did", "can", "could", "will", "would", "shall", "should", "may",
            "might", "must", "my", "your", "his", "her", "its", "our", "their",
            "this", "these", "those", "very", "really", "also", "just", "i", "we", "you",
            "they", "he", "she", "it", "not", "don't", "can't", "won't", "didn't", "isn't"
    ));

    private static final Set<String> HI_FINITE_CLOSERS = new HashSet<>(Arrays.asList(
            "है", "हैं", "हूँ", "हूं", "था", "थी", "थे", "होगा", "होगी", "होंगे", "होऊंगा", "होऊंगी",
            "चाहिए", "गया", "गई", "गये", "गए", "दिया", "ली", "लिया", "किया", "किए", "हुआ", "हुई", "हुए",
            "करो", "कीजिए", "बताओ", "बताइए", "सुनो", "सुनिए", "देखो", "देखिए", "आओ", "आइए", "जाओ", "जाइए",
            "दो", "लो", "रहो", "चलो", "लिखो", "बोलो", "पढ़ो", "भेजो", "सकते", "सकता", "सकती", "पड़ेगा"
    ));

    private static final int MAX_PENDING_CHARS = 600;

    private String lastCommittedTail = "";
    private String currentPartial = "";
    private String pendingRawUtterance = "";
    private boolean partialCommitted = false;
    private boolean lastCommitEndedSentence = true;

    public void resetSession() {
        lastCommittedTail = "";
        currentPartial = "";
        pendingRawUtterance = "";
        partialCommitted = false;
        lastCommitEndedSentence = true;
    }

    public void startNextUtterance() {
        currentPartial = "";
        partialCommitted = false;
    }

    public boolean shouldCapitalizeNextChunk() {
        return lastCommitEndedSentence || lastCommittedTail.isEmpty();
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

    public String getPendingText() {
        return pendingRawUtterance;
    }

    public boolean hasPending() {
        return !pendingRawUtterance.isEmpty();
    }

    public boolean hasUncommittedPartial() {
        return !partialCommitted && !currentPartial.isEmpty();
    }

    /**
     * Combines any held mid-sentence utterance with a new live partial transcript
     * so previews stay seamless across premature Android recognizer splits.
     */
    public String previewWithPartial(String livePartial) {
        String p = livePartial == null ? "" : livePartial.trim();
        if (pendingRawUtterance.isEmpty()) return p;
        if (p.isEmpty()) return pendingRawUtterance;
        String deduped = removeLeadingOverlap(pendingRawUtterance, p);
        if (deduped.isEmpty()) return pendingRawUtterance;
        return pendingRawUtterance + " " + deduped;
    }

    /**
     * Returns a live preview stripped of any leading words that duplicate
     * the tail of the previously committed chunk, without mutating buffer state.
     */
    public String previewWithoutOverlap(String processedPreview) {
        if (processedPreview == null || processedPreview.trim().isEmpty()) {
            return "";
        }
        return removeLeadingOverlap(lastCommittedTail, processedPreview.trim());
    }

    /**
     * Appends a finalized chunk into the pending sentence buffer (with overlap deduplication)
     * instead of committing prematurely. Returns the merged pending raw utterance.
     */
    public String appendPendingChunk(String rawChunk) {
        partialCommitted = true;
        currentPartial = "";
        if (rawChunk == null || rawChunk.trim().isEmpty()) {
            return pendingRawUtterance;
        }
        String clean = rawChunk.trim();
        // Deduplicate against already committed text first (if pending is empty),
        // or against the pending tail itself when continuing a held sentence.
        String refTail = pendingRawUtterance.isEmpty() ? lastCommittedTail : pendingRawUtterance;
        String deduped = removeLeadingOverlap(refTail, clean);
        if (!deduped.isEmpty()) {
            pendingRawUtterance = pendingRawUtterance.isEmpty()
                    ? deduped
                    : (pendingRawUtterance + " " + deduped);
        }
        return pendingRawUtterance;
    }

    /**
     * Consumes and clears the held raw utterance so it can be processed as ONE complete sentence.
     */
    public String consumePending() {
        String out = pendingRawUtterance;
        pendingRawUtterance = "";
        partialCommitted = true;
        currentPartial = "";
        return out;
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
            lastCommitEndedSentence = endsSentence(deduped);
        }
        return deduped;
    }

    private static boolean endsSentence(String text) {
        if (text == null || text.isEmpty()) return true;
        char last = text.charAt(text.length() - 1);
        return last == '.' || last == '।' || last == '॥' || last == '?' || last == '!'
                || last == '۔' || last == '؟' || last == '\n';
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
     * Returns true when a chunk looks incomplete and should be held briefly so the
     * user's full sentence can be merged and analyzed together before committing.
     *
     * Never holds if the chunk explicitly ends with terminal punctuation or if the
     * pending buffer has already grown past {@link #MAX_PENDING_CHARS}.
     */
    public static boolean shouldHoldChunk(String mergedRawText) {
        if (mergedRawText == null || mergedRawText.trim().isEmpty()) return false;
        String trimmed = mergedRawText.trim();
        if (trimmed.length() >= MAX_PENDING_CHARS) return false;
        char lastChar = trimmed.charAt(trimmed.length() - 1);
        if (lastChar == '.' || lastChar == '।' || lastChar == '?' || lastChar == '!' || lastChar == '॥') {
            return false;
        }
        if (endsIncomplete(trimmed)) {
            return true;
        }
        if (hasUnclosedConditional(trimmed)) {
            return true;
        }
        return false;
    }

    /**
     * Detects an open conditional clause (e.g. "अगर मैं हिन्दी", "if I type")
     * that has no closing finite verb or terminal punctuation yet.
     */
    public static boolean hasUnclosedConditional(String text) {
        if (text == null || text.trim().isEmpty()) return false;
        String lower = text.trim().toLowerCase(Locale.ROOT);
        String[] words = lower.split("\\s+");
        if (words.length < 2) return false;

        int condIdx = -1;
        for (int i = words.length - 1; i >= 0; i--) {
            String w = norm(words[i]);
            if (w.equals("अगर") || w.equals("यदि") || w.equals("if") || w.equals("जबकि")) {
                condIdx = i;
                break;
            }
        }
        if (condIdx < 0) return false;
        int wordsAfter = words.length - 1 - condIdx;
        // Only hold when the conditional tail is short/unfinished (<= 5 words after "अगर"/"if")
        // and does not end with a Hindi closing finite verb.
        if (wordsAfter <= 5) {
            String last = norm(words[words.length - 1]);
            if (!HI_FINITE_CLOSERS.contains(last)) {
                return true;
            }
        }
        return false;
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
     * (like Hindi "में", "के", "और", "कि", "लेकिन" or English "the", "and", "to", "because"),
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
