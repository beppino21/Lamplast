package it.eone.lamplast.carico;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Configurazione da file properties esterno al war (le credenziali non stanno nel repository).
 * Percorso di default: {@code ${catalina.base}/conf/eone-carico.properties}; modello in
 * {@code src/main/resources/eone-carico.properties.esempio}.
 */
public record ConfigurazioneLamplast(
        String societa,
        String stabilimento,
        String sapUrl, String sapUtente, String sapPassword,
        boolean tmAttivo, String tmTipoFreightOrder,
        String wmsApiKey,
        CampiImballo imballi) {

    /** Percorso OData e nomi dei campi della tabella imballi custom. */
    public record CampiImballo(String percorso, String cliente, String materiale, String codice,
                               String quantitaPerImballo, String imballiPerPallet, String tipoPallet,
                               String taraImballoKg, String taraPalletKg) {
    }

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
        return new ConfigurazioneLamplast(
                req(p, "societa"),
                p.getProperty("stabilimento"),
                req(p, "sap.url"), req(p, "sap.utente"), req(p, "sap.password"),
                Boolean.parseBoolean(p.getProperty("tm.attivo", "false")),
                p.getProperty("tm.tipoFreightOrder", "ZFO1"),
                req(p, "wms.apiKey"),
                new CampiImballo(
                        req(p, "imballi.percorso"),
                        p.getProperty("imballi.campo.cliente", "Cliente"),
                        p.getProperty("imballi.campo.materiale", "Materiale"),
                        p.getProperty("imballi.campo.codice", "CodiceImballo"),
                        p.getProperty("imballi.campo.quantitaPerImballo", "QuantitaPerImballo"),
                        p.getProperty("imballi.campo.imballiPerPallet", "ImballiPerPallet"),
                        p.getProperty("imballi.campo.tipoPallet", "TipoPallet"),
                        p.getProperty("imballi.campo.taraImballoKg", "TaraImballo"),
                        p.getProperty("imballi.campo.taraPalletKg", "TaraPallet")));
    }

    private static String req(Properties p, String chiave) {
        String v = p.getProperty(chiave);
        if (v == null || v.isBlank()) {
            throw new IllegalStateException("Parametro di configurazione mancante: " + chiave);
        }
        return v.trim();
    }

    @Override
    public String toString() { // mai stampare password e chiavi nei log
        return "ConfigurazioneLamplast[societa=" + societa + ", stabilimento=" + stabilimento + ", sapUrl=" + sapUrl
                + ", sapUtente=" + sapUtente + ", tmAttivo=" + tmAttivo + "]";
    }
}
