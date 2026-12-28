package com.example.app;

import java.util.*;
import java.util.regex.*;

/** Rule-based chat assistant (English and Kannada). It recognises keywords and uses the same rules as the website. */
public class Chatbot {
    private static class Chat {
        boolean kannada;
        String step = "";                       // "" means not in the middle of a question
        String typed = "";                      // the message with its capital letters kept
        final Map<String, String> data = new HashMap<>();

        String t(String english, String kannadaText) { return kannada ? kannadaText : english; }
        void reset() { step = ""; data.clear(); }
    }

    // Other spellings people may type, in the same order as Market.CROPS
    private static final String[][] ALIASES = {
            {"tomato", "tomatoes", "ಟೊಮೇಟೊ", "ಟೊಮ್ಯಾಟೊ"}, {"onion", "onions", "eerulli", "irulli"}, {"potato", "potatoes", "alugadde", "aloo", "ಆಲೂಗೆಡ್ಡೆ"},
            {"rice", "akki"}, {"banana", "bananas", "balehannu"}, {"chilli", "chillies", "chili", "menasinakai"},
            {"brinjal", "brinjals", "badanekai"}, {"groundnut", "groundnuts", "peanut", "kadalekai"}};

    private final Database db;
    private final Market market;
    private final Map<String, Chat> chats = new HashMap<>();

    Chatbot(Database db, Market market) { this.db = db; this.market = market; }

    /** farmer is 0 when the person chatting has not signed in. */
    Map<String, Object> reply(String id, String message, String lang, long farmer) throws Exception {
        if (chats.size() > 500) chats.clear();
        Chat c = chats.computeIfAbsent(id, k -> new Chat());
        String text = digits(message.length() > 200 ? message.substring(0, 200) : message).trim().toLowerCase();
        c.typed = message.trim();
        c.kannada = "kn".equals(lang) || text.codePoints().anyMatch(x -> x >= 0x0C80 && x <= 0x0CFF);
        Set<String> words = new HashSet<>(Arrays.asList(text.split("[^a-z0-9]+")));

        try {
            if (has(text, words, "cancel", "stop", "ರದ್ದು")) { c.reset(); return menu(c, c.t("Cancelled. What next?", "ರದ್ದುಪಡಿಸಲಾಗಿದೆ. ಮುಂದೇನು?")); }
            // A new question ends the unfinished one.
            if (has(text, words, "price", "prices", "order", "track", "notices", "trend", "earnings", "my orders", "my produce",
                    "help", "ಬೆಲೆ", "ಖರೀದಿ", "ಆರ್ಡರ್", "ಸೂಚನೆ", "ಆದಾಯ", "ಸಹಾಯ")) c.reset();
            if (!c.step.isEmpty()) return continueFlow(c, text, words, farmer);
            return answer(c, text, words, farmer);
        } catch (Market.ApiException e) {
            c.reset();
            return menu(c, c.t(e.getMessage(), kannadaError(e.getMessage())));
        }
    }

