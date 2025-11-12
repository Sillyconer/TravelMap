import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

// SQLite-backed store implementation for TravelMap
final class SqlStore implements StoreLike {
    private static final String PHOTO_URL_PREFIX = "/photos/";
    private static final String THUMB_URL_PREFIX = "/thumbs/";

    private final Path photoDir;
    private final Random random = new Random();
    private Connection conn;

    SqlStore(Path dbFile, Path photoDir) throws IOException {
        this.photoDir = photoDir;
        try {
            Files.createDirectories(photoDir);
            Files.createDirectories(photoDir.resolve("thumbs"));
            this.conn = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
            try (Statement st = conn.createStatement()) {
                st.execute("PRAGMA foreign_keys=ON");
            }
            initSchema();
        } catch (SQLException e) {
            throw new IOException("Failed to initialize SQLite store", e);
        }
    }

    private void initSchema() throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS trips (\n" +
                    " id INTEGER PRIMARY KEY AUTOINCREMENT,\n" +
                    " name TEXT NOT NULL,\n" +
                    " color TEXT NOT NULL,\n" +
                    " notes TEXT NOT NULL DEFAULT '',\n" +
                    " description TEXT NOT NULL DEFAULT '',\n" +
                    " budget REAL NOT NULL DEFAULT 0,\n" +
                    " spent REAL NOT NULL DEFAULT 0,\n" +
                    " start_date TEXT NOT NULL DEFAULT '',\n" +
                    " end_date TEXT NOT NULL DEFAULT '',\n" +
                    " rating INTEGER NOT NULL DEFAULT 0\n" +
                    ")");
            st.execute("CREATE TABLE IF NOT EXISTS places (\n" +
                    " id INTEGER PRIMARY KEY AUTOINCREMENT,\n" +
                    " trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,\n" +
                    " name TEXT NOT NULL,\n" +
                    " lat REAL NOT NULL,\n" +
                    " lng REAL NOT NULL,\n" +
                    " note TEXT NOT NULL DEFAULT '',\n" +
                    " position INTEGER NOT NULL DEFAULT 0\n" +
                    ")");
            st.execute("CREATE TABLE IF NOT EXISTS photos (\n" +
                    " id INTEGER PRIMARY KEY AUTOINCREMENT,\n" +
                    " trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,\n" +
                    " name TEXT NOT NULL DEFAULT '',\n" +
                    " file_name TEXT NOT NULL,\n" +
                    " lat REAL NOT NULL,\n" +
                    " lng REAL NOT NULL,\n" +
                    " place_id INTEGER REFERENCES places(id) ON DELETE SET NULL,\n" +
                    " taken_at INTEGER,\n" +
                    " has_thumb INTEGER NOT NULL DEFAULT 0\n" +
                    ")");
            st.execute("CREATE TABLE IF NOT EXISTS persons (\n" +
                    " id INTEGER PRIMARY KEY AUTOINCREMENT,\n" +
                    " name TEXT NOT NULL,\n" +
                    " color TEXT NOT NULL\n" +
                    ")");
            st.execute("CREATE TABLE IF NOT EXISTS trip_person (\n" +
                    " trip_id INTEGER NOT NULL REFERENCES trips(id) ON DELETE CASCADE,\n" +
                    " person_id INTEGER NOT NULL REFERENCES persons(id) ON DELETE CASCADE,\n" +
                    " PRIMARY KEY (trip_id, person_id)\n" +
                    ")");
        }
    }

    // JSON builders
    @Override
    public String tripsJson() {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        boolean firstTrip = true;
        try (PreparedStatement pstTrips = conn.prepareStatement("SELECT * FROM trips ORDER BY id");
             PreparedStatement pstPlaces = conn.prepareStatement("SELECT * FROM places WHERE trip_id=? ORDER BY position, id");
             PreparedStatement pstPhotos = conn.prepareStatement("SELECT * FROM photos WHERE trip_id=? ORDER BY id");
             PreparedStatement pstTP = conn.prepareStatement("SELECT person_id FROM trip_person WHERE trip_id=? ORDER BY person_id")) {
            try (ResultSet rt = pstTrips.executeQuery()) {
                while (rt.next()) {
                    if (!firstTrip) sb.append(',');
                    firstTrip = false;
                    int tripId = rt.getInt("id");
                    appendTripJson(sb, rt, pstPlaces, pstPhotos, pstTP, tripId);
                }
            }
        } catch (SQLException e) {
            // return empty to avoid server crash
        }
        sb.append(']');
        return sb.toString();
    }

    @Override
    public String personsJson() {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        boolean first = true;
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT * FROM persons ORDER BY id")) {
            while (rs.next()) {
                if (!first) sb.append(',');
                first = false;
                appendPersonJson(sb, rs.getInt("id"), rs.getString("name"), rs.getString("color"));
            }
        } catch (SQLException e) {
            // ignore
        }
        sb.append(']');
        return sb.toString();
    }

    private void appendTripJson(StringBuilder sb, ResultSet rt,
                                PreparedStatement pstPlaces,
                                PreparedStatement pstPhotos,
                                PreparedStatement pstTP,
                                int tripId) throws SQLException {
        sb.append('{')
          .append("\"id\":").append(tripId).append(',')
          .append("\"name\":\"").append(jsonEscape(rt.getString("name"))).append("\",")
          .append("\"color\":\"").append(jsonEscape(rt.getString("color"))).append("\",")
          .append("\"notes\":\"").append(jsonEscape(rt.getString("notes"))).append("\",")
          .append("\"description\":\"").append(jsonEscape(rt.getString("description"))).append("\",")
          .append("\"budget\":").append(rt.getDouble("budget")).append(',')
          .append("\"spent\":").append(rt.getDouble("spent")).append(',')
          .append("\"startDate\":\"").append(jsonEscape(rt.getString("start_date"))).append("\",")
          .append("\"endDate\":\"").append(jsonEscape(rt.getString("end_date"))).append("\",")
          .append("\"rating\":").append(rt.getInt("rating")).append(',');

        // places
        sb.append("\"places\":[");
        boolean first = true;
        pstPlaces.setInt(1, tripId);
        try (ResultSet rp = pstPlaces.executeQuery()) {
            while (rp.next()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('{')
                  .append("\"id\":").append(rp.getInt("id")).append(',')
                  .append("\"name\":\"").append(jsonEscape(rp.getString("name"))).append("\",")
                  .append("\"lat\":").append(rp.getDouble("lat")).append(',')
                  .append("\"lng\":").append(rp.getDouble("lng")).append(',')
                  .append("\"note\":\"").append(jsonEscape(rp.getString("note"))).append("\"")
                  .append('}');
            }
        }
        sb.append("],\"photos\":[");
        first = true;
        pstPhotos.setInt(1, tripId);
        try (ResultSet rph = pstPhotos.executeQuery()) {
            while (rph.next()) {
                if (!first) sb.append(',');
                first = false;
                int pid = rph.getInt("id");
                String fileName = rph.getString("file_name");
                boolean hasThumb = rph.getInt("has_thumb") != 0;
                sb.append('{')
                  .append("\"id\":").append(pid).append(',')
                  .append("\"name\":\"").append(jsonEscape(rph.getString("name"))).append("\",")
                  .append("\"url\":\"").append(jsonEscape(PHOTO_URL_PREFIX + urlEncode(fileName))).append("\",")
                  .append("\"thumbUrl\":").append(hasThumb ? ("\"" + jsonEscape(THUMB_URL_PREFIX + urlEncode(fileName)) + "\"") : "null").append(',')
                  .append("\"lat\":").append(rph.getDouble("lat")).append(',')
                  .append("\"lng\":").append(rph.getDouble("lng")).append(',')
                  .append("\"takenAt\":");
                long takenAt = rph.getLong("taken_at");
                if (rph.wasNull()) sb.append("null"); else sb.append(takenAt);
                sb.append(',').append("\"placeId\":");
                int placeId = rph.getInt("place_id");
                if (rph.wasNull()) sb.append("null"); else sb.append(placeId);
                sb.append('}');
            }
        }
        sb.append("],\"personIds\":[");
        first = true;
        pstTP.setInt(1, tripId);
        try (ResultSet rpids = pstTP.executeQuery()) {
            while (rpids.next()) {
                if (!first) sb.append(',');
                first = false;
                sb.append(rpids.getInt(1));
            }
        }
        sb.append("]}");
    }

    private void appendPersonJson(StringBuilder sb, int id, String name, String color) {
        sb.append('{')
          .append("\"id\":").append(id).append(',')
          .append("\"name\":\"").append(jsonEscape(name)).append("\",")
          .append("\"color\":\"").append(jsonEscape(color)).append("\"")
          .append('}');
    }

    // Trips
    @Override
    public String createTrip(String name, String color) throws IOException {
        String cleanName = sanitizeName(name, "Untitled Trip");
        String col = normalizeColor(color);
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO trips(name,color) VALUES(?,?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, cleanName);
            ps.setString(2, col);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    int id = keys.getInt(1);
                    return tripJsonById(id);
                }
            }
        } catch (SQLException e) {
            throw new IOException(e);
        }
        return tripsJson();
    }

    @Override
    public String updateTrip(int tripId, Map<String, String> fields) throws IOException {
        // Build dynamic update
        List<String> cols = new ArrayList<>();
        List<Object> vals = new ArrayList<>();
        if (fields.containsKey("name")) { cols.add("name=?"); vals.add(sanitizeName(fields.get("name"), "")); }
        if (fields.containsKey("color")) { cols.add("color=?"); vals.add(normalizeColor(fields.get("color"))); }
        if (fields.containsKey("notes")) { cols.add("notes=?"); vals.add(sanitize(fields.get("notes"))); }
        if (fields.containsKey("description")) { cols.add("description=?"); vals.add(sanitize(fields.get("description"))); }
        if (fields.containsKey("budget")) { cols.add("budget=?"); vals.add(parseDouble(fields.get("budget"), 0)); }
        if (fields.containsKey("spent")) { cols.add("spent=?"); vals.add(parseDouble(fields.get("spent"), 0)); }
        if (fields.containsKey("startDate")) { cols.add("start_date=?"); vals.add(sanitize(fields.get("startDate"))); }
        if (fields.containsKey("endDate")) { cols.add("end_date=?"); vals.add(sanitize(fields.get("endDate"))); }
        if (fields.containsKey("rating")) { cols.add("rating=?"); vals.add(clampInt(fields.get("rating"), 0, 5, 0)); }
        if (cols.isEmpty()) return tripJsonById(tripId);
        try (PreparedStatement ps = conn.prepareStatement("UPDATE trips SET " + String.join(",", cols) + " WHERE id=?")) {
            int i = 1;
            for (Object v : vals) {
                if (v instanceof String s) ps.setString(i++, s); else if (v instanceof Integer n) ps.setInt(i++, n); else if (v instanceof Double d) ps.setDouble(i++, d); else ps.setObject(i++, v);
            }
            ps.setInt(i, tripId);
            int n = ps.executeUpdate();
            if (n == 0) return null;
            return tripJsonById(tripId);
        } catch (SQLException e) {
            throw new IOException(e);
        }
    }

    @Override
    public boolean deleteTrip(int tripId) throws IOException {
        // delete files for photos in this trip
        try (PreparedStatement ps = conn.prepareStatement("SELECT file_name FROM photos WHERE trip_id=?")) {
            ps.setInt(1, tripId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String fn = rs.getString(1);
                    try {
                        Files.deleteIfExists(photoDir.resolve(fn));
                        Files.deleteIfExists(photoDir.resolve("thumbs").resolve(fn));
                    } catch (IOException ignored) {}
                }
            }
        } catch (SQLException e) {
            throw new IOException(e);
        }
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM trips WHERE id=?")) {
            ps.setInt(1, tripId);
            int n = ps.executeUpdate();
            return n > 0;
        } catch (SQLException e) {
            throw new IOException(e);
        }
    }

    @Override
    public String addPlace(int tripId, String name, double lat, double lng, String note) throws IOException {
        int pos = 0;
        try (PreparedStatement ps = conn.prepareStatement("SELECT COALESCE(MAX(position),0)+1 FROM places WHERE trip_id=?")) {
            ps.setInt(1, tripId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) pos = rs.getInt(1);
            }
        } catch (SQLException e) { throw new IOException(e); }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO places(trip_id,name,lat,lng,note,position) VALUES(?,?,?,?,?,?)")) {
            ps.setInt(1, tripId);
            ps.setString(2, sanitizeName(name, String.format(Locale.US, "(%.4f, %.4f)", lat, lng)));
            ps.setDouble(3, lat);
            ps.setDouble(4, lng);
            ps.setString(5, sanitize(note));
            ps.setInt(6, pos);
            ps.executeUpdate();
        } catch (SQLException e) { throw new IOException(e); }
        return tripJsonById(tripId);
    }

    @Override
    public String updatePlace(int tripId, int placeId, Map<String, String> fields) throws IOException {
        List<String> cols = new ArrayList<>();
        List<Object> vals = new ArrayList<>();
        if (fields.containsKey("name")) { cols.add("name=?"); vals.add(sanitizeName(fields.get("name"), "")); }
        if (fields.containsKey("note")) { cols.add("note=?"); vals.add(sanitize(fields.get("note"))); }
        if (fields.containsKey("lat")) { cols.add("lat=?"); vals.add(parseOptionalDouble(fields.get("lat"))); }
        if (fields.containsKey("lng")) { cols.add("lng=?"); vals.add(parseOptionalDouble(fields.get("lng"))); }
        if (cols.isEmpty()) return tripJsonById(tripId);
        try (PreparedStatement ps = conn.prepareStatement("UPDATE places SET " + String.join(",", cols) + " WHERE id=? AND trip_id=?")) {
            int i = 1;
            for (Object v : vals) {
                if (v instanceof String s) ps.setString(i++, s); else if (v instanceof Double d) ps.setDouble(i++, d); else ps.setObject(i++, v);
            }
            ps.setInt(i++, placeId);
            ps.setInt(i, tripId);
            int n = ps.executeUpdate();
            if (n == 0) return null;
            return tripJsonById(tripId);
        } catch (SQLException e) { throw new IOException(e); }
    }

    @Override
    public String deletePlace(int tripId, int placeId) throws IOException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM places WHERE id=? AND trip_id=?")) {
            ps.setInt(1, placeId);
            ps.setInt(2, tripId);
            int n = ps.executeUpdate();
            if (n == 0) return null;
        } catch (SQLException e) { throw new IOException(e); }
        return tripJsonById(tripId);
    }

    @Override
    public String reorderPlaces(int tripId, List<Integer> order) throws IOException {
        // Update positions according to given order; remaining keep incrementing
        try {
            conn.setAutoCommit(false);
            int pos = 0;
            Set<Integer> seen = new HashSet<>();
            try (PreparedStatement upd = conn.prepareStatement("UPDATE places SET position=? WHERE id=? AND trip_id=?")) {
                for (Integer id : order) {
                    if (id == null || seen.contains(id)) continue;
                    seen.add(id);
                    upd.setInt(1, pos++);
                    upd.setInt(2, id);
                    upd.setInt(3, tripId);
                    upd.addBatch();
                }
                upd.executeBatch();
            }
            // Assign positions to remaining places deterministically by id order
            try (PreparedStatement sel = conn.prepareStatement("SELECT id FROM places WHERE trip_id=? ORDER BY position, id");
                 PreparedStatement upd2 = conn.prepareStatement("UPDATE places SET position=? WHERE id=?")) {
                sel.setInt(1, tripId);
                try (ResultSet rs = sel.executeQuery()) {
                    while (rs.next()) {
                        int id = rs.getInt(1);
                        if (seen.contains(id)) continue;
                        upd2.setInt(1, pos++);
                        upd2.setInt(2, id);
                        upd2.addBatch();
                    }
                }
                upd2.executeBatch();
            }
            conn.commit();
        } catch (SQLException e) {
            try { conn.rollback(); } catch (SQLException ignored) {}
            throw new IOException(e);
        } finally {
            try { conn.setAutoCommit(true); } catch (SQLException ignored) {}
        }
        return tripJsonById(tripId);
    }

    @Override
    public String setTripPersons(int tripId, Collection<Integer> personIds) throws IOException {
        try {
            conn.setAutoCommit(false);
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM trip_person WHERE trip_id=?")) {
                del.setInt(1, tripId);
                del.executeUpdate();
            }
            if (personIds != null) {
                Set<Integer> seen = new HashSet<>();
                try (PreparedStatement ins = conn.prepareStatement("INSERT OR IGNORE INTO trip_person(trip_id, person_id) VALUES(?,?)");
                     PreparedStatement chk = conn.prepareStatement("SELECT 1 FROM persons WHERE id=?")) {
                    for (Integer pid : personIds) {
                        if (pid == null || !seen.add(pid)) continue;
                        chk.setInt(1, pid);
                        try (ResultSet rs = chk.executeQuery()) { if (!rs.next()) continue; }
                        ins.setInt(1, tripId);
                        ins.setInt(2, pid);
                        ins.addBatch();
                    }
                    ins.executeBatch();
                }
            }
            conn.commit();
        } catch (SQLException e) {
            try { conn.rollback(); } catch (SQLException ignored) {}
            throw new IOException(e);
        } finally {
            try { conn.setAutoCommit(true); } catch (SQLException ignored) {}
        }
        return tripJsonById(tripId);
    }

    @Override
    public String addPhoto(int tripId, String originalName, double lat, double lng, Integer placeId, Long takenAt, String extension, byte[] data) throws IOException {
        String safeExt = (extension != null && extension.matches("\\.[A-Za-z0-9]{1,5}")) ? extension.toLowerCase(Locale.ROOT) : ".jpg";
        int newId;
        // Insert placeholder to get id
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO photos(trip_id,name,file_name,lat,lng,place_id,taken_at,has_thumb) VALUES(?,?,?,?,?,?,?,0)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, tripId);
            ps.setString(2, sanitize(originalName));
            ps.setString(3, "");
            ps.setDouble(4, lat);
            ps.setDouble(5, lng);
            if (placeId == null) ps.setNull(6, Types.INTEGER); else ps.setInt(6, placeId);
            if (takenAt == null) ps.setNull(7, Types.BIGINT); else ps.setLong(7, takenAt);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) { keys.next(); newId = keys.getInt(1); }
        } catch (SQLException e) { throw new IOException(e); }

        String fileName = "photo-" + newId + safeExt;
        Path out = photoDir.resolve(fileName);
        Files.write(out, data);
        boolean hasThumb = createThumbnailIfPossible(out, fileName);
        try (PreparedStatement ps = conn.prepareStatement("UPDATE photos SET file_name=?, has_thumb=? WHERE id=?")) {
            ps.setString(1, fileName);
            ps.setInt(2, hasThumb ? 1 : 0);
            ps.setInt(3, newId);
            ps.executeUpdate();
        } catch (SQLException e) { throw new IOException(e); }
        return tripJsonById(tripId);
    }

    private boolean createThumbnailIfPossible(Path source, String fileName) {
        try {
            String lower = fileName.toLowerCase(Locale.ROOT);
            String fmt;
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) fmt = "jpg";
            else if (lower.endsWith(".png")) fmt = "png";
            else return false;

            BufferedImage img = ImageIO.read(source.toFile());
            if (img == null) return false;
            int w = img.getWidth();
            int h = img.getHeight();
            int max = 640;
            double scale = 1.0;
            if (w > h && w > max) scale = max / (double) w; else if (h >= w && h > max) scale = max / (double) h;
            int nw = Math.max(1, (int) Math.round(w * scale));
            int nh = Math.max(1, (int) Math.round(h * scale));
            BufferedImage outImg = new BufferedImage(nw, nh, fmt.equals("png") ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
            Graphics2D g2 = outImg.createGraphics();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.drawImage(img, 0, 0, nw, nh, null);
            g2.dispose();
            Path thumb = photoDir.resolve("thumbs").resolve(fileName);
            Files.createDirectories(thumb.getParent());
            boolean ok = ImageIO.write(outImg, fmt, thumb.toFile());
            return ok;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String updatePhoto(int tripId, int photoId, Integer placeId) throws IOException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE photos SET place_id=? WHERE id=? AND trip_id=?")) {
            if (placeId == null) ps.setNull(1, Types.INTEGER); else ps.setInt(1, placeId);
            ps.setInt(2, photoId);
            ps.setInt(3, tripId);
            int n = ps.executeUpdate();
            if (n == 0) return null;
            return tripJsonById(tripId);
        } catch (SQLException e) { throw new IOException(e); }
    }

    @Override
    public String removePhoto(int tripId, int photoId) throws IOException {
        String fileName = null;
        try (PreparedStatement sel = conn.prepareStatement("SELECT file_name FROM photos WHERE id=? AND trip_id=?")) {
            sel.setInt(1, photoId);
            sel.setInt(2, tripId);
            try (ResultSet rs = sel.executeQuery()) { if (rs.next()) fileName = rs.getString(1); else return null; }
        } catch (SQLException e) { throw new IOException(e); }
        try (PreparedStatement del = conn.prepareStatement("DELETE FROM photos WHERE id=? AND trip_id=?")) {
            del.setInt(1, photoId);
            del.setInt(2, tripId);
            del.executeUpdate();
        } catch (SQLException e) { throw new IOException(e); }
        if (fileName != null) {
            try { Files.deleteIfExists(photoDir.resolve(fileName)); Files.deleteIfExists(photoDir.resolve("thumbs").resolve(fileName)); } catch (IOException ignored) {}
        }
        return tripJsonById(tripId);
    }

    @Override
    public int clearAllPhotos() {
        int removed = 0;
        try (Statement st = conn.createStatement()) {
            try (ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM photos")) { if (rs.next()) removed = rs.getInt(1); }
            st.executeUpdate("DELETE FROM photos");
        } catch (SQLException ignored) {}
        try {
            if (Files.exists(photoDir)) {
                Files.list(photoDir).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored2) {} });
                Path thumbs = photoDir.resolve("thumbs");
                if (Files.exists(thumbs)) Files.list(thumbs).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored2) {} });
            }
        } catch (IOException ignored) {}
        return removed;
    }

    @Override
    public void writePhotosZip(int tripId, List<Integer> ids, OutputStream os) throws IOException {
        List<String[]> files = new ArrayList<>(); // [fileName, displayName, id]
        String sql;
        if (ids != null && !ids.isEmpty()) {
            String in = String.join(",", Collections.nCopies(ids.size(), "?"));
            sql = "SELECT id,name,file_name FROM photos WHERE trip_id=? AND id IN (" + in + ") ORDER BY id";
        } else {
            sql = "SELECT id,name,file_name FROM photos WHERE trip_id=? ORDER BY id";
        }
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            int i = 1;
            ps.setInt(i++, tripId);
            if (ids != null && !ids.isEmpty()) for (Integer id : ids) ps.setInt(i++, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    files.add(new String[]{rs.getString("file_name"), rs.getString("name"), String.valueOf(rs.getInt("id"))});
                }
            }
        } catch (SQLException e) { throw new IOException(e); }

        java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(os);
        byte[] buf = new byte[8192];
        for (String[] f : files) {
            Path fp = photoDir.resolve(f[0]);
            if (!Files.exists(fp)) continue;
            String baseName = sanitizeForZipName(f[1]);
            if (baseName.isBlank()) baseName = "photo-" + f[2];
            String entryName = baseName + "-" + f[2] + extOf(fp.getFileName().toString());
            try (InputStream in = Files.newInputStream(fp)) {
                zos.putNextEntry(new java.util.zip.ZipEntry(entryName));
                int r; while ((r = in.read(buf)) != -1) zos.write(buf, 0, r);
                zos.closeEntry();
            } catch (IOException ignored) {}
        }
        zos.finish();
        zos.flush();
    }

    // Persons
    @Override
    public String createPerson(String name, String color) throws IOException {
        String clean = sanitizeName(name, "Unnamed");
        String col = normalizeColor(color);
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO persons(name,color) VALUES(?,?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, clean);
            ps.setString(2, col);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) { if (keys.next()) return personJsonById(keys.getInt(1)); }
        } catch (SQLException e) { throw new IOException(e); }
        return personsJson();
    }

    @Override
    public String updatePerson(int personId, String name, String color) throws IOException {
        List<String> cols = new ArrayList<>();
        List<Object> vals = new ArrayList<>();
        if (name != null) { cols.add("name=?"); vals.add(sanitizeName(name, "")); }
        if (color != null) { cols.add("color=?"); vals.add(normalizeColor(color)); }
        if (cols.isEmpty()) return personJsonById(personId);
        try (PreparedStatement ps = conn.prepareStatement("UPDATE persons SET " + String.join(",", cols) + " WHERE id=?")) {
            int i = 1; for (Object v : vals) { if (v instanceof String s) ps.setString(i++, s); else ps.setObject(i++, v); }
            ps.setInt(i, personId);
            int n = ps.executeUpdate(); if (n == 0) return null;
            return personJsonById(personId);
        } catch (SQLException e) { throw new IOException(e); }
    }

    @Override
    public boolean deletePerson(int personId) throws IOException {
        try (PreparedStatement ps = conn.prepareStatement("DELETE FROM persons WHERE id=?")) {
            ps.setInt(1, personId);
            int n = ps.executeUpdate();
            return n > 0;
        } catch (SQLException e) { throw new IOException(e); }
    }

    // Helpers
    private String tripJsonById(int tripId) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (PreparedStatement pstTrips = conn.prepareStatement("SELECT * FROM trips WHERE id=?");
             PreparedStatement pstPlaces = conn.prepareStatement("SELECT * FROM places WHERE trip_id=? ORDER BY position, id");
             PreparedStatement pstPhotos = conn.prepareStatement("SELECT * FROM photos WHERE trip_id=? ORDER BY id");
             PreparedStatement pstTP = conn.prepareStatement("SELECT person_id FROM trip_person WHERE trip_id=? ORDER BY person_id")) {
            pstTrips.setInt(1, tripId);
            try (ResultSet rt = pstTrips.executeQuery()) {
                if (!rt.next()) return null;
                appendTripJson(sb, rt, pstPlaces, pstPhotos, pstTP, tripId);
            }
        } catch (SQLException e) { throw new IOException(e); }
        return sb.toString();
    }

    private String personJsonById(int id) throws IOException {
        StringBuilder sb = new StringBuilder();
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM persons WHERE id=?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                appendPersonJson(sb, rs.getInt("id"), rs.getString("name"), rs.getString("color"));
            }
        } catch (SQLException e) { throw new IOException(e); }
        return sb.toString();
    }

    private static String jsonEscape(String value) {
        if (value == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format(Locale.US, "\\u%04x", (int) c)); else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    private static String urlEncode(String value) {
        try { return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8.name()); } catch (Exception e) { return value; }
    }

    private static String sanitizeName(String value, String fallback) {
        String clean = sanitize(value);
        return clean.isBlank() ? fallback : clean;
    }

    private static String sanitize(String value) {
        return value == null ? "" : value.trim();
    }

    private static double parseDouble(String value, double fallback) {
        if (value == null || value.isBlank()) return fallback;
        try { return Double.parseDouble(value.trim()); } catch (NumberFormatException ex) { return fallback; }
    }

    private static Double parseOptionalDouble(String value) {
        if (value == null || value.isBlank()) return null;
        try { return Double.valueOf(value.trim()); } catch (NumberFormatException ex) { return null; }
    }

    private static int clampInt(String value, int min, int max, int fallback) {
        if (value == null || value.isBlank()) return fallback;
        try { int p = Integer.parseInt(value.trim()); return Math.min(max, Math.max(min, p)); } catch (NumberFormatException ex) { return fallback; }
    }

    private String normalizeColor(String color) {
        if (color != null) {
            String trimmed = color.trim();
            if (trimmed.matches("#?[0-9a-fA-F]{6}")) {
                if (!trimmed.startsWith("#")) trimmed = "#" + trimmed;
                return trimmed.toLowerCase(Locale.ROOT);
            }
        }
        String[] palette = {"#2563eb", "#10b981", "#f97316", "#e11d48", "#8b5cf6", "#059669", "#d97706"};
        return palette[random.nextInt(palette.length)];
    }

    private static String sanitizeForZipName(String s) {
        if (s == null) return "";
        String out = s.replaceAll("[\\\\/\\r\\n\\t]+", " ");
        out = out.replaceAll("[<>:\\\"\\\\|?*]", "");
        out = out.trim();
        if (out.length() > 64) out = out.substring(0, 64);
        return out.isEmpty() ? "photo" : out;
    }

    private static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i >= 0 ? name.substring(i) : "";
    }
}
