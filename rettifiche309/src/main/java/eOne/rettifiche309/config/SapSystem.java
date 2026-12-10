package eOne.rettifiche309.config;

import java.io.Serializable;

/** Un sistema S/4HANA Cloud raggiungibile con un communication user (Basic auth). */
public final class SapSystem implements Serializable
{
    private static final long serialVersionUID = 1L;

    private final String m_id;
    private final String m_name;
    private final String m_url;
    private final String m_user;
    private final String m_password;
    private final boolean m_productive;

    public SapSystem(String id, String name, String url, String user, String password, boolean productive)
    {
        m_id = id;
        m_name = name;
        m_url = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
        m_user = user;
        m_password = password;
        m_productive = productive;
    }

    public String getId() { return m_id; }
    public String getName() { return m_name; }
    /** Es. https://my123456-api.s4hana.cloud.sap (senza slash finale). */
    public String getUrl() { return m_url; }
    public String getUser() { return m_user; }
    public String getPassword() { return m_password; }
    public boolean isProductive() { return m_productive; }

    /** Descrizione per log e combobox (mai la password). */
    public String describe()
    {
        return m_id + " - " + m_name + (m_productive ? " [PRODUTTIVO]" : "") + " (" + m_url + ", utente " + m_user + ")";
    }
}