    private Map<String, Object> answer(Chat c, String text, Set<String> words, long farmer) throws Exception {
        String crop = findCrop(text, words);

        if (has(text, words, "my orders", "ನನ್ನ ಆರ್ಡರ್")) return myOrders(c, farmer);
        if (has(text, words, "earnings", "earned", "income", "ಆದಾಯ")) {
            if (farmer == 0) return signIn(c);
            Object total = db.row("SELECT COALESCE(SUM(price * qty), 0) AS t FROM orders WHERE farmer_id = ? AND status = 'Delivered'", farmer).get("t");
            return menu(c, c.t("You have earned ₹" + total + " from delivered orders.", "ತಲುಪಿಸಿದ ಆರ್ಡರ್‌ಗಳಿಂದ ನಿಮ್ಮ ಆದಾಯ ₹" + total + "."));
        }
        if (has(text, words, "my produce", "my crops", "ನನ್ನ ಬೆಳೆ")) return myProduce(c, farmer);

        Matcher action = Pattern.compile("\\b(accept|reject|delivered)\\s+([a-z0-9]{6})\\b").matcher(text);
        if (action.find()) return changeOrder(c, farmer, action.group(1), action.group(2).toUpperCase());

        Matcher set = Pattern.compile("[0-9]+").matcher(text);
        if (has(text, words, "set", "update", "change", "ಬದಲಿಸಿ", "ಬದಲಾಯಿಸಿ") && crop != null && set.find()) {
            if (farmer == 0) return signIn(c);
            String price = set.group();
            if (!price.matches("[1-9][0-9]{0,4}")) return menu(c, c.t("That price is not valid.", "ಈ ಬೆಲೆ ಸರಿಯಿಲ್ಲ."));
            c.data.put("crop", crop);
            c.data.put("price", price);
            c.step = "setprice";
            return say(c, c.t("Change your " + crop + " price to ₹" + price + " per kg?", "ನಿಮ್ಮ " + name(c, crop) + " ಬೆಲೆಯನ್ನು ಕಿಲೋಗೆ ₹" + price + " ಮಾಡಲೇ?"), yesNo(c));
        }

        if (has(text, words, "track", "status", "ಸ್ಥಿತಿ", "ಟ್ರ್ಯಾಕ್")) {
            c.step = "code";
            return say(c, c.t("Type your 6-letter order code.", "ನಿಮ್ಮ 6 ಅಕ್ಷರದ ಆರ್ಡರ್ ಕೋಡ್ ಟೈಪ್ ಮಾಡಿ."), List.of());
        }
        if (has(text, words, "order", "buy", "ಆರ್ಡರ್", "ಖರೀದಿ", "ಬೇಕು")) {
            if (crop != null) return chooseSeller(c, crop);
            c.step = "crop";
            return say(c, c.t("Which crop do you want to buy?", "ಯಾವ ಬೆಳೆ ಖರೀದಿಸಬೇಕು?"), cropChips(c, ""));
        }
        if (has(text, words, "trend", "history", "ಇತಿಹಾಸ")) {
            if (crop != null) return trend(c, crop);
            return say(c, c.t("Which crop's price trend?", "ಯಾವ ಬೆಳೆಯ ಬೆಲೆ ಇತಿಹಾಸ?"), cropChips(c, "trend "));
        }
        if (crop != null) return price(c, crop);
        if (has(text, words, "price", "prices", "rate", "rates", "bele", "ಬೆಲೆ", "ದರ"))
            return say(c, c.t("Which crop?", "ಯಾವ ಬೆಳೆ?"), cropChips(c, ""));
        if (has(text, words, "notice", "notices", "news", "ಸೂಚನೆ")) {
            StringBuilder s = new StringBuilder();
            for (Map<String, Object> n : db.rows("SELECT message FROM notices ORDER BY id DESC LIMIT 3")) s.append("• ").append(n.get("message")).append('\n');
            return menu(c, s.isEmpty() ? c.t("No notices right now.", "ಸದ್ಯ ಯಾವುದೇ ಸೂಚನೆ ಇಲ್ಲ.") : s.toString().trim());
        }
        if (has(text, words, "register", "signup", "ನೋಂದಣಿ"))
            return menu(c, c.t("Open the Farmer page, choose 'New farmer? Register', and enter your phone, PIN, name and village.",
                    "Farmer ಪುಟ ತೆರೆಯಿರಿ, 'New farmer? Register' ಆಯ್ಕೆಮಾಡಿ, ಫೋನ್, ಪಿನ್, ಹೆಸರು ಮತ್ತು ಊರು ನಮೂದಿಸಿ."));
        if (has(text, words, "hello", "hi", "hey", "namaste", "ನಮಸ್ಕಾರ"))
            return menu(c, c.t("Hello! How can I help?", "ನಮಸ್ಕಾರ! ನಾನು ಹೇಗೆ ಸಹಾಯ ಮಾಡಲಿ?"));
        if (has(text, words, "thanks", "thank", "ಧನ್ಯವಾದ"))
            return menu(c, c.t("You're welcome.", "ಸಂತೋಷ."));

        String help = c.t("I can help with crop prices, price trends, placing and tracking orders, and notices.",
                "ಬೆಳೆ ಬೆಲೆ, ಬೆಲೆ ಇತಿಹಾಸ, ಆರ್ಡರ್ ಮಾಡುವುದು, ಆರ್ಡರ್ ಸ್ಥಿತಿ ಮತ್ತು ಸೂಚನೆಗಳ ಬಗ್ಗೆ ಸಹಾಯ ಮಾಡುತ್ತೇನೆ.");
        if (farmer != 0) help += c.t("\nAs a farmer you can also type: my orders, my produce, earnings, set tomato price 30.",
                "\nರೈತರಾಗಿ ನೀವು ಹೀಗೂ ಟೈಪ್ ಮಾಡಬಹುದು: my orders, my produce, ಆದಾಯ, ಟೊಮೆಟೊ ಬೆಲೆ 30 ಬದಲಿಸಿ.");
        return menu(c, help);
    }

