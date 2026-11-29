<h1 align="center">FidelityCard</h1>

<p align="center">
  App Android per tenere le carte fedeltà nel telefono: scansioni il codice a barre una volta e lo mostri alla cassa.<br>
  <a href="#english">English below</a>
</p>

---

## Italiano

### Cosa fa
- **Scansiona** il codice a barre della carta con la fotocamera
- **Da immagine**: legge il codice da una foto della galleria, da un'immagine condivisa da un'altra app (*Condividi → FidelityCard*) o trascinata sull'app (drag & drop)
- **Inserimento a mano** con il pulsante **+**: nome del negozio, numero e tipo di codice
- Codici supportati: EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, ITF, Codabar, QR Code, Data Matrix, PDF417, Aztec
- Alla cassa la carta si apre a schermo intero su sfondo bianco con la **luminosità al massimo**, così il lettore la legge al primo colpo
- Un **colore** per ogni carta, per riconoscerle a colpo d'occhio
- **Backup**: dal menu **⋮** salvi tutte le carte in un file JSON e le ripristini sullo stesso telefono o su uno nuovo (le carte già presenti non vengono duplicate)
- Interfaccia in **italiano e inglese**: segue la lingua del telefono, si cambia dal pulsante 🌐
- **Informazioni su FidelityCard** nel menu **⋮**: versione, autore, licenza e link al progetto

### Requisiti
Android 7.0 o successivo.

### Compilare dal sorgente
Serve Android Studio (o JDK 17 e Android SDK).

```bat
gradlew.bat assembleDebug     :: crea app\build\outputs\apk\debug\app-debug.apk
gradlew.bat installDebug      :: la installa sul telefono collegato via USB
```

### Privacy
FidelityCard non usa Internet: non ha nemmeno il permesso per farlo. Le carte restano sul telefono; la fotocamera serve solo per la scansione. Il file di backup lo crei tu e resta dove decidi di salvarlo.

### Licenza
[MIT](LICENSE) © Mauro Corboli

---

## English

### What it does
- **Scan** the card's barcode with the camera
- **From image**: reads the barcode from a gallery photo, from an image shared by another app (*Share → FidelityCard*) or dragged onto the app (drag & drop)
- **Manual entry** with the **+** button: store name, number and barcode type
- Supported codes: EAN-13, EAN-8, UPC-A, UPC-E, Code 128, Code 39, Code 93, ITF, Codabar, QR Code, Data Matrix, PDF417, Aztec
- At the checkout the card opens full screen on a white background with **maximum brightness**, so the scanner reads it on the first try
- A **colour** for each card, to recognise them at a glance
- **Backup**: from the **⋮** menu save all cards to a JSON file and restore them on the same phone or a new one (cards already present are not duplicated)
- **Italian and English** interface: follows the phone language, switch it from the 🌐 button
- **About FidelityCard** in the **⋮** menu: version, author, license and project link

### Requirements
Android 7.0 or later.

### Building from source
You need Android Studio (or JDK 17 and the Android SDK).

```bat
gradlew.bat assembleDebug     :: builds app\build\outputs\apk\debug\app-debug.apk
gradlew.bat installDebug      :: installs it on the phone connected via USB
```

### Privacy
FidelityCard does not use the Internet: it doesn't even have the permission to. Cards stay on the phone; the camera is only used for scanning. You create the backup file yourself and it stays wherever you save it.

### License
[MIT](LICENSE) © Mauro Corboli
