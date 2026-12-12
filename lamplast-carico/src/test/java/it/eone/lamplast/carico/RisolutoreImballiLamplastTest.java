package it.eone.lamplast.carico;

import it.eone.carico.core.modello.EsitoImballo;
import it.eone.connector.s4public.RecordedTransport;
import it.eone.connector.s4public.S4System;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Dati come nelle esportazioni reali di ZIMBAL_1/2/3 (cliente e materiale senza zeri). */
class RisolutoreImballiLamplastTest {

    private static final String Z1 = """
            {"value":[{"cod_imballo":"Z","tara_kg":4.5},{"cod_imballo":"X","tara_kg":3},{"cod_imballo":"P","tara_kg":null}]}""";
    private static final String Z2 = """
            {"value":[{"cod_imballo2":"5E2CC","tara_kg":22},{"cod_imballo2":"9E","tara_kg":0}]}""";

    private static RecordedTransport base(String z3) {
        return new RecordedTransport()
                .on("GET", "ImballoClienteMat", 200, z3)
                .on("GET", "ImballoParte1", 200, Z1)
                .on("GET", "ImballoParte2", 200, Z2);
    }

    private static RisolutoreImballiLamplast risolutore(RecordedTransport t) {
        return new RisolutoreImballiLamplast(new S4System("TEST", "https://x", t));
    }

    @Test
    void specificoPrevaleSulGeneraleEZeriTolti() {
        RecordedTransport t = base("""
                {"value":[
                 {"cliente":"","materiale":"62593","cod_imballo":"X","cod_imballo2":"5E2CC","meins":"KG","quantita":1500,"numerosita":1},
                 {"cliente":"54","materiale":"62593","cod_imballo":"Z","cod_imballo2":"5E2CC","meins":"KG","quantita":1200,"numerosita":1}
                ]}""");
        EsitoImballo e = risolutore(t).risolvi("1000", "0000000054", "62593");

        EsitoImballo.Risolto r = assertInstanceOf(EsitoImballo.Risolto.class, e);
        assertEquals(EsitoImballo.Origine.SPECIFICO, r.origine());
        assertEquals("Z5E2CC", r.imballo().codice());
        assertEquals(new BigDecimal("1200"), r.imballo().quantitaPerImballo());
        assertEquals(new BigDecimal("4.5"), r.imballo().taraImballoKg());
        assertEquals(new BigDecimal("22"), r.imballo().taraPalletKg());
        String url = t.received().get(0).url();
        assertTrue(url.contains("cliente%20eq%20%2754%27"), url);    // senza zeri, come in ZIMBAL_3
    }

    @Test
    void colliEBancaliSoloConLaTaraEComposizioneDellEccezione() {
        RisolutoreImballiLamplast r = risolutore(base("{\"value\":[]}"));

        assertEquals(java.util.List.of("X", "Z"), r.colli(), "P ha la tara vuota");
        assertEquals(java.util.List.of("5E2CC"), r.bancali(), "9E ha la tara a zero");

        EsitoImballo.Risolto ok = assertInstanceOf(EsitoImballo.Risolto.class, r.componi("Z", "5E2CC", new BigDecimal("25"), 40));
        assertEquals("Z5E2CC", ok.imballo().codice());
        assertEquals("Z", ok.imballo().collo());
        assertEquals(40, ok.imballo().imballiPerPallet());
        assertEquals(new BigDecimal("4.5"), ok.imballo().taraImballoKg());
        assertInstanceOf(EsitoImballo.Mancante.class, r.componi("P", "5E2CC", new BigDecimal("25"), 40));
        assertInstanceOf(EsitoImballo.Mancante.class, r.componi("Z", "9E", new BigDecimal("25"), 40));
        assertInstanceOf(EsitoImballo.Mancante.class, r.componi("Z", "5E2CC", BigDecimal.ZERO, 40));
    }

    @Test
    void generaleSeNonCeLoSpecifico() {
        RecordedTransport t = base("""
                {"value":[{"cliente":"","materiale":"62593","cod_imballo":"X","cod_imballo2":"5E2CC","meins":"KG","quantita":1500,"numerosita":1}]}""");
        EsitoImballo.Risolto r = assertInstanceOf(EsitoImballo.Risolto.class, risolutore(t).risolvi("1000", "39", "62593"));
        assertEquals(EsitoImballo.Origine.GENERALE, r.origine());
    }

    @Test
    void nessunaRigaMancanteSenzaRipiego() {
        EsitoImballo e = risolutore(base("{\"value\":[]}")).risolvi("1000", "54", "99999");
        assertInstanceOf(EsitoImballo.Mancante.class, e);
    }

    @Test
    void taraBancaleAZeroEMancante() {
        RecordedTransport t = base("""
                {"value":[{"cliente":"2190","materiale":"61823","cod_imballo":"Z","cod_imballo2":"9E","meins":"KG","quantita":1000,"numerosita":1}]}""");
        EsitoImballo.Mancante m = assertInstanceOf(EsitoImballo.Mancante.class, risolutore(t).risolvi("1000", "2190", "61823"));
        assertTrue(m.motivo().contains("9E"), m.motivo());
    }

    @Test
    void taraColloVuotaEMancante() {
        RecordedTransport t = base("""
                {"value":[{"cliente":"2190","materiale":"61823","cod_imballo":"P","cod_imballo2":"5E2CC","meins":"KG","quantita":1000,"numerosita":1}]}""");
        assertInstanceOf(EsitoImballo.Mancante.class, risolutore(t).risolvi("1000", "2190", "61823"));
    }

    @Test
    void numerositaZeroEMancante() {
        RecordedTransport t = base("""
                {"value":[{"cliente":"54","materiale":"62593","cod_imballo":"Z","cod_imballo2":"5E2CC","meins":"KG","quantita":1200,"numerosita":0}]}""");
        assertInstanceOf(EsitoImballo.Mancante.class, risolutore(t).risolvi("1000", "54", "62593"));
    }

    @Test
    void servizioNonRaggiungibileEMancante() {
        RecordedTransport t = new RecordedTransport().networkErrorOn("GET", "ImballoClienteMat");
        assertInstanceOf(EsitoImballo.Mancante.class, risolutore(t).risolvi("1000", "54", "62593"));
    }

    @Test
    void tareLetteUnaVoltaSola() {
        RecordedTransport t = base("""
                {"value":[{"cliente":"54","materiale":"62593","cod_imballo":"Z","cod_imballo2":"5E2CC","meins":"KG","quantita":1200,"numerosita":1}]}""");
        RisolutoreImballiLamplast r = risolutore(t);
        r.risolvi("1000", "54", "62593");
        r.risolvi("1000", "54", "62593");
        long letture = t.received().stream().filter(q -> q.url().contains("ImballoParte")).count();
        assertEquals(2, letture);   // ZIMBAL_1 e ZIMBAL_2 una volta ciascuna
    }

    @Test
    void zeriInizialiTolti() {
        assertEquals("54", RisolutoreImballiLamplast.senzaZeri("0000000054"));
        assertEquals("A62915", RisolutoreImballiLamplast.senzaZeri("A62915"));
        assertEquals("0", RisolutoreImballiLamplast.senzaZeri("0000"));
    }
}