    // ---------- questions that take more than one message ----------
    private Map<String, Object> continueFlow(Chat c, String text, Set<String> words, long farmer) throws Exception {
        switch (c.step) {
            case "crop" -> {
                String crop = findCrop(text, words);
                if (crop == null) return say(c, c.t("Choose a crop, or type cancel.", "ಬೆಳೆ ಆಯ್ಕೆಮಾಡಿ, ಅಥವಾ cancel ಟೈಪ್ ಮಾಡಿ."), cropChips(c, ""));
                return chooseSeller(c, crop);
            }
            case "qty" -> {
                if (!text.matches("[1-9][0-9]{0,5}( ?kg)?")) return say(c, c.t("Type the number of kilos, for example 10, or cancel.", "ಕಿಲೋ ಸಂಖ್ಯೆ ಟೈಪ್ ಮಾಡಿ, ಉದಾಹರಣೆಗೆ 10, ಅಥವಾ ರದ್ದು."), List.of(chip(c.t("Cancel", "ರದ್ದು"), "cancel")));
                String kilos = text.replaceAll("[^0-9]", "");
                if (Integer.parseInt(kilos) > Integer.parseInt(c.data.get("stock")))
                    return say(c, c.t("Only " + c.data.get("stock") + " kg is available. Type a smaller number.",
                            c.data.get("stock") + " ಕಿಲೋ ಮಾತ್ರ ಲಭ್ಯ. ಕಡಿಮೆ ಸಂಖ್ಯೆ ಟೈಪ್ ಮಾಡಿ."), List.of());
                c.data.put("qty", kilos);
                c.step = "buyer";
                return say(c, c.t("Your name?", "ನಿಮ್ಮ ಹೆಸರು?"), List.of());
            }
            case "buyer" -> {
                if (text.length() < 2 || text.length() > 40) return say(c, c.t("Type your name.", "ನಿಮ್ಮ ಹೆಸರು ಟೈಪ್ ಮಾಡಿ."), List.of());
                c.data.put("buyer", c.typed);
                c.step = "phone";
                return say(c, c.t("Your 10-digit phone number?", "ನಿಮ್ಮ 10 ಅಂಕಿಯ ಫೋನ್ ಸಂಖ್ಯೆ?"), List.of());
            }
            case "phone" -> {
                if (!text.matches("[0-9]{10}")) return say(c, c.t("The phone number must be 10 digits.", "ಫೋನ್ ಸಂಖ್ಯೆ 10 ಅಂಕಿ ಇರಬೇಕು."), List.of());
                c.data.put("phone", text);
                c.step = "confirm";
                long total = Long.parseLong(c.data.get("qty")) * Long.parseLong(c.data.get("price"));
                return say(c, c.t("Order " + c.data.get("qty") + " kg " + c.data.get("crop") + " from " + c.data.get("farmer") + " for ₹" + total + "?",
                        c.data.get("farmer") + " ಅವರಿಂದ " + c.data.get("qty") + " ಕಿಲೋ " + name(c, c.data.get("crop")) + ", ಒಟ್ಟು ₹" + total + ". ಆರ್ಡರ್ ಮಾಡಲೇ?"), yesNo(c));
            }
            case "confirm", "setprice" -> {
                boolean yes = has(text, words, "yes", "ok", "haudu", "ಹೌದು");
                if (!yes && !has(text, words, "no", "illa", "ಇಲ್ಲ", "ಬೇಡ")) return say(c, c.t("Please answer yes or no.", "ಹೌದು ಅಥವಾ ಇಲ್ಲ ಎಂದು ಉತ್ತರಿಸಿ."), yesNo(c));
                if (!yes) { c.reset(); return menu(c, c.t("Okay, nothing was changed.", "ಸರಿ, ಏನೂ ಬದಲಾಗಿಲ್ಲ.")); }
                if (c.step.equals("setprice")) return setPrice(c, farmer);
                Map<?, ?> result = (Map<?, ?>) market.placeOrder(c.data);
                c.reset();
                return menu(c, c.t("Order placed. Your code is " + result.get("code") + ". Note it down to track the order.",
                        "ಆರ್ಡರ್ ಆಗಿದೆ. ನಿಮ್ಮ ಕೋಡ್ " + result.get("code") + ". ಸ್ಥಿತಿ ತಿಳಿಯಲು ಇದನ್ನು ಬರೆದಿಟ್ಟುಕೊಳ್ಳಿ."));
            }
            case "code" -> {
                c.data.put("code", text);
                c.step = "trackphone";
                return say(c, c.t("Phone number used for the order?", "ಆರ್ಡರ್‌ಗೆ ಬಳಸಿದ ಫೋನ್ ಸಂಖ್ಯೆ?"), List.of());
            }
            default -> {
                c.data.put("phone", text);
                Map<?, ?> o = (Map<?, ?>) market.track(c.data);
                c.reset();
                return menu(c, c.t("Order " + o.get("code") + ": " + o.get("status") + ". " + o.get("qty") + " kg " + o.get("crop") + " from " + o.get("name") + ", " + o.get("phone") + ".",
                        "ಆರ್ಡರ್ " + o.get("code") + ": " + status(c, o.get("status")) + ". " + o.get("qty") + " ಕಿಲೋ " + name(c, (String) o.get("crop")) + ", ರೈತ " + o.get("name") + ", " + o.get("phone") + "."));
            }
        }
    }

