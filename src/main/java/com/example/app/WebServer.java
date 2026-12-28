package com.example.app;

import com.sun.net.httpserver.*;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** HTTP layer: serves the web files and the /api routes. */
public class WebServer {
    private record Session(long farmer, boolean admin, long expires) {}

    private static final Map<String, String> FILES = Map.of(
            "/", "text/html", "/style.css", "text/css", "/app.js", "text/javascript", "/i18n.js", "text/javascript");
    // Sharing is on for run.bat/run.sh "share", or when a hosting service sets PORT.
    static final boolean SHARE = "1".equals(System.getenv("SHARE")) || System.getenv("PORT") != null;
    // A shared site never uses the published default password.
    private static final String ADMIN_PASSWORD = System.getenv().getOrDefault("ADMIN_PASSWORD",
            SHARE ? Security.random(10) : "admin123");

    private final Market market;
    private final Ivr ivr;
    private final Chatbot chatbot;
    private final Map<String, Session> sessions = new HashMap<>();

    WebServer(Database db) {
        market = new Market(db);
        ivr = new Ivr(db, market);
        chatbot = new Chatbot(db, market);
    }

    /** Finds the web files whether the IDE opened this folder or the one above it. */
    private static Path publicDir() {
        Path here = Path.of("src", "main", "resources", "public");
        return Files.isDirectory(here) ? here : Path.of("FarmerMarket").resolve(here);
    }

    int start(int port) throws IOException {
        // Listens on this computer only unless sharing is on. Requests are handled one at a time.
        HttpServer server = null;
        for (int last = port + 20; server == null; port++) {
            try {
                server = HttpServer.create(new InetSocketAddress(SHARE ? "0.0.0.0" : "127.0.0.1", port), 0);
            } catch (BindException busy) {
                if (port >= last) throw busy;
            }
        }
        port--; // the loop counted one past the port that worked
        server.createContext("/", this::handle);
        server.start();
        System.out.println("Farmer Market is running at http://localhost:" + port + "  (Ctrl+C to stop)");
        if (SHARE) {
            printNetworkAddresses(port);
            if (System.getenv("ADMIN_PASSWORD") == null) System.out.println("Admin password for this run: " + ADMIN_PASSWORD);
        }
        return port;
    }

    /** Addresses that other devices on the same Wi-Fi can open. */
    private static void printNetworkAddresses(int port) throws SocketException {
        for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (!n.isUp() || n.isLoopback()) continue;
            for (InetAddress a : Collections.list(n.getInetAddresses()))
                if (a instanceof Inet4Address) System.out.println("On the same Wi-Fi, open http://" + a.getHostAddress() + ":" + port);
        }
    }

    private void handle(HttpExchange ex) throws IOException {
        int status = 200;
        String type = "application/json";
        byte[] body;
        try {
            String path = ex.getRequestURI().getPath();
            if (FILES.containsKey(path)) {
                type = FILES.get(path);
                body = Files.readAllBytes(publicDir().resolve(path.equals("/") ? "index.html" : path.substring(1)));
            } else {
                body = Json.write(route(ex, ex.getRequestMethod() + " " + path)).getBytes(StandardCharsets.UTF_8);
            }
        } catch (Exception e) {
            status = e instanceof Market.ApiException a ? a.status : 500;
            if (status == 500) e.printStackTrace();
            String message = status == 500 ? "Something went wrong on the server." : e.getMessage();
            body = Json.write(Map.of("error", message)).getBytes(StandardCharsets.UTF_8);
        }
        ex.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        ex.sendResponseHeaders(status, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }

    private Object route(HttpExchange ex, String route) throws Exception {
        Map<String, String> p = new HashMap<>();
        parse(ex.getRequestURI().getRawQuery(), p);
        parse(new String(ex.getRequestBody().readNBytes(10_000), StandardCharsets.UTF_8), p);
        String token = ex.getRequestHeaders().getFirst("X-Token");
        Session s = token == null ? null : sessions.get(token);
        if (s != null && s.expires() < System.currentTimeMillis()) s = null;
        Map<String, Object> ok = Map.of("ok", true);

        switch (route) {
            case "POST /api/chat":
                return chatbot.reply(p.getOrDefault("id", ""), p.getOrDefault("message", ""), p.get("lang"),
                        s != null && !s.admin() ? s.farmer() : 0);
            case "GET /api/home": return market.home();
            case "GET /api/listings": return market.listings();
            case "GET /api/history": return market.history(p.get("crop"));
            case "POST /api/order": return market.placeOrder(p);
            case "POST /api/track": return market.track(p);
            case "POST /api/register": return session(market.register(p), false);
            case "POST /api/login": return session(market.farmerId(p.get("phone"), p.get("pin")), false);
            case "POST /api/admin/login":
                if (!ADMIN_PASSWORD.equals(p.get("password"))) throw new Market.ApiException(401, "Wrong admin password.");
                return session(0, true);
            case "POST /api/logout":
                if (token != null) sessions.remove(token);
                return ok;
            case "POST /api/ivr": return Map.of("say", ivr.press(p.getOrDefault("id", ""), p.getOrDefault("key", "")));
        }

        if (s == null) throw new Market.ApiException(401, "Your session ended. Please sign in again.");
        if (route.contains(" /api/admin/")) {
            if (!s.admin()) throw new Market.ApiException(403, "Admin only.");
            switch (route) {
                case "GET /api/admin/data": return market.adminData();
                case "POST /api/admin/notice": market.addNotice(p); return ok;
                case "POST /api/admin/notice/remove": market.removeNotice(p.get("id")); return ok;
                case "POST /api/admin/farmer/remove":
                    market.removeFarmer(p.get("id"));
                    sessions.values().removeIf(x -> !x.admin() && String.valueOf(x.farmer()).equals(p.get("id")));
                    return ok;
            }
        } else if (!s.admin()) {
            switch (route) {
                case "GET /api/mine": return market.dashboard(s.farmer());
                case "POST /api/produce": market.saveProduce(s.farmer(), p); return ok;
                case "POST /api/produce/remove": market.removeProduce(s.farmer(), p.get("id")); return ok;
                case "POST /api/orders/update": market.updateOrder(s.farmer(), p); return ok;
            }
        }
        throw new Market.ApiException(404, "Not found.");
    }

    private static void parse(String form, Map<String, String> into) {
        if (form == null) return;
        for (String pair : form.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) into.put(kv[0], URLDecoder.decode(kv[1], StandardCharsets.UTF_8).trim());
        }
    }

    private Object session(long farmer, boolean admin) {
        String token = UUID.randomUUID().toString();
        sessions.put(token, new Session(farmer, admin, System.currentTimeMillis() + 2 * 60 * 60 * 1000));
        return Map.of("token", token);
    }
}
