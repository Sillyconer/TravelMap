import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import javax.imageio.ImageIO;

public final class Store implements StoreLike {
    private final Path stateFile;
    private final Path photoDir;
    private State state;

    public Store(Path stateFile, Path photoDir) throws IOException {
        this.stateFile = stateFile; this.photoDir = photoDir;
        if (!Files.exists(photoDir)) Files.createDirectories(photoDir);
        if (!Files.exists(photoDir.resolve("thumbs"))) Files.createDirectories(photoDir.resolve("thumbs"));
        loadState();
    }

    private synchronized void loadState() throws IOException {
        if (!Files.exists(stateFile)) { state = new State(); writeState(); return; }
        String body = Files.readString(stateFile);
        try { Map<String, Object> m = Json.parseObject(body); state = State.fromJson(m); }
        catch (ClientException ex) { state = new State(); }
    }

    private synchronized void writeState() throws IOException {
        Files.writeString(stateFile, state.toJson());
    }

    public synchronized String tripsJson() {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        for (int i = 0; i < state.trips.size(); i++) {
            if (i > 0) sb.append(',');
            state.trips.get(i).appendJson(sb);
        }
        sb.append(']');
        return sb.toString();
    }

    public synchronized String personsJson() { StringBuilder sb = new StringBuilder(); sb.append('['); for (int i=0;i<state.people.size();i++){ if(i>0) sb.append(','); state.people.get(i).appendJson(sb);} sb.append(']'); return sb.toString(); }

    public synchronized String createTrip(String name, String color) throws IOException {
        Trip t = new Trip(state.nextTripId++, name, color);
        state.trips.add(t); writeState(); return t.toJson();
    }

    public synchronized String updateTrip(int tripId, Map<String, String> fields) throws IOException {
        Trip t = findTrip(tripId); if (t == null) throw new IOException("Trip not found");
        if (fields.containsKey("name")) t.name = fields.get("name");
        if (fields.containsKey("color")) t.color = fields.get("color");
        if (fields.containsKey("notes")) t.notes = fields.get("notes");
        if (fields.containsKey("description")) t.description = fields.get("description");
    if (fields.containsKey("budget")) { String v = fields.get("budget"); if (v != null && !v.isBlank()) try { t.budget = Double.parseDouble(v); } catch (NumberFormatException ignored) {} }
    if (fields.containsKey("spent")) { String v = fields.get("spent"); if (v != null && !v.isBlank()) try { t.spent = Double.parseDouble(v); } catch (NumberFormatException ignored) {} }
        if (fields.containsKey("startDate")) t.startDate = fields.get("startDate");
        if (fields.containsKey("endDate")) t.endDate = fields.get("endDate");
    if (fields.containsKey("rating")) { String v = fields.get("rating"); if (v != null && !v.isBlank()) try { t.rating = Integer.parseInt(v); } catch (NumberFormatException ignored) {} }
        writeState(); return t.toJson();
    }

    public synchronized boolean deleteTrip(int tripId) throws IOException {
        for (int i = 0; i < state.trips.size(); i++) {
            if (state.trips.get(i).id == tripId) { state.trips.remove(i); writeState(); return true; }
        }
        return false;
    }

    public synchronized String addPlace(int tripId, String name, double lat, double lng, String note) throws IOException {
        Trip t = findTrip(tripId); if (t == null) throw new IOException("Trip not found");
        Place p = new Place(state.nextPlaceId++, name, lat, lng); p.note = note; t.places.add(p); writeState(); return p.toJson();
    }

    public synchronized String updatePlace(int tripId, int placeId, Map<String, String> fields) throws IOException {
        Place p = findPlace(tripId, placeId); if (p == null) throw new IOException("Place not found");
        if (fields.containsKey("name")) p.name = fields.get("name");
        if (fields.containsKey("note")) p.note = fields.get("note");
        if (fields.containsKey("lat")) p.lat = Double.parseDouble(fields.get("lat"));
        if (fields.containsKey("lng")) p.lng = Double.parseDouble(fields.get("lng"));
        writeState(); return p.toJson();
    }

    public synchronized String deletePlace(int tripId, int placeId) throws IOException {
        Trip t = findTrip(tripId); if (t == null) throw new IOException("Trip not found");
        for (int i=0;i<t.places.size();i++) if (t.places.get(i).id == placeId) { t.places.remove(i); writeState(); return "{}"; }
        throw new IOException("Place not found");
    }

    public synchronized String reorderPlaces(int tripId, List<Integer> order) throws IOException {
        Trip t = findTrip(tripId); if (t == null) throw new IOException("Trip not found");
        List<Place> newList = new ArrayList<>();
        for (int id : order) { for (Place p : t.places) if (p.id == id) { newList.add(p); break; } }
        t.places.clear(); t.places.addAll(newList); writeState(); return t.toJson();
    }