    private Map<String, Object> price(Chat c, String crop) throws Exception {
        List<Map<String, Object>> sellers = db.rows("""
            SELECT f.name, f.village, f.phone, p.price, p.qty FROM produce p JOIN farmers f ON f.id = p.farmer_id
            WHERE p.crop = ? AND p.qty > 0 ORDER BY p.price LIMIT 3""", crop);
        if (sellers.isEmpty()) return menu(c, c.t("No " + crop + " is listed today.", "ಇಂದು " + name(c, crop) + " ಲಭ್ಯವಿಲ್ಲ."));
        StringBuilder s = new StringBuilder(c.t(crop + " today, lowest first:", "ಇಂದಿನ " + name(c, crop) + " ಬೆಲೆ:"));
        for (Map<String, Object> r : sellers)
            s.append("\n• ₹").append(r.get("price")).append(c.t("/kg, ", "/ಕಿಲೋ, ")).append(r.get("name")).append(", ")
             .append(r.get("village")).append(" (").append(r.get("qty")).append(c.t(" kg)", " ಕಿಲೋ)"));
        return say(c, s.toString(), List.of(chip(c.t("Order " + crop, name(c, crop) + " ಖರೀದಿ"), "order " + crop),
                chip(c.t("Price trend", "ಬೆಲೆ ಇತಿಹಾಸ"), "trend " + crop)));
    }

