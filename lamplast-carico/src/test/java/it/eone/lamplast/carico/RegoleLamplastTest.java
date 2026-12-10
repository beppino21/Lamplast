package it.eone.lamplast.carico;

import it.eone.carico.core.modello.Bpm;
import it.eone.carico.core.modello.RiferimentoSchedulazione;
import it.eone.carico.core.modello.RigaBpm;
import it.eone.carico.core.modello.Viaggio;
import it.eone.carico.core.porte.ConnettoreSap.SchedulazioneAperta;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegoleLamplastTest {

    private final RegoleLamplast regole = new RegoleLamplast();

    private static SchedulazioneAperta s(String dest) {
        return new SchedulazioneAperta(new RiferimentoSchedulazione("625", "10", "1"), "1000076", dest,
                "A62915", "", BigDecimal.TEN, BigDecimal.TEN, "KG", LocalDate.now(), "ZOC",
                "PL01", "SP01", null, null, "06", null, null, null);
    }

    @Test
    void stessoDestinatarioAmmesso() {
        assertTrue(regole.verificaRigaNelBpm(new Bpm("LAMP", "1000076", "1000076"), s("1000076")).isEmpty());
    }

    @Test
    void destinatarioDiversoEDoppioneRifiutati() {
        Bpm b = new Bpm("LAMP", "1000076", "1000076");
        b.righe().add(new RigaBpm(10, new RiferimentoSchedulazione("625", "10", "1"), "A62915", "",
                BigDecimal.TEN, "KG"));
        assertEquals(1, regole.verificaRigaNelBpm(b, s("1000076")).size());
        assertEquals(2, regole.verificaRigaNelBpm(b, s("999")).size());
    }

    @Test
    void groupageUnBpmPerDestinatario() {
        Viaggio v = new Viaggio("LAMP", LocalDate.now());
        v.bpm().add(new Bpm("LAMP", "1000076", "1000076"));
        assertTrue(regole.verificaBpmNelViaggio(v, new Bpm("LAMP", "1000080", "1000080")).isEmpty());
        assertEquals(1, regole.verificaBpmNelViaggio(v, new Bpm("LAMP", "1000076", "1000076")).size());
    }
}
