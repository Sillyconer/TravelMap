public final class PhotoPayload {
    public final String originalName;
    public final String extension;
    public final byte[] bytes;

    public PhotoPayload(String originalName, String extension, byte[] bytes) {
        this.originalName = originalName;
        this.extension = extension;
        this.bytes = bytes;
    }
}
