package eOne.rettifiche309.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Configurazione dell'applicazione, letta da
 *   ${rettifiche309.home}/config.properties
 * dove rettifiche309.home e' una system property (default C:\eone\rettifiche309).
 *
 * Esempio in config.properties.sample.
 */
public final class AppConfig
{
    public static final String HOME_PROPERTY = "rettifiche309.home";
    public static final String DEFAULT_HOME  = "C:\\eone\\rettifiche309";

    private static volatile AppConfig s_instance;

    private final Path m_home;
    private final Map<String, SapSystem> m_systems = new LinkedHashMap<>();
    private final Map<String, String> m_uomMap = new HashMap<>();
    private final Path m_logDir;
    private final boolean m_stockCheckEnabled;
    private final int m_httpTimeoutSeconds;
    private final String m_headerTextPrefix;
    private final int m_maxItemsDefault;
    private final int m_maxItemsLimit;

    /** Limite tecnico assoluto di posizioni per documento, anche se la config chiede di piu'. */
    public static final int MAX_ITEMS_HARD_LIMIT = 999;

    // ------------------------------------------------------------------------

    public static AppConfig get()
    {
        AppConfig result = s_instance;
        if (result == null)
        {
            synchronized (AppConfig.class)
            {
                if (s_instance == null)
                    s_instance = load();
                result = s_instance;
            }
        }
        return result;
    }

    /** Rilegge il file (utile se si modifica la config senza riavviare Tomcat). */
    public static synchronized AppConfig reload()
    {
        s_instance = load();
        return s_instance;
    }

    private static AppConfig load()
    {
        Path home = Paths.get(System.getProperty(HOME_PROPERTY, DEFAULT_HOME));
        Path file = home.resolve("config.properties");
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file);
             InputStreamReader r = new InputStreamReader(in, StandardCharsets.UTF_8))
        {
            p.load(r);
        }
        catch (IOException e)
        {
            throw new IllegalStateException("Impossibile leggere il file di configurazione " + file + ": " + e.getMessage(), e);
        }
        return new AppConfig(home, p);
    }

    private AppConfig(Path home, Properties p)
    {
        m_home = home;

        String systems = p.getProperty("systems", "").trim();
        if (systems.isEmpty())
            throw new IllegalStateException("config.properties: proprieta' 'systems' mancante");
        for (String id : systems.split(","))
        {
            id = id.trim();
            if (id.isEmpty()) continue;
            String pre = "system." + id + ".";
            SapSystem s = new SapSystem(
                id,
                p.getProperty(pre + "name", id),
                required(p, pre + "url"),
                required(p, pre + "user"),
                required(p, pre + "password"),
                Boolean.parseBoolean(p.getProperty(pre + "productive", "false")));
            m_systems.put(id, s);
        }

        for (String key : p.stringPropertyNames())
        {
            if (key.startsWith("uom."))
                m_uomMap.put(key.substring(4).trim().toUpperCase(), p.getProperty(key).trim().toUpperCase());
        }

        String logDir = p.getProperty("log.dir", "").trim();
        m_logDir = logDir.isEmpty() ? home.resolve("log") : Paths.get(logDir);
        m_stockCheckEnabled = Boolean.parseBoolean(p.getProperty("stock.check.enabled", "true"));
        m_httpTimeoutSeconds = Integer.parseInt(p.getProperty("http.timeout.seconds", "90").trim());
        m_headerTextPrefix = p.getProperty("header.text.prefix", "R309").trim();

        m_maxItemsLimit = intProp(p, "max.items.limit", 50);
        if (m_maxItemsLimit < 1 || m_maxItemsLimit > MAX_ITEMS_HARD_LIMIT)
            throw new IllegalStateException("config.properties: 'max.items.limit' deve essere tra 1 e " + MAX_ITEMS_HARD_LIMIT);
        m_maxItemsDefault = intProp(p, "max.items.default", 10);
        if (m_maxItemsDefault < 1 || m_maxItemsDefault > m_maxItemsLimit)
            throw new IllegalStateException("config.properties: 'max.items.default' deve essere tra 1 e max.items.limit (" + m_maxItemsLimit + ")");
    }

    private static int intProp(Properties p, String key, int def)
    {
        String v = p.getProperty(key, "").trim();
        if (v.isEmpty()) return def;
        try { return Integer.parseInt(v); }
        catch (NumberFormatException e)
        {
            throw new IllegalStateException("config.properties: '" + key + "' non numerico: " + v);
        }
    }

    private static String required(Properties p, String key)
    {
        String v = p.getProperty(key);
        if (v == null || v.trim().isEmpty())
            throw new IllegalStateException("config.properties: proprieta' '" + key + "' mancante");
        return v.trim();
    }

    // ------------------------------------------------------------------------

    public Path getHome() { return m_home; }
    public Path getLogDir() { return m_logDir; }
    public boolean isStockCheckEnabled() { return m_stockCheckEnabled; }
    public int getHttpTimeoutSeconds() { return m_httpTimeoutSeconds; }
    public String getHeaderTextPrefix() { return m_headerTextPrefix; }
    /** Valore proposto nella pagina per "Max mov. per doc." (default 10). */
    public int getMaxItemsDefault() { return m_maxItemsDefault; }
    /** Valore massimo ammesso per "Max mov. per doc." (default 50). */
    public int getMaxItemsLimit() { return m_maxItemsLimit; }

    public List<SapSystem> getSystems() { return Collections.unmodifiableList(new ArrayList<>(m_systems.values())); }
    public SapSystem getSystem(String id) { return m_systems.get(id); }

    /** UM dell'Excel -> UM da passare all'API (es. PZ -> PC). Se non mappata resta invariata. */
    public String mapUom(String excelUom)
    {
        if (excelUom == null) return null;
        String u = excelUom.trim().toUpperCase();
        return m_uomMap.getOrDefault(u, u);
    }
}
