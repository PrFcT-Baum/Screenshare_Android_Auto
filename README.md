# Parkkino – Video in Android Auto beim Parken

Kleine Android-App mit Kacheln für YouTube, Netflix, Prime Video, Disney+, Twitch, ARD, ZDF und Joyn
sowie einem Adressfeld für beliebige Webseiten. Die Dienste laufen als Webseite in einem
Vollbild-Browser auf dem Autodisplay. Außerdem lässt sich der Handybildschirm ins Auto spiegeln.

## Voraussetzungen

- Handy mit **Android 15 oder neuer** (erst ab da zeigt Android Auto Parked Apps an)
- Aktuelle Android-Auto-Version, Internet über das Handy

## Installation

1. APK auf das Handy kopieren und installieren („Unbekannte Apps installieren“ erlauben).
2. In den Einstellungen von Android Auto mehrfach auf **Version** tippen, bis der Entwicklermodus aktiv ist.
3. Dreipunktmenü → **Entwicklereinstellungen** → **Unbekannte Quellen** einschalten.
4. Unter **Startbildschirm anpassen** prüfen, ob „Parkkino“ angehakt ist.
5. Handy neu mit dem Auto verbinden und Parkkino im Stand öffnen.

Tipp: Parkkino zuerst **auf dem Handy** öffnen und dort anmelden. Die Anmeldung gilt auch im Auto.

## Bedienung

- **Anmeldung:** bleibt dauerhaft gespeichert, auch nach Neustart und Update. Nur wenn der Dienst sie
  selbst ablaufen lässt oder die App deinstalliert wird, ist eine neue Anmeldung nötig.
- **Weiterfahren und wieder parken:** Die offene Seite bleibt erhalten, solange Android die App nicht
  aus dem Speicher entfernt.
- **Desktop-Ansicht / Mobile Ansicht:** umschalten, wenn ein Dienst nicht abspielt. Die Wahl wird je
  Dienst gemerkt.
- **Handy spiegeln:** Kachel im Auto antippen und auf dem entsperrten Handy zustimmen. Bedient wird
  auf dem Handy, es bleibt dabei an. Tippen auf das Bild blendet die Leiste aus. Beim Sperren des
  Handys endet die Spiegelung.

## Grenzen

- **Nur im Stand:** Wann Parked Apps nutzbar sind, entscheiden Android Auto und das Auto. Die App
  umgeht diese Sperre nicht und pausiert die Wiedergabe, sobald sie verdeckt wird.
  Gibt Android Auto sie wieder frei, läuft das Video automatisch weiter.
- **Netflix, Prime Video, Disney+:** benötigen DRM (Widevine). Ob und in welcher Auflösung sie im
  eingebetteten Browser abspielen, bestimmt der Anbieter. Er kann das jederzeit sperren. Beim
  Spiegeln bleiben ihre Apps schwarz, weil sie die Bildschirmaufnahme sperren.
- **Google-Anmeldung:** Google kann Logins in eingebetteten Browsern ablehnen. YouTube geht auch ohne.
- **Nicht für den Play Store:** Die App ist als „Spiel“ deklariert, weil Android Auto bei frei
  installierbaren Parked Apps nur diese Kategorie unterstützt.

## Selbst bauen

JDK 17+ und Android SDK 35:

    ./gradlew assembleRelease

Ergebnis: `app/build/outputs/apk/release/app-release.apk`, signiert mit dem Debug-Schlüssel des
jeweiligen Rechners. Stammt ein Update von einem anderen Rechner, muss die alte Version vorher
deinstalliert werden.