    private Map<String, Object> trend(Chat c, String crop) throws Exception {
        List<?> points = (List<?>) market.history(crop);
        if (points.size() < 2) return menu(c, c.t("Not enough price history for " + crop + ".", name(c, crop) + " ಬೆಲೆ ಇತಿಹಾಸ ಸಾಕಷ್ಟಿಲ್ಲ."));
        double first = ((Number) ((Map<?, ?>) points.get(0)).get("price")).doubleValue();
        double last = ((Number) ((Map<?, ?>) points.get(points.size() - 1)).get("price")).doubleValue();
        String english = last > first ? "up" : last < first ? "down" : "unchanged";
        String kannadaText = last > first ? "ಏರಿಕೆ" : last < first ? "ಇಳಿಕೆ" : "ಬದಲಾವಣೆ ಇಲ್ಲ";
        return menu(c, c.t("Average " + crop + " price is " + english + ": ₹" + first + " to ₹" + last + " over the last 14 days.",
                "ಕಳೆದ 14 ದಿನಗಳಲ್ಲಿ " + name(c, crop) + " ಸರಾಸರಿ ಬೆಲೆ ₹" + first + " ರಿಂದ ₹" + last + " (" + kannadaText + ")."));
    }

    /** Starts an order with the cheapest farmer who has this crop. */
    private Map<String, Object> chooseSeller(Chat c, String crop) throws Exception {
        Map<String, Object> r = db.row("""
            SELECT p.id, p.price, p.qty, f.name FROM produce p JOIN farmers f ON f.id = p.farmer_id
            WHERE p.crop = ? AND p.qty > 0 ORDER BY p.price LIMIT 1""", crop);
        c.reset();
        if (r == null) return menu(c, c.t("No " + crop + " is listed today.", "ಇಂದು " + name(c, crop) + " ಲಭ್ಯವಿಲ್ಲ."));
        c.data.put("id", r.get("id").toString());
        c.data.put("price", r.get("price").toString());
        c.data.put("farmer", (String) r.get("name"));
        c.data.put("stock", r.get("qty").toString());
        c.data.put("crop", crop);
        c.step = "qty";
        return say(c, c.t("Cheapest seller is " + r.get("name") + " at ₹" + r.get("price") + " per kg, " + r.get("qty") + " kg available. How many kilos? (For another farmer, use the Buy produce page.)",
                "ಕಡಿಮೆ ಬೆಲೆ: " + r.get("name") + ", ಕಿಲೋಗೆ ₹" + r.get("price") + ", " + r.get("qty") + " ಕಿಲೋ ಲಭ್ಯ. ಎಷ್ಟು ಕಿಲೋ ಬೇಕು?"), List.of(chip("5", "5"), chip("10", "10"), chip("25", "25"), chip(c.t("Cancel", "ರದ್ದು"), "cancel")));
    }

    // ---------- signed-in farmers ----------
    private Map<String, Object> myOrders(Chat c, long farmer) throws Exception {
        if (farmer == 0) return signIn(c);
        List<Map<String, Object>> orders = db.rows("""
            SELECT code, crop, qty, buyer, status FROM orders WHERE farmer_id = ? AND status IN ('Pending','Accepted')
            ORDER BY id DESC LIMIT 5""", farmer);
        if (orders.isEmpty()) return menu(c, c.t("You have no open orders.", "ಬಾಕಿ ಆರ್ಡರ್‌ಗಳಿಲ್ಲ."));
        StringBuilder s = new StringBuilder(c.t("Open orders:", "ಬಾಕಿ ಆರ್ಡರ್‌ಗಳು:"));
        List<Map<String, String>> chips = new ArrayList<>();
        for (Map<String, Object> o : orders) {
            String code = (String) o.get("code");
            s.append("\n• ").append(code).append(": ").append(o.get("qty")).append(c.t(" kg ", " ಕಿಲೋ ")).append(name(c, (String) o.get("crop")))
             .append(", ").append(o.get("buyer")).append(", ").append(status(c, o.get("status")));
            if ("Pending".equals(o.get("status"))) {
                chips.add(chip(c.t("Accept ", "ಒಪ್ಪಿ ") + code, "accept " + code));
                chips.add(chip(c.t("Reject ", "ತಿರಸ್ಕರಿಸಿ ") + code, "reject " + code));
            } else chips.add(chip(c.t("Delivered ", "ತಲುಪಿಸಿದೆ ") + code, "delivered " + code));
        }
        return say(c, s.toString(), chips);
    }

