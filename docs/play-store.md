# Juke TV bei Google Play veröffentlichen

## Store-Text
Kurzbeschreibung (max. 80 Zeichen):
> Ruhiger Startbildschirm für Android TV und Google TV mit Fotos, Uhr und Wetter.

Beschreibung:
> Juke TV ist ein übersichtlicher Startbildschirm für den Fernseher: große Uhr, deine Lieblings-Apps in einer Reihe oder Liste, schöne oder eigene Fotos als Hintergrund, Wetter, Nachtmodus und ein Schnellmenü. Komplett mit der Fernbedienung bedienbar, auf Deutsch, Englisch und Russisch. Keine Werbung, keine Konten.

## Was nur du erledigen kannst
1. Entwicklerkonto in der Play Console anlegen und dich verifizieren.
2. Upload-Schlüssel erzeugen (Java nötig) und gut aufbewahren:
   `keytool -genkeypair -v -keystore upload.jks -alias juke -keyalg RSA -keysize 2048 -validity 10000`
3. In GitHub unter Settings → Secrets and variables → Actions anlegen:
   `JUKE_KEYSTORE_BASE64` (PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("upload.jks"))`), `JUKE_KEYSTORE_PASSWORD`, `JUKE_KEY_ALIAS` (juke), `JUKE_KEY_PASSWORD`.
4. Die Datei `.github/workflows/play.yml` in GitHub anlegen (Add file → Create new file, Inhalt einfügen) und unter Actions „Build Play bundle“ starten. Heraus kommt die AAB-Datei.
5. Screenshots vom Fernseher (1920×1080): Startbildschirm, Einstellungen, Schnellmenü, Einführung.
6. Play Console: Datenschutz-Link (PRIVACY.md auf GitHub, vorher E-Mail eintragen), Formular „Datensicherheit“, Altersfreigabe, Foto-Zugriff begründen (eigene Hintergrundbilder).
7. Bei neuem privaten Konto: geschlossener Test mit mindestens 12 Testern über 14 Tage.

## Was die Play-Version anders macht
Kein eigener Updater, keine Firmen-Logos (die Apps zeigen ihre eigenen Symbole), keine Songtexte und kein Benachrichtigungs-Zugriff. Wetter von Open-Meteo ist in der kostenlosen Form nur für nicht kommerzielle Nutzung: Juke TV also ohne Werbung und ohne Preis anbieten.
