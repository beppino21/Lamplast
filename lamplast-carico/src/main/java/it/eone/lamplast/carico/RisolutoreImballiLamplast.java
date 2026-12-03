package it.eone.lamplast.carico;

import com.fasterxml.jackson.databind.JsonNode;
import it.eone.carico.core.modello.EsitoImballo;
import it.eone.carico.core.modello.Imballo;
import it.eone.carico.core.porte.RisolutoreImballi;
import it.eone.carico.connector.s4public.ODataClient;
import it.eone.carico.connector.s4public.ODataException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Imballi Lamplast dalla tabella custom su S/4HANA Cloud PE (Custom Business Object esposto in OData).
 *
 * <p>Regola: prima Cliente + Materiale ("Specifico"), poi solo Materiale con cliente vuoto ("Generale").
 * <b>Nessun ripiego su MARM</b>: senza riga in tabella l'esito e' {@code Mancante} e la riga del BPM
 * va in errore, perche' un dato errato ma credibile e' peggio di un errore evidente.</p>
 *
 * <p>Percorso del servizio e nomi dei campi arrivano dalla configurazione ({@link ConfigurazioneLamplast}),
 * perche' il Custom Business Object non e' ancora stato fissato.</p>
 */
public class RisolutoreImballiLamplast implements RisolutoreImballi {

    private final ODataClient odata;
    private final ConfigurazioneLamplast.CampiImballo c;

    public RisolutoreImballiLamplast(ODataClient odata, ConfigurazioneLamplast.CampiImballo campi) {
        this.odata = Objects.requireNonNull(odata);
        this.c = Objects.requireNonNull(campi);
    }

    @Override
    public EsitoImballo risolvi(String societa, String cliente, String materiale) {
        String filtro = c.materiale() + " eq " + ODataClient.lit(materiale)
                + " and (" + c.cliente() + " eq " + ODataClient.lit(cliente == null ? "" : cliente)
                + " or " + c.cliente() + " eq '')";
        List<JsonNode> righe;
        try {
            righe = odata.getCollezione(c.percorso() + "?$format=json&$filter=" + ODataClient.enc(filtro));
        } catch (ODataException e) {
            return new EsitoImballo.Mancante("Tabella imballi non leggibile (" + e.stato() + "): " + e.getMessage());
        }
        Optional<JsonNode> specifico = righe.stream()
                .filter(n -> cliente != null && cliente.equals(n.path(c.cliente()).asText())).findFirst();
        if (specifico.isPresent()) {
            return verso(specifico.get(), EsitoImballo.Origine.SPECIFICO, materiale);
        }
        Optional<JsonNode> generale = righe.stream()
                .filter(n -> n.path(c.cliente()).asText().isEmpty()).findFirst();
        if (generale.isPresent()) {
            return verso(generale.get(), EsitoImballo.Origine.GENERALE, materiale);
        }
        return new EsitoImballo.Mancante("Nessun imballo per materiale " + materiale
                + " (ne' specifico per il cliente " + cliente + ", ne' generale)");
    }

    private EsitoImballo verso(JsonNode n, EsitoImballo.Origine origine, String materiale) {
        BigDecimal qta = ODataClient.decimale(n.get(c.quantitaPerImballo()));
        int perPallet = n.path(c.imballiPerPallet()).asInt(0);
        if (qta == null || qta.signum() <= 0 || perPallet <= 0) {
            // riga presente ma incompleta: anche questo e' un errore da mostrare, non da indovinare
            return new EsitoImballo.Mancante("Imballo " + origine + " del materiale " + materiale
                    + " incompleto (quantita' per imballo o imballi per pallet mancanti)");
        }
        return new EsitoImballo.Risolto(new Imballo(n.path(c.codice()).asText(), qta, perPallet,
                n.path(c.tipoPallet()).asText(null),
                ODataClient.decimale(n.get(c.taraImballoKg())),
                ODataClient.decimale(n.get(c.taraPalletKg()))), origine);
    }
}
