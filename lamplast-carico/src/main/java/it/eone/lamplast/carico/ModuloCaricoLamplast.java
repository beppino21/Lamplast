package it.eone.lamplast.carico;

import it.eone.carico.connector.s4public.ConnettoreSapPe;
import it.eone.carico.core.persistenza.JdbcRegistro;
import it.eone.carico.core.persistenza.JdbcViaggioRepository;
import it.eone.carico.core.persistenza.ViaggioRepository;
import it.eone.carico.core.porte.ConnettoreSap;
import it.eone.carico.core.regole.CalcoloStima;
import it.eone.carico.core.servizi.CruscottoService;
import it.eone.carico.core.servizi.GestioneViaggiService;
import it.eone.carico.core.servizi.OperazioniCaricoService;
import it.eone.carico.core.servizi.PreparazioneCaricoService;
import it.eone.carico.ui.web.ConfigurazioneWeb;
import it.eone.connector.s4public.S4System;

import javax.sql.DataSource;
import java.util.function.Function;

/**
 * Assemblaggio Lamplast: l'unico punto in cui si scelgono gli adattatori. Gemello di {@code ModuloCaricoStandard}
 * della webapp standard; un altro cliente avra' la sua classe in un suo progetto "cliente-carico".
 */
public final class ModuloCaricoLamplast {

    private final ConfigurazioneWeb config;
    private final RisolutoreImballiLamplast imballi;
    private final PreparazioneCaricoService preparazione;
    private final CruscottoService cruscotto;
    private final GestioneViaggiService viaggi;
    private final OperazioniCaricoService operazioni;

    /** @param env lettura delle variabili d'ambiente (System::getenv in esercizio) */
    public ModuloCaricoLamplast(ConfigurazioneWeb config, DataSource dataSource, Function<String, String> env) {
        this.config = config;
        S4System s4 = S4System.fromEnv(config.sapSistema(), env);
        ViaggioRepository repo = new JdbcViaggioRepository(dataSource);
        ConnettoreSap sap = new ConnettoreSapPe(s4, config.stabilimento(), config.tipiOrdine());
        RegoleLamplast regole = new RegoleLamplast();
        this.imballi = new RisolutoreImballiLamplast(s4);
        this.preparazione = new PreparazioneCaricoService(repo, sap, imballi, regole, new CalcoloStima());
        this.cruscotto = new CruscottoService(repo, sap, preparazione, regole);
        this.viaggi = new GestioneViaggiService(repo, preparazione);
        this.operazioni = new OperazioniCaricoService(repo, sap, new JdbcRegistro(dataSource),
                config.uscitaMerciAutomatica());
    }

    public ConfigurazioneWeb config() {
        return config;
    }

    public PreparazioneCaricoService preparazione() {
        return preparazione;
    }

    /** Per il cruscotto di approntamento. */
    public CruscottoService cruscotto() {
        return cruscotto;
    }

    /** Per la gestione dei Viaggi. */
    public GestioneViaggiService viaggi() {
        return viaggi;
    }

    /** Per gli endpoint REST del magazzino, il carico manuale dall'ufficio e la spedizione finale. */
    public OperazioniCaricoService operazioni() {
        return operazioni;
    }

    /** Da chiamare dopo una modifica delle tare in ZIMBAL_1/2. */
    public void ricaricaImballi() {
        imballi.ricarica();
    }
}
