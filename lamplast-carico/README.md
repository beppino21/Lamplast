# Lamplast – Preparazione carico

Webapp e personalizzazione Lamplast del prodotto eOneSuite "Preparazione carico" (`eonesuite/carico`).
È un progetto cliente: vive fuori da eonesuite, per esempio in `C:\cc_eone\lamplast-carico`.

È la **webapp Lamplast**, costruita **sopra** la webapp standard `carico-web` (overlay Maven del war): Maven
fonde i due strati e, dove un file c'è in entrambi, vince quello di Lamplast. Qui ci sono solo gli adattatori
Lamplast, l'avvio, il `web.xml` e le pagine sostituite (R27).

| Pagina sostituita | Perché |
|---|---|
| `Menu.xml` | prova dell'overlay (9/12): titolo "Lamplast – …" |

**Si sostituiscono pezzi interi, non si modifica lo standard dall'interno:** una classe Java con lo stesso nome e
pacchetto di una standard la rimpiazzerebbe, ed è vietato (sarebbe una modifica). Serve un comportamento diverso
nel nucleo? Si chiede un punto di estensione (interfaccia) nello standard.

| Classe | Ruolo |
|---|---|
| `RisolutoreImballiLamplast` | imballo da ZIMBAL_3 (servizio `zsd_zimbal_3`) e tare da ZIMBAL_1/2: prima Cliente + Materiale, poi solo Materiale, **mai MARM**; tara mancante = imballo mancante |
| `RegoleLamplast` | un BPM per destinatario; il groupage si fa con più BPM nello stesso Viaggio |
| `ModuloCaricoLamplast` | assemblaggio: connettore S/4, imballi ZIMBAL, regole, servizi del nucleo |
| `AvvioLamplast` | avvio della webapp: estende `AvvioWebCarico` di `carico-ui` (configurazione, database, login) e registra il servizio delle API del magazzino |

## Build

1. `mvn clean install` dalla radice di eonesuite, che installa i JAR `it.eone.carico`, `it.eone:eone-web` e il
   war `carico-web` (lo strato standard).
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
4. Il Tomcat è quello del **Toolset Lamplast** (`C:\CC_20260331_lamplast\server\tomcat`), dedicato alle
   applicazioni Lamplast: il prodotto (eOneSuite) gira nel suo, e i due comunicano solo tramite `.m2`. I segreti
   del punto 3 vanno nel `setenv.bat` di questo Tomcat. In sviluppo entrambi usano la porta 50000 (standard
   CaptainCasa): uno acceso per volta.
5. Deploy a Tomcat fermo con `deploy_lamplast_carico.bat` (il Deploy del Toolset, per questo progetto, non copia
   la build Maven), poi avvio e `http://localhost:50000/lamplast-carico/`.

Versioni CaptainCasa: il war porta il runtime 20261019 (lo stesso di `carico-web`, su cui è costruito
l'overlay), anche se il Toolset Lamplast è 20260331. A runtime conta solo il war. Il painter 20260331 sulle
pagine sostituite va controllato; se dà problemi, si aggiorna il Toolset Lamplast. Non si abbassa la versione
del war: le classi delle pagine standard sono compilate per la 20261019.

Nel Toolset questo progetto mostra solo le pagine sostituite. Per sostituirne un'altra: copiarla da
`carico-web/src/main/resources` nello stesso percorso qui, poi modificarla. Le pagine standard si guardano dal
progetto `carico-web`; il risultato fuso è in `target/lamplast-carico` (solo da guardare).

Gli imballi si leggono da ZIMBAL sul tenant: cliente e materiale senza zeri iniziali, quantità per collo e
numerosità maggiori di zero, tare in ZIMBAL_1 (collo) e ZIMBAL_2 (bancale). Le tare restano in memoria: dopo una
modifica di ZIMBAL_1/2 ricaricare la webapp.

## Stampe

`src/main/resources/carico/stampe/stampe.properties` e `logo_lamplast.jpg` sostituiscono la versione neutra della
suite: intestazione e piede come il listino, righe dell'etichetta come l'etichetta di R/3, firme e controlli del
modulo di prelievo (Syntegum, umidita'). Si modificano qui, senza toccare la suite.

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
