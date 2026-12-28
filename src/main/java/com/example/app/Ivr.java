package com.example.app;

import java.util.*;

/** Simulated phone menu in English and Kannada: each key press moves the caller to the next step. */
public class Ivr {
    /** One piece of speech and the language it should be read in. */
    static Map<String, String> part(String lang, String text) {
        return Map.of("lang", lang, "text", text);
    }

    private static class Call {
        String state = "LANG", input = "", phone, crop;
        boolean kannada;
        long farmer, row;
        int tries;

        /** Picks the sentence in the caller's language. */
        String t(String english, String kannadaText) { return kannada ? kannadaText : english; }

        List<Map<String, String>> say(String english, String kannadaText) {
            return List.of(part(kannada ? "kn-IN" : "en-IN", t(english, kannadaText)));
        }
    }

    // Same order as Market.CROPS
    static final List<String> KANNADA_CROPS =
            List.of("ಟೊಮೆಟೊ", "ಈರುಳ್ಳಿ", "ಆಲೂಗಡ್ಡೆ", "ಅಕ್ಕಿ", "ಬಾಳೆಹಣ್ಣು", "ಮೆಣಸಿನಕಾಯಿ", "ಬದನೆಕಾಯಿ", "ಕಡಲೆಕಾಯಿ");

    private static final List<Map<String, String>> WELCOME = List.of(
            part("en-IN", "Welcome to the Farmer Market line. For English, press 1."),
            part("kn-IN", "ರೈತ ಮಾರುಕಟ್ಟೆ ಸೇವೆಗೆ ಸ್ವಾಗತ. ಕನ್ನಡಕ್ಕಾಗಿ 2 ಒತ್ತಿ."));

    private final Database db;
    private final Market market;
    private final Map<String, Call> calls = new HashMap<>();

    Ivr(Database db, Market market) { this.db = db; this.market = market; }

    private static String menu(Call c) {
        return c.t("Press 1 for crop prices. Press 2 if you are a farmer updating a price. Press 0 to change language. Press 9 to end the call.",
                "ಬೆಳೆಗಳ ಬೆಲೆ ತಿಳಿಯಲು 1 ಒತ್ತಿ. ನೀವು ರೈತರಾಗಿದ್ದು ಬೆಲೆ ಬದಲಾಯಿಸಲು 2 ಒತ್ತಿ. ಭಾಷೆ ಬದಲಾಯಿಸಲು 0 ಒತ್ತಿ. ಕರೆ ಮುಗಿಸಲು 9 ಒತ್ತಿ.");
    }

    private static String crop(Call c, String name) {
        return c.t(name, KANNADA_CROPS.get(Market.CROPS.indexOf(name)));
    }

