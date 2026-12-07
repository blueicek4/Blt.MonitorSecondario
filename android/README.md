# Bluetech Display per Android

L'app del monitor cliente per i tablet Android: la pagina dell'Agent a schermo intero, come il
[Player](../player/README.md) su Windows. Al posto della pagina installata dal browser (PWA) non ha bisogno di HTTPS
per restare a schermo intero, tiene lo schermo acceso, non mostra barre né indirizzi e si riprende da sola se l'Agent
non risponde.

## Requisiti

- Android 8.0 o successivo, con Android System WebView (o Chrome) aggiornato.
- Il tablet nella **rete del personale**, mai in quella degli ospiti: deve raggiungere il PC dell'Agent
  (`http://<pc-dell-agent>:5080`).

## Installazione

1. Scarica `BluetechDisplay.apk` (artefatto `BluetechDisplayAndroid` della build) e aprilo sul tablet. Android chiede
   di consentire l'installazione da questa origine: si consente una volta, per il browser o il gestore file usato.
2. Al primo avvio si sceglie: **Collega all'Agent**, **Modalità demo, senza Agent** (sotto) o, solo se Android vede due
   schermi, **Schermi** (sui POS con due schermi lo schermo del monitor si sceglie anche senza rete). Per l'Agent: il suo **indirizzo**
   (`192.168.1.20`: senza `http://` viene aggiunto e, senza porta, vale la 5080 dell'Agent) e il **PIN del monitor**
   (almeno 4 cifre, solo cifre dalla 1.5.4), che protegge
   configurazione e uscita. **Il PIN lo sceglie chi installa**: non viene dall'Agent e l'Agent non lo conosce.
3. Lo schermo mostra il **codice di abbinamento**, sei cifre generate dall'Agent (valgono 8 minuti, poi ne arriva un
   altro): si scrive nel back office dell'Agent, in **Schermi**, scegliendo la cassa, per la copia di carta la stampante
   e, sui POS con due schermi, lo schermo del monitor (sotto). Il tablet passa da solo allo schermo del cliente e resta
   abbinato.
4. **Consigliato**: menu › "Scegli l'app della schermata Home" › Bluetech Display. Il tablet si accende direttamente sul
   monitor e il tasto Home ci torna. Per bloccarlo del tutto, Android ha anche il "Blocco app" (Fissa app) nelle
   impostazioni di sicurezza.

## Uso

| Azione | Come |
|---|---|
| Configurazione, ricarica, uscita | **cinque tocchi di fila nell'angolo in alto a sinistra**, poi il PIN. Dopo 5 PIN errati, 60 secondi di blocco |
| Cambiare l'Agent o il PIN | menu › Indirizzo dell'Agent e PIN |
| Vedere gli schermi e scegliere quello del monitor | menu › Schermi (con un solo schermo: "Schermo e dispositivo", senza scelta) |
| Trovare l'antenna NFC sullo schermo del monitor | menu › Trova l'NFC sullo schermo (sotto) |
| Accendere o spegnere la demo | menu › Modalità demo, senza Agent |
| Tornare alla schermata Home di prima | menu › Scegli l'app della schermata Home |
| Riavviare, tornare alla pagina iniziale, chiudere | la **notifica fissa** "Bluetech Display" nell'elenco delle notifiche: **Riavvia**, **Home**, **Chiudi** |

