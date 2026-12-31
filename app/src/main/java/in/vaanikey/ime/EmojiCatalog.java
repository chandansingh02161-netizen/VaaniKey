package in.vaanikey.ime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Pure-Java curated Emoji catalog for VaaniKey's Gboard-style Emoji panel.
 * Includes accessible English labels so TalkBack announces every emoji clearly.
 */
public final class EmojiCatalog {

    public static final int MAX_RECENTS = 28;

    public static final class EmojiItem {
        public final String glyph;
        public final String label;

        public EmojiItem(String glyph, String label) {
            this.glyph = glyph;
            this.label = label;
        }
    }

    public static final class Category {
        public final String id;
        public final String icon;
        public final String title;
        public final EmojiItem[] items;

        public Category(String id, String icon, String title, EmojiItem[] items) {
            this.id = id;
            this.icon = icon;
            this.title = title;
            this.items = items;
        }
    }

    private static final Category[] CATEGORIES = new Category[]{
            new Category("smileys", "😀", "Smileys", new EmojiItem[]{
                    new EmojiItem("😀", "Grinning face"),
                    new EmojiItem("😃", "Big smile"),
                    new EmojiItem("😄", "Smiling eyes"),
                    new EmojiItem("😁", "Beaming face"),
                    new EmojiItem("😅", "Grin with sweat"),
                    new EmojiItem("😂", "Tears of joy"),
                    new EmojiItem("🤣", "Rolling laughing"),
                    new EmojiItem("😊", "Warm smile"),
                    new EmojiItem("😇", "Smiling with halo"),
                    new EmojiItem("🙂", "Slightly smiling"),
                    new EmojiItem("😉", "Winking face"),
                    new EmojiItem("😍", "Heart eyes"),
                    new EmojiItem("🥰", "Smiling with hearts"),
                    new EmojiItem("😘", "Blowing a kiss"),
                    new EmojiItem("😎", "Sunglasses"),
                    new EmojiItem("🤩", "Star-struck"),
                    new EmojiItem("🥳", "Party face"),
                    new EmojiItem("🤔", "Thinking face"),
                    new EmojiItem("🤗", "Hugging face"),
                    new EmojiItem("😴", "Sleeping face"),
                    new EmojiItem("😮", "Open mouth"),
                    new EmojiItem("😢", "Crying face"),
                    new EmojiItem("😭", "Loudly crying"),
                    new EmojiItem("😡", "Angry face"),
                    new EmojiItem("🤯", "Mind blown"),
                    new EmojiItem("🥺", "Pleading face"),
                    new EmojiItem("🙏", "Folded hands / Namaste"),
                    new EmojiItem("🫡", "Saluting face")
            }),
            new Category("gestures", "👍", "Gestures", new EmojiItem[]{
                    new EmojiItem("👍", "Thumbs up"),
                    new EmojiItem("👎", "Thumbs down"),
                    new EmojiItem("👌", "OK hand"),
                    new EmojiItem("✌️", "Victory hand"),
                    new EmojiItem("🤞", "Crossed fingers"),
                    new EmojiItem("🤟", "Love you gesture"),
                    new EmojiItem("👏", "Clapping hands"),
                    new EmojiItem("🙌", "Raising hands"),
                    new EmojiItem("🤝", "Handshake"),
                    new EmojiItem("💪", "Flexed biceps"),
                    new EmojiItem("👋", "Waving hand"),
                    new EmojiItem("✋", "Raised hand"),
                    new EmojiItem("👆", "Pointing up"),
                    new EmojiItem("👇", "Pointing down"),
                    new EmojiItem("👉", "Pointing right"),
                    new EmojiItem("👈", "Pointing left"),
                    new EmojiItem("✍️", "Writing hand"),
                    new EmojiItem("🫶", "Heart hands"),
                    new EmojiItem("🙏", "Namaste"),
                    new EmojiItem("👊", "Fist bump"),
                    new EmojiItem("🤙", "Call me hand")
            }),
            new Category("hearts", "❤️", "Hearts", new EmojiItem[]{
                    new EmojiItem("❤️", "Red heart"),
                    new EmojiItem("🧡", "Orange heart"),
                    new EmojiItem("💛", "Yellow heart"),
                    new EmojiItem("💚", "Green heart"),
                    new EmojiItem("💙", "Blue heart"),
                    new EmojiItem("💜", "Purple heart"),
                    new EmojiItem("🖤", "Black heart"),
                    new EmojiItem("🤍", "White heart"),
                    new EmojiItem("💖", "Sparkling heart"),
                    new EmojiItem("💕", "Two hearts"),
                    new EmojiItem("💔", "Broken heart"),
                    new EmojiItem("💯", "Hundred points"),
                    new EmojiItem("✨", "Sparkles"),
                    new EmojiItem("🔥", "Fire"),
                    new EmojiItem("⭐", "Star"),
                    new EmojiItem("🌟", "Glowing star"),
                    new EmojiItem("💫", "Dizzy star"),
                    new EmojiItem("🌹", "Rose"),
                    new EmojiItem("💐", "Bouquet"),
                    new EmojiItem("🌸", "Cherry blossom"),
                    new EmojiItem("🎉", "Party popper")
            }),
            new Category("objects", "📱", "Objects", new EmojiItem[]{
                    new EmojiItem("📱", "Mobile phone"),
                    new EmojiItem("💻", "Laptop"),
                    new EmojiItem("🎤", "Microphone"),
                    new EmojiItem("🎧", "Headphones"),
                    new EmojiItem("📸", "Camera"),
                    new EmojiItem("📝", "Memo"),
                    new EmojiItem("📅", "Calendar"),
                    new EmojiItem("⏰", "Alarm clock"),
                    new EmojiItem("📍", "Pin"),
                    new EmojiItem("📧", "Email"),
                    new EmojiItem("📞", "Telephone"),
                    new EmojiItem("🔔", "Bell"),
                    new EmojiItem("🔒", "Locked"),
                    new EmojiItem("🔑", "Key"),
                    new EmojiItem("✅", "Check mark"),
                    new EmojiItem("❌", "Cross mark"),
                    new EmojiItem("⚠️", "Warning"),
                    new EmojiItem("❓", "Question mark"),
                    new EmojiItem("💡", "Light bulb"),
                    new EmojiItem("🚀", "Rocket"),
                    new EmojiItem("🎯", "Target")
            }),
            new Category("india", "🇮🇳", "India & Food", new EmojiItem[]{
                    new EmojiItem("🇮🇳", "India flag"),
                    new EmojiItem("🪔", "Diya lamp"),
                    new EmojiItem("🕉️", "Om symbol"),
                    new EmojiItem("🪷", "Lotus"),
                    new EmojiItem("🦚", "Peacock"),
                    new EmojiItem("☕", "Chai / Coffee"),
                    new EmojiItem("🍵", "Tea"),
                    new EmojiItem("🍛", "Curry rice"),
                    new EmojiItem("🫓", "Flatbread / Roti"),
                    new EmojiItem("🍚", "Cooked rice"),
                    new EmojiItem("🥭", "Mango"),
                    new EmojiItem("🍌", "Banana"),
                    new EmojiItem("🍎", "Apple"),
                    new EmojiItem("🍰", "Cake"),
                    new EmojiItem("🎂", "Birthday cake"),
                    new EmojiItem("🎁", "Gift"),
                    new EmojiItem("🏆", "Trophy"),
                    new EmojiItem("🏏", "Cricket"),
                    new EmojiItem("☀️", "Sun"),
                    new EmojiItem("🌧️", "Rain"),
                    new EmojiItem("🏠", "Home")
            })
    };

    private EmojiCatalog() {
    }

    public static Category[] getCategories() {
        return CATEGORIES;
    }

    public static String getLabel(String glyph) {
        if (glyph == null) return "";
        for (Category c : CATEGORIES) {
            for (EmojiItem item : c.items) {
                if (item.glyph.equals(glyph)) {
                    return item.label;
                }
            }
        }
        return "Emoji " + glyph;
    }

    public static List<String> recordRecent(List<String> current, String emoji) {
        List<String> out = new ArrayList<>();
        if (emoji == null || emoji.trim().isEmpty()) {
            return current != null ? new ArrayList<>(current) : out;
        }
        out.add(emoji);
        if (current != null) {
            for (String s : current) {
                if (s != null && !s.isEmpty() && !s.equals(emoji) && out.size() < MAX_RECENTS) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    public static String serializeRecents(List<String> recents) {
        if (recents == null || recents.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < recents.size(); i++) {
            if (i > 0) sb.append('\t');
            sb.append(recents.get(i));
        }
        return sb.toString();
    }

    public static List<String> deserializeRecents(String raw) {
        if (raw == null || raw.isEmpty()) return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(raw.split("\t")));
    }
}
