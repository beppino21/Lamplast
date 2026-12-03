# Lamplast – Preparazione carico

Personalizzazione Lamplast del prodotto eOneSuite "Preparazione carico" (`eonesuite/carico`).
È un progetto cliente: vive fuori da eonesuite, per esempio in `C:\cc_eone\lamplast-carico`.

| Classe | Ruolo |
|---|---|
| `RisolutoreImballiLamplast` | imballo da tabella custom: prima Cliente + Materiale, poi solo Materiale, **mai MARM** |
| `RegoleLamplast` | un BPM per destinatario; il groupage si fa con più BPM nello stesso Viaggio |
| `ConfigurazioneLamplast` | file esterno `${catalina.base}/conf/eone-carico.properties` (modello in `src/main/resources`) |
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
3. copia `src/main/resources/eone-carico.properties.esempio` in `${catalina.base}/conf/eone-carico.properties`
   e compila il file. **Non va in Git.**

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
- Il nome reale del Custom Business Object degli imballi e dei suoi campi. Sono configurabili nel properties.
