package vn.gastroai.be.application.support;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Whole dish names, shared by diary writes, correlation counts and evidence filtering. */
public final class FoodNames {
    private FoodNames() {}

    public static String key(String name) {
        return VietnameseText.normalize(name).replaceAll("(?U)\\s+", " ").trim();
    }

    /** Legacy descriptions use the same explicit separators as the tag input. Never split on words. */
    public static List<String> parse(String description) {
        if (description == null) return List.of();
        Map<String, String> names = new LinkedHashMap<>();
        for (String part : split(description)) {
            String name = Normalizer.normalize(part, Normalizer.Form.NFC)
                    .replaceAll("(?U)\\s+", " ").trim();
            if (name.codePoints().noneMatch(Character::isLetter)) continue;
            names.putIfAbsent(key(name), name);
        }
        return List.copyOf(names.values());
    }

    private static List<String> split(String description) {
        List<String> parts = new ArrayList<>();
        int start = 0;
        int depth = 0;
        for (int i = 0; i < description.length(); i++) {
            char ch = description.charAt(i);
            if (ch == '(') depth++;
            if (ch == ')') depth = Math.max(0, depth - 1);
            if (depth > 0 || ",;.\r\n/|+•，；。、".indexOf(ch) < 0) continue;
            boolean previousIsDigit = i > 0 && isDigit(description.charAt(i - 1));
            boolean nextIsDigit = i + 1 < description.length() && isDigit(description.charAt(i + 1));
            if (",./".indexOf(ch) >= 0 && previousIsDigit && nextIsDigit) continue;
            parts.add(description.substring(start, i));
            start = i + 1;
        }
        parts.add(description.substring(start));
        return parts;
    }

    private static boolean isDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    public static String canonicalDescription(String description) {
        String result = String.join(", ", parse(description));
        if (result.isEmpty()) throw new IllegalArgumentException("Nhập ít nhất một món ăn");
        if (result.length() > 500) throw new IllegalArgumentException("Món ăn tối đa 500 ký tự");
        return result;
    }

    public static boolean contains(String description, String foodName) {
        String wanted = key(foodName);
        return parse(description).stream().anyMatch(name -> key(name).equals(wanted));
    }
}