- **La notifica fissa** resta nell'elenco delle notifiche finché il monitor è aperto, senza suoni né banner:
  - **Riavvia** chiude il monitor e lo riapre da capo sul suo schermo;
  - **Home** chiude i dialoghi aperti e ricarica la pagina iniziale (l'attesa del cliente, o la demo da capo);
  - **Chiudi** chiude il monitor e toglie la notifica. Si riapre dall'icona e, con due schermi, alla prossima accensione.

  I pulsanti non chiedono il PIN: chi usa la cassa può chiudere il monitor. Da Android 13 la notifica
  compare solo se al primo avvio si consente "Notifiche"; senza, il monitor si chiude dal menu › Esci dall'app.

- **Schermo intero e sempre acceso** mentre l'app è aperta; le barre di sistema compaiono solo scorrendo dal bordo.
- Il tasto Indietro non esce. Si aprono solo le pagine dell'Agent: un link verso un altro sito non si apre.
- Se l'Agent non risponde: "Mi ricollego alla cassa…" e un nuovo tentativo dopo 5 secondi, poi fino a 60.
- La copia di carta: il tablet è touch, quindi con una stampante assegnata in Schermi compare il pulsante "Voglio la
  copia di carta" sotto il QR dello scontrino digitale.
- HTTPS: con un certificato valido per il tablet funziona; con il certificato generato dall'Agent il tablet non si
  fida e l'app lo dice (mai accettato in silenzio). Nella rete del locale si usa `http://`.

## POS con due schermi

Sui POS Android con un secondo schermo rivolto al cliente (per esempio il Nebullar Gemini 1 SE) la cassa, cioè il
Menu App, resta sullo schermo principale e il monitor va su quello del cliente. Serve Android 10 o successivo, che tiene
attive le due app insieme, una per schermo. Su Android non si "estende" lo schermo come su Windows: uno schermo senza
un'app sua mostra una copia del principale (per questo il Menu App compare su tutti e due), e sono le app ad aprirsi su
uno schermo preciso.

1. Installa e configura come sopra, poi menu › **Schermi**. Elenca gli schermi che Android vede (numero, nome,
   risoluzione, acceso o spento, dove c'è il monitor) e qualche dato del dispositivo: versione di Android, NFC (se c'è,
   se l'app può fare da etichetta, dove l'ha trovato la ricerca), Play Store, servizi Google, Nexi POS. Scegli lo schermo del cliente e tocca **Usa questo schermo**: il monitor si riapre
   là. La scelta c'è solo se Android vede due schermi: con uno solo la voce diventa **Schermo e dispositivo** e mostra
   gli stessi dati senza niente da scegliere. Vuol dire che Android non vede il secondo schermo come schermo a sé (lo
   copia a livello hardware): serve un'impostazione del produttore, di solito "Estendi" invece di "Duplica".
2. Quando lo chiede, consenti **Mostra sopra altre app**: serve solo perché il monitor si riapra da solo
   all'accensione e dopo un aggiornamento, perché Android non lascia partire una schermata in background senza questo
   permesso. Il monitor non disegna niente sopra le altre app. Se il POS ha un suo gestore dell'avvio automatico, va
   consentito anche lì.
3. **Non** sceglierla come app della schermata Home: sul POS la Home resta quella di Android, altrimenti il tasto Home
   aprirebbe il monitor sullo schermo della cassa.

In questo modo:

- Il monitor non diventa mai la finestra attiva. Un tocco del cliente non toglie la tastiera né il lettore di codici a
  barre (che scrive come una tastiera) al Menu App.
- La pagina non riceve i tocchi, come con lo schermo di vetro del [Player](../player/README.md): un tocco semplice
  diventa un clic solo sul pulsante "Voglio la copia di carta". Niente scorrimenti, tocchi lunghi o pizzichi.
- Lo schermo si riconosce dal nome: i numeri Android li assegna a ogni avvio. Se il nome cambia (un aggiornamento del
  sistema) il monitor va sul primo schermo secondario che c'è; se non ce n'è nessuno all'accensione, non si apre (mai
  sopra la cassa). La scelta "Schermo 0 · principale" riporta il monitor come su un tablet.
- Se lo schermo del cliente è **virtuale**, nell'attesa le foto cambiano con un taglio netto, senza dissolvenza e senza
  zoom lento (dalla 1.5.2). È il caso del Nebullar: il suo "SecondDisplay" lo crea il sistema e lo porta al display del
  cliente via USB, comprimendolo. Le dissolvenze a tutto schermo arrivavano rovinate, a blocchi, e peggioravano a ogni
  giro. In **Schermi** lo schermo virtuale ha la riga "Virtuale" e il back office dell'Agent lo segnala nella scheda
  dello schermo. Collegando il cavo USB di debug il display del cliente del Nebullar si blocca: le prove sul display
  vanno fatte a cavo scollegato, e adb si usa via rete (`adb tcpip 5555`, poi `adb connect <IP>:5555`).
- Il monitor non compare tra le app recenti, così dalla cassa non lo si chiude per sbaglio. Configurazione e uscita
  restano i cinque tocchi nell'angolo in alto a sinistra dello schermo del cliente, poi il PIN.
- Sullo schermo del cliente Android non apre la tastiera (né lì né sulla cassa): dalla 1.5.4 i dialoghi del PIN e della
  configurazione hanno un **tastierino** con le cifre, la cancellazione (tenuta premuta svuota il campo) e, per
  l'indirizzo dell'Agent, il punto. Si tocca il campo da scrivere, poi i tasti. L'indirizzo si scrive senza porta
  (`192.168.1.20`, la 5080 si aggiunge da sola); per una porta diversa serve una tastiera, cioè il monitor sullo schermo
  principale. Per questo i PIN nuovi sono di sole cifre. Un PIN di prima con lettere funziona ancora con una tastiera:
  se il monitor è già sullo schermo del cliente, dal back office si sceglie "Schermo principale", si cambia il PIN con
  la tastiera di Android e si torna a "Secondo schermo".

