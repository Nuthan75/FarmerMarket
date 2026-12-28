package com.example.app;

import java.util.List;

/** Fills a brand-new database with sample farmers so the screens are not empty. */
public class DemoData {
    public static void seed(Database db) throws Exception {
        if (((Number) db.row("PRAGMA user_version").get("user_version")).intValue() > 0) return;
        if (db.row("SELECT id FROM farmers LIMIT 1") == null) db.transaction(() -> {
            List<String[]> farmers = List.of(
                    new String[] {"Demo Farmer Ravi", "Rampur", "9000000001"},
                    new String[] {"Demo Farmer Lakshmi", "Kothapalli", "9000000002"},
                    new String[] {"Demo Farmer Suresh", "Mallapur", "9000000003"});
            for (String[] f : farmers)
                db.run("INSERT INTO farmers(name, village, phone, pin_hash) VALUES(?,?,?,?)", f[0], f[1], f[2], Security.hash("1234"));
            Object[][] produce = {
                    {1, "Tomato", 24, 400}, {1, "Onion", 32, 250}, {1, "Chilli", 60, 80},
                    {2, "Tomato", 27, 300}, {2, "Rice", 52, 1200}, {2, "Banana", 35, 500}, {2, "Brinjal", 30, 150},
                    {3, "Onion", 29, 600}, {3, "Potato", 22, 700}, {3, "Groundnut", 85, 200}};
            for (Object[] p : produce) {
                db.run("INSERT INTO produce(farmer_id, crop, price, qty) VALUES(?,?,?,?)", p);
                for (int ago = 0; ago < 14; ago++) {
                    int price = (int) Math.round((int) p[2] * (1 + 0.10 * Math.sin(ago / 2.0 + (int) p[0]) - 0.10 * Math.sin((int) p[0])));
                    db.run("INSERT INTO price_history(farmer_id, crop, price, day) VALUES(?,?,?,date('now','localtime',?))",
                            p[0], p[1], price, "-" + ago + " days");
                }
            }
            db.run("INSERT INTO notices(message) VALUES(?)", "Sample notice: the weekly market is open Sunday from 6 am.");
        });
        db.run("PRAGMA user_version = 1");
    }
}
