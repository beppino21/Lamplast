package it.eone.lamplast.carico;

import it.eone.carico.wms.CaricoWmsServlet;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Path;

/**
 * Avvio dell'applicazione nella webapp CaptainCasa. Registrare in WEB-INF/web.xml:
 *
 * <pre>
 * &lt;listener&gt;&lt;listener-class&gt;it.eone.lamplast.carico.AvvioLamplast&lt;/listener-class&gt;&lt;/listener&gt;
 * &lt;context-param&gt;&lt;param-name&gt;lamplast.carico.config&lt;/param-name&gt;
 *     &lt;param-value&gt;${catalina.base}/conf/lamplast-carico.properties&lt;/param-value&gt;&lt;/context-param&gt;
 * </pre>
 *
 * <p>Il DataSource PostgreSQL arriva da JNDI ({@code java:comp/env/jdbc/eoneCarico}, definito nel context.xml).</p>
 */
public class AvvioLamplast implements ServletContextListener {

    public static final String ATTR_MODULO = "eone.carico.modulo";
    static final String JNDI = "java:comp/env/jdbc/eoneCarico";

    @Override
    public void contextInitialized(ServletContextEvent evento) {
        ServletContext ctx = evento.getServletContext();
        try {
            ConfigurazioneLamplast config = ConfigurazioneLamplast.da(percorsoConfig(ctx));
            DataSource ds = (DataSource) new InitialContext().lookup(JNDI);
            ModuloCaricoLamplast modulo = new ModuloCaricoLamplast(config, ds, System::getenv);
            ctx.setAttribute(ATTR_MODULO, modulo);
            ctx.setAttribute(CaricoWmsServlet.ATTR_SERVIZIO, modulo.operazioni());
            ctx.log("eOneSuite carico avviato: " + config);
        } catch (IOException | NamingException e) {
            throw new IllegalStateException("Avvio eOneSuite carico fallito: " + e.getMessage(), e);
        }
    }

    private static Path percorsoConfig(ServletContext ctx) {
        String p = ctx.getInitParameter("lamplast.carico.config");
        if (p == null) {
            p = "${catalina.base}/conf/lamplast-carico.properties";
        }
        String base = System.getProperty("catalina.base", ".");
        return Path.of(p.replace("${catalina.base}", base));
    }
}
