package it.eone.lamplast.carico;

import it.eone.carico.core.modello.EsitoImballo;
import it.eone.carico.core.modello.Imballo;
import it.eone.carico.core.porte.RisolutoreImballi;
import it.eone.connector.s4public.S4Exception;
import it.eone.connector.s4public.S4System;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static it.eone.connector.s4public.S4System.text;

/**
 * Imballi Lamplast dalle tabelle custom su S/4HANA Cloud PE, tramite i servizi RAP gia' usati da conditionsSD:
 * <ul>
 *   <li>ZIMBAL_3 ({@code zsd_zimbal_3 / ImballoClienteMat}): cliente + materiale, collo, bancale, quantita' per collo,
 *       colli per bancale (numerosita');</li>
 *   <li>ZIMBAL_1 ({@code zsd_zimbal_1 / ImballoParte1}): collo, con {@code tara_kg};</li>
 *   <li>ZIMBAL_2 ({@code zsd_zimbal_2 / ImballoParte2}): bancale allestito, con {@code tara_kg}.</li>
 * </ul>
 *
 * <p>Regole, uguali alla classe ABAP ZCL_PESO_IMBALLO e alla webapp conditionsSD:</p>
 * <ul>
 *   <li>prima cliente + materiale ("Specifico"), poi cliente vuoto ("Generale"); <b>mai MARM</b>;</li>
 *   <li>in ZIMBAL_3 cliente e materiale sono senza zeri iniziali: si tolgono prima della ricerca;</li>
 *   <li>quantita' per collo o numerosita' a zero, tara vuota o a zero: imballo <b>incompleto = Mancante</b>,
 *       mai un peso calcolato con una tara zero.</li>
 * </ul>
 * Le tare di ZIMBAL_1/2 (tabelle piccole) si leggono una volta e si tengono in memoria; {@link #ricarica()} le rilegge.
 */
public class RisolutoreImballiLamplast implements RisolutoreImballi {

    static final String Z3 = "/sap/opu/odata4/sap/zsb_zimbal_3/srvd/sap/zsd_zimbal_3/0001/ImballoClienteMat";
    static final String Z1 = "/sap/opu/odata4/sap/zsb_zimbal_1/srvd/sap/zsd_zimbal_1/0001/ImballoParte1";
    static final String Z2 = "/sap/opu/odata4/sap/zsb_zimbal_2/srvd/sap/zsd_zimbal_2/0001/ImballoParte2";

    private final S4System s4;
    private Map<String, BigDecimal> taraCollo;
    private Map<String, BigDecimal> taraBancale;

    public RisolutoreImballiLamplast(S4System s4) {
        this.s4 = Objects.requireNonNull(s4);
    }

    /** Dimentica le tare in memoria (dopo una modifica di ZIMBAL_1/2). */
    public synchronized void ricarica() {
        taraCollo = null;
        taraBancale = null;
    }

    @Override
    public EsitoImballo risolvi(String societa, String cliente, String materiale) {
        String cli = senzaZeri(cliente);
        String mat = senzaZeri(materiale);
        List<Map<String, Object>> righe;
        try {
            String filtro = "IsActiveEntity eq true and materiale eq " + S4System.lit(mat)
                    + " and (cliente eq " + S4System.lit(cli) + " or cliente eq '')";
            righe = s4.getCollection(Z3 + "?$filter=" + S4System.enc(filtro)
                    + "&$select=cliente,materiale,cod_imballo,cod_imballo2,meins,quantita,numerosita");
        } catch (S4Exception e) {
            return new EsitoImballo.Mancante("Tabella imballi ZIMBAL_3 non leggibile: " + e.getMessage());
        }
        Optional<Map<String, Object>> specifico = righe.stream()
                .filter(r -> !cli.isEmpty() && cli.equals(text(r, "cliente"))).findFirst();
        if (specifico.isPresent()) {
            return verso(specifico.get(), EsitoImballo.Origine.SPECIFICO, mat);
        }
        Optional<Map<String, Object>> generale = righe.stream().filter(r -> text(r, "cliente").isEmpty()).findFirst();
        if (generale.isPresent()) {
            return verso(generale.get(), EsitoImballo.Origine.GENERALE, mat);
        }
        return new EsitoImballo.Mancante("Nessun imballo in ZIMBAL_3 per il materiale " + mat
                + " (ne' specifico per il cliente " + cli + ", ne' generale)");
    }

