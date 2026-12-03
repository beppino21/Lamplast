package eOne.conditionsSD.s4client;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Legge l'elenco dei codici ZIMBAL_2 (imballo — caratteristiche), solo
 * record attivi (non bozze) — usato per popolare la tendina "Imballo 2" nel
 * popup di attribuzione, e in futuro per la gestione "Parametri Imballo".
 */
public class Imbal2ReadClient {

    private static final String ENTITY_PATH =
        "/sap/opu/odata4/sap/zsb_zimbal_2/srvd/sap/zsd_zimbal_2/0001/ImballoParte2";

    public static class Item {
        public final String code;
        public final String descrIt;
        public final String descrEn;
        /** Tara in kg (ZIMBAL_2.tara_kg); null = non ancora compilata. */
        public final BigDecimal taraKg;
        public Item(String code, String descrIt, String descrEn, BigDecimal taraKg) {
            this.code = code; this.descrIt = descrIt; this.descrEn = descrEn; this.taraKg = taraKg;
        }
        public String getText(String language) {
            String d = "EN".equalsIgnoreCase(language) ? descrEn : descrIt;
            return (d != null && !d.isBlank()) ? d : code;
        }
    }

    private final S4HttpClient http;

    public Imbal2ReadClient(S4HttpClient http) { this.http = http; }

    public List<Item> fetchAll() throws IOException, InterruptedException {
        List<Item> result = new ArrayList<>();
        String path = ENTITY_PATH
            + "?$filter=" + S4HttpClient.encode("IsActiveEntity eq true")
            + "&$select=cod_imballo2,descr_text_it,descr_text_en,tara_kg"
            + "&$orderby=cod_imballo2";

        JsonNode root = http.getOData(path);
        JsonNode results = root.path("value");
        if (results.isArray()) {
            for (JsonNode n : results) {
                result.add(new Item(
                    n.path("cod_imballo2").asText(""),
                    n.path("descr_text_it").asText(""),
                    n.path("descr_text_en").asText(""),
                    ODataNum.decimalOrNull(n.get("tara_kg"))));
            }
        }
        return result;
    }
}
