package it.eone.lamplast.carico;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Configurazione NON segreta da file properties esterno al war (modello in
 * {@code src/main/resources/lamplast-carico.properties.esempio}).
 *
 * <p>I segreti stanno solo in variabili d'ambiente (R16):</p>
 * <ul>
 *   <li>{@code EONE_S4_<sap.sistema>_URL}, {@code _USER}, {@code _PASSWD}: collegamento a S/4 (connettore comune);</li>
 *   <li>{@code EONE_CARICO_WMS_APIKEY}: chiave condivisa con FCS per le API del magazzino.</li>
 * </ul>
 */
public record ConfigurazioneLamplast(
        String societa,
        String stabilimento,
        String sapSistema,
        boolean tmAttivo,
        String tmTipoFreightOrder) {

    public static ConfigurazioneLamplast da(Path file) throws IOException {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        return da(p);
    }

    public static ConfigurazioneLamplast da(InputStream in) throws IOException {
        Properties p = new Properties();
        p.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        return da(p);
    }

    static ConfigurazioneLamplast da(Properties p) {
        for (String vietata : new String[] {"sap.password", "sap.utente", "wms.apiKey"}) {
            if (p.getProperty(vietata) != null) {
                throw new IllegalStateException("'" + vietata + "' non va nel file di configurazione:"
                        + " i segreti stanno solo in variabili d'ambiente (R16)");
            }
        }
        return new ConfigurazioneLamplast(
                req(p, "societa"),
                p.getProperty("stabilimento"),
                req(p, "sap.sistema"),
                Boolean.parseBoolean(p.getProperty("tm.attivo", "false")),
                p.getProperty("tm.tipoFreightOrder", "ZFO1"));
    }

    private static String req(Properties p, String chiave) {
        String v = p.getProperty(chiave);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Parametro di configurazione mancante: " + chiave);
        }
        return v.trim();
    }
}
