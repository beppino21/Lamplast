# Lamplast – Preparazione carico

Personalizzazione Lamplast del prodotto eOneSuite "Preparazione carico" (`eonesuite/carico`).
È un progetto cliente: vive fuori da eonesuite, per esempio in `C:\cc_eone\lamplast-carico`.

| Classe | Ruolo |
|---|---|
| `RisolutoreImballiLamplast` | imballo da ZIMBAL_3 (servizio `zsd_zimbal_3`) e tare da ZIMBAL_1/2: prima Cliente + Materiale, poi solo Materiale, **mai MARM**; tara mancante = imballo mancante |
| `RegoleLamplast` | un BPM per destinatario; il groupage si fa con più BPM nello stesso Viaggio |
| `ConfigurazioneLamplast` | file esterno `${catalina.base}/conf/lamplast-carico.properties`, **senza segreti** (modello in `src/main/resources`) |
| `ModuloCaricoLamplast` | assemblaggio: sceglie gli adattatori; TM è spento di default |
| `AvvioLamplast` | listener della webapp: legge la configurazione, prende il DataSource da JNDI, avvia il modulo |

## Build

1. Esegui `mvn clean install` dalla radice di eonesuite, che installa i JAR `it.eone.carico`.
2. Esegui `mvn clean install` in questo progetto.

## Webapp

Va creata con il toolset CaptainCasa, come `ewfserver`: war Jakarta, BOM `eclntjsfserver_jakarta-bom`,
`cc.version` dell'ambiente. Poi:

1. aggiungi la dipendenza `it.eone.lamplast:lamplast-carico`;
2. copia `webapp-frammenti/web.xml-frammento.xml` in `WEB-INF/web.xml` e `webapp-frammenti/context.xml` in
   `META-INF/`;
3. copia `src/main/resources/lamplast-carico.properties.esempio` in `${catalina.base}/conf/lamplast-carico.properties`
   e compila il file.
4. imposta nel `setenv` del Tomcat le variabili `EONE_S4_LAMPLAST_URL`, `_USER`, `_PASSWD` e `EONE_CARICO_WMS_APIKEY`:
   sono gli unici posti dove stanno URL, utente, password e chiave (R16).

Nei page bean il modulo si ottiene così:

```java
ModuloCaricoLamplast m = (ModuloCaricoLamplast) servletContext.getAttribute(AvvioLamplast.ATTR_MODULO);
```

## Documenti

In `docs/riferimenti` ci sono:

- il manuale dei cruscotti BPM R/3;
- i tracciati ZFCS_BPMK / BPMP / BPMN;
- il verbale dell'incontro RFID del 23/09/2025;
- il flusso outbound vendite.

## Aperti

- Il significato dello stato BPM 2, da chiarire con il manuale R/3.
- La conversione dell'unità d'ordine nell'unità dell'imballo (`meins`): oggi si dà per scontato KG.
