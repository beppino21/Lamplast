# Lamplast – Preparazione carico

Webapp e personalizzazione Lamplast del prodotto eOneSuite "Preparazione carico" (`eonesuite/carico`).
È un progetto cliente: vive fuori da eonesuite, per esempio in `C:\cc_eone\lamplast-carico`.

È la **webapp Lamplast**: monta le schermate e la cornice standard del jar `carico-ui` (cruscotto, Gestione
Viaggi, pagina principale, menu, login) e ci mette gli adattatori Lamplast. Pagine sostituite: nessuna (R27).

| Classe | Ruolo |
|---|---|
| `RisolutoreImballiLamplast` | imballo da ZIMBAL_3 (servizio `zsd_zimbal_3`) e tare da ZIMBAL_1/2: prima Cliente + Materiale, poi solo Materiale, **mai MARM**; tara mancante = imballo mancante |
| `RegoleLamplast` | un BPM per destinatario; il groupage si fa con più BPM nello stesso Viaggio |
| `ModuloCaricoLamplast` | assemblaggio: connettore S/4, imballi ZIMBAL, regole, servizi del nucleo |
| `AvvioLamplast` | avvio della webapp: estende `AvvioWebCarico` di `carico-ui` (configurazione, database, login) e registra il servizio delle API del magazzino |

## Build

1. `mvn clean install` dalla radice di eonesuite, che installa i JAR `it.eone.carico` e `it.eone:eone-web`.
2. `mvn clean install` in questo progetto: produce `target/lamplast-carico.war`.

## Avvio sul PC di sviluppo

1. Database: lo stesso schema `carico_core` della webapp standard (script in `carico-core`). Le due webapp
   sullo stesso database vedono gli stessi Viaggi: in sviluppo va bene, in esercizio c'è solo questa.
2. Configurazione: copiare `lamplast-carico.properties.esempio` in `C:\eone\carico\lamplast-carico.properties`.
3. Segreti in `setenv.bat` (R16):
   ```
   set "LAMPLAST_CARICO_DB_PASSWORD=..."
   rem le stesse EONE_S4_S4DEV_* di carico-web, se sap.sistema=S4DEV
   rem facoltativa: set "EONE_CARICO_WMS_APIKEY=..."   (API per FCS)
   ```
4. Deploy nello stesso Tomcat con `deploy_lamplast_carico.bat` (il Deploy del Toolset, per questo progetto, non
   copia ancora la build Maven), poi `http://localhost:<porta>/lamplast-carico/`.

Le pagine non si vedono nel Toolset da questo progetto: sono quelle standard del jar `carico-ui` e si aprono dal
progetto `carico-web`. Qui compariranno solo le pagine che Lamplast sostituisce (stesso nome in `src/main/resources`).

Gli imballi si leggono da ZIMBAL sul tenant: cliente e materiale senza zeri iniziali, quantità per collo e
numerosità maggiori di zero, tare in ZIMBAL_1 (collo) e ZIMBAL_2 (bancale). Le tare restano in memoria: dopo una
modifica di ZIMBAL_1/2 ricaricare la webapp.

## Documenti

In `docs/riferimenti` ci sono:

- il manuale dei cruscotti BPM R/3;
- i tracciati ZFCS_BPMK / BPMP / BPMN;
- il verbale dell'incontro RFID del 23/09/2025;
- il flusso outbound vendite.

## Aperti

- ~~Il significato dello stato BPM 2~~ chiarito il 7/12 dal manuale: "BPM da preparare".
- La `societa` delle API del magazzino sta ancora nel `web.xml` (init-param), non nel file di configurazione.
- La conversione dell'unità d'ordine nell'unità dell'imballo (`meins`): oggi si dà per scontato KG.
