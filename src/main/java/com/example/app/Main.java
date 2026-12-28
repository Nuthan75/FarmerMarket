package com.example.app;

import java.awt.Desktop;
import java.net.URI;

public class Main {
    public static void main(String[] args) throws Exception {
        Database db = new Database("farmermarket.db");
        DemoData.seed(db);
        int port = new WebServer(db).start(Integer.parseInt(System.getenv().getOrDefault("PORT", "8080")));
        try {
            Desktop.getDesktop().browse(new URI("http://localhost:" + port));
        } catch (Exception | Error e) {
            // No desktop available: open the printed address by hand.
        }
    }
}
