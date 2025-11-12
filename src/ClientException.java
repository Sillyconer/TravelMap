public final class ClientException extends Exception {
    public final int status;
    public final String message;

    public ClientException(int status, String message) {
        super(message);
        this.status = status;
        this.message = message;
    }
}
