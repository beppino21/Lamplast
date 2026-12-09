package it.eone.lamplast.carico;

import it.eone.carico.ui.web.AvvioWebCarico;
import it.eone.carico.ui.web.ConfigurazioneWeb;
import it.eone.carico.wms.CaricoWmsServlet;
import jakarta.servlet.ServletContext;

import javax.sql.DataSource;

/**
 * Avvio della webapp Lamplast (registrato in web.xml). Il lavoro comune (configurazione, database, login,
 * registrazione delle schermate) lo fa {@link AvvioWebCarico}; qui il nome, l'assemblaggio Lamplast e il servizio
 * per le API del magazzino.
 *
 * <p>Nome "lamplast-carico": file {@code C:\eone\carico\lamplast-carico.properties}, variabili
 * {@code LAMPLAST_CARICO_DB_PASSWORD} e {@code LAMPLAST_CARICO_OIDC_CLIENT_SECRET}.</p>
 */
public class AvvioLamplast extends AvvioWebCarico {

    public static final String ATTR_MODULO = "eone.carico.modulo";

    @Override
    protected String nome() {
        return "lamplast-carico";
    }

    @Override
    protected Servizi assembla(ConfigurazioneWeb config, DataSource dataSource, ServletContext ctx) {
        ModuloCaricoLamplast modulo = new ModuloCaricoLamplast(config, dataSource, System::getenv);
        ctx.setAttribute(ATTR_MODULO, modulo);
        ctx.setAttribute(CaricoWmsServlet.ATTR_SERVIZIO, modulo.operazioni());
        return new Servizi(modulo.cruscotto(), modulo.viaggi(), modulo.operazioni());
    }
}
