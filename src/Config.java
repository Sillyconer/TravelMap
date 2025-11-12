import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class Config {
    public final int port;
    public final Path publicDir;
    public final Path stateFile;
    public final Path photoDir;
    public final Path dbFile;
    public final String dbMode;

    public Config(int port, Path publicDir, Path stateFile, Path photoDir, Path dbFile, String dbMode) {
        this.port = port;
        this.publicDir = publicDir;
        this.stateFile = stateFile;
        this.photoDir = photoDir;
        this.dbFile = dbFile;
        this.dbMode = dbMode;
    }

    public static Config fromArgs(String[] args) throws IOException {
        int port = 8080;
        String dbMode = "auto";
        if (args != null) {
            for (String arg : args) {
                if (arg != null && arg.startsWith("--port=")) {
                    try { port = Integer.parseInt(arg.substring(7).trim()); } catch (NumberFormatException ignored) {}
                } else if (arg != null && arg.startsWith("--db=")) {
                    String m = arg.substring(5).trim().toLowerCase(Locale.ROOT);
                    if (m.equals("sqlite") || m.equals("json") || m.equals("auto")) dbMode = m;
                }
            }
        }
        Path base = Path.of("").toAbsolutePath();
        Path publicDir = base.resolve("public");
        Path dataDir = base.resolve("data");
        Path photoDir = dataDir.resolve("photos");
        Path stateFile = dataDir.resolve(Constants.STATE_FILE_NAME);
        Path dbFile = dataDir.resolve("travelmap.db");
        Files.createDirectories(publicDir);
        Files.createDirectories(photoDir);
        Files.createDirectories(photoDir.resolve("thumbs"));
        return new Config(port, publicDir, stateFile, photoDir, dbFile, dbMode);
    }
}
