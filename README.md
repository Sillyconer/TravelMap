## TravelMap

Personal trips on an interactive world map. Create trips, add places, upload photos, and see everything plotted with colors and lines.

Backend is pure Java (no framework) using the built‑in HTTP server. Frontend is static HTML/CSS/JS and Leaflet from a CDN.

## Quick start

Requirements
- Java 17+

From the `TravelMap` folder:

```powershell
# Compile
javac -d bin src/*.java

# Run
java -cp bin App

# Open the app
# http://localhost:8080
```

On first run the app creates a `data/` folder for persistence:
- `data/state.json` – JSON store
- `data/photos/` – original images
- `data/photos/thumbs/` – generated thumbnails (for supported formats)
- `data/backup/state-YYYY-MM-DD.json` – daily snapshot written the first time the app saves that day

## Configuration

Command‑line flags (optional):
- `--port=8080` – HTTP port (default 8080)
- `--db=auto|json|sqlite` – storage mode
  - `auto` (default): use SQLite if the JDBC driver is present, otherwise JSON
  - `sqlite`: force SQLite (requires `org.sqlite.JDBC` on classpath)
  - `json`: force JSON file store

Data & folders
- Static files: `public/`
- Data: `data/` (created on first run)

## What you can do

- Add trips with name and color
- Add places to a trip (lat/lng with a note), reorder places, draw polylines
- Assign people to trips (each person has a color)
- Upload photos (optional GPS or choose a place), generate thumbnails where supported
- Download selected/all photos as a zip

## Project layout

- `src/`
  - `App.java` – tiny entrypoint (creates `Config` and `Server`)
  - `Config.java` – resolves ports, data directories, and store mode
  - `Server.java` – HTTP server wiring and contexts
  - `Api.java` – `/api` routes and handlers
  - `Request.java` – path/query/body helpers
  - `Utils.java` – JSON responses, form parsing, helpers
  - `Json.java` – minimal JSON reader for request bodies and state
  - `StoreLike.java` – storage interface used by the API
  - `Store.java` – JSON file store (default)
  - `SqlStore.java` – SQLite store (used if JDBC driver is found)
  - Models: `Trip.java`, `Place.java`, `Photo.java`, `Person.java`, `State.java`
  - `StaticFileHandler.java` – serves `/`, `/photos/`, `/thumbs/`
- `public/` – static frontend (HTML/JS/CSS)
- `data/` – state, photos, thumbnails, backups

## API overview

Trips
- `GET /api/trips` → `[Trip]` (array)
- `POST /api/trips` (form: `name`, `color`) → new Trip
- `POST /api/trips/{tripId}/update` (form: `name?`, `color?`, `budget?`, `spent?`, `startDate?`, `endDate?`, `rating?`, `description?`) → updated Trip
- `DELETE /api/trips/{tripId}` → `{ ok: true }`

Places
- `POST /api/trips/{tripId}/places` (form: `name`, `lat`, `lng`, `note?`) → Place
- `POST /api/trips/{tripId}/places/{placeId}/update` (form: `name?`, `note?`, `lat?`, `lng?`) → Place
- `DELETE /api/trips/{tripId}/places/{placeId}` → `{}`
- `POST /api/trips/{tripId}/places/reorder` (form: `order` = comma‑separated place IDs) → Trip

Trip people
- `POST /api/trips/{tripId}/persons` (form: `personIds` = comma‑separated IDs) → Trip

Photos
- `POST /api/trips/{tripId}/photos` (JSON: `{ name, dataUrl, lat, lng, placeId?, takenAt? }`) → Photo
- `POST /api/trips/{tripId}/photos/{photoId}/update` (form: `placeId?`) → Photo
- `DELETE /api/trips/{tripId}/photos/{photoId}` → `{}`
- `GET /api/trips/{tripId}/photos/download?ids=1,2,3` → zip of selected photos; omit `ids` to download all
- `DELETE /api/photos` → `{ removed: n }` (danger: removes all photos)

People
- `GET /api/persons` → `[Person]`
- `POST /api/persons` (form: `name`, `color`) → new Person
- `POST /api/persons/{id}/update` (form: `name?`, `color?`) → Person
- `DELETE /api/persons/{id}` → `{}`

Shapes (JSON)
- Trip: `{ id, name, color, notes, description, budget, spent, startDate, endDate, rating, places:[Place], photos:[Photo], personIds:[int] }`
- Place: `{ id, name, note, lat, lng }`
- Photo: `{ id, name, filename, mime, width, height, lat, lng, placeId, takenAt, url, thumbUrl }`
- Person: `{ id, name, color }`

## Development

With VS Code
- Use the provided `tasks.json` or run/debug `App.main` from the editor.

Terminal commands (PowerShell)
- Compile: `javac -d bin src/*.java`
- Run: `java -cp bin App`

Switching store
- Default (auto): uses SQLite if the `org.sqlite.JDBC` driver is present, else JSON file store
- Force JSON: `java -cp bin App --db=json`
- Force SQLite: add the driver to classpath and run `--db=sqlite`

## Notes & limitations

- Thumbnails rely on Java ImageIO. Common formats (JPG/PNG/GIF) are supported by default. AVIF/HEIC typically are not without extra plugins; for unsupported formats, photos are still saved and served, but `thumbUrl` may be blank (the UI falls back to `url`).
- If the port is in use, stop the existing process or run with `--port=XXXX`.
- The JSON store writes the entire state file on each change; it is simple and safe for single‑user use. Use the SQLite store for larger datasets or concurrent edits.

## License

MIT (or classroom‑specific terms if provided by your course). If unsure, check with your instructor or repository policy.
