package it.eone.lamplast.carico;

import it.eone.carico.core.persistenza.JdbcViaggioRepository;
import it.eone.carico.core.persistenza.ViaggioRepository;
import it.eone.carico.core.porte.ConnettoreSap;
import it.eone.carico.core.porte.Trasporti;
import it.eone.carico.core.regole.CalcoloStima;
import it.eone.carico.core.servizi.OperazioniCaricoService;
import it.eone.carico.core.servizi.PreparazioneCaricoService;
import it.eone.carico.connector.s4public.ConnettoreSapPe;
import it.eone.carico.connector.s4public.ODataClient;
import it.eone.carico.tm.TmTrasporti;

import javax.sql.DataSource;

/**
 * Assemblaggio Lamplast: l'unico punto in cui si sceglie quali adattatori usare.
 * Un altro cliente (es. una ceramica) avra' la sua classe gemella con altri adattatori, stesso core.
 */
public final class ModuloCaricoLamplast {

    private final ConfigurazioneLamplast config;
    private final PreparazioneCaricoService preparazione;
    private final OperazioniCaricoService operazioni;

    public ModuloCaricoLamplast(ConfigurazioneLamplast config, DataSource dataSource) {
        this.config = config;
        ODataClient odata = new ODataClient(config.sapUrl(), config.sapUtente(), config.sapPassword());
        ViaggioRepository repo = new JdbcViaggioRepository(dataSource);
        ConnettoreSap sap = new ConnettoreSapPe(odata, config.stabilimento());
        Trasporti trasporti = config.tmAttivo()
                ? new TmTrasporti(odata, config.tmTipoFreightOrder())
                : Trasporti.NESSUNO;
        this.preparazione = new PreparazioneCaricoService(repo, sap,
                new RisolutoreImballiLamplast(odata, config.imballi()), new RegoleLamplast(), trasporti,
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
}