    private EsitoImballo verso(Map<String, Object> r, EsitoImballo.Origine origine, String mat) {
        String collo = text(r, "cod_imballo").trim();
        String bancale = text(r, "cod_imballo2").trim();
        BigDecimal qta = S4System.decimal(r.get("quantita"));
        BigDecimal num = S4System.decimal(r.get("numerosita"));
        if (qta == null || qta.signum() <= 0 || num == null || num.signum() <= 0) {
            return new EsitoImballo.Mancante("Imballo " + collo + bancale + " del materiale " + mat
                    + " incompleto: quantita' per collo o numerosita' mancanti");
        }
        BigDecimal t1;
        BigDecimal t2;
        try {
            t1 = tareCollo().get(collo);
            t2 = tareBancale().get(bancale);
        } catch (S4Exception e) {
            return new EsitoImballo.Mancante("Tare imballo non leggibili (ZIMBAL_1/2): " + e.getMessage());
        }
        if (t1 == null || t1.signum() <= 0) {
            return new EsitoImballo.Mancante("Tara mancante per il collo '" + collo + "' (ZIMBAL_1)");
        }
        if (t2 == null || t2.signum() <= 0) {
            return new EsitoImballo.Mancante("Tara mancante per il bancale '" + bancale + "' (ZIMBAL_2)");
        }
        return new EsitoImballo.Risolto(new Imballo(collo + bancale, qta, num.intValueExact(), bancale, t1, t2, collo), origine);
    }

    /** Colli di ZIMBAL_1 con la tara valorizzata: gli unici con cui si puo' comporre un imballo di eccezione. */
    @Override
    public List<String> colli() {
        return conTara(tareCollo());
    }

    /** Bancali di ZIMBAL_2 con la tara valorizzata. */
    @Override
    public List<String> bancali() {
        return conTara(tareBancale());
    }

    /**
     * Imballo di eccezione da collo (ZIMBAL_1) e bancale (ZIMBAL_2) con le loro tare; quantita' per collo e colli
     * per bancale li decide chi cambia l'imballo. Stesse regole di {@link #risolvi}: tara mancante = Mancante.
     */
    @Override
    public EsitoImballo componi(String collo, String bancale, BigDecimal quantitaPerCollo, int colliPerBancale) {
        String c = collo == null ? "" : collo.trim();
        String b = bancale == null ? "" : bancale.trim();
        if (quantitaPerCollo == null || quantitaPerCollo.signum() <= 0 || colliPerBancale <= 0) {
            return new EsitoImballo.Mancante("Imballo " + c + b + ": quantita' per collo e colli per bancale maggiori di zero");
        }
        BigDecimal t1;
        BigDecimal t2;
        try {
            t1 = tareCollo().get(c);
            t2 = tareBancale().get(b);
        } catch (S4Exception e) {
            return new EsitoImballo.Mancante("Tare imballo non leggibili (ZIMBAL_1/2): " + e.getMessage());
        }
        if (t1 == null || t1.signum() <= 0) {
            return new EsitoImballo.Mancante("Tara mancante per il collo '" + c + "' (ZIMBAL_1)");
        }
        if (t2 == null || t2.signum() <= 0) {
            return new EsitoImballo.Mancante("Tara mancante per il bancale '" + b + "' (ZIMBAL_2)");
        }
        return new EsitoImballo.Risolto(new Imballo(c + b, quantitaPerCollo, colliPerBancale, b, t1, t2, c),
                EsitoImballo.Origine.SPECIFICO);
    }

    private static List<String> conTara(Map<String, BigDecimal> tare) {
        return tare.entrySet().stream().filter(e -> !e.getKey().isEmpty() && e.getValue() != null && e.getValue().signum() > 0)
                .map(Map.Entry::getKey).sorted().toList();
    }

    private synchronized Map<String, BigDecimal> tareCollo() {
        if (taraCollo == null) {
            taraCollo = tare(Z1, "cod_imballo");
        }
        return taraCollo;
    }

    private synchronized Map<String, BigDecimal> tareBancale() {
        if (taraBancale == null) {
            taraBancale = tare(Z2, "cod_imballo2");
        }
        return taraBancale;
    }

    private Map<String, BigDecimal> tare(String servizio, String chiave) {
        Map<String, BigDecimal> m = new HashMap<>();
        for (Map<String, Object> r : s4.getCollection(servizio + "?$filter=" + S4System.enc("IsActiveEntity eq true")
                + "&$select=" + chiave + ",tara_kg")) {
            m.put(text(r, chiave).trim(), S4System.decimal(r.get("tara_kg")));
        }
        return m;
    }

    /** Come ALPHA = OUT: '0000000054' -> '54'; codici non numerici invariati. */
    static String senzaZeri(String codice) {
        if (codice == null) {
            return "";
        }
        String c = codice.trim();
        if (c.chars().allMatch(Character::isDigit)) {
            c = c.replaceFirst("^0+(?=.)", "");
        }
        return c;
    }
}
