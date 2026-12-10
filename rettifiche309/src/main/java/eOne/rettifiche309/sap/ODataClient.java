package eOne.rettifiche309.sap;

import java.io.IOException;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import eOne.rettifiche309.config.SapSystem;

/**
 * Client OData V2 minimale verso S/4HANA Cloud: Basic auth, cookie di sessione,
 * token CSRF (fetch + un retry automatico se SAP risponde "CSRF token validation failed").
 *
 * Un'istanza per esecuzione (non thread-safe per il token, ma l'uso e' sequenziale).
 */
public class ODataClient
{
    private static final ObjectMapper JSON = new ObjectMapper();

    private final SapSystem m_system;
    private final HttpClient m_http;
    private final String m_auth;
    private final Duration m_timeout;
    private final Map<String, String> m_csrfByService = new HashMap<>();

    public ODataClient(SapSystem system, int timeoutSeconds)
    {
        m_system = system;
        m_timeout = Duration.ofSeconds(timeoutSeconds);
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        m_http = HttpClient.newBuilder()
            .cookieHandler(cookies)
            .connectTimeout(Duration.ofSeconds(30))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        m_auth = "Basic " + Base64.getEncoder().encodeToString(
            (system.getUser() + ":" + system.getPassword()).getBytes(StandardCharsets.UTF_8));
    }

    public static ObjectMapper json() { return JSON; }

    // ------------------------------------------------------------------------
    // GET
    // ------------------------------------------------------------------------

