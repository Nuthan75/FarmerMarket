# Farmer Market Information System

Front end: HTML, CSS, JavaScript. Back end: Java 17 (built-in HttpServer). Database: SQLite through JDBC.

## Run
1. Install JDK 17 or newer.
2. Windows: double-click `run.bat`. Linux or Mac: `./run.sh`
3. Open http://localhost:8080

## Open it on other devices
- Same Wi-Fi: run `run.bat share` (Windows) or `./run.sh share`, then open the `http://192.168...` style address it prints. Allow Java if the firewall asks.
- Over the internet: keep it running in share mode and, in a second terminal, run `cloudflared tunnel --url http://localhost:8080` (install cloudflared first). Send people the `https://...trycloudflare.com` link it prints.
- In share mode a random admin password is printed unless ADMIN_PASSWORD is set. The demo farmer PIN 1234 is still public, so share only demo data.

## Demo sign-in (sample data)
| Role | Sign in |
|---|---|
| Farmer | phone 9000000001, 9000000002 or 9000000003, PIN 1234 |
| Admin | password admin123 (change by setting the ADMIN_PASSWORD environment variable) |

The sample farmers, prices and price history are made up, for demonstration only.
Delete `farmermarket.db` to start again with fresh sample data.

## Features
- Rate board with the lowest price per crop, 14-day price chart, notices
- Market with search, crop filter and sorting
- Buyers place orders and track them with a code and phone number
- Farmers register, manage produce, accept, reject and deliver orders, and see earnings
- Admin posts notices, views totals and orders, removes farmers
- Chat assistant in English and Kannada: prices, trends, ordering, tracking, notices; signed-in farmers can manage orders and prices. It is rule-based (keyword matching), not an AI model
- Voice input in the chat where the browser supports it (may need internet)
- Simulated phone (IVR) menu in English and Kannada with spoken prompts
- Kannada speech needs a Kannada voice on the device; without one, read the text on screen

## Files
| File | Job |
|---|---|
| Main.java | Starts the application |
| WebServer.java | Web server, API routes, sessions |
| Market.java | Farmers, produce, orders, notices |
| Ivr.java | Phone menu |
| Chatbot.java | Chat assistant |
| Database.java | SQLite connection and tables |
| Security.java | PIN hashing and order codes |
| Json.java | Converts data to JSON |
| DemoData.java | Sample data |
| src/main/resources/public/ | index.html, style.css, app.js |

## Database tables
farmers, produce, price_history, orders, notices, calls

## Limitations
- Runs on your own computer; it is not permanently hosted online.
- The phone line is a simulation, not a real telephone service.
- There is no online payment; buyers pay the farmer on pickup.
- Buyers are not verified, so fake orders are possible until the farmer rejects them.
- Sign-ins last until the server restarts, at most 2 hours.

## Project layout (Maven)

- `pom.xml`
- `src/main/java/com/example/app/` Java back end
- `src/main/resources/public/` HTML, CSS, JavaScript
- `lib/` SQLite driver used by run.bat / run.sh

With Maven: `mvn compile exec:java`, from this folder.
