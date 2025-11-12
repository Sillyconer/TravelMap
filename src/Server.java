import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Locale;
import java.util.concurrent.Executors;

public final class Server {
    private final HttpServer http;
    private final StoreLike store;

    public Server(Config cfg) throws IOException, ClassNotFoundException {
        this.store = chooseStore(cfg);
        this.http = HttpServer.create(new InetSocketAddress(cfg.port), 0);
        this.http.createContext("/api", new Api(store));
        this.http.createContext("/photos", new StaticFileHandler(cfg.photoDir));
        this.http.createContext("/thumbs", new StaticFileHandler(cfg.photoDir.resolve("thumbs")));
        this.http.createContext("/", new StaticFileHandler(cfg.publicDir));
        this.http.setExecutor(Executors.newCachedThreadPool());
    }

    private StoreLike chooseStore(Config cfg) throws IOException, ClassNotFoundException {
        String sysDb = System.getProperty("app.db");
        String mode = sysDb != null && !sysDb.isBlank() ? sysDb.trim().toLowerCase(Locale.ROOT) : cfg.dbMode;
        if ("json".equals(mode)) {
            System.out.println("[store] Using JSON store (forced)");
            return new Store(cfg.stateFile, cfg.photoDir);
        }
        try {
            Class.forName("org.sqlite.JDBC");
            System.out.println("[store] Using SQLite store" + ("sqlite".equals(mode) ? " (forced)" : ""));
            return new SqlStore(cfg.dbFile, cfg.photoDir);
        } catch (ClassNotFoundException e) {
            if ("sqlite".equals(mode)) {
                System.out.println("[store] SQLite requested but driver missing; falling back to JSON store");
            } else {
                System.out.println("[store] SQLite driver not found; using JSON store");
            }
            return new Store(cfg.stateFile, cfg.photoDir);
        }
    }

    public void start() {
        http.start();
        System.out.println("TravelMap server running at http://localhost:" + http.getAddress().getPort());
    }
}