    /**
     * @param servicePath es. /sap/opu/odata/sap/API_MATERIAL_STOCK_SRV
     * @param relativeUrl es. /A_MatlStkInAcctMod?$filter=...  (gia' codificato)
     */
    public JsonNode get(String servicePath, String relativeUrl) throws SapException
    {
        String url = m_system.getUrl() + servicePath + relativeUrl;
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(m_timeout)
            .header("Authorization", m_auth)
            .header("Accept", "application/json")
            .GET()
            .build();
        HttpResponse<String> resp;
        try
        {
            resp = m_http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
        catch (IOException e)
        {
            throw new SapException("Errore di comunicazione (GET): " + e.getMessage(), e, false);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SapException("Interrotto", e, false);
        }
        if (resp.statusCode() != 200)
            throw new SapException(resp.statusCode(), errorText(resp));
        return parse(resp.body());
    }

    // ------------------------------------------------------------------------
    // POST
    // ------------------------------------------------------------------------

    /**
     * POST di un'entita' (anche deep insert). Restituisce il nodo "d" della risposta.
     */
    public JsonNode post(String servicePath, String entitySet, JsonNode body) throws SapException
    {
        String token = csrfToken(servicePath, false);
        HttpResponse<String> resp = doPost(servicePath, entitySet, body, token);

        // token scaduto / sessione persa: un solo retry. La prima POST e' stata
        // rifiutata PRIMA dell'elaborazione (403 CSRF), quindi il retry e' sicuro.
        if (resp.statusCode() == 403 && "required".equalsIgnoreCase(resp.headers().firstValue("x-csrf-token").orElse("")))
        {
            token = csrfToken(servicePath, true);
            resp = doPost(servicePath, entitySet, body, token);
        }

        // 502/504: il gateway ha perso la risposta, il backend potrebbe aver registrato
        if (resp.statusCode() == 502 || resp.statusCode() == 504)
            throw new SapException(errorText(resp), null, true);
        if (resp.statusCode() != 201 && resp.statusCode() != 200)
            throw new SapException(resp.statusCode(), errorText(resp));

        JsonNode root = parse(resp.body());
        JsonNode d = root.path("d");
        return d.isMissingNode() ? root : d;
    }

    private HttpResponse<String> doPost(String servicePath, String entitySet, JsonNode body, String token) throws SapException
    {
        String url = m_system.getUrl() + servicePath + "/" + entitySet;
        String payload;
        try
        {
            payload = JSON.writeValueAsString(body);
        }
        catch (IOException e)
        {
            throw new SapException("Errore serializzazione JSON: " + e.getMessage(), e, false);
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
            .timeout(m_timeout)
            .header("Authorization", m_auth)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("x-csrf-token", token)
            .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
            .build();
        try
        {
            return m_http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
        catch (HttpTimeoutException e)
        {
            throw new SapException("Timeout in attesa della risposta di SAP dopo l'invio", e, true);
        }
        catch (java.net.ConnectException e)
        {
            // connessione mai stabilita: la richiesta non e' partita
            throw new SapException("Connessione a SAP non riuscita: " + e.getMessage(), e, false);
        }
        catch (IOException e)
        {
            throw new SapException("Errore di comunicazione dopo l'invio: " + e.getMessage(), e, true);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SapException("Interrotto durante l'invio", e, true);
        }
    }

    private String csrfToken(String servicePath, boolean forceRefresh) throws SapException
    {
        if (!forceRefresh && m_csrfByService.containsKey(servicePath))
            return m_csrfByService.get(servicePath);

        HttpRequest req = HttpRequest.newBuilder(URI.create(m_system.getUrl() + servicePath + "/"))
            .timeout(m_timeout)
            .header("Authorization", m_auth)
            .header("Accept", "application/json")
            .header("x-csrf-token", "Fetch")
            .GET()
            .build();
        try
        {
            HttpResponse<String> resp = m_http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200)
                throw new SapException(resp.statusCode(), "Lettura token CSRF fallita: " + errorText(resp));
            String token = resp.headers().firstValue("x-csrf-token").orElse(null);
            if (token == null || token.isEmpty())
                throw new SapException(resp.statusCode(), "SAP non ha restituito il token CSRF");
            m_csrfByService.put(servicePath, token);
            return token;
        }
        catch (IOException e)
        {
            throw new SapException("Errore di comunicazione (token CSRF): " + e.getMessage(), e, false);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new SapException("Interrotto", e, false);
        }
    }

    // ------------------------------------------------------------------------
    // errori
    // ------------------------------------------------------------------------

    private static JsonNode parse(String body) throws SapException
    {
        try
        {
            return JSON.readTree(body);
        }
        catch (IOException e)
        {
            throw new SapException("Risposta SAP non interpretabile: " + abbreviate(body, 300), e, false);
        }
    }

    /**
     * Estrae i messaggi dal formato errore OData V2:
     * {"error":{"code":..,"message":{"value":..},"innererror":{"errordetails":[{"code","message","severity"}]}}}
     */
    static String errorText(HttpResponse<String> resp)
    {
        String body = resp.body();
        Set<String> msgs = new LinkedHashSet<>();
        try
        {
            JsonNode err = JSON.readTree(body).path("error");
            String main = err.path("message").path("value").asText("");
            JsonNode details = err.path("innererror").path("errordetails");
            if (details.isArray())
            {
                for (JsonNode d : details)
                {
                    String code = d.path("code").asText("");
                    String msg = d.path("message").asText("");
                    // il messaggio generico del gateway non aggiunge informazioni
                    if (msg.isEmpty() || code.startsWith("/IWBEP/CX_MGW"))
                        continue;
                    String sev = d.path("severity").asText("");
                    msgs.add((sev.isEmpty() || "error".equalsIgnoreCase(sev) ? "" : "[" + sev + "] ")
                        + msg + (code.isEmpty() ? "" : " (" + code + ")"));
                }
            }
            if (msgs.isEmpty() && !main.isEmpty())
                msgs.add(main);
        }
        catch (IOException | RuntimeException ignore)
        {
            // non JSON (es. pagina HTML di errore 401/404)
        }
        String text = msgs.isEmpty() ? abbreviate(body == null ? "" : body.replaceAll("\\s+", " "), 300) : String.join(" | ", msgs);
        return "HTTP " + resp.statusCode() + ": " + text;
    }

    private static String abbreviate(String s, int max)
    {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
