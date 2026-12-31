package dev.rechrd.wetypekeyboardplus;

import android.content.Context;
import android.content.res.AssetManager;

import java.lang.reflect.Method;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class SymbolCatalog {
    enum Category {
        COMMON("icon_symbol_common", "常用", new String[]{"common"}, "， 。 ？ ！ @ #"),
        CHINESE("icon_symbol_chinese", "中文", new String[]{"chinese"},
                "， 。 、 ； ： ？ ！ · … — 「 」 《 》"),
        ENGLISH("icon_symbol_english", "英文", new String[]{"english"},
                ", . ; : ? ! ' - _ / @ #"),
        BRACKETS("icon_symbol_parentheses", "括号", new String[]{"parentheses"},
                "【 】 「 」 （ ） ［ ］ ｛ ｝"),
        CURRENCY("icon_symbol_currency", "货币", new String[]{"currency"}, "$ ¥ £ € ¢"),
        MATH("icon_symbol_math", "数学", new String[]{"math"}, "+ − × ÷ = ≠ ±"),
        NUMBER("icon_symbol_sequence_1", "序号", new String[]{"sequence_number_1",
                "sequence_number_2", "sequence_number_3"}, "㈠ ㈡ ㈢ ① ② ③"),
        PINYIN("icon_symbol_pingyin", "拼音", new String[]{"pinyin"}, "ā á ǎ à ē é ě è ī í ǐ ì"),
        JAPANESE("icon_symbol_japanese", "日文", new String[0], ""),
        GREEK("icon_symbol_greece_1", "希腊字母", new String[]{"greek_1", "greek_2"},
                "Α Β Γ Δ Ε Ζ α β γ δ ε"),
        LATIN("icon_symbol_latin_1", "拉丁字母", new String[]{"latin_1", "latin_2", "latin_3"},
                "Á À Ä Ã Å Æ Ç É È Ë"),
        PHONETIC("icon_symbol_phonetic_1", "注音", new String[]{"phonetica_1", "phonetica_2"},
                "ㄅ ㄆ ㄇ ㄈ ㄉ ㄊ ㄋ ㄌ"),
        RADICAL("icon_symbol_radical_1", "部首", new String[]{"radical_1", "radical_2", "radical_3"},
                "一 丨 丶 丿 乙 亅 亻"),
        SPECIAL("icon_symbol_special_1", "特殊符号", new String[]{"special_1", "special_2",
                "special_3", "special_4", "special_5"}, "○ □ △ ◇ ☆ ★ ♡"),
        EMOJI_RECENT("icon_emojibar_recents", "最近使用", new String[0], ""),
        EMOJI_SMILEYS("icon_emojibar_smileys", "笑脸与人物", new String[]{"smiles"}, "😀 😄 😂 🙂 😍 🤔 👍 👋 ❤️"),
        EMOJI_NATURE("icon_emojibar_nature", "动物与自然", new String[]{"animal"}, "🐶 🐱 🐭 🐼 🌷 🌻 🌈"),
        EMOJI_FOOD("icon_emojibar_food", "食物与饮料", new String[]{"food"}, "🍎 🍓 🍕 🍔 🍜 🍰 ☕️"),
        EMOJI_ACTIVITY("icon_emojibar_activity", "活动", new String[]{"activity"}, "⚽️ 🏀 🎾 🎸 🎮 🎉 🏆"),
        EMOJI_OBJECTS("icon_emojibar_symbols", "物品与符号", new String[]{"symbol"}, "⌚️ 📱 💡 💌 ✨ 🎁 💯"),
        EMOJI_FLAGS("icon_emojibar_flags", "旗帜", new String[]{"flag"}, "🇨🇳 🇭🇰 🇲🇴 🏳️ 🏴 🏁 🏳️‍🌈");

        final String icon;
        final String title;
        final String[] files;
        final String fallback;

        Category(String icon, String title, String[] files, String fallback) {
            this.icon = icon;
            this.title = title;
            this.files = files;
            this.fallback = fallback;
        }
    }

    static final class Section {
        final String title;
        final List<String> symbols;

        Section(String title, List<String> symbols) {
            this.title = title;
            this.symbols = symbols;
        }
    }

    private final Context host;
    private final AssetManager assets;
    private final List<String> recent;
    private final Map<Category, List<String>> emojiCache = new EnumMap<>(Category.class);

    SymbolCatalog(Context host, List<String> recent) {
        this.host = host;
        this.assets = host.getAssets();
        this.recent = recent;
    }

    List<Section> sections(Category category) {
        if (category == Category.EMOJI_RECENT) {
            return Collections.singletonList(new Section(category.title, new ArrayList<>(recent)));
        }
        if (category.ordinal() > Category.EMOJI_RECENT.ordinal()) {
            return Collections.singletonList(new Section(category.title,
                    emojiCache.computeIfAbsent(category, item -> read(item.fallback, true, item.files))));
        }
        return switch (category) {
            case COMMON -> {
                List<String> common = readNativeCommon();
                if (!common.isEmpty()) {
                    yield Collections.singletonList(new Section(category.title, common));
                }
                common.addAll(recent);
                for (String symbol : read(category.fallback, category.files)) {
                    if (!common.contains(symbol)) {
                        common.add(symbol);
                    }
                }
                yield Collections.singletonList(new Section(category.title, common));
            }
            case JAPANESE -> Arrays.asList(
                    new Section("平假名", read("あ い う え お か き く け こ さ し す せ そ",
                            "japanese_hiragana_1", "japanese_hiragana_2", "japanese_hiragana_3")),
                    new Section("片假名", read("ア イ ウ エ オ カ キ ク ケ コ サ シ ス セ ソ",
                            "japanese_katakana_1", "japanese_katakana_2", "japanese_katakana_3")));
            default -> Collections.singletonList(new Section(category.title, read(category.fallback, category.files)));
        };
    }

    private List<String> readNativeCommon() {
        List<String> symbols = new ArrayList<>();
        try {
            ClassLoader loader = host.getClassLoader();
            String prefix = WeTypeModule.TARGET + ".plugin.hld.utils.";
            Class<?> utility = Class.forName(prefix + "P", false, loader);
            Method load = utility.getMethod("s0", boolean.class, Context.class);
            Method text = Class.forName(prefix + "j1", false, loader).getMethod("a");
            Object result = load.invoke(utility.getField("a").get(null), false, host);
            if (result instanceof List<?> items) {
                for (Object item : items) {
                    if (text.invoke(item) instanceof String symbol && !symbol.trim().isEmpty()) {
                        symbols.add(symbol);
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            symbols.clear();
        }
        return symbols;
    }

    private List<String> read(String fallback, String... files) {
        return read(fallback, false, files);
    }

    private List<String> read(String fallback, boolean emoji, String... files) {
        List<String> symbols = new ArrayList<>();
        for (String file : files) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                    assets.open((emoji ? "emoji/" : "symbol/") + file + ".txt"), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String symbol = line.replace("\uFEFF", "").trim();
                    if (emoji) {
                        symbol = decodeEmoji(symbol);
                    }
                    if (!symbol.isEmpty()) {
                        symbols.add(symbol);
                    }
                }
            } catch (IOException ignored) {
                // Older host versions may omit some or all symbol files.
            }
        }
        return symbols.isEmpty() ? tokens(fallback) : symbols;
    }

    static String decodeEmoji(String line) {
        if (line.isEmpty()) {
            return "";
        }
        StringBuilder emoji = new StringBuilder();
        try {
            for (String part : line.trim().split("\\s+")) {
                int point = Integer.parseInt(part, 16);
                if (!Character.isValidCodePoint(point) || (point >= 0xD800 && point <= 0xDFFF)) {
                    return "";
                }
                emoji.appendCodePoint(point);
            }
        } catch (NumberFormatException ignored) {
            return "";
        }
        return emoji.toString();
    }

    private static List<String> tokens(String symbols) {
        return Arrays.asList(symbols.split(" "));
    }
}
