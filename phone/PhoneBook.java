package cn.qsd.probe;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Map;

/** Full-number matches only. Never treat a contact name, withheld number or suffix as evidence. */
final class PhoneBook {
    static final String KEY = "phoneBook";
    static final int TYPE = 3;
    private final Map<String,String> aliases = new LinkedHashMap<>();

    static PhoneBook parse(String data) {
        PhoneBook book = new PhoneBook();
        int line = 0;
        for (String row : data.split("\n")) {
            line++;
            if (row.trim().isEmpty()) continue;
            String[] pair = row.replace('＝', '=').split("=", -1);
            String error = "普通电话第 " + line + " 行";
            if (pair.length != 2) throw new IllegalArgumentException(error + "请填写「完整号码=称呼」");
            String key = number(pair[0]), label = pair[1].trim();
            if (key.isEmpty()) throw new IllegalArgumentException(error + "请检查完整号码，座机请加区号");
            if (label.isEmpty() || label.length() > 16 || label.matches(".*[\\p{Cc}\\p{Cf}].*")
                    || Normalizer.normalize(label, Normalizer.Form.NFKC).replaceAll("[^\\p{Nd}]", "").length() >= 5)
                throw new IllegalArgumentException(error + "请用 1 到 16 字的称呼，不要填写号码");
            if (book.aliases.containsKey(key)) throw new IllegalArgumentException(error + "号码重复");
            book.aliases.put(key, label);
        }
        return book;
    }

    int size() { return aliases.size(); }
    String first() { return aliases.isEmpty() ? null : aliases.values().iterator().next(); }
    String lookup(String raw) { return aliases.get(number(raw)); }

    static String number(String raw) {
        if (raw == null || raw.length() > 80) return "";
        String digits = Normalizer.normalize(raw, Normalizer.Form.NFKC)
                .replaceAll("[\\s\\p{Zs}()\\-‐‑–]", "");
        if (digits.startsWith("00")) digits = "+" + digits.substring(2);
        boolean china = digits.startsWith("+86");
        if (china) digits = digits.substring(3);
        else if (digits.matches("861[3-9][0-9]{9}")) digits = digits.substring(2);
        else if (digits.startsWith("+")) return digits.matches("\\+[1-9][0-9]{6,14}") ? digits : "";
        if (digits.matches("1[3-9][0-9]{9}|(?:400|800)[0-9]{7}")) return digits;
        // Chinese geographic numbers lose the domestic trunk 0 after the country code.
        if (china && !digits.startsWith("0")) digits = "0" + digits;
        return digits.matches("0[1-9][0-9]{8,10}") ? digits : "";
    }
}