### Lo schermo scelto dal back office

Lo schermo del monitor si può scegliere anche dall'Agent, senza toccare il POS: back office › **Schermi** › lo schermo
(o già all'abbinamento) › "Sul POS Android con due schermi". Serve il tecnico.

| Scelta | Cosa fa l'app |
|---|---|
| Lo sceglie il dispositivo (di serie) | niente: vale la scelta fatta sul POS in menu › Schermi |
| Schermo principale | il monitor torna sullo schermo principale, come su un tablet |
| Secondo schermo, del cliente | il monitor va sul primo schermo secondario (o su quello già scelto in menu › Schermi) |

- L'app la riceve a ogni collegamento con l'Agent e si sposta subito, una volta sola: se Android non apre il monitor
  sull'altro schermo, resta dov'è e non riprova.
- Dopo, l'app dice all'Agent quanti schermi vede e dov'è il monitor: il back office lo scrive sotto la scelta. Con
  "Secondo schermo" e un solo schermo visto da Android, il monitor resta sul principale e il back office lo dice.
- Finché la sceglie l'Agent, in menu › Schermi dell'app non si cambia (all'Agent collegato tornerebbe subito com'era):
  lo dice e indica come riprenderla ("Lo sceglie il dispositivo" nel back office). Cambiando indirizzo dell'Agent la
  scelta del vecchio Agent si dimentica.
- La pagina dell'Agent parla con l'app solo per questo (`window.BluetechDisplayApp.useScreen`): l'app accetta la
  chiamata solo dalla pagina dell'Agent configurato, mai nella demo.

## Dov'è l'NFC dello schermo (per lo scontrino via NFC)

Lo scontrino digitale potrà passare anche via NFC: il cliente avvicina il telefono allo schermo e gli si apre il link
del PDF, come con un adesivo NFC (Android e iPhone lo aprono senza app). Per invitarlo ad avvicinare il telefono nel punto
giusto serve sapere dov'è l'antenna, e Android quasi mai lo dice (solo da Android 14, e pochi produttori lo compilano;
sul Nebullar l'antenna è nel display del cliente). Dalla 1.5.3 l'app la cerca; il passaggio dello scontrino arriva dopo.

1. Menu › **Trova l'NFC sullo schermo**. Prima controlla che Android abbia l'NFC, che sia acceso e che lasci alle app
   fare da etichetta NFC (HCE); se manca qualcosa lo dice e non parte.
2. Serve un telefono Android sbloccato, con l'NFC acceso. Sullo schermo del monitor si illuminano dei riquadri uno alla
   volta (4 × 3 in orizzontale, 3 × 4 in verticale, a serpentina), 3 secondi l'uno: si appoggia il telefono con il dorso
   sul riquadro illuminato e lo si segue. Il primo secondo su ogni riquadro serve a spostarsi e non conta. Dura circa 50
   secondi (prima 12 secondi di istruzioni, in cui si può già provare il telefono), non serve toccare lo schermo; il
   riquadro diventa verde dove il telefono si legge. In basso, piccola, la diagnostica (dalla 1.5.5): se Android ha
   attivato l'etichetta, quante richieste ha fatto il telefono (con l'ultima e la risposta) e quante volte si è
   allontanato. Se il telefono legge qualcosa ma le richieste restano a zero, quello che legge non è l'etichetta
   dell'app: un adesivo NFC nel display, o un lettore che Android non gestisce. Durante la ricerca l'etichetta
   dell'app ha la precedenza su altre app del POS che rispondono allo stesso modo.
3. Intanto il POS fa da etichetta NFC: il telefono la legge e il POS sa in quel momento quale riquadro era acceso. Ogni
   riquadro si controlla una ventina di volte: quanto più spesso il telefono si legge lì, tanto più pesa. Il punto è la
   media pesata dei riquadri letti, così un riquadro al bordo del campo, letto a tratti, lo sposta di poco. Nell'etichetta
   c'è anche il numero del riquadro ("NFC letto sul riquadro 5 di 12"): un testo, non un link, così sul telefono non si apre
   niente; i telefoni che mostrano le etichette (o un'app come NFC Tools) lo fanno vedere.
4. Alla fine il punto resta disegnato con un cerchio e un dialogo, dalla parte opposta, chiede **Salva**, **Rifai** o
   **Annulla**. Se il telefono si legge su più di un terzo dei riquadri il punto è solo indicativo: conviene rifare
   tenendo il telefono un po' staccato dal vetro. Se non si legge da nessuna parte, l'antenna può essere nella cornice o
   nella base: **Fuori dallo schermo** e si sceglie il lato.
5. Per interrompere: cinque tocchi nell'angolo in alto a sinistra, o **Home** nella notifica. Durante la ricerca la
   pagina non riceve tocchi (il telefono appoggiato al vetro può sembrarne uno).

- Il punto vale per lo schermo e il verso in cui è stato cercato: se il monitor va su un altro schermo, o lo schermo si
  gira, va cercato di nuovo. Menu › Schermi dice se c'è ("Antenna sullo schermo del monitor").
- La precisione dipende anche dal telefono usato: l'antenna NFC dei telefoni è in punti diversi del dorso (vicino alle
  fotocamere o al centro), qualche centimetro di differenza. Il cerchio copre almeno mezzo riquadro.
- L'app manda all'Agent lo stato dell'NFC e il punto trovato: il back office lo scrive nella scheda dello schermo, sotto
  "Sul POS Android con due schermi".
- **Nexi**: l'etichetta NFC dell'app è spenta di serie e si accende solo durante la ricerca (dopo, solo mentre lo scontrino
  è sullo schermo). È registrata come "altro", non come pagamento: non cambia l'app di pagamento predefinita. Le app che
  leggono le carte con la modalità lettore di Android, come fanno di norma i SoftPOS, spengono l'emulazione mentre leggono;
  per Nexi va comunque verificato sul POS. La ricerca non va fatta durante un pagamento.

## Modalità demo

Il monitor con un conto di esempio, senza Agent e senza rete: per mostrarlo a un cliente, in showroom, o per provare un
POS con due schermi prima di avere un PC con l'Agent. Gira in giro continuo: l'attesa con la vetrina, il conto battuto
riga per riga, il pagamento con il QR, il Grazie e lo scontrino digitale con il pulsante della copia di carta (che finge
di stampare). Il QR è finto (porta a example.com) e sullo scontrino c'è "Prova · QR finto".

- Si accende al primo avvio o dal menu (cinque tocchi nell'angolo), e si spegne dal menu. Salvare l'indirizzo
  dell'Agent la spegne.
- Finché non c'è un PIN (solo demo, mai collegata a un Agent) il menu si apre senza chiederlo: non c'è niente da
  proteggere. Con il PIN impostato, lo chiede come sempre.
- Con due schermi la demo va sullo schermo scelto in Schermi e si comporta come il monitor vero: niente focus, solo il
  pulsante della copia al tocco, riapertura all'accensione.
- È la pagina del cliente di questo stesso commit, esportata dall'Agent (`--esporta-demo`) negli asset dell'APK durante
  la build, con il suo tema e i font: quello che si vede è il monitor vero, non una copia da tenere allineata.
- La vetrina ha i quattro modi di una slide: un'immagine con le sue scritte (l'aperitivo), due promozioni con la foto
  (pizza e caffè), una di solo testo e una con il QR. Le immagini sono illustrazioni nostre, senza diritti di terzi
  (`agent/Bluetech.Display.Agent/Server/demo`, con i sorgenti per rifarle o sostituirle con foto vere).

## Firma e aggiornamenti

La build firma l'APK con la chiave nei segreti del repository (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
`ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`). Con la stessa chiave ogni nuova versione si installa sopra la vecchia e
l'abbinamento resta. **Finché i segreti non ci sono** l'APK è firmato con una chiave di prova diversa a ogni build: va
bene per provarlo, ma per aggiornarlo bisogna prima disinstallare la versione vecchia (e riabbinare il tablet).
Se Android dice "App non installata" sopra una versione già presente, quasi sempre è questo: firma diversa.

Per creare la chiave, una volta, su un PC con Java (la si conserva come una password: chi la ha può firmare
aggiornamenti dell'app):

```bat
keytool -genkeypair -v -keystore bluetech-display.keystore -alias bluetech -keyalg RSA -keysize 2048 -validity 10000
certutil -encode bluetech-display.keystore keystore.b64
```

Poi in GitHub › Settings › Secrets and variables › Actions: il contenuto di `keystore.b64` senza le righe
`-----BEGIN/END CERTIFICATE-----` in `ANDROID_KEYSTORE_BASE64`, le due password e l'alias negli altri tre.

## Compilazione

Serve l'SDK Android (la build gira su GitHub Actions, job `android`):

```bash
gradle -p android assembleRelease   # Gradle 8.9, JDK 17
```
