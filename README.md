# XBulkLoaderAndroid

Android-App (APK), mit der sich alle Bilder und Videos eines X-Accounts im Bulk herunterladen lassen.

Die App wird **ohne Gradle und ohne Android Studio** gebaut: nur Java-Quellen, XML-Ressourcen und ein
Werkzeugkasten, der lokal heruntergeladen wird.

## Funktionen

- Eingabe eines Benutzernamens (mit oder ohne `@`)
- Drei Zugriffsarten (siehe unten), wählbar in der App
- Qualität wählbar: Original, Ultra (4096 px), Groß, Mittel, Klein
- Fotos, Videos und GIFs; bei Videos wird die beste mp4-Variante gewählt
- Paginierung über alle verfügbaren Seiten, Duplikate werden nur einmal geladen
- Bereits vorhandene Dateien werden übersprungen (erneutes Starten ist sicher)
- Wiederholung bei Netzwerkfehlern, Abbruch-Knopf
- Speicherort: `Download/XBulkLoader/<Benutzername>/`
  - Android 10+: MediaStore (keine Speicherberechtigung nötig)
  - Android 8/9: direkter Dateizugriff (Berechtigung wird abgefragt)
- Dateinamen: `<user>_<yyyymmdd>_<tweetId>_<mediaKey>.<ext>`

## Zugriffsarten

| Modus | Zugang | Hinweis |
|---|---|---|
| **API v2 (Bearer-Token)** | offizielle X API v2, App-Bearer-Token | Kostenpflichtig (pay-per-use). Siehe Kosten unten. |
| **API v1.1 (OAuth 1.0a)** | offizielle X API v1.1, Konsumenten- und Access-Token | Vier Felder: API Key, API Secret, Access Token, Token Secret. Verfügbarkeit für neue Apps bitte in der Developer Console prüfen. |
| **Experimentell (ohne Schlüssel)** | undokumentierte Syndication-Seite von X | Kein Schlüssel nötig. Nur die neuesten Tweets, keine Paginierung. Kann jederzeit ausfallen. Rechtlich nicht abgesichert. |

### Kosten der offiziellen API (Stand Dezember 2026)

Laut Drittquellen (u. a. outstand.so, social-sdk.dev; die offizielle Preisseite war im Build nicht abrufbar):

- Es gibt für neue Entwickler **kein Free-Tier** mehr; die API wird pay-per-use mit vorab gekauften Credits abgerechnet.
- Post lesen: ca. 0,005 $ pro Post; Profil lesen: ca. 0,01 $ pro Profil.
- Ein Account mit 3.000 Posts kostet damit grob 15 $.
- Einmalige Startguthaben für neue Konten sind laut Quellen möglich, aber nicht garantiert.

Vor dem Start bitte die aktuellen Preise in der X Developer Console prüfen.

## Zugangsdaten

Die Zugangsdaten werden **unverschlüsselt** in den SharedPreferences der App gespeichert
(nur auf dem Gerät, im privaten App-Verzeichnis). Für eine persönliche Nutzung ist das vertretbar,
für Geräte, die andere nutzen, nicht.

## Projektstruktur

```
app/src/main/
  AndroidManifest.xml
  java/de/cloudjah86/xbulkloader/
    MainActivity.java          UI (einzige Android-abhängige Oberfläche zusammen mit storage/)
    model/                     MediaItem, XUser, Quality           (Android-frei)
    api/                       Zugriffe, URLs, OAuth 1.0a          (Android-frei)
      v2/ v1/ syndication/     Parser für die drei Antwortformate
    net/                       HTTP-Abstraktion + HttpURLConnection
    download/                  Dateinamen, Downloader, Ablauf      (Android-frei)
    storage/MediaStoreSink.java  Speicherung über MediaStore / Dateien
  res/                         Layout, Strings (deutsch), Icons
tests/
  run-tests.sh                 Desktop-Tests (ohne Android-SDK)
  java/...                     Testfälle + Fake-HTTP
  fixtures/                    JSON-Beispielantworten
  lib/jsonjava/                vendored org.json (Apache-2.0, LICENSE beiliegend)
tools/
  setup-toolchain.sh           lädt JDK, aapt2, android.jar, d8, apksigner, ecj
  build.sh                     baut die signierte APK
  zipalign.py                  Ausrichtung ohne Google-zipalign
```

## Bauen

```bash
./tools/setup-toolchain.sh   # einmalig: Werkzeuge nach tools/toolchain/ laden
./tools/build.sh             # erzeugt app/build/offline/apk/xbulkloader-debug.apk
```

Die APK ist mit dem Debug-Schlüssel signiert (`minSdk 26`, `targetSdk 34`).

## Tests

```bash
./tests/run-tests.sh
```

Die Tests laufen auf dem Desktop-JVM. Sie prüfen Parser, URL-Logik, OAuth-1.0a-Signatur
(gegen das offizielle Referenzbeispiel), Paginierung, Fehlerpfade und den Download-Ablauf
mit gefälschten HTTP-Antworten.

**Nicht getestet:** die echten X-Endpunkte (der Build-Host hat keinen Zugriff auf X) sowie die
Android-Oberfläche auf einem Gerät. Die Antwortformate stammen aus Dokumentation und Fixtures.

## Bekannte Grenzen

- Der Download läuft im Vordergrund der App. Bei sehr großen Accounts sollte die App geöffnet bleiben
  (der Bildschirm bleibt während des Laufs an). Ein Foreground-Service wäre der nächste Schritt.
- Bei Rate-Limits (HTTP 429) bricht der Lauf mit einer Meldung ab; ein erneuter Start setzt die
  bereits geladenen Dateien fort.
- Im experimentellen Modus gibt es nur die neuesten Tweets.