    private static String crops(Call c) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Market.CROPS.size(); i++) {
            String name = crop(c, Market.CROPS.get(i));
            s.append(c.t("Press " + (i + 1) + " for " + name + ". ", name + " ಗಾಗಿ " + (i + 1) + " ಒತ್ತಿ. "));
        }
        return s.toString();
    }

    private static String askPhone(Call c) {
        return c.t("Enter your phone number, then press hash.", "ನಿಮ್ಮ ಫೋನ್ ಸಂಖ್ಯೆಯನ್ನು ನಮೂದಿಸಿ, ನಂತರ ಹ್ಯಾಶ್ ಒತ್ತಿ.");
    }

    private static String thenHash(Call c) {
        return c.t("Then press hash.", "ನಂತರ ಹ್ಯಾಶ್ ಒತ್ತಿ.");
    }

    /** Returns what the line says after this key; an empty list means it is still listening. */
    List<Map<String, String>> press(String id, String key) throws Exception {
        if (key.equals("call")) {
            Call c = new Call();
            db.run("INSERT INTO calls DEFAULT VALUES");
            c.row = ((Number) db.row("SELECT last_insert_rowid() AS id").get("id")).longValue();
            calls.put(id, c);
            return WELCOME;
        }
        Call c = calls.get(id);
        if (c == null) return List.of(part("en-IN", "The call has ended. Press Call to start again."),
                part("kn-IN", "ಕರೆ ಮುಗಿದಿದೆ. ಮತ್ತೆ ಪ್ರಾರಂಭಿಸಲು Call ಒತ್ತಿ."));
        if (!key.matches("[0-9*#]")) return List.of();
        // Log menu choices only: phone numbers and PINs are never written to the log.
        if (c.state.equals("LANG") || c.state.equals("MENU") || c.state.equals("PRICE"))
            db.run("UPDATE calls SET keys = keys || ? WHERE id = ?", key, c.row);

        if (c.state.equals("LANG")) {
            if (!key.equals("1") && !key.equals("2")) return WELCOME;
            c.kannada = key.equals("2");
            c.state = "MENU";
            return c.say(menu(c), menu(c));
        }
        if (key.equals("*")) { c.state = "MENU"; c.input = ""; return c.say(menu(c), menu(c)); }
        int n = key.matches("[1-9]") ? Integer.parseInt(key) : 0;

        if (c.state.equals("MENU")) {
            if (n == 1) { c.state = "PRICE"; return c.say(crops(c), crops(c)); }
            if (n == 2) { c.state = "PHONE"; return c.say(askPhone(c), askPhone(c)); }
            if (key.equals("0")) { c.state = "LANG"; return WELCOME; }
            if (n == 9) { calls.remove(id); return c.say("Thank you. Goodbye.", "ಧನ್ಯವಾದಗಳು. ನಮಸ್ಕಾರ."); }
            return c.say("Invalid choice. " + menu(c), "ತಪ್ಪು ಆಯ್ಕೆ. " + menu(c));
        }
        if (c.state.equals("PRICE")) {
            if (n < 1 || n > Market.CROPS.size()) return c.say("Invalid choice. " + crops(c), "ತಪ್ಪು ಆಯ್ಕೆ. " + crops(c));
            String name = Market.CROPS.get(n - 1);
            Map<String, Object> best = db.row("""
                SELECT f.name, f.village, p.price FROM produce p JOIN farmers f ON f.id = p.farmer_id
                WHERE p.crop = ? AND p.qty > 0 ORDER BY p.price LIMIT 1""", name);
            c.state = "MENU";
            if (best == null)
                return c.say("No " + name + " is listed today. " + menu(c),
                        "ಇಂದು " + crop(c, name) + " ಲಭ್ಯವಿಲ್ಲ. " + menu(c));
            return c.say("Lowest price for " + name + ": " + best.get("price") + " rupees per kilo, from "
                            + best.get("name") + " of " + best.get("village") + ". " + menu(c),
                    crop(c, name) + " ಕಡಿಮೆ ಬೆಲೆ: ಕಿಲೋಗೆ " + best.get("price") + " ರೂಪಾಯಿ. ರೈತ: "
                            + best.get("name") + ", ಊರು: " + best.get("village") + ". " + menu(c));
        }

        // The remaining steps collect digits until hash is pressed.
        if (!key.equals("#")) {
            if (c.input.length() < 15) c.input += key;
            return List.of();
        }
        String in = c.input;
        c.input = "";
        switch (c.state) {
            case "PHONE" -> {
                c.phone = in;
                c.state = "PIN";
                return c.say("Enter your 4 digit PIN, then press hash.", "ನಿಮ್ಮ 4 ಅಂಕಿಯ ಪಿನ್ ನಮೂದಿಸಿ, ನಂತರ ಹ್ಯಾಶ್ ಒತ್ತಿ.");
            }
            case "PIN" -> {
                try {
                    c.farmer = market.farmerId(c.phone, in);
                } catch (Market.ApiException e) {
                    if (++c.tries >= 3 || e.status == 429) {
                        calls.remove(id);
                        return c.say("Too many wrong attempts. Goodbye.", "ಹಲವು ಬಾರಿ ತಪ್ಪಾಗಿದೆ. ನಮಸ್ಕಾರ.");
                    }
                    c.state = "PHONE";
                    return c.say("Wrong phone number or PIN. " + askPhone(c), "ಫೋನ್ ಸಂಖ್ಯೆ ಅಥವಾ ಪಿನ್ ತಪ್ಪಾಗಿದೆ. " + askPhone(c));
                }
                c.state = "CROP";
                String list = crops(c) + thenHash(c);
                return c.say(list, list);
            }
            case "CROP" -> {
                if (!in.matches("[1-9]") || Integer.parseInt(in) > Market.CROPS.size()) {
                    String list = crops(c) + thenHash(c);
                    return c.say("Invalid choice. " + list, "ತಪ್ಪು ಆಯ್ಕೆ. " + list);
                }
                c.crop = Market.CROPS.get(Integer.parseInt(in) - 1);
                c.state = "NEWPRICE";
                return c.say("Enter the price per kilo of " + c.crop + " in rupees, then press hash.",
                        crop(c, c.crop) + " ಒಂದು ಕಿಲೋ ಬೆಲೆಯನ್ನು ರೂಪಾಯಿಗಳಲ್ಲಿ ನಮೂದಿಸಿ, ನಂತರ ಹ್ಯಾಶ್ ಒತ್ತಿ.");
            }
            default -> {
                if (!in.matches("[1-9][0-9]{0,4}"))
                    return c.say("Invalid price. Enter it again, then press hash.", "ತಪ್ಪು ಬೆಲೆ. ಮತ್ತೆ ನಮೂದಿಸಿ, ನಂತರ ಹ್ಯಾಶ್ ಒತ್ತಿ.");
                c.state = "MENU";
                int price = Integer.parseInt(in);
                int changed = db.run("UPDATE produce SET price = ?, updated = date('now','localtime') WHERE farmer_id = ? AND crop = ?",
                        price, c.farmer, c.crop);
                if (changed == 0)
                    return c.say("You have not listed " + c.crop + " yet. Please add it on the website. " + menu(c),
                            "ನೀವು ಇನ್ನೂ " + crop(c, c.crop) + " ಸೇರಿಸಿಲ್ಲ. ದಯವಿಟ್ಟು ವೆಬ್‌ಸೈಟ್‌ನಲ್ಲಿ ಸೇರಿಸಿ. " + menu(c));
                market.recordPrice(c.farmer, c.crop, price);
                return c.say("Price saved. " + menu(c), "ಬೆಲೆ ಉಳಿಸಲಾಗಿದೆ. " + menu(c));
            }
        }
    }
}