    public synchronized String setTripPersons(int tripId, Collection<Integer> personIds) throws IOException {
        Trip t = findTrip(tripId); if (t == null) throw new IOException("Trip not found");
        t.personIds.clear(); t.personIds.addAll(personIds); writeState(); return t.toJson();
    }

    public synchronized String addPhoto(int tripId, String originalName, double lat, double lng, Integer placeId, Long takenAt, String extension, byte[] data) throws IOException {
        Trip t = findTrip(tripId); if (t == null) throw new IOException("Trip not found");
        int id = state.nextPhotoId++;
        String ext = (extension == null || extension.isBlank()) ? "jpg" : extension.replaceFirst("^\\.", "");
        String fname = String.format("photo-%d.%s", id, ext);
        Path f = photoDir.resolve(fname);
        Files.write(f, data);
        // attempt thumbnail
        boolean wroteThumb = false;
        try (InputStream in = new ByteArrayInputStream(data)) {
            BufferedImage img = ImageIO.read(in);
            if (img != null) {
                BufferedImage thumb = new BufferedImage(200, (int) (200.0 * img.getHeight() / img.getWidth()), BufferedImage.TYPE_INT_RGB);
                Graphics2D g = thumb.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.drawImage(img, 0, 0, thumb.getWidth(), thumb.getHeight(), null);
                g.dispose();
                if (ImageIO.write(thumb, ext, photoDir.resolve("thumbs").resolve(fname).toFile())) {
                    wroteThumb = true;
                }
            }
        } catch (Throwable ignore) { }

        Photo ph = new Photo(id, originalName, fname, "");
        ph.width = 0; ph.height = 0;
        ph.lat = lat; ph.lng = lng; ph.placeId = placeId; ph.takenAt = takenAt;
    ph.url = "/photos/" + fname; ph.thumbUrl = wroteThumb ? ("/thumbs/" + fname) : "";
        t.photos.add(ph);
        writeState(); return ph.toJson();
    }

    public synchronized String updatePhoto(int tripId, int photoId, Integer placeId) throws IOException {
        Photo p = findPhoto(tripId, photoId); if (p == null) throw new IOException("Photo not found");
        // no place tracking on Photo model here, just write state
        writeState(); return p.toJson();
    }

    public synchronized String removePhoto(int tripId, int photoId) throws IOException {
        Trip t = findTrip(tripId); if (t == null) throw new IOException("Trip not found");
        for (int i=0;i<t.photos.size();i++) if (t.photos.get(i).id == photoId) { Photo p = t.photos.remove(i); Files.deleteIfExists(photoDir.resolve(p.filename)); Files.deleteIfExists(photoDir.resolve("thumbs").resolve(p.filename)); writeState(); return "{}"; }
        throw new IOException("Photo not found");
    }

    public synchronized int clearAllPhotos() {
        int removed = 0;
        for (Trip t : state.trips) { removed += t.photos.size(); t.photos.clear(); }
        try { Files.list(photoDir).forEach(p -> { try { if (!p.getFileName().toString().equals("thumbs")) Files.deleteIfExists(p); } catch (IOException e) {} }); Files.list(photoDir.resolve("thumbs")).forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException e) {} }); } catch (IOException e) {}
        try { writeState(); } catch (IOException e) {}
        return removed;
    }

    public synchronized void writePhotosZip(int tripId, List<Integer> ids, OutputStream os) throws IOException {
        // simple zip writer
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(os)) {
            Trip t = findTrip(tripId); if (t == null) return;
            for (Photo p : t.photos) {
                if (ids != null && !ids.contains(p.id)) continue;
                Path f = photoDir.resolve(p.filename);
                if (!Files.exists(f)) continue;
                zos.putNextEntry(new java.util.zip.ZipEntry(p.filename));
                Files.copy(f, zos);
                zos.closeEntry();
            }
            zos.finish();
        }
    }

    public synchronized String createPerson(String name, String color) throws IOException { Person p = new Person(state.nextPersonId++, name, color); state.people.add(p); writeState(); return p.toJson(); }

    public synchronized String updatePerson(int personId, String name, String color) throws IOException { for (Person p : state.people) if (p.id == personId) { if (name != null) p.name = name; if (color != null) p.color = color; writeState(); return p.toJson(); } throw new IOException("Person not found"); }

    public synchronized boolean deletePerson(int personId) throws IOException { for (int i=0;i<state.people.size();i++) if (state.people.get(i).id == personId) { state.people.remove(i); writeState(); return true; } return false; }

    private Trip findTrip(int tripId) { for (Trip t : state.trips) if (t.id == tripId) return t; return null; }
    private Place findPlace(int tripId, int placeId) { Trip t = findTrip(tripId); if (t==null) return null; for (Place p : t.places) if (p.id == placeId) return p; return null; }
    private Photo findPhoto(int tripId, int photoId) { Trip t = findTrip(tripId); if (t==null) return null; for (Photo p : t.photos) if (p.id == photoId) return p; return null; }
}