    private Map<String, Object> changeOrder(Chat c, long farmer, String verb, String code) throws Exception {
        if (farmer == 0) return signIn(c);
        Map<String, Object> o = db.row("SELECT id FROM orders WHERE code = ? AND farmer_id = ?", code, farmer);
        if (o == null) return menu(c, c.t("You have no order with code " + code + ".", code + " ಕೋಡ್‌ನ ಆರ್ಡರ್ ಇಲ್ಲ."));
        String next = verb.equals("accept") ? "Accepted" : verb.equals("reject") ? "Rejected" : "Delivered";
        market.updateOrder(farmer, Map.of("id", o.get("id").toString(), "status", next));
        return menu(c, c.t("Order " + code + " is now " + next + ".", "ಆರ್ಡರ್ " + code + ": " + status(c, next) + "."));
    }

    private Map<String, Object> myProduce(Chat c, long farmer) throws Exception {
        if (farmer == 0) return signIn(c);
        StringBuilder s = new StringBuilder();
        for (Map<String, Object> r : db.rows("SELECT crop, price, qty FROM produce WHERE farmer_id = ? ORDER BY crop", farmer))
            s.append("• ").append(name(c, (String) r.get("crop"))).append(": ₹").append(r.get("price")).append(", ")
             .append(r.get("qty")).append(c.t(" kg\n", " ಕಿಲೋ\n"));
        return menu(c, s.isEmpty() ? c.t("You have not listed any produce.", "ನೀವು ಯಾವುದೇ ಬೆಳೆ ಸೇರಿಸಿಲ್ಲ.") : s.toString().trim());
    }

    private Map<String, Object> setPrice(Chat c, long farmer) throws Exception {
        String crop = c.data.get("crop"), price = c.data.get("price");
        c.reset();
        if (farmer == 0) return signIn(c);
        Map<String, Object> mine = db.row("SELECT qty FROM produce WHERE farmer_id = ? AND crop = ?", farmer, crop);
        if (mine == null) return menu(c, c.t("Add " + crop + " on the Farmer page first.", "ಮೊದಲು Farmer ಪುಟದಲ್ಲಿ " + name(c, crop) + " ಸೇರಿಸಿ."));
        market.saveProduce(farmer, Map.of("crop", crop, "price", price, "qty", mine.get("qty").toString()));
        return menu(c, c.t("Price saved.", "ಬೆಲೆ ಉಳಿಸಲಾಗಿದೆ."));
    }

    // ---------- helpers ----------
    private static String kannadaError(String english) {
        if (english.startsWith("Only ")) return english.replaceAll("[^0-9]", "") + " ಕೆಜಿ ಮಾತ್ರ ಲಭ್ಯ.";
        if (english.startsWith("This order is already ")) return "ಈ ಆರ್ಡರ್ ಸ್ಥಿತಿ ಈಗಾಗಲೇ ಬದಲಾಗಿದೆ.";
        return switch (english) {
            case "Too many wrong tries. Wait 5 minutes and try again." -> "ಹಲವು ಬಾರಿ ತಪ್ಪಾಗಿದೆ. 5 ನಿಮಿಷ ಕಾದು ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.";
            case "Enter your name." -> "ನಿಮ್ಮ ಹೆಸರು ನಮೂದಿಸಿ.";
            case "This listing was removed. Refresh the market." -> "ಈ ಬೆಳೆ ಪಟ್ಟಿಯಿಂದ ತೆಗೆಯಲಾಗಿದೆ. ಪುಟ ರಿಫ್ರೆಶ್ ಮಾಡಿ.";
            case "Order not found." -> "ಆರ್ಡರ್ ಸಿಗಲಿಲ್ಲ.";
            case "Not enough stock. Update your quantity first." -> "ಸಾಕಷ್ಟು ದಾಸ್ತಾನು ಇಲ್ಲ. ಮೊದಲು ಪ್ರಮಾಣ ಬದಲಿಸಿ.";
            case "No order matches that code and phone number." -> "ಈ ಸಂಖ್ಯೆಗೆ ಹೊಂದುವ ಆರ್ಡರ್ ಇಲ್ಲ.";
            default -> "ಇದು ಆಗಲಿಲ್ಲ. ದಯವಿಟ್ಟು ಮತ್ತೆ ಪ್ರಯತ್ನಿಸಿ.";
        };
    }

