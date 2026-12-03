package it.eone.lamplast.carico;

import it.eone.carico.core.modello.Bpm;
import it.eone.carico.core.modello.Viaggio;
import it.eone.carico.core.porte.ConnettoreSap.SchedulazioneAperta;
import it.eone.carico.core.porte.RegoleCompatibilita;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Regole Lamplast, come in R/3: un BPM = un destinatario merci; il groupage si fa mettendo piu' BPM
 * nello stesso Viaggio. Una schedulazione non puo' comparire due volte nello stesso BPM.
 */
public class RegoleLamplast implements RegoleCompatibilita {

    @Override
    public List<String> verificaRigaNelBpm(Bpm bpm, SchedulazioneAperta s) {
        List<String> motivi = new ArrayList<>();
        if (!Objects.equals(bpm.destinatario(), s.destinatario())) {
            motivi.add("Il BPM e' per il destinatario " + bpm.destinatario()
                    + ", la schedulazione per " + s.destinatario());
        }
        boolean doppia = bpm.righe().stream().anyMatch(r -> r.schedulazione().equals(s.riferimento()));
        if (doppia) {
            motivi.add("Schedulazione " + s.riferimento() + " gia' presente nel BPM");
        }
        return motivi;
    }

    @Override
    public List<String> verificaBpmNelViaggio(Viaggio v, Bpm bpm) {
        boolean stessoDestinatario = v.bpm().stream().anyMatch(b -> b.destinatario().equals(bpm.destinatario()));
        return stessoDestinatario
                ? List.of("Il Viaggio ha gia' un BPM per il destinatario " + bpm.destinatario()
                + ": aggiungere le righe a quello")
                : List.of();
    }
}
