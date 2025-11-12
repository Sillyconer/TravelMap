## TravelMap - Personal trips on a world map

This is a lightweight Java web app that lets you record trips and places you've been and see them on an interactive world map. Each trip can have multiple places; markers are shown for each place and a colored line connects the places per trip.

Backend is pure Java (no external dependencies) using the built-in HTTP server; frontend uses Leaflet from a CDN.

### Run locally

Requirements: Java 17+ (or any Java version that provides `com.sun.net.httpserver.HttpServer`).

1. Compile
2. Run server
3. Open in your browser at http://localhost:8080

#### Compile and run

Using VS Code Java: use Run on `App.main`. Or from a terminal in the `TravelMap` folder:

```
javac -d bin src/*.java
java -cp bin App
```

On first run, this will create a `data/` folder for persistence (saving state to `data/state.json`) and start the server on port 8080.

### How it works

- Open the app; create a Trip with a name and color.
- Select the trip, click on the map to drop a pin, optionally give it a name, then press "Add Last Click".
- Trips are shown in a list with toggles. Each trip renders its markers and a polyline in the chosen color.
- Data is saved to `data/state.json` so your trips persist across restarts. A nightly snapshot is written to `data/backup/state-YYYY-MM-DD.json` the first time the app saves on a given day.

### Project layout

- `src/`
  - `App.java` – single-file backend (HTTP API, persistence, models)
  - `StaticFileHandler.java` – serves files from `public/`
- `public/` – Static frontend (HTML/JS/CSS)
- `data/` – Persistence (`state.dat`) and uploaded photos

### API (for reference)

- `GET /api/trips` → returns an array of trips with places, photos, and assigned people
- `POST /api/trips?name=...&color=#rrggbb` → creates a trip and returns its JSON
- `POST /api/trips/{id}/places?name=...&lat=..&lng=..` → adds a place, returns the updated trip JSON

### Notes

- No external Java libs are required. Frontend JS uses Leaflet via CDN.
- Storage is intentionally simple; if you need multi-user or richer features later, consider adding a database and a Java web framework.
