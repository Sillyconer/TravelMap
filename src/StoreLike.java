import java.io.IOException;
import java.io.OutputStream;
import java.util.Collection;
import java.util.List;
import java.util.Map;

public interface StoreLike {
    String tripsJson();
    String personsJson();
    String createTrip(String name, String color) throws IOException;
    String updateTrip(int tripId, Map<String, String> fields) throws IOException;
    boolean deleteTrip(int tripId) throws IOException;
    String addPlace(int tripId, String name, double lat, double lng, String note) throws IOException;
    String updatePlace(int tripId, int placeId, Map<String, String> fields) throws IOException;
    String deletePlace(int tripId, int placeId) throws IOException;
    String reorderPlaces(int tripId, List<Integer> order) throws IOException;
    String setTripPersons(int tripId, Collection<Integer> personIds) throws IOException;
    String addPhoto(int tripId, String originalName, double lat, double lng, Integer placeId, Long takenAt, String extension, byte[] data) throws IOException;
    String updatePhoto(int tripId, int photoId, Integer placeId) throws IOException;
    String removePhoto(int tripId, int photoId) throws IOException;
    int clearAllPhotos();
    void writePhotosZip(int tripId, List<Integer> ids, OutputStream os) throws IOException;
    String createPerson(String name, String color) throws IOException;
    String updatePerson(int personId, String name, String color) throws IOException;
    boolean deletePerson(int personId) throws IOException;
}