    private Map<String, Object> signIn(Chat c) {
        return menu(c, c.t("Sign in on the Farmer page first, then ask me again.", "ಮೊದಲು Farmer ಪುಟದಲ್ಲಿ ಸೈನ್ ಇನ್ ಮಾಡಿ, ನಂತರ ಮತ್ತೆ ಕೇಳಿ."));
    }

    private static Map<String, String> chip(String label, String send) { return Map.of("label", label, "send", send); }

    private static Map<String, Object> say(Chat c, String text, List<Map<String, String>> chips) {
        return Map.of("text", text, "lang", c.kannada ? "kn-IN" : "en-IN", "chips", chips);
    }

    private static Map<String, Object> menu(Chat c, String text) {
        return say(c, text, List.of(chip(c.t("Prices", "ಬೆಲೆಗಳು"), "price"), chip(c.t("Order", "ಖರೀದಿ"), "order"),
                chip(c.t("Track order", "ಆರ್ಡರ್ ಸ್ಥಿತಿ"), "track"), chip(c.t("Notices", "ಸೂಚನೆಗಳು"), "notices")));
    }

    private static List<Map<String, String>> yesNo(Chat c) {
        return List.of(chip(c.t("Yes", "ಹೌದು"), "yes"), chip(c.t("No", "ಇಲ್ಲ"), "no"));
    }

    private static List<Map<String, String>> cropChips(Chat c, String prefix) {
        return Market.CROPS.stream().map(x -> chip(name(c, x), prefix + x.toLowerCase())).toList();
    }

    private static String name(Chat c, String crop) {
        return c.t(crop, Ivr.KANNADA_CROPS.get(Market.CROPS.indexOf(crop)));
    }

    private static String status(Chat c, Object status) {
        return c.t(status.toString(), Map.of("Pending", "ಬಾಕಿ ಇದೆ", "Accepted", "ಒಪ್ಪಲಾಗಿದೆ",
                "Rejected", "ತಿರಸ್ಕರಿಸಲಾಗಿದೆ", "Delivered", "ತಲುಪಿಸಲಾಗಿದೆ").get(status.toString()));
    }

    private static String findCrop(String text, Set<String> words) {
        for (int i = 0; i < ALIASES.length; i++) {
            if (text.contains(Ivr.KANNADA_CROPS.get(i))) return Market.CROPS.get(i);
            for (String alias : ALIASES[i]) if (words.contains(alias) || (alias.charAt(0) > 127 && text.contains(alias))) return Market.CROPS.get(i);
        }
        return null;
    }

    /** English keywords must match whole words ("price" must not match "rice"). */
    private static boolean has(String text, Set<String> words, String... keys) {
        for (String k : keys) {
            boolean phrase = k.contains(" ") || k.charAt(0) > 127;
            if (phrase ? text.contains(k) : words.contains(k)) return true;
        }
        return false;
    }

    private static String digits(String s) {
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) b.append(ch >= '೦' && ch <= '೯' ? (char) ('0' + ch - '೦') : ch);
        return b.toString();
    }
}
