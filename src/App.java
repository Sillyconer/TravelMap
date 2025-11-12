
/**
 * Small entry point that delegates to the extracted Server and Config classes.
 */
public final class App {
    public static void main(String[] args) throws Exception {
        Config config = Config.fromArgs(args);
        Server server = new Server(config);
        server.start();
    }
}
