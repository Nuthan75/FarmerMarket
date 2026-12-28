package com.example.app;

import java.sql.SQLException;
import java.util.*;

/** Business rules: farmers, produce, orders, notices. */
public class Market {
    static final List<String> CROPS = List.of("Tomato", "Onion", "Potato", "Rice", "Banana", "Chilli", "Brinjal", "Groundnut");

    static class ApiException extends Exception {
        final int status;
        ApiException(int status, String message) { super(message); this.status = status; }
    }

    private final Database db;
    private final Map<String, int[]> failures = new HashMap<>(); // phone -> {wrong tries, unlock minute}

    Market(Database db) { this.db = db; }

    Object home() throws SQLException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("crops", CROPS);
        out.put("rates", db.rows("""
            SELECT crop, MIN(price) AS low, ROUND(AVG(price)) AS average, COUNT(*) AS sellers, SUM(qty) AS stock
            FROM produce WHERE qty > 0 GROUP BY crop ORDER BY crop"""));
        out.put("notices", db.rows("SELECT id, message, day FROM notices ORDER BY id DESC LIMIT 5"));
        return out;
    }

    Object listings() throws SQLException {
        return db.rows("""
            SELECT p.id, p.crop, p.price, p.qty, p.updated, f.name, f.village, f.phone
            FROM produce p JOIN farmers f ON f.id = p.farmer_id WHERE p.qty > 0 ORDER BY p.price""");
    }

    Object history(String crop) throws SQLException {
        return db.rows("""
            SELECT day, ROUND(AVG(price), 1) AS price FROM price_history
            WHERE crop = ? AND day >= date('now','localtime','-13 days') GROUP BY day ORDER BY day""", crop);
    }

    long register(Map<String, String> p) throws Exception {
        String name = need(p, "name", ".{2,40}", "Enter your name (2 to 40 letters).");
        String village = need(p, "village", ".{2,40}", "Enter your village.");
        String phone = need(p, "phone", "[0-9]{10}", "Phone number must be 10 digits.");
        String pin = need(p, "pin", "[0-9]{4}", "PIN must be 4 digits.");
        if (db.row("SELECT id FROM farmers WHERE phone = ?", phone) != null)
            throw new ApiException(400, "That phone number is already registered. Sign in instead.");
        db.run("INSERT INTO farmers(name, village, phone, pin_hash) VALUES(?,?,?,?)", name, village, phone, Security.hash(pin));
        return farmerId(phone, pin);
    }

    /** Checks phone and PIN; locks the number for a few minutes after 5 wrong tries. */
    long farmerId(String phone, String pin) throws Exception {
        if (phone == null || pin == null) throw new ApiException(400, "Enter phone number and PIN.");
        int now = (int) (System.currentTimeMillis() / 60000);
        int[] fail = failures.get(phone);
        if (fail != null && fail[0] >= 5 && now < fail[1])
            throw new ApiException(429, "Too many wrong tries. Wait 5 minutes and try again.");
        Map<String, Object> f = db.row("SELECT id, pin_hash FROM farmers WHERE phone = ?", phone);
        if (f == null || !Security.matches(pin, (String) f.get("pin_hash"))) {
            int tries = fail == null || (fail[0] >= 5 && now >= fail[1]) ? 1 : fail[0] + 1;
            failures.put(phone, new int[] {tries, now + 5});
            throw new ApiException(401, "Wrong phone number or PIN.");
        }
        failures.remove(phone);
        return ((Number) f.get("id")).longValue();
    }

    Object dashboard(long farmer) throws SQLException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("farmer", db.row("SELECT name, village FROM farmers WHERE id = ?", farmer));
        out.put("produce", db.rows("SELECT id, crop, price, qty, updated FROM produce WHERE farmer_id = ? ORDER BY crop", farmer));
        out.put("orders", db.rows("""
            SELECT id, code, crop, price, qty, buyer, buyer_phone, status, created
            FROM orders WHERE farmer_id = ? ORDER BY id DESC""", farmer));
        out.put("earned", db.row("SELECT COALESCE(SUM(price * qty), 0) AS total FROM orders "
                + "WHERE farmer_id = ? AND status = 'Delivered'", farmer).get("total"));
        return out;
    }

    void saveProduce(long farmer, Map<String, String> p) throws Exception {
        String crop = need(p, "crop", String.join("|", CROPS), "Choose a crop.");
        int price = Integer.parseInt(need(p, "price", "[1-9][0-9]{0,4}", "Price must be a whole number of rupees."));
        int qty = Integer.parseInt(need(p, "qty", "[0-9]{1,6}", "Quantity must be a whole number of kilos."));
        db.transaction(() -> {
            db.run("""
                INSERT INTO produce(farmer_id, crop, price, qty) VALUES(?,?,?,?)
                ON CONFLICT(farmer_id, crop) DO UPDATE SET price = excluded.price, qty = excluded.qty,
                updated = date('now','localtime')""", farmer, crop, price, qty);
            recordPrice(farmer, crop, price);
        });
    }

    void recordPrice(long farmer, String crop, int price) throws SQLException {
        db.run("""
            INSERT INTO price_history(farmer_id, crop, price, day) VALUES(?,?,?,date('now','localtime'))
            ON CONFLICT(farmer_id, crop, day) DO UPDATE SET price = excluded.price""", farmer, crop, price);
    }

    void removeProduce(long farmer, String id) throws SQLException {
        db.run("DELETE FROM produce WHERE id = ? AND farmer_id = ?", id, farmer);
    }

    Object placeOrder(Map<String, String> p) throws Exception {
        String buyer = need(p, "buyer", ".{2,40}", "Enter your name.");
        String phone = need(p, "phone", "[0-9]{10}", "Phone number must be 10 digits.");
        int qty = Integer.parseInt(need(p, "qty", "[1-9][0-9]{0,5}", "Enter how many kilos you want."));
        Map<String, Object> item = db.row("SELECT farmer_id, crop, price, qty FROM produce WHERE id = ?", p.get("id"));
        if (item == null) throw new ApiException(404, "This listing was removed. Refresh the market.");
        int available = ((Number) item.get("qty")).intValue();
        if (qty > available) throw new ApiException(400, "Only " + available + " kg is available.");
        String code = Security.random(6);
        db.run("INSERT INTO orders(code, farmer_id, crop, price, qty, buyer, buyer_phone) VALUES(?,?,?,?,?,?,?)",
                code, item.get("farmer_id"), item.get("crop"), item.get("price"), qty, buyer, phone);
        return Map.of("code", code);
    }

    Object track(Map<String, String> p) throws Exception {
        Map<String, Object> order = db.row("""
            SELECT o.code, o.crop, o.qty, o.price, o.status, o.created, f.name, f.village, f.phone
            FROM orders o JOIN farmers f ON f.id = o.farmer_id WHERE o.code = ? AND o.buyer_phone = ?""",
                p.getOrDefault("code", "").toUpperCase(), p.get("phone"));
        if (order == null) throw new ApiException(404, "No order matches that code and phone number.");
        return order;
    }

    /** Pending -> Accepted or Rejected; Accepted -> Delivered. Accepting reserves the stock. */
    void updateOrder(long farmer, Map<String, String> p) throws Exception {
        String next = need(p, "status", "Accepted|Rejected|Delivered", "Unknown order status.");
        Map<String, Object> o = db.row("SELECT crop, qty, status FROM orders WHERE id = ? AND farmer_id = ?", p.get("id"), farmer);
        if (o == null) throw new ApiException(404, "Order not found.");
        String required = next.equals("Delivered") ? "Accepted" : "Pending";
        if (!required.equals(o.get("status"))) throw new ApiException(400, "This order is already " + o.get("status") + ".");
        db.transaction(() -> {
            if (next.equals("Accepted") && db.run("UPDATE produce SET qty = qty - ? WHERE farmer_id = ? AND crop = ? AND qty >= ?",
                    o.get("qty"), farmer, o.get("crop"), o.get("qty")) == 0)
                throw new ApiException(400, "Not enough stock. Update your quantity first.");
            db.run("UPDATE orders SET status = ? WHERE id = ?", next, p.get("id"));
        });
    }

    Object adminData() throws SQLException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totals", db.row("""
            SELECT (SELECT COUNT(*) FROM farmers) AS farmers, (SELECT COUNT(*) FROM produce) AS listings,
                   (SELECT COUNT(*) FROM orders) AS orders, (SELECT COUNT(*) FROM calls) AS calls"""));
        out.put("farmers", db.rows("SELECT id, name, village, phone FROM farmers ORDER BY name"));
        out.put("orders", db.rows("""
            SELECT o.code, o.crop, o.qty, o.status, o.buyer, f.name AS farmer
            FROM orders o JOIN farmers f ON f.id = o.farmer_id ORDER BY o.id DESC LIMIT 50"""));
        out.put("notices", db.rows("SELECT id, message, day FROM notices ORDER BY id DESC"));
        return out;
    }

    void addNotice(Map<String, String> p) throws Exception {
        db.run("INSERT INTO notices(message) VALUES(?)", need(p, "message", ".{5,200}", "Write a notice of 5 to 200 characters."));
    }

    void removeNotice(String id) throws SQLException { db.run("DELETE FROM notices WHERE id = ?", id); }

    void removeFarmer(String id) throws SQLException { db.run("DELETE FROM farmers WHERE id = ?", id); }

    static String need(Map<String, String> p, String key, String pattern, String message) throws ApiException {
        String v = p.getOrDefault(key, "");
        if (!v.matches(pattern)) throw new ApiException(400, message);
        return v;
    }
}
