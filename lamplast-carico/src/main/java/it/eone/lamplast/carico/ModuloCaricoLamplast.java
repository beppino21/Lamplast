package it.eone.lamplast.carico;

import it.eone.carico.connector.s4public.ConnettoreSapPe;
import it.eone.carico.core.persistenza.JdbcViaggioRepository;
import it.eone.carico.core.persistenza.ViaggioRepository;
import it.eone.carico.core.porte.ConnettoreSap;
import it.eone.carico.core.porte.Trasporti;
import it.eone.carico.core.regole.CalcoloStima;
import it.eone.carico.core.servizi.OperazioniCaricoService;
import it.eone.carico.core.servizi.PreparazioneCaricoService;
import it.eone.carico.tm.TmTrasporti;
import it.eone.connector.s4public.S4System;

import javax.sql.DataSource;
import java.util.function.Function;

/**
 * Assemblaggio Lamplast: l'unico punto in cui si scelgono gli adattatori.
 * Un altro cliente avra' la sua classe gemella in un suo progetto "cliente-carico", stesso modulo.
 */
public final class ModuloCaricoLamplast {

    private final ConfigurazioneLamplast config;
    private final RisolutoreImballiLamplast imballi;
    private final PreparazioneCaricoService preparazione;
    private final OperazioniCaricoService operazioni;

    /** @param env lettura delle variabili d'ambiente (System::getenv in esercizio) */
    public ModuloCaricoLamplast(ConfigurazioneLamplast config, DataSource dataSource, Function<String, String> env) {
        this.config = config;
        S4System s4 = S4System.fromEnv(config.sapSistema(), env);
        ViaggioRepository repo = new JdbcViaggioRepository(dataSource);
        ConnettoreSap sap = new ConnettoreSapPe(s4, config.stabilimento());
        Trasporti trasporti = config.tmAttivo() ? new TmTrasporti(s4, config.tmTipoFreightOrder()) : Trasporti.NESSUNO;
        this.imballi = new RisolutoreImballiLamplast(s4);
        this.preparazione = new PreparazioneCaricoService(repo, sap, imballi, new RegoleLamplast(), trasporti,
                new CalcoloStima());
        this.operazioni = new OperazioniCaricoService(repo, sap, trasporti);
    }

    public ConfigurazioneLamplast config() {
        return config;
    }

    /** Per i cruscotti CaptainCasa (ufficio spedizioni). */
    public PreparazioneCaricoService preparazione() {
        return preparazione;
    }

    /** Per gli endpoint REST del magazzino e la spedizione finale. */
    public OperazioniCaricoService operazioni() {
        return operazioni;
    }

    /** Da chiamare dopo una modifica delle tare in ZIMBAL_1/2. */
    public void ricaricaImballi() {
        imballi.ricarica();
    }
}
