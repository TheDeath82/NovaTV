# NovaTV 2.11.0 – IPTV-App mit direktem IPTV-Zugang (wie TiviMate) oder eigenem Wartungsserver

Repository: <https://github.com/TheDeath82/NovaTV>

NovaTV ist eine eigenständige Android-IPTV-App (APK, kein PWA) auf Basis der Xtream-Codes-API.
Sie übernimmt den direkten Zugang mit einmaliger Eingabe der Zugangsdaten von **TiviMate** und die
Geräte-Bindung per MAC-Adresse von **Smart IPTV** – ohne Code oder Grafiken dieser Apps zu kopieren.

**Neu in 2.11.0:** Die App spricht jetzt **elf Sprachen**: Deutsch, Englisch, Spanisch, Türkisch, Französisch, Italienisch, Portugiesisch, Polnisch, Russisch, Niederländisch und Griechisch. In **Konto → Darstellung & Sprache** wählt man die Sprache (oder Systemsprache; nicht unterstützte Systemsprachen werden Englisch). Alle Texte liegen in einer gemeinsamen Tabelle `tools/i18n/strings.tsv`; `tools/gen_i18n.py` erzeugt daraus die `strings.xml`-Dateien (Englisch in `res/values`, die zehn Übersetzungen in `res/values-xx`). Sprachwahl gilt auch für Datumsformate und die Sprachanforderung an den Server (`Accept-Language`). Der **Wartungsserver** antwortet in allen elf Sprachen; das **Admin-Panel** ist auf Deutsch und Englisch umschaltbar (`server/lang.php`). Dazu kommt die **Darstellung**: hell, OLED-Schwarz oder automatisch nach Tageszeit (dunkel von 19 bis 7 Uhr), sofort umschaltbar; der Player bleibt immer dunkel. Der **Player** hat ein Zahnrad-Menü: **Tonspur** wählen (wenn der Stream mehrere hat; bevorzugt die App-Sprache), **Untertitel** aus oder eine vorhandene Spur (eigene Einblendung), **Bildformat/Zoom** (Original, 16:9, 4:3, füllen) und **Wiedergabegeschwindigkeit** 0,5× bis 2× für Filme und Serien. **Aufnahmen**: Konto → Aufnahmen stellt **Vorlauf** und **Nachlauf** ein (Aus, 30 s, 1, 2, 5 min; Vorlauf für geplante Aufnahmen, Nachlauf auch beim direkten Start). Überschneidet sich eine geplante Aufnahme (mit Puffern) mit einer anderen, fragt die App **„Überschneidung“** und bietet **Ersetzen** an. Die Aufnahmenliste zeigt den **Speicherort mit freiem Platz**; langes Drücken einer Aufnahme öffnet **Export** („Speichern unter“, z. B. in Downloads) und **Löschen**. Geprüft: 260 Server-Prüfungen, Build und Signatur, Code-Review in drei Runden mit Korrekturen und Vereinfachungen, Android-11-Handy-Emulator und Android-TV-Emulator mit Fernbedienung (finaler Build: direkter Zugang, Live, Film, Guide, Aufnahme, Teilen, Deutsch, OLED-Schwarz, Drehung; TV mit D-Pad; keine Abstürze in `logcat`); frühere 2.11.0-Test-Builds: Deutsch, Russisch, Griechisch, hell, OLED, Automatik am Tag und am Abend, Player-Spuren/Bildformat/Geschwindigkeit/Untertitel, Aufnahme-Puffer/Konflikt/Export/Liste.

**Neu in 2.10.0:** Die QR-Übertragung zwischen Geräten lässt sich jetzt auch **ohne Kamera** nutzen: Unter **„Code eingeben“** trägt man die Adresse mit Port und den 8-Zeichen-Code ein, die unter dem QR-Code des anderen Geräts stehen (z. B. `192.168.1.20:41234` und `K7Q2 M9XD`). Groß-/Kleinschreibung und Leerzeichen sind egal; die App prüft die Eingabe und meldet klar, wenn Adresse, Code oder Verbindung nicht stimmen. Der Scanner hat jetzt zusätzlich **„Taschenlampe an/aus“** (wenn die Kamera Dauerlicht kann), **„Frontkamera“/„Hinterkamera“** (wenn beide Kameras vorhanden sind), **„Code eingeben“** und **„Erneut scannen“**; ein ungültiger QR-Code beendet den Scanner nicht mehr. Die Vorschau nutzt 4:3 (1280×960), damit QR-Codes quadratisch bleiben. Dazu kamen Korrekturen aus dem Code-Review: sauberes Abbrechen laufender Verbindungen beim Verlassen des Bildschirms (keine alten Dialoge oder Antworten), sichere Kamerazustände und Taschenlampen-Schaltung, QR- und Code-Übertragung teilen sich geprüfte HTTP-Helfer. Geprüft: 240 Server-Prüfungen, Build und Signatur, Handy-Emulator Android 11 (Deutsch und Englisch) mit Code-Eingabe, Fehlerfällen, Übernahme, Scanner und Taschenlampe; frühere QR-Scanner-Tests mit demselben Code (gültiger/ungültiger QR, Frontkamera, Home/Pause, verzögerte Antworten).

**Neu in 2.9.0:** Anbieter, Server und lokale Inhalte lassen sich jetzt **per QR-Code zwischen Geräten übertragen** (Handy ↔ Fernseher ↔ Android-TV-Box) – ohne Konto, Cloud oder Router-Einstellung. Ein Gerät zeigt den QR-Code, das andere scannt ihn mit der Kamera; die Daten laufen dann direkt über das gemeinsame WLAN. „Empfangen“ (das andere Gerät sendet) und „Senden“ (das andere Gerät holt die Daten ab) sind möglich, und auf der Empfängerseite wählt man **Ersetzen** (alles auf dem Gerät wird ersetzt) oder **Zusammenführen** (vorhandene Anbieter und Profile bleiben, fehlende Server und neue Anbieter kommen dazu). Übertragen werden alle Anbieter mit Servern und Profilen (Favoriten, Merkliste, Weiterschauen, Erinnerungen, geplante Aufnahmen, letzter Sender, gemerkte Rubriken, Länderfilter, PIN, ausgeblendete Kategorien, Ablauf-Hinweis), der aktive Anbieter und die Einstellungen (Favoriten-Zappen, letzten Sender fortsetzen, Länderfilter) – **nicht** die Wartungsserver-Sitzung und nicht die Geräte-Identität. Der QR-Code enthält nur die lokale Adresse und einen einmaligen Schlüssel (8 Zeichen); die Übertragung endet nach einem Transfer, nach 180 Sekunden oder beim Verlassen des Bildschirms, und ist nicht verschlüsselt (bitte nur im eigenen WLAN nutzen). Geräte ohne Kamera (TV, TV-Box) zeigen den QR-Code nur an. Außerdem ist das **Hinzufügen weiterer Anbieter aus dem Konto** jetzt direkt möglich: Konto → **„Anbieter verwalten (hinzufügen, bearbeiten, löschen)“** öffnet die Anbieterliste sofort, und **„Anbieter & Daten teilen (QR-Code)“** startet die Übertragung; beide Tasten sind im direkten Zugang immer sichtbar. In der Anmeldung gibt es zusätzlich **„Per QR-Code übertragen (Handy ↔ TV)“**. Geprüft: 240 Server-Prüfungen, QR-Übertragung in beide Richtungen zwischen Handy- und Android-TV-Emulator (Ersetzen und Zusammenführen), Fehlerfälle, Handy-Oberfläche auf Deutsch und Englisch, Android TV auf Englisch, Code-Review mit Korrekturen.

**Neu in 2.8.0:** Die App speichert jetzt **bis zu zehn Anbieter** mit je **ein bis drei Servern**. Alle Server eines Anbieters liefern dieselbe Playlist. Die App wechselt den Server deshalb nur, wenn die Playlist nicht synchronisiert werden kann oder der Server nicht erreichbar ist; der neue Server bleibt aktiv (kein automatischer Rückweg). **Anbieter wechselt man nur von Hand** (Konto → Anbieter wechseln, mit Test der Server des Ziel-Anbieters); die App wechselt nie von selbst zu einem anderen Anbieter. Jeder Anbieter hat ein eigenes Profil (Favoriten, Weiterschauen, Erinnerungen, Aufnahmen, letzter Sender, gemerkte Rubriken, Länderfilter, PIN, ausgeblendete Kategorien, Ablauf-Hinweis); beim Wechsel wird es gespeichert und beim Zurückwechseln wiederhergestellt. **Zugang ändern** behält Profil und Cache, wenn Host und Benutzername gleich bleiben – auch bei neuem Passwort oder anderer Schreibweise der Adresse. Lehnt ein Anbieter die Zugangsdaten ab, wird nur dieser Anbieter entfernt; die anderen bleiben erhalten. Dazu kommt **Mehrsprachigkeit**: Ist die Systemsprache Deutsch, ist die App deutsch; sonst ist sie englisch (Layouts in `res/values` = Englisch, `res/values-de` = Deutsch, Java-Texte über `Loc.t(de, en)`). Auch die App-Meldungen des Wartungsservers (`xtream.php`, `epg.php`, `stream.php`, `app.php`) folgen der Sprache des Geräts (`Accept-Language`), der Admin-Bereich bleibt deutsch. Der Wartungsserver bildet mehrere Anbieter-Gruppen je Gerät ab (bis zu 3 Server, aktiver Server je Gruppe); `xtream.php`, `epg.php` und `stream.php` fallen nur innerhalb der aktiven Gruppe auf Ersatz-Server zurück. Außerdem: Katalog- und Guide-Cache sind gegen alte Antworten nach einem Anbieterwechsel abgesichert (Generationszähler), Server-Passwörter behalten Leerzeichen am Rand, und der Anbieter-Dialog in der Anmeldung ist während eines laufenden Logins gesperrt. Geprüft: 240 Server-Prüfungen, Emulator-Tests auf Handy (Deutsch und Englisch) und Android TV (Englisch), Code-Review mit Korrekturen.

**Neu in 2.7.0:** Bis zu **drei Server-Zugänge desselben Anbieters** sind jetzt möglich (Server 1 ist Pflicht, Server 2 und 3 sind optional; Server 3 nur zusammen mit Server 2). Die App nutzt **immer nur einen Server**: Server 1 zuerst, sonst der zuletzt aktive. Fällt der aktive Server bei einem Abruf oder Stream aus, testet die App die Ersatz-Server der Reihe nach und wechselt automatisch (Server 2 vor Server 3); von selbst wechselt sie nicht zurück. In Konto zeigt die Serverkarte z. B. „Server 2 von 3 aktiv“, und **Server wechseln** erlaubt den manuellen Wechsel nach einem Test. **Zugang ändern** prüft den bisher aktiven Server zuerst und behält Katalog, TV-Guide, PIN, ausgeblendete Kategorien und letzten Sender, wenn der Zugang gleich bleibt. Lehnen alle Server die Zugangsdaten ab, meldet die App ab; sind nur Server oder Netz nicht erreichbar, bleibt das Konto erhalten („Server nicht erreichbar“). Auch die Wiedergabe prüft bei einem Stream-Fehler im Hintergrund den Anbieter-Zugang und startet den Stream auf dem nächsten Server neu. Der Wartungsserver (Webportal) bildet drei Server-Slots pro Gerät und in den Standard-Einstellungen ab; der Admin wählt den aktiven Server (0–2) und sieht „Server 2 aktiv“ bzw. „Server 3 aktiv“. Dazu: 172 Server-Prüfungen bestanden, Emulator-Tests auf Android TV und Handy, Code-Review mit Korrekturen (z. B. Server-1-Pflicht, Race beim Serverwechsel, Wiedergabe-Fallback).

**Neu in 2.6.2:** Der TV-Guide (XMLTV) wird jetzt im Hintergrund geladen und eingelesen. Listen, Suche und Guide warten nicht mehr darauf: Vorhandene oder alte Guide-Daten werden sofort benutzt und danach automatisch aktualisiert; fehlen sie beim ersten Start, zeigen Guide und Guide-Suche einen Wartehinweis und starten von selbst, sobald der Guide fertig ist. Unter der Kopfzeile zeigt ein schmaler Fortschrittsbalken die Listen (Rubrik, Prozent, Datenmenge) und den TV-Guide (KB von MB, Prozent, Sendungen); auch Kategorien, Sender und Suche nutzen den horizontalen Balken statt endloser Kreisel. Die Suche blockiert nicht mehr an der Katalog-Sperre: fehlende Listen werden während des Ladens übersprungen und die Suche startet automatisch neu, sobald die Daten da sind. Schlägt der XMLTV-Download fehl, bleiben Listen und Suche nutzbar; nach einer Pause versucht die App es erneut und nutzt so lange die Ersatz-EPG-Abfragen. Leere EPG-Zwischenstände während des ersten Downloads werden nicht mehr als „Kein Programm“ gespeichert. Bei sehr großen Listen (800.000 Sender) blockieren Abfragen nicht mehr am WAL-Checkpoint des Imports: Live-Liste, Kategorien und Suche bleiben während der Aktualisierung bedienbar und lösen keinen ANR mehr aus.

**Neu in 2.6.1:** Die **Guide-Suche** durchsucht jetzt alle Live-Sender mit TV-Guide statt nur die ersten 200 (in 100er-Blöcken, mit Konto-Länderfilter, Such-Landfilter und ausgeblendeten Kategorien; höchstens 300 Treffer, dann Hinweis „Es werden die ersten 300 Treffer angezeigt. Bitte die Suche eingrenzen.“). **„Letzten Sender fortsetzen“** merkt sich den Zusammenhang: Wer aus den Favoriten oder einer Kategorie gestartet ist, landet nach dem Kaltstart wieder in Favoriten bzw. derselben Kategorie und zappt nur innerhalb des aktiven Filters; passt der letzte Sender nicht mehr zum Länderfilter, startet die App normal. Im direkten Zugang fragt der TV-Guide bei vorhandenen XMLTV-Daten kein `get_simple_data_table` mehr pro Sender ab. Außerdem ist toter Code entfernt; Guide-Suche, Konto-Länderfilter, Länderbezeichnungen, Ablauf-Erkennung und das Zappen im Player sind übersichtlicher aufgebaut.

**Neu in 2.6.0:** Drei Punkte aus der Vorschlagsliste sind umgesetzt. **Update-Adresse:** Im direkten Zugang gilt jetzt standardmäßig `https://github.com/TheDeath82/NovaTV/releases/latest/download/version.json`; die App prüft beim Start automatisch auf Updates. Der Dialog „Update-Adresse ändern“ hat die neue Taste **Standard**; ein leeres Feld schaltet die Update-Prüfung aus. **Letzten Sender fortsetzen:** In Konto → „Letzten Sender beim Start fortsetzen: An/Aus“ (Standard: Aus). Ist die Option an, öffnet die App beim nächsten Kaltstart direkt den zuletzt gesehenen Live-Sender; fehlt er, ist er ausgeblendet oder passt er nicht zum Länderfilter, startet die App normal. **Ablauf-Warnung:** Läuft der Zugang in höchstens 7 Tagen ab oder ist er abgelaufen, zeigt Konto die Zeile „Gültig bis“ orange bzw. rot („läuft in X Tagen ab“, „heute“, „morgen“, „abgelaufen“) und beim Start erscheint einmal pro Tag ein Hinweis-Dialog (danach wie gewohnt die Update-Prüfung). Dazu kamen Korrekturen aus dem Code-Review: Erinnerungen achten jetzt auf die Kindersicherung (ausgeblendete Kategorie bleibt gesperrt), unvollständige XMLTV-Antworten ersetzen den Teil-Cache nicht mehr, Ablauf- und Update-Dialog überlagern sich nicht, Update-Ergebnisse kommen auch nach dem Drehen des Geräts an, fehlgeschlagene Logos werden nur 5 Minuten zwischengespeichert, die Benachrichtigungs-Berechtigung wird vor Aufnahmen angefragt und an Android 12+ erinnert die App an „Wecker und Erinnerungen“ für pünktliche geplante Aufnahmen.

**Neu in 2.5.0:** Suche mit **Enter/Suchtaste** startet jetzt sofort (Tastatur schließt, Fokus springt auf den ersten Treffer) und stürzt nicht mehr ab bzw. landet nicht mehr auf dem TV-Launcher. In der Suche gibt es einen Knopf **„Land: …“** für die Länder-Auswahl der Treffer. Im Konto wählt man unter **„Länder / Sprachen“** ein oder mehrere Länderkürzel (z. B. `DE`, `ES`, `POR` – die ersten zwei oder drei Buchstaben vor `|` am Namensanfang); Live TV, Filme, Serien, Kategorien, Guide, Favoriten, Weiterschauen/Merkliste, Suche und Zappen zeigen dann nur noch passende Einträge. Am TV ist der Fokus jetzt deutlich sichtbar (weißer Ring auf Kategorien, Tabs, Kacheln, Buttons und Dialog-Schaltflächen), Kategorien und Guide-Sender öffnen erst per **OK** (D-Pad-Bewegen markiert nur; am Handy öffnet Tippen wie bisher). **Zurück** setzt zuerst den Fokus auf den aktiven Tab (Live TV/Filme/Serien/Guide/Konto) und merkt sich die Rubrik; ein Hinweis erscheint, und erst **zweimal Zurück** innerhalb von etwa 2 Sekunden beendet die App.

**Neu in 2.4.0:** Große Listen mit ca. 800.000 Kanälen werden vollständig heruntergeladen und eingelesen – mit sichtbarem Fortschrittsbalken und Angabe der Datenmenge (MB/GB und Prozent). Der Fortschritt erscheint beim ersten Start auf dem Hauptbildschirm und bei jeder Aktualisierung in der Konto-Karte **„Liste & TV-Guide“** (Download, Einlesen und TV-Guide). Die App zeigt nur noch die sichtbaren 80 Einträge einer Rubrik (SQLite-Paging), lädt EPG nur für die sichtbaren Sender und zappt in großen Rubriken direkt über die Datenbank statt eine ganze Kategorie in den Arbeitsspeicher zu laden. Dadurch verschwindet das endlose Laden („Kreiseln“) bei 800.000 Kanälen. Jede Rubrik wird pro Tab gemerkt (Live TV, Filme, Serien) und nach einem Neustart wieder geöffnet, wie bei TiviMate. Die TiviMate-APK 5.1.5 diente auch hier als Vorbild (Kategorien, letzte Rubrik, Fortschrittsanzeige, lokaler Speicher); Code oder Grafiken wurden nicht übernommen.

**Neu in 2.3.0:** Kanäle, Filme und Serien sowie der TV-Guide werden wie bei TiviMate lokal auf dem Gerät gespeichert
(SQLite-Datenbank `files/catalog.db` für Live/Filme/Serien getrennt, TV-Guide als Dateien pro Sender). Die Listen werden
streamend heruntergeladen (maximal 2 GB pro Liste, also mehr als die gewünschte 1 GB) und direkt in die Datenbank geschrieben,
ohne die ganze Liste in den Arbeitsspeicher zu laden. Danach startet die App sofort aus dem lokalen Speicher; auch die Suche
läuft lokal. Listen und TV-Guide werden automatisch alle 12 Stunden im Hintergrund aktualisiert, zusätzlich sofort über
**Konto → Liste & TV-Guide → „Liste & TV-Guide aktualisieren“**. Schlägt ein Abruf fehl, bleiben die alten Daten erhalten.

**Neu in 2.2:** Live-Sender als Liste mit der aktuellen Sendung unter jedem Sender, Zappen per Ziffern
(0 = letzter Sender) und optional nur durch Favoriten, Live-Pause (Timeshift über das Anbieter-Archiv),
geplante und HLS-Aufnahmen, Kindersicherung im direkten Zugang, Guide-Suche, „Jetzt“-Taste und
Erinnerungsliste, Sicherung/Wiederherstellung (Export/Import), Update-Adresse für In-App-Updates ohne
eigenen Server sowie „In anderem Player öffnen“ bei Wiedergabefehlern.

**Neu in 2.2.1:** Die APK läuft auch auf Android 5.0–6.0 und damit auf älteren Android-TV-/Fire-TV-Geräten
mit 32 Bit (ARMv7). Die App enthält keine nativen Bibliotheken; eine APK gilt für 32- und 64-Bit-Geräte.
Die 2.2.0 verlangte Android 7.0 und ließ sich auf Android 5.1/6.0 nicht installieren
(„Beim Parsen des Pakets ist ein Problem aufgetreten.“).

**Neu in 2.2.2:** Stabilität und Bedienung mit der Fernbedienung verbessert: In Dialogen mit Eingabefeld
(PIN setzen/ändern/entfernen, PIN-Abfrage, Server-Adresse, Update-Adresse) springt nach dem Schließen der
Bildschirmtastatur **Runter** jetzt auf die Schaltfläche („Speichern“/„OK“). Erinnerungen nutzen auf Android 5.x
einen kompatiblen Alarm-Aufruf (API-22-Schutz). Der XMLTV-Guide wird speichersparsam gelesen (nur 8 Tage voraus,
höchstens 2000 Sendungen pro Sender, gekürzte Texte), Sicherungen beim Import auf 4 MB begrenzt, und der
Aufnahmeordner fällt bei nicht nutzbarem externen Speicher auf den internen App-Speicher zurück.

**Seit 2.1:** Beim ersten Start gibt man Adresse, Benutzername und Passwort seines IPTV-Anbieters
einmal ein. Die Daten bleiben nur auf dem Gerät gespeichert – kein Server und kein Hoster nötig.
Der bisherige Wartungsserver mit Geräte-Freigabe bleibt als zweite Option erhalten.

## Was liegt wo?

| Pfad | Inhalt |
|---|---|
| `dist/NovaTV-2.11.0.apk` | fertige, signierte APK (Installation auf Android-TV, Fire-TV, Smartphone ab Android 5.0; 32-Bit ARMv7 und 64-Bit) |
| `dist/NovaTV-2.11.0-armv7.apk` | dieselbe APK für 32-Bit-Geräte (ARMv7) – Inhalt identisch mit `NovaTV-2.11.0.apk` (die App enthält keine nativen Bibliotheken) |
| `screenshots/2.11.0/` | 28 Bildschirmfotos aus den Android-11-Tests: 01–18 Handy (Konto dunkel/hell mit Sprache, Design und Aufnahmen, Design- und Sprachwahl, Start und Konto auf Russisch und Griechisch, Live hell, Live-OSD, Bildformat-Dialog und 4:3, Wiedergabe-Einstellungen, Geschwindigkeit 1,5×, Untertitel-Einblendung, Guide mit geplanter Aufnahme, Überschneidungs-Dialog, Aufnahmenliste, Automatik hell/OLED); 19–23 Android TV (Anmeldung, Live, Player-OSD, Guide, Konto); 24–28 Handy mit dem finalen Build (Live-Player, Guide, Teilen, Konto Deutsch, Konto OLED-Schwarz) |
| `screenshots/2.10.0/` | 8 Bildschirmfotos aus dem Android-11-Test der Vorversion 2.10.0 (Code-Eingabe, Scanner, Taschenlampe) |
| `dist/NovaTV-2.9.0.apk` | fertige, signierte APK (Installation auf Android-TV, Fire-TV, Smartphone ab Android 5.0; 32-Bit ARMv7 und 64-Bit) |
| `dist/NovaTV-2.9.0-armv7.apk` | dieselbe APK für 32-Bit-Geräte (ARMv7) – Inhalt identisch mit `NovaTV-2.9.0.apk` (die App enthält keine nativen Bibliotheken) |
| `screenshots/2.9.0/` | 23 Bildschirmfotos aus den Android-11-Tests: QR-Übertragung zwischen Handy- und Android-TV-Emulator (Konto mit Anbieterverwaltung, Anbieterliste, Teilen-Start, QR-Codes, Bestätigungs- und Übernahmedialoge, Fehlerfälle) – Handy auf Englisch und Deutsch, Android TV auf Englisch |
| `dist/NovaTV-2.8.0.apk` | fertige, signierte APK (Installation auf Android-TV, Fire-TV, Smartphone ab Android 5.0; 32-Bit ARMv7 und 64-Bit) |
| `dist/NovaTV-2.8.0-armv7.apk` | dieselbe APK für 32-Bit-Geräte (ARMv7) – Inhalt identisch mit `NovaTV-2.8.0.apk` (die App enthält keine nativen Bibliotheken) |
| `screenshots/2.8.0/` | 37 Bildschirmfotos aus den Android-11-Tests: Handy auf Deutsch und Englisch (Konto, Zugang ändern, Anbieterliste, Ablauf-Hinweis, Live/Filme/Guide, Anbieterwechsel, Fallback Server 2, Server wechseln, Session verloren, drei Anbieter, Anbieter löschen, nach Löschen des aktiven Anbieters) und Android TV auf Englisch (Anmeldung, Live, Konto, Server wechseln, Anbieterliste, Ablauf-Hinweis, Anbieter B, Anbieter wechseln, Guide) |
| `screenshots/2.7.0/` | 17 Bildschirmfotos aus den Android-11-Tests: TV (Anmeldung, Live-Liste, Konto mit Server 2/3/1, Server-wechseln-Dialog, Zugang ändern) und Handy (Anmeldung, alle drei Server, ausgefülltes Formular, Live, Fallback Server 2, Server-wechseln-Dialog, Server 3, Serverkarte, Hinweis „Server 1 fehlt“, Fallback Server 3) |
| `screenshots/2.6.2/` | 14 Bildschirmfotos aus den Android-11-Tests: Live-Liste mit EPG-Fortschritt, Guide wartet auf EPG, Guide-Suche wartet auf EPG und automatische Treffer, Suche wartet auf Listen (TV), Guide-Suche (Handy); 07–09: 800.000 Sender im TV-Emulator (Live-Liste und Suche bleiben während der Aktualisierung bedienbar, Suchergebnis während des ersten Ladens); 10–14: 800.000 Sender im Handy-Emulator (Suche wartet beim ersten Laden, Suchergebnis, Live-Liste und Suche während der Aktualisierung, Guide mit Ersatz-EPG) |
| `screenshots/2.6.1/` | 5 Bildschirmfotos aus den Android-11-Tests der Vorversion 2.6.1: Guide-Suche mit 2 Treffern (TV/Handy), Favoriten-Player, Resume aus Favoriten nach Kaltstart, Konto-Länderdialog (Handy) |
| `screenshots/2.6.0/` | 15 Bildschirmfotos aus den Android-11-Tests der Vorversion 2.6.0 (TV 01–08, Handy 09–15) |
| `screenshots/2.5.0/` | 8 Bildschirmfotos aus dem Android-11-TV-Test der Vorversion 2.5.0 |
| `backup/beste-version-2.4.0/` | unveränderte Sicherung der Vorversion 2.4.0 (APK, `version.json`, README, Quellcode-Tar) |
| `screenshots/2.4.0/` | 8 Bildschirmfotos aus dem Android-11-TV-Test mit 800.000 Kanälen: Fortschrittsbalken mit Datenmenge (Download, Einlesen, Konto), große Liste, gemerkte Rubrik, Sender 100.000, Zappen mit Sprung zum ersten Sender, TV-Guide |
| `backup/beste-version-2.1.0/` | unveränderte Sicherung der Vorversion 2.1.0 (APK, `version.json`, README; der Quellcode-Tar mit dem Signaturschlüssel ist nicht im Repository) |
| `screenshots/` | 14 Bildschirmfotos aus dem Handy-Emulator-Test (Aktivierung, Live, Guide, Player, Suche, Filme/Weiterschauen, Serien, Aufnahmen, Kindersicherung, Konto) |
| `screenshots/tv/` | 19 Bildschirmfotos aus dem Android-TV-Emulator-Test mit Fernbedienung (D-Pad): Start, Aktivierung, Kategorien, Suche, Live-OSD, Aufnahme, Guide, Film, PIN, Konto, TV-Launcher |
| `screenshots/direkt/` | 7 Bildschirmfotos aus dem TV-Emulator-Test des direkten Zugangs (Anmeldung, Fehlermeldung, Live, Guide, Konto, Zugang ändern, Wartungsserver) |
| `server/` | eigener Wartungs-Webserver (PHP 7.4+, keine Datenbank nötig) – komplette Ordner hochladen |
| `server/download/novatv.apk` + `version.json` | APK und Versionsinfo für Download-Seite und In-App-Update (schreibt das Build-Skript automatisch) |
| `app/` | Quellcode der App (Java, Android SDK, ohne Gradle) |
| `app/libs/` | ExoPlayer 2.15.1 + Guava (Apache-2.0) als JARs für die Wiedergabe, ZXing core 3.5.3 (Apache-2.0) für QR-Codes |
| `tools/build_apk.sh` | Build-Skript (aapt2 + javac + d8 + zipalign + apksigner) |
| `tools/i18n/strings.tsv` | gemeinsame Texttabelle: 647 Schlüssel in zwölf Spalten (`key, de, en, es, tr, fr, it, pt, nl, pl, ru, el`) – einzige Quelle für alle App-Texte |
| `tools/gen_i18n.py` | erzeugt aus `strings.tsv` alle elf `app/res/values*/strings.xml` (nicht von Hand ändern) |
| `tools/test_server.py` | End-to-End-Test des Servers mit Mock-Xtream-Server (260 Prüfungen, inkl. mehrerer Anbieter mit je bis zu drei Servern, Server-Fallback für Listen, EPG und Streams, Passwörter mit Leerzeichen, Fehlermeldungen in elf Sprachen, Admin-Panel Deutsch/Englisch) |
| `keystore/` | **Signaturschlüssel – unbedingt aufbewahren!** Liegt nur lokal, nicht im Repository. Nur damit lassen sich Updates installieren, die die alte APK ersetzen. |
| `Muster/` | die beiden Original-APKs (unverändert) – liegen nur lokal, nicht im Repository |

## Kurz zur Analyse der beiden Vorlagen

- **SmartIPTV (2).apk**: Paket `app.siptv.android`, Version 3.1.4, Start-Activity `siptv.app.AccessActivity`.
  Die App bindet die Wiedergabe an die MAC-Adresse („Lock Device MAC“, PIN-Schutz) und tauscht sich dafür mit
  Endpunkten unter `appsrc.link` aus (`lock_mac.php`, `check_mac.php`); Wiedergabe über AndroidX Media3.
- **tivimate-5-1-5.apk**: Paket `ar.tvplayer.tv`, Version 5.1.5. Klassischer IPTV-Client mit Playlist-/Xtream-Zugang,
  Kategorien, TV-Guide und Favoriten.

NovaTV nutzt diese Erkenntnisse nur als Design-Vorbild: MAC-basierte Geräteerkennung plus moderner Katalog-Aufbau.
Der Server- und App-Code ist neu geschrieben.

## Zwei Zugangswege (Version 2.1)

**Direkter IPTV-Zugang (Standard, wie TiviMate)**
- Beim ersten Start: Anbieter-Adresse (z. B. `http://anbieter.de:8080`), Benutzername und Passwort eingeben
  → „Anmelden & speichern“. Die App prüft die Daten direkt beim Anbieter (`player_api.php`).
- Gespeichert wird nur auf dem Gerät, in den privaten App-Einstellungen (SharedPreferences, für andere Apps nicht lesbar;
  wie bei TiviMate im Klartext – ein Geräte-Passwort schützt nicht davor). App deinstallieren löscht die Daten.
- Alle Abrufe gehen direkt an den Anbieter: Kategorien/Sender/Filme/Serien (`player_api.php`), Streams
  (`/live/…`, `/movie/…`, `/series/…`, Timeshift `/timeshift/…`) und der TV-Guide.
- Lokaler Speicher: Die App lädt Kategorien und Listen für Live, Filme und Serien getrennt (streamend, maximal 2 GB pro Liste)
  und speichert sie in einer SQLite-Datenbank auf dem Gerät. Der TV-Guide (`xmltv.php`) wird ebenfalls gestreamt und pro Sender
  als lokale Datei gespeichert (12 Stunden gültig; Sender ohne XMLTV-Daten nutzen `get_simple_data_table` als Ersatz).
  Kategorien, Listen, Suche, Guide und die „Jetzt/Danach“-Anzeige im Player lesen aus diesem lokalen Speicher.
  Automatisch alle 12 Stunden (und per Knopf in Konto) werden Listen und Guide neu geladen; nach einem Fehlschlag bleiben die
  alten Daten erhalten, der nächste Versuch startet nach 15 Minuten. So bleiben Listen und Guide auch bei kurzen Netzproblemen nutzbar.
- Konto: Status, Benutzer, Ablaufdatum, Serverkarte („Server X von 3 aktiv“) mit **Server wechseln** und „Zugang ändern“
  (fragt die Daten erneut ab); lokale Kindersicherung
  (PIN, Kategorien ausblenden), Update-Adresse für In-App-Updates ohne Server, Sicherung/Wiederherstellung.
  Die Kindersicherung per Admin gibt es nur über den Server.
- **Mehrere Anbieter, je bis zu 3 Server:** In der Anmeldung trägt man einen Anbieter mit Server 1 und optional Server 2 und 3
  ein (gleicher Anbieter, keine Lücke). Über **Anbieter: …** öffnet man die Liste, legt einen neuen Anbieter an, bearbeitet oder
  löscht einen (höchstens 10). Jeder Anbieter hat einen eigenen aktiven Server und ein eigenes Profil. Die App nutzt immer nur
  einen Anbieter und einen Server; sie wechselt nur innerhalb des aktiven Anbieters auf einen Ersatz-Server, wenn die Playlist
  nicht synchronisiert werden kann oder der Server nicht erreichbar ist. **Konto → Server wechseln** testet und wechselt den
  Server von Hand; **Konto → Anbieter wechseln** testet die Server des Ziel-Anbieters und wechselt den Anbieter von Hand.
  Beim Stream-Fehler prüft auch der Player den Zugang und startet den Stream auf dem nächsten Server desselben Anbieters neu.
- Kein Wartungsserver, kein Hoster, keine Freigabe nötig. Es gelten die Zugangsdaten und Verbindungsgrenzen des Anbieters.

**Wartungsserver (optional, wie bisher)**
- Auf dem Startbildschirm „Wartungsserver (Geräte-Freigabe)“ wählen oder einen Setup-Link `novatv://setup?server=…` öffnen.
- Dann läuft alles wie unten beschrieben (MAC + Geräte-Passwort, Freigabe im Admin-Panel, EPG über `epg.php`,
  Streams über `stream.php`, Kindersicherung, In-App-Update).
- Ein Hoster ist nur für diesen Weg nötig.

## So funktioniert der Wartungsserver

1. **Geräte-Code**: Beim ersten Start liest die App die MAC-Adresse des Geräts (Wi-Fi/Ethernet).
   Falls Android die Hardware-MAC sperrt, wird eine stabile Ersatz-MAC aus der Android-Geräte-ID abgeleitet
   (beginnt mit `02:`).
2. **Geräte-Passwort**: Die App erzeugt daraus ein eindeutiges Passwort im Format `XXXX-XXXX`:
   `HMAC-SHA256(PEPPER, "novatv|MAC|v1")`, erste 40 Bit, 8 Zeichen aus einem Alphabet ohne 0/O/1/I.
   Derselbe Algorithmus steht in `server/inc.php` (`device_password`), der Server prüft es bei jeder Anmeldung.
3. **Registrierung**: Die App schickt MAC + Passwort an `app.php`. Neue Geräte landen als „Wartet auf Freigabe“.
4. **Freigabe**: Der Administrator öffnet `/admin/`, hinterlegt die Xtream-Zugangsdaten (oder nutzt die Standard-Zugangsdaten)
   und drückt „Freigeben“. Die App merkt das automatisch und startet die Oberfläche. Das Admin-Panel ist oben auf
   **Deutsch oder Englisch** umschaltbar; die Meldungen des Servers folgen der Sprache des Geräts (`Accept-Language`).
5. **Wartung**: Die App spricht **nur** mit dem eigenen Server:
   - `xtream.php` prüft das Geräte-Token und leitet die Xtream-Aufrufe (`player_api.php`) serverseitig weiter.
   - `epg.php` liefert den TV-Guide: lädt die XMLTV-Datei (`xmltv.php`) des Anbieters in eine temporäre Datei,
     speichert sie im Cache (`data/epg/<Anbieter>/`, ein Ordner pro Zugang) und schneidet das angefragte Zeitfenster
     und die gewünschten Sender heraus. Fehlt XMLTV beim Anbieter, wird `get_simple_data_table` als Ersatz genutzt.
     Nach einem fehlgeschlagenen Abruf wartet der Server 15 Minuten bis zum nächsten Versuch.
   - `stream.php` prüft das Token erneut und leitet per 302 auf den echten Stream weiter – auch auf den
     Catch-up-Speicher des Anbieters (`kind=catchup`).
   - Antworten und Fehlermeldungen gibt es in allen elf Sprachen (`server/lang.php`, Auswahl über `Accept-Language`),
     das Admin-Panel auf Deutsch und Englisch (`admin_lang()`, `A()`).
   - Die App speichert nur ihr Sitzungs-Token und bekommt die Xtream-Zugangsdaten in keiner API-Antwort zu sehen.
     Beim Stream-Redirect (`stream.php`) steht in der Weiterleitungs-Adresse zum Anbieter dessen Zugangsdaten –
     das ist bei Xtream üblich. Deshalb HTTPS verwenden.
   - Sperren, Ablaufdatum (`Gültig bis`), Gerätename, Kindersicherung, Token-Erneuerung oder die Ersatz-Zugänge
     (bis zu drei Server) wirken sofort auf dem Server.
6. **Offline**: Kategorien, Listen und der zuletzt geladene TV-Guide werden in der App zwischengespeichert.
   Ist der Server kurz nicht erreichbar, nutzt die App die zuletzt geladenen Daten; bei Sperre/Ablauf wird sie sofort abgemeldet.

## Funktionen der App (Version 2.x)

- **Start / Anmeldung**: Direkter IPTV-Zugang (Anbieter-Adresse, Benutzername, Passwort – einmalig, nur auf dem Gerät gespeichert);
  als zweite Option Wartungsserver mit MAC-Adresse, Geräte-Passwort, „MAC, Passwort & Server kopieren“, Server-Adresse,
  Freigabe-Prüfung; Setup-Links `novatv://setup?server=https://…` aus dem Admin-Panel werden direkt übernommen.
- **Live TV**: Kategorien, Favoriten (auf Sender lange OK drücken), Senderwechsel mit Hoch/Runter.
  Sender erscheinen als Liste mit Logo, Name und darunter der aktuellen Sendung („Jetzt: Titel · HH:MM–HH:MM“,
  aus dem lokalen Guide bzw. Ersatz-EPG; Suchtreffer bleiben Kacheln).
- **Zappen**: Senderwechsel mit Hoch/Runter, per Zifferntasten (1–4 Ziffern, nach 1,2 s wird umgeschaltet),
  **0** allein springt zum letzten Sender. Einstellung „Zappen nur durch Favoriten“ (Konto): Ist der aktuelle
  Sender ein Favorit, wird nur noch zwischen den Favoriten gezappt.
- **Live-Pause (Timeshift)**: Play/Pause bei einer laufenden Sendung startet die laufende Sendung aus dem
  Anbieter-Archiv an der Live-Position (Badge „TIMESHIFT“, Spulen ±10 s, Pause); Button **LIVE** springt zurück
  zu Live. Voraussetzung: Sender mit Catch-up/Archiv (`tv_archive`); sonst Hinweis „Live-Pause wird von diesem
  Sender nicht unterstützt.“
- **Suche**: Lupe oben durchsucht Live-Sender, Filme und Serien gleichzeitig (auch über alle Kategorien). Enter bzw. die Suchtaste der Tastatur/Fernbedienung startet die Suche sofort und springt zum ersten Treffer. Mit **„Land: …“** neben dem Suchfeld lassen sich ein oder mehrere Länder für die Suche wählen (nur Länder, die im Konto erlaubt sind; nichts wählen = Konto-Länder bzw. alle).
- **Filme / Serien**: Poster, Bewertung, Staffel-/Folgen-Auswahl; **Weiterschauen** (Fortschritt wird automatisch
  gespeichert, Fortschrittsbalken auf der Kachel) und **Merkliste** (Film/Serie lange OK drücken).
- **TV-Guide (EPG)**: Senderliste links mit „Jetzt“-Titel, Tagesleiste (gestern bis +6 Tage), Sendungsliste mit
  Uhrzeit, Kategorie, Beschreibung; **Suche** in den Sendungen des Tages aller Live-Sender mit Guide (Lupe → Suchfeld,
  Treffer als Kacheln mit Zeit und Sender; höchstens 300 Treffer, mit aktivem Länderfilter und ausgeblendeten Kategorien), Button **Jetzt** (springt zum heutigen Tag und zur laufenden Sendung), Button
  **Erinnerungen** (Liste aller geplanten Erinnerungen, Eintrag öffnen → Details, löschen). Vorschau-Dialog:
  - **Ansehen** (läuft gerade), **Erinnern** (Benachrichtigung 5 Minuten vor Beginn, übersteht Neustart),
    **Aufnehmen** (laufend → sofortige Aufnahme, künftig → geplante Aufnahme; zweiter Aufruf: „Aufnahme löschen“),
    **Nachholen** (Catch-up bei Sendern mit Archiv, z. B. 7 Tage rückwärts – je nach Anbieter).
- **Player (ExoPlayer 2.15.1)**: Vollbild, eigenes OSD (Play/Pause, Senderwechsel, Aufnahme, Beenden),
  Puffer-Anzeige, Live-Fallback `.ts` → `.m3u8`, automatische Wiederverbindung, Spulen ±10 s,
  Weiterschauen ab gespeicherter Stelle, Catch-up- und Timeshift-Badge, D-Pad- und Touch-Steuerung.
  Fehlerdialog mit **Erneut versuchen** und **In anderem Player öffnen** (übergibt die Stream-Adresse an eine
  andere installierte Player-App); bei Codec-/Formatfehlern erscheint der Hinweis, es in einem anderen Player
  zu versuchen. Im direkten Zugang mit mehreren Servern prüft die App bei einem Stream-Fehler den Anbieter-Zugang
  im Hintergrund, wechselt bei Bedarf den Server und startet den Stream neu. Das Zahnrad im OSD öffnet
  **Wiedergabe**: Tonspur (bei mehreren Spuren, bevorzugt die App-Sprache), Untertitel (Aus oder vorhandene Spur,
  eigene Einblendung), Bildformat (Original, 16:9, 4:3, Füllen) und Geschwindigkeit (0,5×–2×, nur Filme und Serien).
- **Aufnahmen**: Live-Sendung im Player aufnehmen (läuft als Vordergrund-Dienst weiter, auch im Hintergrund).
  **Geplante Aufnahmen** aus dem Guide starten automatisch zur Sendezeit (AlarmManager, exakt wenn erlaubt) und
  enden am Sendungsende (überstehen Neustart). **HLS-Sender** werden ebenfalls aufgenommen: liefert die
  `.ts`-Adresse keinen Stream, lädt die App die HLS-Playlist (bei Master-Playlist die erste Variante) und hängt
  die Segmente an eine `.ts`-Datei an. Liste unter Live TV → Aufnahmen: geplante Aufnahmen oben (lange drücken
  zum Löschen), fertige und laufende Aufnahmen darunter: abspielen, lange drücken zum Löschen. (Aufnahmen liegen
  im App-Speicher, nicht auf einer SD-Karte.) In Konto → Aufnahmen lassen sich **Vorlauf** und **Nachlauf** einstellen
  (Aus, 30 s, 1, 2, 5 min; Vorlauf für geplante Aufnahmen, Nachlauf auch beim direkten Start). Überschneidet sich eine
  geplante Aufnahme (mit Puffern) mit einer anderen, fragt die App **„Überschneidung“** und bietet **Ersetzen** an.
  Die Aufnahmenliste zeigt **Speicherort und freien Platz**; langes Drücken einer Aufnahme öffnet **Export**
  („Speichern unter“) und **Löschen**.
- **Sprachen & Darstellung**: In Konto → Darstellung & Sprache wählt man die Sprache (Systemsprache, Deutsch, Englisch,
  Spanisch, Türkisch, Französisch, Italienisch, Portugiesisch, Polnisch, Russisch, Niederländisch, Griechisch); ohne
  eigene Wahl folgt die App der Systemsprache, nicht unterstützte Sprachen werden Englisch. Texte, Datumsformate und
  `Accept-Language` wechseln sofort. Design: **Hell**, **OLED-Schwarz** oder **Automatisch** (dunkel 19–7 Uhr); der
  Player bleibt dunkel. Alle Texte stehen in `tools/i18n/strings.tsv` (Generator `tools/gen_i18n.py`).
- **Kindersicherung**: PIN (4–6 Ziffern) im Admin-Panel (Servermodus) oder lokal unter Konto → „PIN setzen“
  (direkter Zugang) setzen/ändern/entfernen; sperrt Filme/Serien mit PIN-Abfrage (nach 5 Fehlversuchen
  30 Sekunden Pause) und blendet markierte Kategorien aus – in Kategorienliste, Suche, Guide, Favoriten,
  Weiterschauen/Merkliste und beim Senderwechsel –, bis die PIN in der Sitzung eingegeben wurde. „Jetzt sperren“
  in Konto; „Kategorien ausblenden“ wählt die ausgeblendeten Kategorien.
- **Konto**: Status, Ablaufdatum (bei höchstens 7 Tagen Restlaufzeit oder abgelaufen farbig mit Hinweis; zusätzlich einmal pro Tag ein Start-Dialog), Kindersicherung, Serverkarte („Server X von 3 aktiv“) mit **Server wechseln** (nur direkter Zugang), Anbieter-/Server-Adresse ändern, Status aktualisieren, **„Anbieter verwalten (hinzufügen, bearbeiten, löschen)“**
  (öffnet die Anbieterliste sofort), **„Anbieter & Daten teilen (QR-Code)“**, **„Anbieter wechseln“** (nur bei mehreren Anbietern),
  **„Länder / Sprachen“** (mehrere Länderkürzel wie `DE`, `ES`, `POR` auswählen; gilt für Live TV, Filme, Serien,
  Kategorien, Guide, Favoriten, Weiterschauen/Merkliste, Suche und Zappen; Kategorien ohne Treffer werden ausgeblendet,
  Einträge ohne Kürzel verschwinden bei aktivem Filter), „Zappen nur durch Favoriten“ (An/Aus), „Letzten Sender beim Start fortsetzen“ (An/Aus, Standard Aus; merkt sich Favoriten- bzw. Kategorie-Kontext und zappt nur innerhalb des aktiven Filters), Erinnerungen verwalten, **Daten sichern (Export)** und
  **Daten wiederherstellen (Import)**, im direkten Zugang zusätzlich **Update-Adresse ändern** und
  **Nach Update suchen**. Im direkten Zugang zeigt die Karte **Liste & TV-Guide** den Zeitpunkt der letzten lokalen
  Speicherung und bietet **„Liste & TV-Guide aktualisieren“** (lädt Live, Filme, Serien und den Guide sofort neu).
- **Geräte-Übertragung per QR-Code**: Konto → „Anbieter & Daten teilen (QR-Code)“ (oder in der Anmeldung „Per QR-Code übertragen“).
  „Empfangen – QR-Code zeigen“ / „Senden – QR-Code zeigen“ zeigt einen QR-Code; das andere Gerät tippt „QR-Code scannen“ und hält die
  Kamera darauf (Kamera-Erlaubnis nötig; Geräte ohne Kamera zeigen nur den QR-Code). Danach bestätigt der Sender den Versand, der
  Empfänger wählt „Ersetzen“ oder „Zusammenführen“. Beide Geräte müssen im selben WLAN sein; der QR-Code enthält nur Adresse und
  Einmal-Schlüssel, die Daten selbst laufen direkt zwischen den Geräten (nicht verschlüsselt). Zeitlimit 180 Sekunden, ein Transfer
  pro QR-Code. Alternativ ohne Kamera: **„Code eingeben“** mit Adresse (mit Port) und 8-Zeichen-Code von der anderen Bildschirmseite.
  Im Scanner gibt es „Taschenlampe an/aus“ (wenn verfügbar), „Frontkamera“/„Hinterkamera“ (wenn vorhanden), „Code eingeben“ und
  „Erneut scannen“.
- **Sicherung (Export/Import)**: Favoriten, Merkliste, Fortschritt, Erinnerungen und lokal ausgeblendete
  Kategorien als JSON-Datei (die PIN nicht). Auf Geräten mit Dateidialog über „Speichern unter“/Dateiauswahl;
  auf Android-TV-Geräten ohne Dateidialog legt der Export die Datei `novatv-backup.json` im App-Ordner
  `Android/data/app.novatv.iptv/files/backup/` ab, und der Import liest sie von dort.
- **In-App-Update**: Servermodus: Die App liest `download/version.json` vom eigenen Server. Direkter Zugang:
  Standardmäßig gilt `https://github.com/TheDeath82/NovaTV/releases/latest/download/version.json` und wird beim Start
  automatisch geprüft. In Konto → „Update-Adresse ändern“ lässt sich eine andere Adresse zu einer `version.json`
  eintragen (die APK `novatv.apk` liegt im selben Ordner); **Standard** stellt die Standard-Adresse wieder her, ein leeres
  Feld schaltet die Prüfung aus. Die App lädt die neue APK und startet
  die Installation (Android fragt beim ersten Mal nach „Unbekannte Apps installieren“ für NovaTV). Daten bleiben erhalten.
- **Bedienung am TV (D-Pad)**: Fokus ist mit einem weißen Ring klar sichtbar (Kategorien, aktiver Tab, Kacheln, Buttons,
  Dialog-Schaltflächen). In Kategorien und im Guide markiert D-Pad-Bewegen nur die Zeile; die Liste öffnet erst mit **OK**
  (bzw. Tippen am Handy). **Zurück** setzt den Fokus auf den aktiven Tab (Live TV/Filme/Serien/Guide/Konto) und merkt sich
  die Rubrik; dabei erscheint „Noch einmal Zurück drücken, um die App zu beenden.“ – erst zweimal Zurück (innerhalb von
  etwa 2 Sekunden) beendet die App. In der Suche beendet Zurück zuerst die Suche.
- Optimiert für Android-TV-Fernbedienung (D-Pad) und Touch; Hoch- und Querformat werden unterstützt.

## Server installieren

1. Ordner `server/` per FTP/SFTP auf den eigenen Webspace hochladen, z. B. nach `/iptv/`.
   Voraussetzungen: PHP 7.4 oder neuer (getestet mit PHP 8.5), Schreibrechte für `data/`, `curl`-Erweiterung empfohlen
   (für Xtream-Aufrufe und XMLTV), HTTPS möglichst aktivieren.
2. `https://deine-domain.tld/iptv/admin/` öffnen.
   Erste Anmeldung: Benutzer `admin`, Passwort `admin` → das Panel verlangt **sofort** ein neues Passwort (mind. 8 Zeichen).
3. In den Einstellungen den Standard-Xtream-Zugang (Host, Benutzer, Passwort) eintragen und mit
   „Xtream-Verbindung testen“ prüfen. Optional Server 2 und Server 3 als Ersatz-Zugänge desselben Anbieters eintragen;
   „Aktiver Server“ bestimmt, welcher Server zuerst genutzt wird. Optional: `notify_email` für eine Mail bei neuen Geräten (wenn der Server Mail senden kann).
4. Optional `FORCE_HTTPS = true` in `server/config.php` setzen, sobald HTTPS läuft (leitet HTTP auf HTTPS um).
   Die TLS-Zertifikate des IPTV-Anbieters werden geprüft (`HTTP_VERIFY_TLS = true`); nur bei Anbietern mit
   kaputtem oder selbstsigniertem Zertifikat auf `false` setzen.
5. Geräte erscheinen automatisch in der Liste. Pro Gerät: **Bearbeiten** (Name, Gültig bis, Xtream-Zugang mit bis zu
   drei Servern, „Aktiver Server“, PIN, Kategorien ausblenden, Token erneuern), **Freigeben**, **Sperren**, **Löschen**.
6. `data/` ist per `.htaccess` geschützt (Apache). Bei **Nginx** bitte selbst sperren:
   `location ^~ /iptv/data/ { deny all; }`. Besser: HTTPS verwenden, damit Tokens und Passwörter verschlüsselt übertragen werden.

Weitere Admin-Funktionen: Protokoll der letzten Ereignisse (Login, Freigaben, Sperren, Mails, Backups – max. 200 Einträge),
Backup-Download der Datenbank (JSON), Rate-Limits (Login 5 Versuche/15 min, Aktivierung 10/10 min → HTTP 429),
Warnung wenn HTTPS fehlt. Die Startseite (`/iptv/`) zeigt Server-Adresse, Setup-Link `novatv://setup?server=…`,
APK-Download und die neueste Versionsinfo.

## App installieren und verbinden

1. `dist/NovaTV-2.11.0.apk` auf das Gerät bringen (USB, Download-Link des Servers oder GitHub-Release) und installieren
   („Unbekannte Quellen“ bzw. „Dieser Quelle vertrauen“ erlauben). Voraussetzung: Android 5.0 oder neuer.
2. App starten. Beim ersten Start erscheint **IPTV-Zugang (Xtream Codes)**: Anbieter-Adresse (z. B. `http://anbieter.de:8080`),
   Benutzername und Passwort eingeben und „Anmelden & speichern“ drücken. Optional Server 2 und Server 3 mit eigenen
   Zugangsdaten desselben Anbieters eintragen (Server 1 muss ausgefüllt sein). Mit der Fernbedienung: Nach der Eingabe mit
   **Zurück** die Bildschirmtastatur schließen, mit **Runter** zum nächsten Feld, am Ende **OK** auf „Anmelden & speichern“.
   Die Daten werden nur auf dem Gerät gespeichert; danach startet die App direkt (auch nach Neustart).
   Zugangsdaten ändern: **Konto → Zugang ändern**; Server manuell wechseln: **Konto → Server wechseln**; weitere Anbieter
   anlegen oder bearbeiten: **Konto → Anbieter verwalten (hinzufügen, bearbeiten, löschen)**; Anbieter wechseln: **Konto → Anbieter wechseln**
   (oder **Anbieter: …** in der Anmeldung); Geräteübertragung: **Konto → Anbieter & Daten teilen (QR-Code)** bzw. in der Anmeldung
   **Per QR-Code übertragen (Handy ↔ TV)** (QR-Code scannen, „Code eingeben“ oder QR-Code zeigen).
3. **Nur für den Wartungsserver:** Auf dem Startbildschirm „Wartungsserver (Geräte-Freigabe)“ wählen (oder den Setup-Link
   des Servers öffnen). Im Feld **Server-Adresse** die Adresse deines Servers eingeben, z. B. `https://deine-domain.tld/iptv`
   (auch `.../app.php` oder `.../admin` werden automatisch zur Basis-Adresse umgeschrieben).
4. „Verbinden & registrieren“ drücken. Die App zeigt **Geräte-Code (MAC)** und **Passwort** an und wartet auf Freigabe.
   Mit „MAC, Passwort & Server kopieren“ landen alle drei Werte in der Zwischenablage (z. B. für WhatsApp).
   Beides an den Administrator geben (oder selbst im Admin-Panel freigeben). Nach der Freigabe startet die App automatisch.
   Die Server-Adresse kann später unter **Konto → Server-Adresse ändern** gewechselt werden.

## Updates verteilen (In-App-Update)

- Version erhöhen: `versionCode` und `versionName` in `app/AndroidManifest.xml` **und** `VERSION_NAME` in
  `app/src/app/novatv/iptv/Config.java`.
- `tools/build_apk.sh` bauen: Es kopiert die neue APK nach `server/download/novatv.apk` und schreibt
  `server/download/version.json` (`code`, `name`, `apk`, `size`, `sha256`).
- Den Ordner `server/download/` auf den Webspace hochladen. Beim nächsten Start (oder unter Konto → „Nach Update suchen“)
  bietet die App das Update an: Herunterladen → Android-Installer bestätigen → fertig, Daten bleiben erhalten.
- Voraussetzung: Die neue APK ist mit **demselben Schlüssel** (`keystore/novatv.jks`) signiert und hat einen höheren
  `versionCode`. Beim ersten Update fragt Android einmalig nach der Erlaubnis „Unbekannte Apps installieren“ für NovaTV.
- Ohne In-App-Update geht auch: APK über die Download-Seite des Servers oder per USB installieren (drüberinstallieren).
- **Ohne eigenen Server (direkter Zugang):** Standard-Adresse ist das GitHub-Release
  `https://github.com/TheDeath82/NovaTV/releases/latest/download/version.json` (APK `novatv.apk` im selben Release).
  Beim Start und unter „Nach Update suchen“ prüft die App diese Adresse. In Konto → „Update-Adresse ändern“ kann man
  eine andere `version.json`-Adresse eintragen; **Standard** stellt die GitHub-Adresse wieder her, ein leeres Feld
  schaltet die Prüfung aus.
  Alternativ die neue APK einfach über die alte installieren (gleicher Schlüssel, Daten bleiben erhalten).
- **Für 32-Bit-Geräte (ARMv7):** Die App hat keine nativen Bibliotheken; dieselbe APK läuft auf 32- und 64-Bit-Geräten.
  Auf dem GitHub-Release liegt sie zusätzlich als `novatv-armv7.apk` (Inhalt identisch mit `novatv.apk`).
  Entscheidend für ältere Fernseher ist Android 5.0 oder neuer (die 2.2.0 verlangte Android 7.0).

## Hoster für den Webteil – geht auch GitHub?

**Für den direkten Zugang brauchst du keinen Hoster.** Ein Webspace ist nur nötig, wenn du den Wartungsserver
(Geräte-Freigabe, Verwaltung, In-App-Update) nutzen willst. Dann gilt:

**GitHub Pages reicht nicht.** GitHub Pages liefert nur statische Dateien aus (HTML, CSS, JS, Bilder).
Dort läuft **kein PHP** – `app.php`, `xtream.php`, `epg.php`, `stream.php` und `/admin/` funktionieren dort nicht.
GitHub ist trotzdem nützlich: als Code-Ablage und für **GitHub Releases** (fertige APK zum Herunterladen).

Für den PHP-Server gibt es zwei Wege:

| Möglichkeit | Geeignet für | Beispiele (Stand 2026) | Hinweis |
|---|---|---|---|
| **PHP-Shared-Hosting** (empfohlen für Einsteiger) | Familie/Freunde, wenige Geräte | All-Inkl, IONOS, Strato, Hostinger, Netcup Webhosting, Dogado | ab ca. 3–8 €/Monat, FTP-Upload, PHP 8, HTTPS/Let's Encrypt meist inklusive. Darauf achten: **PHP 7.4+**, **Schreibrechte** (läuft automatisch), **genug Speicher** für den EPG-Cache (wenige MB pro Sender) |
| **Kleiner VPS / Root-Server** | mehr Kontrolle, eigene Domain, viele Geräte | Hetzner (CX/CA), Netcup VPS, IONOS VPS, Contabo | ab ca. 4–6 €/Monat; PHP + Webserver (Apache/Nginx) + HTTPS selbst einrichten (z. B. mit Paket „PHP“ oder ISPConfig/Plesk) |

Empfehlung: Ein normales **PHP-Webhosting-Paket mit Domain und SSL** reicht völlig. `server/` per FTP hochladen,
`data/` muss beschreibbar sein, HTTPS einschalten, `FORCE_HTTPS = true` setzen – fertig.
Kostenlose Anbieter mit PHP (z. B. InfinityFree) gehen technisch auch, sind aber langsamer und für Streams über den
eigenen Server (Stream-Weiterleitung, EPG-Abruf) weniger zuverlässig.

## Eigene Anpassungen / neues APK bauen

- **Name / Branding**: `app/res/values/strings.xml` (`app_name`), `app/src/app/novatv/iptv/Config.java` (`APP_NAME`)
  und Icon/Banner über `tools/make_icons.py` bzw. eigene PNGs ersetzen. Danach neu bauen.
- **Texte / Sprachen**: Alle App-Texte stehen in `tools/i18n/strings.tsv` (eine Zeile pro Schlüssel, Spalten
  `de, en, es, tr, fr, it, pt, nl, pl, ru, el`). Nach Änderungen `python3 tools/gen_i18n.py` ausführen; das Skript
  schreibt `app/res/values/strings.xml` (Englisch) und `values-de` … `values-el`. Die `strings.xml`-Dateien nicht von
  Hand ändern. Server-Texte: `server/lang.php` (dieselben elf Sprachen), Admin-Panel: `server/admin/index.php`
  (Deutsch/Englisch).
- **Feste Server-Adresse**: in `Config.java` `DEFAULT_SERVER_URL` setzen, z. B. `https://deine-domain.tld/iptv`.
  Dann müssen Nutzer die Adresse nicht eintippen.
- **Eigenes Passwort-Geheimnis**: `PEPPER` in `Config.java` **und** `server/config.php` auf denselben neuen Wert ändern.
  Wichtig: Beide müssen identisch sein, sonst lehnt der Server die Geräte-Passwörter ab.
  Bereits freigegebene Geräte müssen danach neu registriert/freigegeben werden.
- **Build**: `tools/build_apk.sh` braucht JDK 17 und Android SDK (Plattform 34, Build-Tools 34.0.0).
  Standardpfade sind `/tmp/tools/jdk` und `/tmp/tools/sdk`; alternativ `ANDROID_SDK_ROOT` setzen.
  Das Skript kompiliert Ressourcen und Java (inkl. ExoPlayer-JARs), erzeugt `classes.dex`, signiert mit `keystore/novatv.jks`,
  prüft die Signatur und kopiert die APK nach `dist/`, `server/download/novatv.apk` und schreibt `version.json`.
- **Signatur**: `keystore/novatv.jks` und `keystore/keystore.properties` (Passwörter) geheim halten und sichern.
  Geht der Schlüssel verloren, lässt sich die App nicht per Update ersetzen (nur Neuinstallation mit Datenverlust).

## Server-Protokoll (Kurzreferenz)

| Aufruf | Zweck |
|---|---|
| `POST app.php` `action=activate&mac=..&password=..&app_version=..&model=..` | Gerät registrieren / Status abfragen (`pending`, `active` + Token + `pin` + `hidden_cats`, `blocked`, `expired`) |
| `POST app.php` `action=ping&token=..` | Sitzung, Freigabe und Kindersicherungs-Einstellungen prüfen |
| `GET app.php?action=config` | App-Name, Willkommenstext, Serverzeit |
| `GET xtream.php?token=..&action=get_live_categories` (usw.) | Xtream-Aufrufe, Parameter `category_id`, `stream_id`, `series_id`, `limit` werden durchgereicht; nutzt den aktiven Server der aktiven Anbieter-Gruppe zuerst und fällt bei Fehler auf deren Ersatz-Server (bis zu 3) zurück – nie auf einen anderen Anbieter |
| `GET epg.php?token=..&action=window&from=<unix>&to=<unix>&channels=101,102` | TV-Guide-Fenster: `{"ok":true,"channels":{"101":[{"s":..,"e":..,"t":"Titel","d":"Beschreibung","c":"Kategorie"}]}}` (Unix-Sekunden); fällt innerhalb der aktiven Anbieter-Gruppe auf Ersatz-Server zurück, wenn der aktive Server weder XMLTV noch Senderliste liefert |
| `GET stream.php?token=..&kind=live\|movie\|series&id=..&ext=..` | 302-Redirect zum Anbieter-Stream nach Token- und Statusprüfung; wählt den ersten erreichbaren Server der aktiven Anbieter-Gruppe (aktiver Server zuerst) |
| `GET stream.php?token=..&kind=catchup&id=..&start=YYYY-MM-DD:HH-MM&dur=1..600` | 302 auf `{host}/timeshift/{user}/{pass}/{dur}/{start}/{id}.ts` (Catch-up) |
| `GET download/version.json`, `GET download/novatv.apk` | Versionsinfo und APK für das In-App-Update (ohne Token erreichbar) |

Fehlercodes von `xtream.php`/`stream.php`/`epg.php`: `unauthorized`, `inactive`, `blocked`, `expired`, `xtream_not_configured`,
`xtream_unreachable`, `bad_upstream`, `bad_action`, `bad_request`; bei zu vielen Versuchen HTTP 429 `rate_limited`. Meldungen folgen `Accept-Language` in allen elf Sprachen.

## Ausblick: Windows-App und LG webOS (Plan, noch nicht umgesetzt)

### LG webOS: machbar – aber nur als neue Web-App

- **Machbarkeit:** Ja, technisch möglich. LG-Fernseher führen Apps in ihrer Web-Engine aus (HTML/CSS/JavaScript, Paket `.ipk`). Der Android-Code (Java, ExoPlayer, SQLite, Android-TV-Dienste) lässt sich nicht weiterverwenden; Oberfläche und Ablauflogik werden neu in JavaScript geschrieben. Xtream-Codes-API (JSON), XMLTV-Guide, direkter Zugang und Backup-Format lassen sich inhaltlich übernehmen.
- **Engine:** Chromium 53 (webOS 4, 2018/19) bis Chromium 132 (webOS 26, 2026). Ziel sollte webOS 4+ sein; webOS 3.x (2016/17, Chromium 38) ist zu alt für moderne Frameworks. Empfehlung: schlanker Kern ohne schweres Framework oder React/Enact mit Fallbacks für alte Engines.
- **Wiedergabe:** webOS spielt HLS nativ im `<video>`-Element ab (Hardware-Decoder). Rohe MPEG-TS-URLs (`.ts`) sind im Web-Engine in der Regel nicht abspielbar; die App muss deshalb die HLS-Adresse des Anbieters nutzen (`…/live/benutzer/passwort/ID.m3u8`) oder ein kleiner eigener Server/Proxy remuxt den TS-Strom. Native HLS-Wiedergabe umgeht CORS; hls.js/MSE braucht CORS-Header des Anbieters.
- **Grenzen:** Keine Aufnahme von IPTV-Streams oder USB-Speicher für Drittanbieter-Apps (LG bietet dafür keine API); nur ein Video-Element gleichzeitig; Timeshift/Catch-up nur, wenn der Anbieter HLS-Catch-up liefert (rohe TS-Archiv-URLs gehen nicht); kein Hintergrund-Player; Speicher über IndexedDB/localStorage statt SQLite (800.000 Sender nur mit Paging); Fernbedienung: eigene räumliche Navigation mit Pfeiltasten.
- **Installation und Verteilung:**
  - *LG Apps (Content Store):* offizieller Weg über LG Seller Lounge mit Entwickler-/Partnerkonto und Prüfung (UX-Szenario, Selbstcheck, Rechte an den Inhalten). Ob eine reine IPTV-Client-App zugelassen wird, entscheidet LG im Einzelfall; nur dieser Weg funktioniert ohne Entwicklerkonto auf jedem LG-TV.
  - *Developer Mode:* kostenloses LG-Entwicklerkonto, App „Developer Mode“ auf dem TV, PC mit `@webos-tools/cli` (`ares-package`, `ares-install`) oder webOS Studio. Die Sitzung läuft höchstens 1000 Stunden; vor Ablauf im Developer-Mode-Fenster **EXTEND** drücken, sonst werden die so installierten Apps entfernt.
  - *Homebrew Channel:* komfortabel, setzt aber je nach Modell/Firmware RootMyTV voraus (nicht überall möglich) oder läuft ebenfalls im Developer-Mode-Zeitfenster.
- **Fazit:** Als Web-App mit HLS gut machbar (Live, Filme, Serien, Guide, Suche, Favoriten, Länderfilter, Resume, Ablauf-Hinweis; ohne Aufnahmen). Für „einfach installieren“ auf fremden LG-Fernsehern braucht es den LG Store; sonst bleibt Developer Mode/Homebrew mit Zeitlimit. Test im webOS-Simulator (webOS Studio) und auf einem echten Gerät mit webOS 4–26.

### Windows-App: Plan

- **Empfohlener Weg:** .NET 10 + WinUI 3 (C#, selbstenthaltene EXE/MSIX) mit **libmpv** oder **LibVLCSharp** als Player. Beide spielen MPEG-TS, HLS, Timeshift-/Catch-up-Adressen und lokale Aufnahmen mit Hardware-Decodierung. Xtream-API, XMLTV, DirectEpg, Favoriten, Einstellungen und Backup-Format werden aus dem Java-Code nach C# portiert; Katalog und Guide liegen wieder in SQLite.
- **Alternativen:** Tauri 2 (Rust + Web-Oberfläche, klein, Oberfläche teilbar mit der webOS-App) + libmpv als Sidecar; oder Electron + React + mpv/ffmpeg (schnell entwickelt, aber groß und mehr RAM).
- **Etappen:**
  1. Datenlogik: Xtream-Client, direkter Zugang, SQLite-Katalog (Live/Filme/Serien, Paging, Länderfilter), XMLTV/Ersatz-EPG, Einstellungen und Backup (JSON), Update-Prüfung über `version.json`.
  2. Oberfläche: Tabs Live TV, Filme, Serien, Guide, Suche, Konto; Tastatur-/Fernbedienungs-Navigation (Pfeile, Enter, Zurück, Ziffern), Maus/Touch.
  3. Player: libmpv (Live, Zappen, OSD, Timeshift, Catch-up, Filme/Serien/Weiterschauen, Aufnahmen als `.ts`/`.mp4`), Fehlerdialog/Retry.
  4. Komfort wie 2.8.0: letzten Sender fortsetzen, Ablauf-Warnung, Update-Suche, Export/Import der Sicherung, Länderfilter, Kindersicherung (PIN), bis zu zehn Anbieter mit je bis zu drei Server-Zugängen.
  5. Verpackung: selbstenthaltenes Setup (MSIX oder NSIS/Inno Setup), signierte EXE, Update über GitHub-`version.json` + Setup-Download; Tests in einer Windows-10/11-VM (x64, ARM64 optional).
- **Aufwand:** Datenlogik und Oberfläche sind der Hauptteil; mit libmpv/LibVLCSharp ist der Player der kleinste Teil. Grobe Schätzung: 4–8 Wochen Nebenarbeit bis zur ersten stabilen Version. Lizenzen beachten: libmpv = GPL (Quellen/Nots mitliefern), LibVLCSharp = LGPL.
- **Gemeinsam nutzbar:** Backup-Datei (`novatv-backup.json`), Update-Format (`version.json`) und Xtream-Zugang bleiben identisch; Android, Windows und webOS können dieselben Zugangsdaten und Sicherungen verwenden.

## Geprüft / nicht geprüft (Version 2.11.0)

- **Gebaut (2.11.0):** APK erfolgreich kompiliert, verlinkt und mit v1/v2/v3 sowie demselben Zertifikat wie 2.10.0 signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`, SHA-256 `3c08c5332c88ff33f57a8aadb2fa713d00a7662a8cf0f4182cad39bbbf48e4ba`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 24, versionName 2.11.0, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV in allen elf Sprachen. `dist/NovaTV-2.11.0.apk` (2.609.282 Bytes, SHA-256 `d29659a57eafd3cc5954fe5d5bc113669cc162c9e5498fe19e3f9ec8194b0fc5`) ist identisch mit `dist/NovaTV-2.11.0-armv7.apk`, `server/download/novatv.apk` und `server/download/version.json` (code 24, name 2.11.0, apk `novatv.apk`, gleiche Größe und SHA-256); die `.idsig`-Datei wurde entfernt. Keine neuen Bibliotheken; APK 434 KB größer als 2.10.0 (Texte in elf Sprachen, neue Ansichten).
- **Server-Test (`tools/test_server.py`, PHP 8.3.6 + Mock-Xtream):** **260 Prüfungen bestanden** (`ALL TESTS PASSED`, 20 neu: Fehlermeldungen in zehn Sprachen, Admin-Panel Deutsch/Englisch). PHP-Lint (`php -l`) für `server/inc.php`, `server/app.php`, `server/admin/index.php` ohne Fehler.
- **Texttabelle:** `tools/i18n/strings.tsv` mit 647 Schlüsseln in zwölf Spalten (Schlüssel + elf Sprachen); `python3 tools/gen_i18n.py` erzeugt alle elf `strings.xml` fehlerfrei; Platzhalter (`%1$s`, `%d` usw.) in allen Sprachen geprüft (keine Abweichungen). Die alten Dateien `strings_activation.xml`/`strings_transfer.xml` (auch `values-de/`) sind entfernt; alle Java-Texte kommen aus der Tabelle.
- **Änderungen durch das Code-Review in drei Runden (2.11.0):**
  - Server: Daten- und Rate-Limit-Schreibvorgänge atomar (Lock-Datei, Temp-Datei, Umbenennen, Abbruch bei Schreibfehler); alte Rate-Buckets werden bereinigt; `str_limit` schneidet UTF-8-sicher; `is_https_request` vertraut Proxy-Headern nur mit neuem `TRUST_PROXY` in `config.php`; Host-Prüfung in Weiterleitungen, Basis-URL und E-Mails; JSON-Ausgaben, Backups und EPG-Dateien mit `JSON_INVALID_UTF8_SUBSTITUTE`; eindeutige EPG-Temp-Dateien; Admin-Logout nur per POST mit CSRF, Datums- und Textprüfung, Xtream-Passwort nicht getrimmt, Ablaufdatum nur numerisch; `app.php` nutzt `str_limit` und validierten Host.
  - Katalog und Cache: Katalog-Commit erst nach erfolgreichem Speichern der Datei, gemeinsamer Zähler über Seiten, Abbruch bei gelöschtem Katalog; `clearCache` leert Datenbank, Katalog, Ersatz-EPG und Bilder; Backup-Import validiert und begrenzt ausgeblendete Kategorien; DirectEpg setzt ohne Zugang keine Fehlmarkierung und stoppt Abrufe nach Zeitüberschreitung; `Loc.textContext` synchronisiert; `ImageLoader` legt sein Verzeichnis neu an.
  - Aufnahmen, Player, Transfer, Update: `RecordingService` ruft bei jedem Start `startForeground` auf, beendet auf dem Hauptthread, räumt Datei und Zustand auf, bricht HLS bei fehlendem Segment ab, begrenzt Abrufe auf 64 MB, vergibt Kollisions-Suffixe und meldet fehlgeschlagenen Start; Player nutzt `getPlayWhenReady()`; Transfer-Server schließt den Client bei Stopp und fängt Fehler ab; Update-Empfänger wird bei Fehlern abgemeldet, Fortschrittsdialog beim Beenden geschlossen.
  - Aktivierung und Lebenszyklus: Server-Polling pausiert im Hintergrund, nutzt Sequenznummern und zeigt den Setup-Link erst nach Bestätigung; Anmeldung verwirft alte Antworten; Hauptbildschirm fragt vor versteckten Kategorien nach der PIN, übernimmt keinen Import in gesperrte Kategorien, lädt den Tab nach Drehung/Aktualisierung neu, verwirft alte Guide-Antworten, begrenzt den EPG-Cache auf 1500 Einträge und aktualisiert automatisch nur im Vordergrund.
  - Vereinfacht/entfernt: leere `NovaApp.onCreate`, ungenutzte Felder, Überladungen und Hilfsmethoden (`showLoading`, `tileAtForEpg`, `worker`, `getDirectPass`, ungenutzte 5-Argument-Überladung des EPG-Fensters – der Aufrufer nutzt jetzt die 6-Argument-Form), doppelte Helfer und doppelte Aktualisierungsaufrufe.
- **Geprüft mit dem finalen Build 2.11.0 (SHA-256 `d29659a57eafd3cc5954fe5d5bc113669cc162c9e5498fe19e3f9ec8194b0fc5`):**
  - **Handy-Emulator Android 11/API 30 x86_64, 540×960 px bei 240 dpi, Mock-Xtream `10.0.2.2:18080` (Testvideo MPEG-TS und MP4, XMLTV):** Installation des finalen APK, frische App-Daten, Anmeldung im direkten Zugang „Mock“ als Benutzer `test`; Katalog mit Live-Liste und „Now“-EPG; Live-Wiedergabe mit OSD und Bild; Direktaufnahme im Live-OSD (Dienst startete, `.ts`-Datei 1,3 MB); Filmwiedergabe (HTTP-Anfrage `/movie/test/test/301.mp4`); Guide mit XMLTV-Sendungen (Now/Nächste); Teilen-Bildschirm; Sprache auf Deutsch, Design OLED-Schwarz; Drehung während „Liste & TV-Guide aktualisieren“; keine `FATAL EXCEPTION`/ANR-Meldungen in `logcat`.
  - **Android-TV-Emulator Android 11/API 30 x86, 1920×1080, D-Pad-Fernbedienung, Systemsprache Englisch:** Anmeldung im direkten Zugang per D-Pad und Tastatur; Live-Liste mit EPG; Live-Player mit OSD (OK/Up/Down/Ziffern/Rück), Bild und Fokus auf den OSD-Tasten; Rückkehr zur Live-Liste mit Fokus; Tab-Wechsel per D-Pad zu Guide und Konto; nach `force-stop` und Neustart öffnet sich der Hauptbildschirm mit erhaltenem Anbieter und Live-Liste; keine `FATAL EXCEPTION`/ANR-Meldungen, Crash-Puffer leer.
  - **Zusätzlich mit früheren 2.11.0-Test-Builds geprüft (vor den Korrekturen; Oberfläche und Texte unverändert):**
    - Sprachen: Systemsprache (Englisch auf dem Emulator), Deutsch, Polnisch, Russisch und Griechisch umgeschaltet; Oberfläche, Konto-Karten, Dialoge, Datumsformate und Aufnahmenliste wechseln sofort; Russisch/Griechisch auf schmalem Bildschirm: die Tab-Leiste passt sich an und schneidet nichts ab. Sprache bleibt nach App-Neustart erhalten.
    - Darstellung: Hell, OLED-Schwarz (echtes Schwarz) und Automatisch; Automatik zeigte am Tag hell und nach Umstellen der Geräteuhr auf 20:30 Uhr OLED-Schwarz, nach Zurückstellen wieder hell. Der Player blieb dunkel.
    - Player (Testvideo mit zwei Tonspuren Deutsch/Englisch und zwei Untertitelspuren): OSD auf Deutsch; Zahnrad-Dialog „Wiedergabe“ mit Tonspur, Untertitel („Aus“ → „Deutsch“), Bildformat (Original, 16:9, 4:3, Füllen) und Geschwindigkeit (1× → 1,5×); bei Live nur Bildformat.
    - Aufnahmen: Vorlauf 1 min und Nachlauf 30 s–5 min in Konto; geplante Aufnahme aus dem Guide, Überschneidungsdialog mit „Ersetzen“; Aufnahmenliste mit Speicherort, freiem Platz, Plan und Datei; Direktaufnahme (1,8 MB), Export nach Downloads, Löschen per Langdruck; Speicher ca. 53 MB PSS bei zwei offenen Activities.
- **Nicht geprüft (2.11.0):** echte Geräte/Android-TV-Boxen mit Fernbedienung, Android 5–10 und 12+, Querformat/Tablet im Alltag (nur kurze Drehung während einer Aktualisierung), alle zehn Übersetzungen im Detail auf dem Gerät (Deutsch, Englisch, Polnisch, Russisch und Griechisch in Emulator-Tests; Spanisch, Türkisch, Französisch, Italienisch, Portugiesisch und Niederländisch nur über Tabelle, Generator und Server-Tests), Wiedergabe echter Anbieter-Streams (nur Mock mit Testvideo), Aufnahmen über mehrere Stunden oder Sendungsgrenzen, Konflikt mit drei oder mehr Plänen, HLS-Aufnahmen und Aufnahmen auf echtem externem Speicher, Untertitelformate ASS/VobSub, Tonspur-Wechsel bei echten Streams, Lesbarkeit der kleinen Tab-Schrift in langen Sprachen auf kleinen Fernsehern, RAM-Messung auf echten alten Geräten, In-App-Update von 2.10.0 auf 2.11.0 (nur Installation per `adb`), QR-Übertragung mit dem finalen Build.
- **Bildschirmfotos:** `screenshots/2.11.0/`: 01 Konto dunkel (Sprache & Design, Aufnahmen), 02 Konto hell, 03 Design-Dialog, 04 Start auf Russisch, 05 Konto Griechisch, 06 Sprachwahl Griechisch, 07 Live hell, 08 Live-OSD, 09 Bildformat-Dialog, 10 4:3, 11 Wiedergabe-Einstellungen, 12 Geschwindigkeit 1,5×, 13 Untertitel, 14 Guide/Aufnahme geplant, 15 Überschneidung, 16 Aufnahmenliste hell, 16b Konto hell/automatisch, 17 Automatik abends (OLED), 18 Automatik tagsüber (hell), 19 Android TV Anmeldung, 20 Android TV Live, 21 Android TV Player-OSD, 22 Android TV Guide, 23 Android TV Konto, 24 Handy Live-Player (finaler Build), 25 Handy Guide, 26 Handy Teilen, 27 Handy Konto Deutsch, 28 Handy Konto OLED-Schwarz.

## Geprüft / nicht geprüft (Version 2.10.0, durch 2.11.0 ersetzt)

- **Gebaut (2.10.0):** APK erfolgreich kompiliert, verlinkt und mit v1/v2/v3 sowie demselben Zertifikat wie 2.9.0 signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`, SHA-256 `3c08c5332c88ff33f57a8aadb2fa713d00a7662a8cf0f4182cad39bbbf48e4ba`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 23, versionName 2.10.0, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV, Berechtigung `android.permission.CAMERA`. `dist/NovaTV-2.10.0.apk` (2.175.032 Bytes, SHA-256 `06cdbac622ce58ed90e967962b72a1409b71059212e5379be7a31a0b437a65b3`) ist identisch mit `dist/NovaTV-2.10.0-armv7.apk`, `server/download/novatv.apk` und `server/download/version.json` (code 23, name 2.10.0, apk `novatv.apk`, gleiche Größe und SHA-256); die `.idsig`-Datei wurde entfernt. Keine Warnungen beim Build.
- **Server-Test (`tools/test_server.py`, PHP 8.5 + Mock-Xtream):** **240 Prüfungen bestanden** (Servercode gegenüber 2.9.0 unverändert).
- **Änderungen 2.10.0 (App):**
  - `Transfer`: `formatCode` (`ABCD EFGH`), `normalizeCode` (Großbuchstaben, ohne Leerzeichen/Bindestriche), `parseAddress` (`host:port`, Port 1024–65535), `parseManual` (prüft und normalisiert Adresse und 8-Zeichen-Code selbst). Neuer Server-Endpunkt `GET /info?k=<Code>` (nur mit gültigem Einmal-Schlüssel; Antwort `{"ok":true,"m":"send|recv","d":"<Gerät>"}`; beendet die Sitzung nicht und zählt nicht als Fehlversuch; falscher Schlüssel weiter 403 und Fehlversuch). Neuer Client `fetchInfo` für die Code-Eingabe; `startServer` bekommt den Gerätenamen für `/info`; `handleClient` liefert `DONE`/`KEEP_RUNNING`/`BAD`. `push`, `fetchInfo` und `pull` nutzen gemeinsame HTTP-Helfer (`request`/`requestOnce`); ein HTTP-Fehler wie 403 bricht die Host-Liste sofort ab. Entfernt: `validCode`, `isRunning`, tote Prüfungen und der ungenutzte Parameter `reverseHorizontal` in `decodeQr` (Signatur `decodeQr(byte[] yuv, int width, int height)`). `startQr`/QR-Erzeugung bleibt abbrechbar.
  - `TransferActivity`: QR-Ansicht zeigt unter dem QR-Code den 8-Zeichen-Code und die Adresse; neue Ansicht **„Code eingeben“** (Adresse und 8-Zeichen-Code, Eingabeprüfung, „Verbinde …“, klare Meldungen für Adresse, Code, falschen/abgelaufenen Code, ungültige Antwort und fehlende Verbindung); **„Code eingeben“** auf der Startseite und im Scanner; Scanner mit **„Taschenlampe an/aus“** (nur bei `FLASH_MODE_TORCH`), **„Frontkamera“/„Hinterkamera“** (nur bei Vorder- und Rückkamera), **„Code eingeben“** und **„Erneut scannen“**. Kameraauswahl über `CameraInfo`; QR-Größe auf Fernsehern 30 % der Bildschirmhöhe (mindestens 160 dp), damit Code, Adresse, Status und „Zurück“ ohne Scrollen sichtbar sind.
  - **Code-Review und Korrekturen (frischer Blick):**
    - Taschenlampe: Doppeltipp-Rennen behoben; der Sollzustand wird auf dem Kamerathread aus `torchOn` gebildet.
    - Asynchrone Antworten: neues `opSeq` (Generation) für `/info`, Abruf, Senden und QR-Erzeugung; `netBusy`/`preparing` verhindern Doppelaktionen. `onPause` bricht eine laufende Code-Verbindung ab („Verbindung abgebrochen. Bitte erneut versuchen.“) und bricht Start-Operationen ab („Übertragung abgebrochen …“); Scanner setzt die Scan-Generation zurück. Veraltete Antworten werden ignoriert (kein alter Dialog nach Abbruch).
    - Scanner: Kamerazustand liegt auf dem Kamerathread (`camera`, `handledEpoch`) und wird mit `cameraLock`, `cameraGen`, `scanEpoch`, `cameraReady`, `torchAvailable` abgesichert; veraltete Scan-Treffer werden verworfen. Entfernt: `decodeBusy`, `qrHandled`, `cameraOpening`, `cameraSupportsTorch`; `stopCamera` gibt nur noch frei; Taschenlampe, Frontkamera und „Erneut scannen“ nutzen den neuen Zustand. Ein ungültiger QR-Code beendet den Scanner nicht mehr (Meldung bleibt, „Erneut scannen“ setzt zurück); ein Kamera-Öffnungsfehler bleibt im Scanner mit Hinweis und „Erneut scannen“.
    - Vereinfachung: `stopActiveWork`, `showScanSearching` und gemeinsames Aufräumen; doppelte `showStartPane`/`closeScan`-Aufrufe entfernt; `handleReceivedJson` ruft kein zweites `showStartPane` mehr.
    - Vorschauformat: `choosePreviewSize` bevorzugt 4:3 (1280×960) statt 1280×720; das passt zur Vorschaufläche und hält QR-Codes für den Decoder quadratisch (auf dem Emulator mit Bilddatei-Kamera nötig, auf echten Geräten besser für quadratische QR-Codes).
  - `activity_transfer.xml`, `strings_transfer.xml`, `values-de/strings_transfer.xml`: neue Ansichten, Schaltflächen und Texte auf Deutsch und Englisch; nicht mehr gebrauchter Titel `transfer_code_title` entfernt (Layout nutzt `transfer_enter_code`).
  - `AndroidManifest.xml`: versionCode 23 / versionName 2.10.0; `Config.VERSION_NAME = "2.10.0"`.
- **Geprüft (finaler Build 2.10.0, Handy-Emulator Android 11/API 30, Deutsch und Englisch, Mock-Gegenstelle `10.0.2.2:18080`, Code `K7Q2 M9XD`):**
  - Installation des finalen 2.10.0-APK (versionCode 23) auf frischen App-Daten; Oberfläche auf Deutsch und Englisch; keine Abstürze in `logcat`.
  - Code-Eingabe: Adresse ohne Port → Hinweis „Bitte die Adresse mit Port eintragen …“ (Englisch „Please enter the address with port …“); falscher Code (`AAAAAAAA`) → Server 403 und Meldung „Der Code ist falsch oder abgelaufen. Bitte auf dem anderen Gerät einen neuen Code zeigen.“; richtiger Code klein und mit Leerzeichen (`k7q2 m9xd`) → `/info`, `/pull` und Dialog „Daten übernehmen?“ mit „Empfangene Daten von ‚Mock Peer‘: 1 Anbieter, 1 Server · 1 Favorit“; **Abbrechen** → „Nichts übernommen.“; **Ersetzen** → Anbieter übernommen, App öffnet den Hauptbildschirm (der Mock-Host ohne `http://` ist danach erwartungsgemäß nicht erreichbar).
  - Scanner: Kamera-Berechtigung (Deutsch „Bei Nutzung der App“), Vorschau und Status „Suche QR-Code …“; Schaltflächen „Taschenlampe an“, „Code eingeben“, „Erneut scannen“; Tippen auf „Taschenlampe an“ wechselt zu „Taschenlampe aus“ und zurück (die Emulator-Kamera meldet in diesem Aufbau `FLASH_MODE_TORCH`). Die Frontkamera-Umschaltung war in diesem Lauf ausgeblendet, weil der Emulator nur eine Kamera meldete; siehe die Tests mit demselben App-Code unten.
  - In-App-Update: 2.9.0 (versionCode 22) mit gespeichertem Anbieter installiert; beim Start Dialog „Update verfügbar – Version 2.10.0 ist verfügbar (du hast 2.9.0). Jetzt installieren?“; **Installieren** lud die Release-APK von GitHub, der Android-Installer bestätigte „Möchtest du ein Update dieser vorhandenen App installieren? Deine bisherigen Daten gehen dabei nicht verloren.“; nach der Installation versionCode 23 / versionName 2.10.0, Anbieter und Zugangsdaten erhalten (Konto: Benutzer „mock“).
- **Zusätzlich mit demselben App-Code geprüft (Test-Build 2.9.0/22, SHA-256 `93818b986622632ce45b07b335f46f58515107ef7278cb96e6dd631cfd259b23`; danach nur Versionsnummern auf 2.10.0/23 geändert):**
  - Code-Eingabe: leere Adresse → Hinweis; zu kurzer Code → Code-Hinweis.
  - Verzögerter `/pull` (8 s): Währenddessen „Code eingeben“ geöffnet; danach blieb die Code-Ansicht offen, kein alter Dialog (früherer Fehler behoben).
  - Verzögertes `/info` (8 s) und Home/Pause: Nach Rückkehr Code-Ansicht, Status „Verbindung abgebrochen. Bitte erneut versuchen.“, Schaltfläche wieder aktiv, Eingaben erhalten; Mock-Protokoll zeigte nur `GET /info`.
  - Scanner (Bilddatei-Kamera, 4:3-Vorschau 1280×960): gültiger QR (Sende-Modus) → Dialog „Daten übernehmen? von ‚Mock Peer‘“; ungültiger QR → Meldung „Das ist kein NovaTV-Übertragungscode. Bitte ‚Erneut scannen‘ drücken.“ bleibt im Scanner; „Erneut scannen“ liest erneut; „Frontkamera“ wechselt die Beschriftung auf „Hinterkamera“ und zurück, die Kamera wird neu geöffnet; gültiger QR mit Frontkamera → Dialog; „Code eingeben“ aus dem Scanner öffnet die Eingabe; Home/Resume im Scanner: Scanner, Kamera und Status bleiben erhalten, „Erneut scannen“ funktioniert; keine Abstürze in `logcat -b crash`.
  - Taschenlampe mit Bilddatei-Kamera: Die Emulator-Kamera meldete keinen Dauerlicht-Modus, die Schaltfläche blieb dort ausgeblendet (auf dem finalen Build mit Emulator-Kamera siehe oben).
  - Hinweis zum Kamera-Testaufbau: Die Emulator-Bilddatei-Kamera dreht in diesem Aufbau das Kamerabild um 90° und schneidet es zu. Das Testbild (1280×960) enthielt den QR-Code deshalb um 90° gedreht passend zur Kamera; das ist keine App-Änderung.
  - **Nicht geprüft (2.10.0):** echte Geräte und echtes WLAN (Testadresse war `10.0.2.2:18080`, Kamera eine Emulator-/Bilddatei-Kamera), Taschenlampe mit echtem LED-Blitz, Geräte mit nur einer Kamera, Kamera-Öffnungsfehler (nur per Code abgedeckt), Spiegelung der Frontkamera auf echten Geräten, Code-Eingabe mit Fernbedienung auf dem TV, Tablet/Querformat, Android 5–10 und 12+, QR-Scan mit dem finalen 2.10.0-Build (nur mit dem Test-Build desselben App-Codes), Regressionen bei Video/Aufnahmen/Timeshift/Kindersicherung/Backup.
- **Bildschirmfotos:** `screenshots/2.10.0/`: Handy (Deutsch) 01 Teilen-Start mit „Code eingeben“, 02 Code-Eingabe, 03 falscher Code, 04 „Daten übernehmen?“, 05 „Nichts übernommen.“, 06 Empfangs-QR mit Code und Adresse, 07 Kamera-Berechtigung, 08 Scanner mit Taschenlampe, „Code eingeben“ und „Erneut scannen“.

## Geprüft / nicht geprüft (Version 2.9.0, durch 2.11.0 ersetzt)

- **Gebaut (2.9.0)**: APK erfolgreich kompiliert, verlinkt und mit v1/v2/v3 sowie demselben Zertifikat wie 2.8.0
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`, SHA-256 `3c08c5332c88ff33f57a8aadb2fa713d00a7662a8cf0f4182cad39bbbf48e4ba`);
  `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 22, versionName 2.9.0, `sdkVersion 21`, `targetSdkVersion 34`,
  Label NovaTV, Berechtigung `android.permission.CAMERA` (Kamera-Features als nicht erforderlich markiert, damit die App auf
  TV-Geräten ohne Kamera installierbar bleibt). `dist/NovaTV-2.9.0.apk` (2.166.840 Bytes, sha256
  `88eb1b9e331b232f16c6e51bd122a9c2c7c94ef4211637b1d9ce17e95dfbe8b3`) ist identisch mit `dist/NovaTV-2.9.0-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 22, name 2.9.0, apk `novatv.apk`, gleiche Größe und SHA-256);
  die `.idsig`-Datei wurde entfernt.
- **Server-Test (`tools/test_server.py`, PHP 8.5 + Mock-Xtream)**: **240 Prüfungen bestanden** (Servercode gegenüber 2.8.0 unverändert).
- **Änderungen 2.9.0 (App):**
  - `Transfer`: QR-Inhalt `novatv://transfer?v=1&m=send|recv&h=<IPs>&p=<Port>&k=<8 Zeichen>&d=<Gerät>`; Parsen mit strenger Prüfung
    (Schema, Host, Version, Modus, Token `[A-Z2-9]{8}`, Port 1024–65535, höchstens 6 IPv4-Adressen); lokale IPv4-Adressen mit
    WLAN/Ethernet zuerst; QR-Bild mit ZXing (Fehlerkorrektur M, 2 Module Rand); Decoder für die Y-Ebene der Kameradaten (NV21/YUV);
    temporärer lokaler Server auf einem zufälligen Port (alle Schnittstellen, einmaliger Schlüssel, 512 KB Höchstgröße, 15 s
    Socket-Zeitlimit, 8 Fehlversuche, Schlüsselvergleich mit `MessageDigest.isEqual`); Client `push` (POST `/push?k=…`) und `pull`
    (GET `/pull?k=…`) mit Host-Liste, 4 s Verbindungs- und 12 s Lese-Zeitlimit, Prüfung der Antwortgröße. Der Server prüft
    empfangene Daten vollständig mit `Prefs.sanitizeTransfer`, bevor er sie annimmt. Er antwortet mit 403 (falscher Schlüssel),
    404 (falscher Pfad/Methode), 400 (ungültige Größe/JSON/Nutzlast) oder 413 (zu groß) und bleibt nach Client-Fehlern bis zu
    8 Versuche lang erreichbar. Der Server stoppt nach einem erfolgreichen Transfer, beim Verlassen des Bildschirms (Pause/Zurück)
    und nach 180 Sekunden.
  - `TransferActivity`: drei Ansichten (Start, QR-Code, Scanner); „Empfangen – QR-Code zeigen“, „Senden – QR-Code zeigen“,
    „QR-Code scannen“ (nur bei `Camera.getNumberOfCameras() > 0`; TV ohne Kamera zeigt nur QR-Codes); Kamera mit der
    `android.hardware.Camera`-API, Laufzeit-Erlaubnis, eigener Kamerathread, Vorschau, Autofokus, Pause/Resume-Schutz; Dialoge
    „Senden“ (Bestätigung mit Zusammenfassung) und „Daten übernehmen?“ mit **Ersetzen / Zusammenführen / Abbrechen**; nach dem
    Import `Api.clearCache` und Neustart der MainActivity mit `NEW_TASK|CLEAR_TASK`; verständliche Fehlermeldungen (u. a.
    ungültiger QR-Code, keine Verbindung, abgelaufener QR-Code, Liste voll, zu viele Fehlversuche, Zeit abgelaufen). Wird der
    Bildschirm während der QR-Erstellung verlassen, wird der Server sofort wieder geschlossen.
  - `Prefs`: `buildTransfer` (alle Anbieter mit Servern, aktivem Server und Profil; aktiver Anbieter; Einstellungen `zap_fav`,
    `resume_last`, `country_filter`) – ohne Wartungsserver-Sitzung und ohne Geräte-Identität; `sanitizeTransfer` (Art, Version,
    höchstens 10 Anbieter mit je höchstens 3 Servern, nur bekannte Profilschlüssel, bekannte Einstellungen, Länderkürzel
    normalisiert und ohne Doppelte); `summarizeTransfer` (Anzahl Anbieter, Server, Favoriten, Merkliste, Weiterschauen,
    Erinnerungen, geplante Aufnahmen, PINs); `importTransfer`: **Ersetzen** löscht lokale Profile und Einstellungen, übernimmt
    alle Anbieter, den aktiven Anbieter und die Einstellungen und setzt den Modus auf direkt (Wartungsserver-Token wird
    entfernt); **Zusammenführen** behält vorhandene Anbieter, Profile, aktiven Anbieter und Einstellungen, ergänzt bei gleichem
    Konto (Host + Benutzername auf einem beliebigen Server) fehlende Server, einen leeren Namen und ein fehlendes Profil, hängt
    neue Anbieter bis 10 an und überspringt weitere als „übersprungen (Liste voll)“.
  - `ActivationActivity`: neue Taste „Per QR-Code übertragen (Handy ↔ TV)“, Fokusreihenfolge erweitert; `EXTRA_PICK` öffnet die
    Anbieterliste sofort (Konto → Anbieter verwalten).
  - `MainActivity`: im direkten Zugang immer sichtbare Tasten **„Anbieter verwalten (hinzufügen, bearbeiten, löschen)“**
    (öffnet ActivationActivity mit Anbieterliste) und **„Anbieter & Daten teilen (QR-Code)“** (öffnet TransferActivity);
    während laufender Listen-Aktualisierung mit Hinweis gesperrt; „Anbieter wechseln“ bleibt nur bei mehreren Anbietern sichtbar.
  - Mehrsprachigkeit: neue Texte in `res/values/strings_transfer.xml` (Englisch) und `res/values-de/strings_transfer.xml` (Deutsch),
    `main_acc_manage_providers` / `main_acc_transfer` und `act_transfer_button` in beiden Sprachen, Java-Texte über `Loc.t(de, en)`.
  - `AndroidManifest.xml`: versionCode 22 / versionName 2.9.0, `CAMERA`-Berechtigung, `uses-feature camera`/`camera.any`
    `required=false`, `TransferActivity` (`exported=false`, `configChanges`); `Config.VERSION_NAME = "2.9.0"`.
  - `app/libs/zxing-core-3.5.3.jar` (Apache-2.0, SHA-256 `8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82`).
- **Code-Review (frischer Blick) und Korrekturen:**
  - `detectCamera`: entscheidet über die tatsächliche Kamerazahl statt über das Kamera-Feature (der TV-Emulator meldete Kamera-Features ohne Kamera).
  - Kamera-Lebenszyklus: `resumed` ist `volatile`, Kamera wird beim Pausieren/Bildschirmwechsel abgebrochen bzw. freigegeben, QR-Sitzung bei Pause beendet.
  - QR-/Scan-Ansichten: Fokus liegt auf „Abbrechen“/„Zurück“ (D-Pad), „Verbinde …“-Hinweis wird vor dem Übernahmedialog gelöscht, Server-Callbacks beenden die Sitzung sauber (`cancelQrSession`).
  - Server: Nutzlast wird vor der Annahme vollständig geprüft; Fehler einzelner Clients beenden die Sitzung nicht; Wiederholungsschutz 8 Versuche; Zeitüberschreitung 180 s beendet Server und Sitzung.
  - `startQr`: Wird der Bildschirm während der QR-Erstellung verlassen, wird der soeben gestartete Server sofort geschlossen und die Sitzung als abgebrochen gemeldet (kein Server im Hintergrund).
  - Ungenutzte Felder/Importe entfernt; Token-Format und Passwort-Alphabet abgeglichen (`ABCDEFGHJKLMNPQRSTUVWXYZ23456789`, 8 Zeichen, keine verwechselbaren Zeichen).
- **Handy-Test 2.9.0** (Pixel-5-Emulator Android 11/API 30, 1080×2340, Mock mit Anbieter A = 2 Server `18080`/`18081`, B, C; Systemsprache Englisch und Deutsch):
  - Konto (Englisch): neue Tasten „Manage providers (add, edit, delete)“, „Share providers & data (QR code)“, „Switch server“ sichtbar; „Manage providers“ öffnet die Anbieterliste sofort („Choose provider“ mit Wohnzimmer (active) und „+ New provider“).
  - Anbieter B („Handy Zweit“, 1 Server `18082`) und C („Handy Dritt“, 1 Server `18083`) über Konto → Manage providers → New provider angelegt; Anbieterwechsel zurück zu A über Konto → Switch provider; A-Profil (Favorit „Tagesschau 24“, Merkliste „Testfilm“, PIN `2468`) und Einstellungen (Favoriten-Zappen An, letzten Sender fortsetzen An) erhalten; B/C ohne PIN.
  - Scan-Weg: Kamera-Erlaubnis („While using the app“) abgefragt und erteilt; Kamera-Vorschau geöffnet; QR-Code mit dem Scanner erkannt („Send data?“-Dialog); ungültiger QR (Web-Adresse) → „This is not a NovaTV transfer code.“ (Englisch) bzw. „Das ist kein NovaTV-Übertragungscode.“ (Deutsch).
  - Ersetzen: TV zeigte einen Empfangs-QR (m=recv), Handy scannte, bestätigte „Send data?“ und sendete; TV-Importdialog danach mit „3 providers, 4 servers · 1 favourite · 1 watchlist entry · 1 PIN“; Handy meldete „Data was sent. Confirm the import on the other device.“
  - Zusammenführen (TV → Handy): TV sandte seine Daten (m=send), Handy scannte, holte die Daten und zeigte „Import data?“ mit „2 providers, 3 servers · 1 favourite · 1 watchlist entry · 1 PIN“; **Merge** → Handy behielt A aktiv mit Server 1 von 2 sowie B, Favoriten, PIN und Einstellungen blieben unverändert.
  - Zusammenführen mit neuem Anbieter (Handy → TV): Handy hatte inzwischen 3 Anbieter/4 Server, TV 2 Anbieter/3 Server; nach Send + **Merge** auf dem TV kamen „Handy Dritt“ dazu, Wohnzimmer blieb aktiv mit Server 2, Favoriten/PIN blieben.
  - Ersetzen (TV → Handy): TV sandte 3 Anbieter/4 Server (m=send), Handy scannte und wählte **Replace** → Handy übernahm 3 Anbieter, aktiven Anbieter A mit **Server 2 von 2 aktiv** (`http://10.0.2.2:18081`), PIN „Active (movies & series protected by PIN)“, Favoriten, Merkliste und Einstellungen An.
  - Deutsch (Systemsprache `de-DE`): Konto („Anbieter verwalten (hinzufügen, bearbeiten, löschen)“, „Anbieter & Daten teilen (QR-Code)“, „Anbieter wechseln“, „Server 2 von 2 aktiv · bei Ausfall automatischer Wechsel“), Teilen-Start („Zwischen Geräten teilen“, „3 Anbieter, 4 Server · 1 Favorit · 1 Merklisten-Eintrag · 1 PIN“), „Daten empfangen“/„Daten senden“ mit QR-Code und „Warte auf Scan …“, „QR-Code scannen“, Fehlertext, „Daten übernehmen?“ mit „Ersetzen / Abbrechen / Zusammenführen“ (deutsche Beschriftungen untereinander), „Nichts übernommen.“
- **Android-TV-Test 2.9.0** (AOSP-TV-Emulator Android 11/API 30, 1920×1080, Fernbedienung/D-Pad, Systemsprache Englisch):
  - Anmeldung: neue Taste „Transfer via QR code (phone ↔ TV)“ per D-Pad erreichbar; Teilen-Start ohne Anbieter zeigt „No providers saved yet. Receiving is possible; sign in first to send.“, blendet „Send“ aus und zeigt keinen Scan-Knopf (keine Kamera); „Receive – show QR code“ zeigt QR, „Waiting for scan …“, Fokus auf „Cancel“.
  - Import vom Handy: Dialog „Import data? Received data from 'Google sdk_gphone_x86_64': 2 providers, 3 servers · 1 favourite · 1 watchlist entry · 1 PIN“ mit MERGE/CANCEL/REPLACE (Fokus auf REPLACE); **Replace** → MainActivity mit Favoriten-Kategorie und „Tagesschau 24“; Konto: „Wohnzimmer · http://10.0.2.2:18080 · Server 1 of 2 active · automatic switch on failure“, PIN „Active (movies & series protected by PIN)“, „Zap only through favourites: On“, „Resume last channel on start: On“, Tasten „Manage providers (add, edit, delete)“, „Share providers & data (QR code)“, „Switch provider“, „Switch server“.
  - Serverwechsel auf Server 2 (`18081`) über Konto → Switch server → „Server 2 of 2 active“; „Send – show QR code“ (m=send) → Handy holte die Daten ab, TV zeigte „Data was transferred to the other device.“
  - Merge: Handy sandte 3 Anbieter/4 Server (m=recv), TV-Importdialog „3 providers, 4 servers …“, MERGE per D-Pad → TV behielt Wohnzimmer aktiv mit Server 2 und fügte „Handy Dritt“ neu an (3 Anbieter); die Anbieterliste zeigte danach Wohnzimmer (active, Server 2 von 2), Handy Zweit, Handy Dritt.
  - Replace (finaler Build): TV zeigte einen Empfangs-QR, Handy sendete 3 Anbieter/4 Server, TV-Importdialog „3 providers, 4 servers · 1 favourite · 1 watchlist entry · 1 PIN“, REPLACE → TV startete neu mit Favoriten und „Tagesschau 24“.
  - Fehlerfälle gegen den TV-Server (Rohanfragen über den Host): falscher Schlüssel → 403, falsche Methode → 404, ungültiges JSON → 400, zu große Nutzlast → 413, ungültige Nutzlast → 400, sofort getrennte Verbindung; nach 6 Fehlversuchen zeigte der TV weiter „Waiting for scan …“ und nahm danach die echte Übertragung an; nach 8 Fehlversuchen beendete er die Sitzung mit „Too many invalid attempts. Please try again.“; das 180-Sekunden-Zeitlimit ergab „Timed out. Please try again.“ (der Handy-Sender meldete währenddessen „Sending failed. …“).
- **Hinweis zum QR-Testaufbau:** Beide Emulatoren haben dieselbe virtuelle IP (`10.0.2.15`/`10.0.2.16`). Für den Test wurde die Verbindung deshalb über `adb reverse`/`adb forward` und einen Host-Relay (19000 → 19001) auf den TV-Emulator geführt; der QR-Code enthielt wie auf echten Geräten die LAN-Adresse und den Einmal-Schlüssel. Die Handy-Kamera wurde über `-camera-back imagefile:` mit dem QR-Bild gespeist; weil die Emulator-Kamera das Bild auf 1280×720 zuschneidet, lag der QR-Code im Testbild mittig-links auf weißem Rand (keine App-Änderung). Auf echten Geräten verbinden sich Handy und TV direkt über ihre WLAN-Adressen; das wurde nicht geprüft.
- **Bildschirmfotos:** `screenshots/2.9.0/`: Handy 01–07 (Englisch: Konto mit neuen Tasten, Anbieterliste, Teilen-Start, „Send data?“, „Data was sent …“, „Import data?“, ungültiger QR), Handy 08–14 (Deutsch: Konto, Teilen-Start, „Daten empfangen“, ungültiger QR, „Daten senden“, „Daten übernehmen?“, „Nichts übernommen.“); TV 01–09 (Aktivierung mit Teilen-Taste, Teilen-Start ohne Anbieter, Empfangs-QR, „Import data?“, Konto nach Import, Konto mit Anbieterkarte und neuen Tasten, Sende-QR, Anbieterliste mit drei Anbietern, „Too many invalid attempts“).
- **Nicht geprüft (2.9.0):** echte Geräte und echtes WLAN (QR-Test nur zwischen Emulatoren über die ADB-Brücke; Kamera-Scan nur mit Bilddatei-Kamera); Verschlüsselung der Übertragung (bewusst keine – nur eigenes WLAN); QR-Übertragung zwischen zwei echten Handys oder per Kamera von einem echten Bildschirm; deutsche Oberfläche auf dem TV-Emulator (Systemsprache nicht änderbar, Deutsch auf dem Handy geprüft); Android 5–10 und Android 12+ (nur API-30-Emulatoren); Frontkamera; Geräte mit Kamera ohne WLAN; Anruf/Bildschirmsperre mitten in einer Übertragung; Wartungsserver-Mehr-Anbieter-Betrieb auf einem Emulator (nur PHP-Tests); erneutes vollständiges Durchklicken von Video-Wiedergabe, Aufnahmen, Timeshift, Kindersicherung, Backup/Restore, Länderfilter und In-App-Update (in 2.9.0 nur Live-Liste, Favoriten, Merkliste, PIN, Einstellungen, Serverwechsel, Anbieterwechsel und Anbieterverwaltung geprüft). Bekannte Kleinigkeiten: Die Anbieterliste und „Anbieter wechseln“ erscheinen erst ab zwei Anbietern; „Anbieter verwalten“ ist im Wartungsserver-Modus ausgeblendet (dort führt „Zugang ändern“ zur Anmeldung); ein QR-Code gilt nur einmal und 180 Sekunden; die Übertragung enthält keine Aufnahmen/Video-Dateien, sondern Zugangsdaten, Einstellungen und Profile.

## Geprüft / nicht geprüft (Version 2.8.0, durch 2.9.0 ersetzt)

- **Gebaut (2.8.0)**: APK erfolgreich kompiliert, verlinkt und mit v1/v2/v3 sowie demselben Zertifikat wie 2.7.0
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`, SHA-256 `3c08c5332c88ff33f57a8aadb2fa713d00a7662a8cf0f4182cad39bbbf48e4ba`);
  `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 21, versionName 2.8.0, `sdkVersion 21`, `targetSdkVersion 34`,
  Label NovaTV. `dist/NovaTV-2.8.0.apk` (1.921.002 Bytes, sha256
  `6977193c131389d36380925f2ce08e844bf52b8da421d933e664f2b2018fcc7d`) ist identisch mit `dist/NovaTV-2.8.0-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 21, name 2.8.0, apk `novatv.apk`); die `.idsig`-Datei
  wurde entfernt. `tools/checkapp.sh`: `JAVAC_OK`; `php -l` für alle `server/*.php` und `server/admin/index.php` ohne Fehler.
- **Server-Test (`tools/test_server.py`, PHP 8.5 + Mock-Xtream)**: **240 Prüfungen bestanden**. Neu: mehrere Anbieter-Gruppen
  je Gerät (Anlegen, Bearbeiten, Löschen, Grenze 10, aktive Gruppe, aktiver Server je Gruppe), strikte Isolation (alle Server
  des aktiven Anbieters down → HTTP 502, ein anderer Anbieter wird nie automatisch versucht), Server-Fallback für Listen,
  **EPG** und **Stream-Redirect** innerhalb der aktiven Gruppe (aktiver Server down → Ersatz-Server antwortet, wird sticky
  aktiv), keine EPG-Dateien für den falschen Server, Passwörter mit führenden/abschließenden Leerzeichen bleiben erhalten,
  App-Meldungen auf Deutsch/Englisch über `Accept-Language`.
- **Änderungen 2.8.0 (App):**
  - `Prefs`: bis zu 10 Anbieter (`MAX_PROVIDERS`) als JSON (`xt_providers`: Name, Server 1–3, aktiver Server, Profil-Daten),
    aktiver Anbieter (`xt_active_provider`), Legacy-Spiegelung für alte Daten; Migration von 2.7.0 übernimmt Anbieter, Server
    und aktiven Server. Jeder Anbieter hat ein eigenes Profil (`fav`, `watch`, `progress`, `reminders`, `sched_rec`,
    `last_ch`, `sel_cat_0..2`, `guide_ch`, `country_filter`, `local_pin`, `local_hidden`, `expiry_warn_day`); beim Wechsel
    werden die Profildaten des alten Anbieters gespeichert und die des neuen wiederhergestellt, Status/Benutzer/Ablauf werden
    geleert. `DirectServer.sameAccount` vergleicht Benutzername und normalisierten Host (Kleinschreibung, ohne `/` am Ende)
    und ignoriert das Passwort.
  - `ActivationActivity`: Anbieter-Auswahl (`Anbieter: …`), neuer Anbieter, Bearbeiten, Löschen mit Rückfrage, Hinweis
    „Anbieter N von M“; beim Login wird zuerst der aktive Server getestet, danach die Ersatz-Server; während des Tests sind
    Anbieterliste, Löschen, Zurück und Wartungsserver gesperrt; das getestete Anbieter-Feld wird festgehalten und vor dem
    Speichern geprüft, damit eine geänderte Liste keinen falschen Anbieter überschreibt. Gleiches Konto (Host + Benutzer)
    behält Profil und Cache, sonst werden sie geleert.
  - `MainActivity`: Anbieter wechseln (Dialog mit allen Anbietern, Test der Server des Ziel-Anbieters, dann Neustart mit
    `NEW_TASK|CLEAR_TASK`); Wechsel blockiert, solange Listen geladen werden; Session-Verlust entfernt nur den aktiven
    Anbieter und öffnet die Anmeldung mit Fehlermeldung und den restlichen Anbietern; nach manuellem Serverwechsel wird der
    Guide-Cache verworfen; `Api.clearCache` leert Katalog und EPG.
  - **Mehrsprachigkeit:** `Loc.t(de, en)` in Java, alle Layout-Texte als `@string` (`res/values/strings.xml` englisch,
    `res/values-de/strings.xml` deutsch, je 105 Einträge, keine fehlenden Verweise); Systemsprache Deutsch → Deutsch, sonst
    Englisch. `Api` sendet `Accept-Language` an den Wartungsserver.
  - `Catalog`/`DirectEpg`: Generationszähler (`DATA_GEN`) verwerfen alte Download-, Import-, XMLTV- und Ersatz-EPG-Antworten
    nach einem Anbieterwechsel; `simpleItems` schreibt nur in den Cache, wenn die Generation unverändert ist, und löscht eine
    Datei, falls der Wechsel währenddessen passiert.
  - Version 2.8.0 / versionCode 21.
- **Änderungen 2.8.0 (Wartungsserver):**
  - `inc.php`: Anbieter-Gruppen je Gerät (`providers`, `xtream_group`) und in den Standard-Einstellungen (`default_providers`),
    Normalisierung, `xtream_ordered_servers`, `xtream_mark_active`, `xtream_server_reachable`; `xtream_api` fällt innerhalb der
    aktiven Gruppe zurück und setzt den antwortenden Server sticky; `epg.php` probiert die Server der aktiven Gruppe durch
    (XMLTV + Senderliste) und merkt den antwortenden Server; `stream.php` wählt den ersten per TCP erreichbaren Server der
    aktiven Gruppe (aktiver Server zuerst) und merkt ihn; Passwörter werden nicht mehr getrimmt.
  - `admin/index.php`: mehrere Anbieter je Gerät anlegen/bearbeiten/löschen, aktiver Server je Anbieter, Standard-Anbieter,
    Passwörter ohne Trim; Admin bleibt deutsch.
  - `T($de, $en)`/`Accept-Language` für App-Meldungen (Deutsch nur bei `de`, sonst Englisch).
- **Code-Review (frischer Blick) und Korrekturen:**
  - `ActivationActivity`: Wettlauf behoben (Anbieterliste konnte sich während des Login-Tests ändern → Speichern im falschen
    Anbieter); Liste, Löschen, Zurück und Wartungsserver sind während `busy` gesperrt, das Start-Feld wird festgehalten und
    vor dem Speichern abgeglichen.
  - `Prefs.sameAccount`: Passwortänderung oder andere Host-Schreibweise löscht das Profil bei „Zugang ändern“ nicht mehr.
  - `DirectEpg.simpleItems`: schreibt keine Ersatz-EPG-Dateien des alten Anbieters in den Ordner des neuen.
  - Server: `epg.php` und `stream.php` nutzen jetzt auch den Server-Fallback innerhalb der aktiven Anbieter-Gruppe (vorher nur
    `xtream.php`); Server-Passwörter behalten Leerzeichen am Rand (vorher trim: Anmeldung konnte fehlschlagen).
  - Englische Schreibweise vereinheitlicht („favourites“).
- **Handy-Test 2.8.0** (Pixel-5-Emulator Android 11/API 30, 1080×2340, Mock mit Anbieter A = 3 Server, B = 2 Server, C = 1 Server;
  Systemsprache Deutsch und Englisch):
  - Upgrade 2.7.0 → 2.8.0: Anbieter/Server übernommen, Profil (`sel_cat_0=11`) erhalten, Anzeige Englisch (Systemsprache Englisch).
  - „Zugang ändern“: Server 3 korrigiert, Konto gleich → Profil und Cache erhalten; Anbieter B (2 Server) neu angelegt → nur
    Server 18084 kontaktiert, B aktiv, Profil von A gespeichert, Ablauf-Hinweis auf Englisch; Live/Filme/Serien/Guide B geladen.
  - Anbieterwechsel über Dialog → A (nur 18081, Profil `sel_cat_0=11` wieder da, B inkl. `expiry_warn_day` gespeichert);
    nicht erreichbaren Anbieter testen → je 1 Login auf 18084/18085, bleibt bei A; Fallback A mit Server 1 down → Server 2
    übernimmt („Server 2 von 3 aktiv“), bleibt aktiv; manueller Wechsel zurück zu Server 1; Session-Verlust A (alle 3 Server
    lehnen ab) → nur A gelöscht, B bleibt, Anmeldebildschirm mit Fehlermeldung und B vorbefüllt, Login B ok, kein erneuter
    Ablauf-Dialog, B-Profil erhalten.
  - Validierung leerer Server 1; Anbieter C (1 Server) angelegt und gelöscht (nur C weg, A bleibt aktiv); A mit Server 1 down
    neu angelegt → Fallback auf Server 2 sticky; Dialog mit 3 Anbietern; aktiven Anbieter A gelöscht → B wird aktiv, B-Profil
    und Cache korrekt.
  - Deutsch: Tabs, Kategorien, Live, Suche, Guide („Heute, 26.12.“), Konto („15.01.2027“, „Anbieter / Server“, „Server 2 von
    3 aktiv · bei Ausfall automatischer Wechsel“, Schaltflächen), Anbieterwechsel-Dialog, Aktivierung mit Anbieter-Auswahl,
    Löschdialog. „Kategorie 99“ (synthetischer Name) erschien nach Sprachwechsel erst nach Aktualisierung lokalisiert.
- **Android-TV-Test 2.8.0** (AOSP-TV-Emulator Android 11/API 30, 1920×1080, Fernbedienung, Systemsprache Englisch):
  - Frische Anmeldung mit Anbieter A (3 Server, Server 1 down) per D-Pad/TAB → 18081 1× Login, 18082 antwortet, „Server 2 of
    3 active“; „Switch server“ mit Test und manuellem Wechsel auf Server 1.
  - Anbieter B über „Change access“ → Anbieterliste → „New provider“ mit 1 Server (18084) angelegt → B aktiv, Ablauf-Dialog
    Englisch, B-Live; Konto B „PROVIDER / SERVER“, „Switch provider“ sichtbar, „Switch server“ ausgeblendet; Wechsel zurück
    zu A über Dialog → 18081 13 Treffer, A-Live; Guide Englisch („CHANNELS“, „Now: …“).
- **Bildschirmfotos:** `screenshots/2.8.0/`: Handy 02–26 (EN: Konto, Zugang bearbeiten, Anbieterliste, Ablauf-Hinweis, Live B,
  Konto B, Anbieter wechseln, zurück zu A, Fallback Server 2, Server wechseln, Session verloren, A mit Server 2, drei Anbieter,
  Anbieter löschen; DE: Live, Konto, Konto B, Anbieter wechseln, Live B, Filme, Guide, Live A, Zugang bearbeiten, Anbieterliste,
  nach Löschen des aktiven Anbieters B); TV 01–12 (Anmeldung, Live, Konto A, Server wechseln, Konto Server 1, Anbieterliste,
  Ablauf-Hinweis, Live B, Konto B, Anbieter wechseln, Live A, Guide).
- **Nach den Emulator-Tests eingebaute Review-Korrekturen:** Der finale Build wurde auf dem Handy installiert; dabei wurden eine
  frische Anmeldung (Anbieter B, deutscher Ablauf-Dialog, deutsche Live-Liste) und die Anzeige geprüft. Die Korrekturen selbst
  (Login-Sperre, Passwortwechsel bei „Zugang ändern“, `simpleItems`-Schutz, Server-Failover inkl. Leerzeichen-Passwörter) sind
  durch Code-Prüfung, `checkapp.sh`, PHP-Lint und die 240 Server-Prüfungen abgedeckt; der letzte Emulator-Durchklick des
  Passwortwechsels wurde nicht abgeschlossen.
- **Nicht geprüft (2.8.0):** echte Geräte und echter Anbieter (Test mit lokalem Mock, Streams ohne Videoinhalt); Android 5–10 und
  Android 12+ (nur API-30-Emulatoren); Wartungsserver-Mehr-Anbieter-Betrieb auf einem Emulator (nur PHP-Tests); deutsche
  Oberfläche auf dem TV-Emulator (Production-Build ohne `adb root`, Systemsprache nicht änderbar – Deutsch auf dem Handy geprüft);
  echtes Abspielen von Videos, Aufnahmen, Timeshift, Länderfilter, Kindersicherung, Resume, Update-Dialog und Backup wurden in
  2.8.0 nicht erneut vollständig durchgeklickt (Regressionstests dazu in den Berichten 2.6.x/2.7.0). Bekannte Kleinigkeiten:
  unbenannte Anbieter heißen „Anbieter N“ nach ihrer Position (nach dem Löschen eines Anbieters kann sich die Nummer ändern);
  synthetische Ersatz-Namen (z. B. „Kategorie 99“) werden in der Sprache des Imports gespeichert.

## Geprüft / nicht geprüft (Version 2.7.0, durch 2.8.0 ersetzt)

- **Gebaut (2.7.0)**: APK erfolgreich kompiliert, verlinkt und mit v1/v2/v3 sowie demselben Zertifikat wie 2.6.2
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`, SHA-256 `3c08c5332c88ff33f57a8aadb2fa713d00a7662a8cf0f4182cad39bbbf48e4ba`);
  `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 20, versionName 2.7.0, `sdkVersion 21`, `targetSdkVersion 34`,
  Label NovaTV. `dist/NovaTV-2.7.0.apk` (1.892.330 Bytes, sha256
  `05997d2300c0df3ce77a0fffa0a3ac924edb9853db68e7bf42563c4f55707059`) ist identisch mit `dist/NovaTV-2.7.0-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 20, name 2.7.0, apk `novatv.apk`).
- **Server-Test (`tools/test_server.py`, PHP 8.5 + Mock-Xtream)**: **172 Prüfungen bestanden**. Neu: drei Konten
  `testuser`/`testuser2`/`testuser3`; Fallback 1→2, Sticky-Verhalten, Admin-Auswahl Server 2, Badge „Server 3 aktiv“,
  Vorauswahl im Bearbeiten-Formular, `epg.php` und Stream-Redirect mit aktivem Server 3, Fallback 2→1, alle Server down
  (HTTP 502 ohne Aktivwechsel), Lücke ohne Server 2 wird bereinigt, Standardwerte/`approve_device` mit Servern 2+3,
  Rückbau. Außerdem `php -l` für `server/inc.php` und `server/admin/index.php` ohne Fehler.
- **Änderungen 2.7.0 (App):**
  - `Prefs`: bis zu drei Server (`DirectServer`), aktiver Index, `saveDirectServers(list, active, keepLocal)`; Alt-Daten
    werden übernommen; `keepLocal` behält PIN, ausgeblendete Kategorien und letzten Sender nur bei gleichem Konto.
  - `Api`: `RequestTarget` (Index, URL, Host, Benutzer), `requestTargets` (aktiver Server zuerst), `selectDirectServer`,
    `targetSucceeded` mit Identitätsprüfung unter `DIRECT_LOCK` (verhindert verlorene Wechsel bei parallelen Abrufen),
    `directCall` mit automatischem Fallback; Session-Fehler (alle Server lehnen ab) führen zur Abmeldung, Netz-/Serverfehler
    zu `server_unreachable` ohne Abmeldung; Stream-/Catch-up-Adressen nutzen den aktiven Server.
  - `Catalog` und `DirectEpg`: Listen- und XMLTV-Abruf mit Server-Fallback, getrennte Session-/Netzfehler, strengere
    JSON-Erkennung.
  - `ActivationActivity`: drei Server-Blöcke (Server 1 Pflicht, keine Lücke, Server 3 nur mit Server 2); beim erneuten
    Anmelden wird der bisher aktive Server zuerst geprüft; Katalog-/EPG-Cache bleiben bei gleichem Konto erhalten.
  - `MainActivity`: Serverkarte („Server X von 3 aktiv“), „Server wechseln“ mit Test und manuellem Wechsel, Schutz vor
    Doppelklicks, kein doppeltes `refreshPing`; nach Wechsel wird der Benutzername neu geladen.
  - `PlayerActivity`: Wiedergabe-Fallback im Direktmodus mit mehreren Servern; `checkServerFallback` prüft per `api.ping`
    im Hintergrund, wechselt bei Erfolg den Server und startet Live, Film, Serie oder Catch-up neu; sonst normaler
    Retry/Fehlerdialog.
  - Version 2.7.0 / versionCode 20.
- **Änderungen 2.7.0 (Wartungsserver):**
  - `inc.php`: Slots `xtream_host/user/pass`, `…2`, `…3`, `active_provider` 0–2, `xtream_api`/`xtream_target`/`stream.php`
    nutzen den aktiven Server zuerst und fallen auf die Ersatz-Server zurück; `epg.php` folgt dem aktiven Server.
  - `admin/index.php`: drei Server-Slots pro Gerät und in den Standard-Einstellungen, „Aktiver Server“-Auswahl,
    Badges „Server 2 aktiv“/„Server 3 aktiv“ und „· N Server“, Lückenbereinigung, Doku-Kopf aktualisiert.
- **Code-Review und Bereinigung:** frischer Blick über App, PHP und Tests; behoben wurden u. a. ein Validierungsfehler
  (nur Server 2/3 ließen sich speichern), ein Race beim Serverwechsel (`targetSucceeded`), ein doppeltes `refreshPing`,
  die Prüfreihenfolge beim erneuten Login (alter aktiver Server zuerst), fehlender Wiedergabe-Fallback, doppelte
  Lückenbereinigung im PHP-Code und ein veralteter Kommentar im Admin-Kopf.
- **Android-TV-Test 2.7.0** (AOSP-TV-Emulator Android 11/API 30, 1920×1080, Mock mit drei Servern auf 10.0.2.2:18081–18083):
  - Finaler Build: frische Anmeldung mit Server 1 down → Server 2 aktiv (Mock-Treffer: 18081 1×, 18082 10×).
    Konto „Server 2 von 3 aktiv“. Danach Server 2 down, „Status aktualisieren“ → automatischer Wechsel auf Server 3
    (18082 1×, 18083 2×: Konto + XMLTV; kein doppeltes Ping), Konto „Server 3 von 3 aktiv“. „Server wechseln“ →
    Server 1 (nur 18081), Konto „Server 1 von 3 aktiv“.
  - Wiedergabe-Fallback (finaler Build): Server 1 down, Sender 101 gestartet → Stream-Aufrufe an 18081 scheitern,
    `player_api` an 18081 schlägt fehl, danach `player_api` + `xmltv.php` an 18082 erfolgreich, Stream startet von Server 2
    neu; Konto zeigt danach „Server 2 von 3 aktiv“. Der Mock liefert keinen echten Videostream; die App zeigte nach den
    Wiederholungen den normalen Fehlerdialog „Der Stream konnte nicht geladen werden.“ (kein Absturz).
  - Früherer 2.7.0-Lauf (Build vor den Audit-Korrekturen): 3-Server-Anmeldung mit Server 1 down, Wechsel auf Server 3,
    manueller Wechsel auf Server 1, „Zugang ändern“ vorbefüllt und Katalog erhalten.
- **Handy-Test 2.7.0** (Pixel-5-Emulator Android 11/API 30, 1080×2340):
  - Finaler Build: Update über den früheren 2.7.0-Test-Build behielt alle drei Server und den aktiven Server 3 (Konto
    „Server 3 von 3 aktiv“). Danach Daten geleert: nur Server 2/3 ausgefüllt → „Server 1 fehlt – Bitte zuerst Server 1
    ausfüllen. Server 2 und 3 sind nur Ersatz.“, kein Netzaufruf. Frische Anmeldung mit Server 1 down → Server 2 aktiv
    (18081 1×, 18082 10×), Konto „Server 2 von 3 aktiv“. Server 2 down + „Status aktualisieren“ → Server 3 aktiv
    (18082 1×, 18083 2×, Benutzer `user3`). „Server wechseln“ → Server 1 (nur 18081). „Zugang ändern“ → Anmeldung mit
    unveränderten Daten prüfte nur Server 1 (Treffer nur 18081, keine neuen Listen-Downloads, Katalog blieb erhalten).
    Der Emulator trennte sich direkt nach dem Login-Klick; die Treffer belegen Anmeldung und EPG-Abruf, die MainActivity
    danach wurde nicht mehr abgefragt.
  - Früherer 2.7.0-Lauf: alle drei Server, Fallback, Wechsel auf Server 3 und alle Server down → Konto blieb erhalten,
    Toast „Server nicht erreichbar“.
- **Bildschirmfotos:** `screenshots/2.7.0/`: TV 01 Anmeldung, 02 Live-Liste, 03 Konto Server 2, 04 Konto Server 3,
  05 Server-wechseln-Dialog, 06 Konto Server 1, 07 Zugang ändern; Handy 01 Anmeldung, 02 alle drei Server, 03 Live,
  04 Fallback Server 2, 05 Server-wechseln-Dialog, 06 Server 3, 07 Serverkarte, 08 Hinweis „Server 1 fehlt“,
  09 Fallback Server 3, 10 ausgefülltes Anmeldeformular.
- **Nicht geprüft (2.7.0):** echte Geräte und echter Anbieter (Test mit lokalem Mock, Streams ohne Videoinhalt);
  Android 5–10 und Android 12+/13+ (nur API-30-Emulatoren); „alle Server down“ und Kontowechsel mit PIN/ausgeblendeten
  Kategorien wurden im finalen Build nicht erneut auf dem Emulator durchgeklickt (PHP-Tests und Code-Prüfung decken die
  Logik ab); Wiedergabe-Fallback nur auf dem TV-Emulator ausgelöst, nicht auf dem Handy; echtes Abspielen eines Videos,
  Aufnahmen, Timeshift, Länderfilter, Kindersicherung, Resume, Update-Dialog und Backup wurden in 2.7.0 nicht erneut
  vollständig durchgeklickt (Regressionstests dazu in den Berichten 2.6.x). Bekannte Grenzen: viele Texte sind im Code
  statt in `strings.xml` fest verdrahtet, das Update lädt die APK immer vollständig (kein Delta).

**Bisherige Fassung 2.6.2 (durch 2.7.0 ersetzt):**

- **Gebaut (2.6.2)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.6.1
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 19,
  versionName 2.6.2, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.6.2.apk` (1.884.138 Bytes, sha256
  `e857223c023b4e76e9aa6ecad5f5657636cea8b97d9e85c4e52d48d011324883`) ist identisch mit `dist/NovaTV-2.6.2-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 19, name 2.6.2, apk `novatv.apk`).
- **Änderungen 2.6.2:**
  - EPG im Hintergrund: `DirectEpg.refreshInBackground(ctx, force)` startet einen eigenen Daemon-Thread (`BG_POOL`) mit
    `BG_LOCK`/`XML_LOCK`; `refreshXmltv` zählt Netzbytes vor Gzip gegen `Content-Length` und meldet Fortschritt (`Progress`:
    PREPARE/LOAD/IDLE, Bytes, Sendungen) über `CountingInputStream`; `parseXmltvToFiles` meldet alle 16 Programme, 200 ms oder
    128 KB und merkt sich das zuletzt benutzte Kanal-Hash. Fehler schreiben `fail.json` mit 5 Minuten Pause; `force` überspringt
    Pause/frische Daten und reiht einen zweiten Lauf ein; `Api.clearEpgCache` räumt veraltete Request-Caches ab.
  - `DirectEpg.window` blockiert nicht mehr: vorhandene XMLTV-Dateien werden sofort gelesen, ein Refresh läuft im Hintergrund;
    beim ersten Download werden keine `get_simple_data_table`-Massenabfragen für fehlende Sender gemacht, nach Fehler und Pause
    greift der Ersatzweg wieder. `hasData`, `isRefreshing`, `completedGen`, `lastOk` für die Oberfläche.
  - Katalog getrennt: `Catalog.refreshAll(ctx, api, force, RefreshListener)` lädt nur noch Live/Filme/Serien (plus Server-EPG-Cache)
    und meldet über `onTypeFinished(type)` jede gespeicherte Liste; `ensureType` hat einen schnellen Weg ohne `REFRESH_LOCK`;
    statisches `refreshing`/`isRefreshing()`.
  - Oberfläche: schmaler `progressStrip` mit horizontalem `stripProgress` unter der Kopfzeile (`tvStripProgress`: Liste x/3 bzw.
    „TV-Guide wird geladen: KB von MB (Prozent) · Sendungen“); 300-ms-Ticker `progressTask` nur bei sichtbarer Activity. Pro Liste
    aktualisiert `onCatalogTypeReady` sofort den passenden Tab (Live erscheint, bevor Filme/Serien/Guide fertig sind) und startet
    danach den EPG-Hintergrundlauf. Guide, Guide-Suche, Listen-Suche, Kategorien und Sender nutzen Wartestatus mit horizontalem
    Fortschrittsbalken (unbestimmt ohne Zähler) statt Kreisel; „Suche läuft …“, „Die Listen werden noch geladen …“,
    „TV-Guide wird geladen …“ mit automatischem Neustart (`rerunPendingSearchIfNeeded`, `onEpgRefreshFinished`).
  - Suche/Guide ohne Blockade: `searchOneType` überspringt fehlende Listen während `Catalog.isRefreshing()` und startet die Suche
    nach der letzten Liste neu; `performGuideSearch` und `showGuideForSelection` warten bei fehlendem XMLTV mit Fortschritt und
    starten automatisch neu; alte Guide-Daten werden sofort angezeigt (stale-while-revalidate). `mergeEpg` und `ensureLiveEpgRange`
    speichern während des ersten XMLTV-Downloads keine leeren Listen mehr zwischen (sonst zeigte der Guide fälschlich
    „Kein Programm“ statt Fortschritt).
  - Große Listen (800.000 Sender): `Catalog.openRead` nutzt für alle Abfragen eine schreibgeschützte SQLite-Verbindung
    (`OPEN_READONLY`; Android überspringt dabei den WAL-Checkpoint/Truncate beim Öffnen), `Catalog.storeFile` und
    `upgradeSchema` laufen mit `beginTransactionNonExclusive()`. Dadurch bleiben Live-Liste, Kategorien, Suche und
    EPG-Ersatz während des 30–40 s langen Imports auf dem alten Stand nutzbar; der Hauptthread blockiert nicht mehr in
    `SQLiteConnection.maybeTruncateWalFile` (ANR behoben), und die Suche zeigt beim ersten Laden wieder den Wartestatus.
  - Version auf 2.6.2 / versionCode 19 erhöht; Server-PHP unverändert.
- **Android-TV-Test 2.6.2** (AOSP-TV-Emulator **Android 11 / API 30, 64-Bit x86**, 1920×1080, 2 GB RAM, Mock-Xtream-Anbieter
  mit 240 Live-Sendern, 70 Filmen, 28 Serien und 1,4 MB XMLTV; XMLTV künstlich langsam, Listen künstlich verzögert):
  - Erster Start mit langsamem XMLTV (64 KB alle 2 s): Nach der Anmeldung war die Live-Liste sofort sichtbar, während die
    Kopfzeile „TV-Guide wird geladen: 449 KB von 1,4 MB (31 %) · 2.016 Sendungen“ zeigte; kein Kreisel, kein Neustart nötig.
  - Guide erster Start: „TV-Guide wird geladen … Die Sendungen erscheinen automatisch.“ mit horizontalem Balken und Detail
    449 KB (31 %) · 2.016 Sendungen; nach Ende des Downloads erschienen „Mittagsshow“/„Nachrichten“ automatisch, der Balken
    verschwand.
  - Guide-Suche erster Start „Zauberberg“: Wartehinweis „TV-Guide wird geladen … Die Suche startet automatisch.“ mit Balken
    und „705 KB von 1,4 MB (50 %) · 3.216 Sendungen“; nach Ende automatisch die Treffer `Zauberberg 201` und `Zauberberg 235`.
  - EPG-Aktualisierung bei vorhandenen Daten (Liste & TV-Guide aktualisieren, XMLTV langsam): Live-Liste blieb bedienbar;
    Listen-Suche „Testfilm“ lieferte sofort Filme (DE|Testfilm 1 …), Guide-Suche „Sportschau“ sofort Treffer, während der Balken
    bei 63 % stand; kein Blockieren, kein Kreisel.
  - Listen-Fortschritt (Listen-Endpunkte je 8 s verzögert): Kopfzeile „Liste 1/3 · Live: Kategorien werden geladen …“, Statebox
    „Lokale Listen werden geladen …“ mit Balken; Reihenfolge Live → EPG-Start → Filme → Serien; Suche „Testsaga“ während des
    Ladens: „Die Listen werden noch geladen … Die Suche startet automatisch.“ mit „Liste 2/3 · Filme: Kategorien werden geladen …“;
    nach der letzten Liste erschienen `DE|Testsaga 1` … automatisch, Balken verschwand.
  - EPG-Fehler: XMLTV-Antwort HTTP 500 → Balken verschwand, Live-Liste blieb voll nutzbar, kein Absturz/ANR. Frischer Start mit
    fehlgeschlagenem XMLTV nutzte den Ersatzweg (`get_simple_data_table`): Live-Zeilen „Jetzt: Mittagsshow · 12:00–14:00“,
    Guide zeigte Sendungen, Guide-Suche „Zauberberg“ fand `Zauberberg 201`/`Zauberberg 235`; erneuter manueller Lauf nach Zurücksetzen
    des Fehlers lud XMLTV wieder normal (Pause verhindert Dauerabfragen).
  - 800.000 Sender (Mock 8 Rubriken × 100.000, 177,7 MB JSON, leeres XMLTV, `epg_channel_id` leer):
    - Erster Start: Kopfzeile „Liste 1/3 · Live-Liste: 60,7 MB geladen“, dann „Live wird eingelesen: 28,8 MB von 177,7 MB (16 %) ·
      130.048 Einträge“; Suche „000042“ währenddessen mit Wartestatus „Die Listen werden noch geladen … / Die Suche startet
      automatisch.“ und Fortschrittsbalken; nach ca. 34 s war Live eingelesen, die Suche lieferte automatisch `ES|Sender 1-000042`,
      `FR|Sender 2-000042` … `ES|Sender 8-000042` (8 Treffer), während Filme/Serien noch liefen („Liste 3/3 · Serien wird
      eingelesen …“).
    - Liste: Rubriken `Gruppe 1`–`8`; `Gruppe 2` → `IT|Sender 2-000001`, `POR|Sender 2-000002` …; Scrollen bis `…2-000119`–`000122`
      (Paging über 100 hinaus); jede Zeile mit „Jetzt: Sportschau · 14:00–17:00“ bzw. „Mittagsshow“ (Ersatz-EPG). Suche
      „000042“ auf der geladenen Liste fand die 8 Treffer in wenigen Sekunden; App-Speicher (PSS) ca. 91 MB.
    - Aktualisierung bei vorhandenen 800k-Daten („Liste & TV-Guide aktualisieren“): Live-Liste blieb sichtbar und bedienbar
      (`Gruppe 2`, `IT|Sender 2-000001` …), Kopfzeile „Liste 1/3 · Live-Liste: 34,0 MB geladen“ → „77,3 MB“ → „133,7 MB“;
      Suche „000042“ lieferte währenddessen sofort die 8 Treffer.
    - EPG im Hintergrund: leeres XMLTV (`<tv …></tv>`) beendete den XMLTV-Lauf als Fehler (5-Minuten-Pause), danach Ersatz-EPG
      über `get_simple_data_table` für die sichtbaren Sender (100 Aufrufe beim ersten Live-Bild, 60 beim Scrollen bis
      `…2-000122`); Live-Liste und Guide zeigten „Jetzt: Sportschau“/„Mittagsshow“, Guide öffnete sofort mit
      `FR|Sender 1-000001` …, Guide-Suche „Zauberberg“ meldete in wenigen Sekunden „Keine Sendungen gefunden“ (keine
      `epg_channel_id`), ohne Hänger; keine weitere Serverabfrage beim Guide. Der XMLTV-Lauf blockierte weder Listen noch Suche.
    - Gefundener und behobener Fehler: Beim manuellen Aktualisieren blockierte der 800k-Import (ca. 30–34 s) alle Lesezugriffe;
      die Suche blieb auf „Suche läuft …“ hängen, statt alte Daten zu nutzen, und der Hauptthread lief in
      `SQLiteConnection.maybeTruncateWalFile` (ANR in `MainActivity`). Nach Umstellung der Abfragen auf `openRead`
      (schreibgeschützt, ohne WAL-Truncate) und `beginTransactionNonExclusive()` erneut geprüft: kein ANR, Liste und Suche
      blieben während der gesamten Aktualisierung nutzbar, der erste Start zeigte wieder den Wartestatus und startete die Suche
      automatisch.
    - Bildschirmfotos: `screenshots/2.6.2/07-tv-800k-liste-waehrend-aktualisierung.png`,
      `08-tv-800k-suche-waehrend-aktualisierung.png`, `09-tv-800k-suche-ergebnis-waehrend-restladung.png`.
  - Kein `FATAL EXCEPTION`, `ANR` oder `OutOfMemoryError` im `logcat`/Crash-Puffer.
- **Handy-Test 2.6.2** (Pixel-5-Emulator **Android 11 / API 30**, 1080×2340, 2 GB RAM):
  - Direkter Zugang mit Mock: Live-Liste mit „Jetzt: Mittagsshow · 12:00–14:00“, Guide mit Sendern und Programmen, Guide-Suche
    „Sportschau“ mit Treffer-Raster, Listen-Suche „Testfilm“ mit Filmen (DE|Testfilm 1 …); kein Absturz/ANR.
  - 800.000 Sender (Mock 8 Rubriken × 100.000, 177,7 MB JSON, leeres XMLTV, `epg_channel_id` leer):
    - Erster Start: Kopfzeile „Liste 1/3 · Live-Liste: 5,5 MB geladen“ → „119,4 MB geladen“, darunter „Lokale Listen werden geladen …“
      mit Balken. Suche „000042“ während des Imports zeigte „Die Listen werden noch geladen … Die Suche startet automatisch.“
      mit Balken; nach ca. 75 s war die Live-Liste eingelesen (Handy-Emulator langsamer als der TV-Emulator), die Suche startete
      automatisch neu und zeigte `ES|Sender 1-000042` … `ES|Sender 8-000042` (8 Treffer); Filme, Serien und XMLTV liefen danach
      im Hintergrund weiter. Kein Absturz/ANR.
    - Liste: Rubriken `Gruppe 1`–`8`; `Gruppe 2` → `IT|Sender 2-000001`, `POR|Sender 2-000002` …; Scrollen bis `US|Sender 2-000305`,
      `DE|Sender 2-000306`, `ES|Sender 2-000307`, `FR|Sender 2-000308` (Paging über 100 und 300 hinaus); jede Zeile mit „Jetzt:
      Sportschau · 14:00–15:00“ (Ersatz-EPG). Suche „000042“ auf der geladenen Liste fand die 8 Treffer in ca. 3 s. Kaltstart mit
      vorhandener 800k-Datenbank zeigte die Live-Liste nach ca. 3 s. App-Speicher (PSS) ca. 93 MB beim ersten Laden mit Suche,
      ca. 120–128 MB während/nach der Aktualisierung, ca. 42 MB nach Kaltstart.
    - Aktualisierung bei vorhandenen 800k-Daten (Konto → „Liste & TV-Guide aktualisieren“): Knopf zeigte „Aktualisierung läuft …“,
      die Live-Liste blieb sichtbar und bedienbar (`Gruppe 2` mit „Jetzt: Sportschau“, während die Kopfzeile „Liste 1/3 · Live
      wird eingelesen: 173,2 MB von 177,7 MB (97 %)“ zeigte). Suche „000042“ lieferte währenddessen („Liste 2/3 · Filme wird
      eingelesen …“) in ca. 3,3 s die 8 Treffer aus den alten Daten; die Live-Liste wurde in ca. 68 s neu eingelesen, danach liefen
      Filme, Serien und XMLTV im Hintergrund weiter. Kein Hänger, kein ANR.
    - EPG im Hintergrund: leeres XMLTV beendete den XMLTV-Lauf als Fehler (5-Minuten-Pause); der Lauf startete direkt nach dem
      Live-Einlesen und blockierte weder Liste noch Suche. Danach Ersatz-EPG über `get_simple_data_table` für die sichtbaren Sender
      (100 Aufrufe beim ersten Live-Bild, 100 nach Wechsel auf `Gruppe 2`, 420 insgesamt beim Scrollen bis `…2-000308`). Guide
      öffnete sofort mit `FR|Sender 1-000001` … und Sendungen (13:00 Mittagsshow, 14:00–17:00 Sportschau); Guide-Suche
      „Zauberberg“ meldete in ca. 3 s „Keine Sendungen gefunden für „Zauberberg“.“ (keine `epg_channel_id`) ohne Serverabfrage.
    - Kein `FATAL EXCEPTION`, `ANR` oder `OutOfMemoryError` im `logcat`.
  - Bildschirmfotos: `screenshots/2.6.2/` (01 TV Live-Liste mit EPG-Fortschritt, 02 TV Guide wartet auf EPG, 03 TV Guide-Suche
    wartet auf EPG, 04 TV Guide-Suche automatisch nach EPG, 05 TV Suche wartet auf Listen, 06 Handy Guide-Suche, 07–09 TV 800k,
    10–14 Handy 800k).
- **Nicht geprüft (2.6.2):** echtes Fire-TV-/Android-TV-Gerät und Handy des Nutzers sowie echter IPTV-Anbieter (Test mit lokalem
  Mock); das 800.000-Sender-Profil lief in 2.6.2 auf dem TV- und dem Handy-Emulator (jeweils mit leerem XMLTV, Handy nur im
  Emulator und nicht mit echtem 800k-Anbieter); Servermodus/PHP ist unverändert und `tools/test_server.py` wurde nicht erneut ausgeführt; Player,
  Aufnahme/Timeshift, Länderfilter, Kindersicherung, Resume, Update-Dialog und Backup wurden in 2.6.2 nicht erneut vollständig
  durchgeklickt (Regressionstests dazu stehen im 2.6.1-Bericht); Android 5–10 sowie Android 12+/13+ wurden nicht ausprobiert
  (nur API-30-Emulator). Bekannte Grenzen: viele Texte sind im Code statt in `strings.xml` fest verdrahtet,
  das Update lädt die APK immer vollständig (kein Delta).

**Bisherige Fassung 2.6.1 (durch 2.6.2 ersetzt):**

- **Gebaut (2.6.1)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.6.0
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 18,
  versionName 2.6.1, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.6.1.apk` (1.880.042 Bytes, sha256
  `35ffdddd9ac15019564d48d3e72a4370d47bf5ec2cc374e76591a11db614a8e7`) ist identisch mit `dist/NovaTV-2.6.1-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 18, name 2.6.1, apk `novatv.apk`).
- **Änderungen 2.6.1:**
  - Guide-Suche vollständig: `performGuideSearch` prüft alle Live-Sender mit `epg_id<>''` in 100er-Blöcken per Keyset (`ord`)
    und bricht bei 300 Treffern mit Toast ab; Sortierung nach Startzeit; Abbruch über `searchGen`/`destroyed`; Konto-Länderfilter,
    Such-Landfilter und ausgeblendete Kategorien wirken mit; `Catalog.loadEpgChannelsAfter(ctx, hiddenCats, countries, afterOrd, limit)`.
  - Resume-Kontext: `PlayerActivity` merkt sich mit `zapFav`, ob aus Favoriten, aus einer Kategorie oder aus einem Einzelsender
    gestartet wurde; `rememberLastChannel` speichert `FAV_ID`/`CAT_ALL` bzw. die Kategorie. `MainActivity.tryResumeLastChannel`
    behält bei `FAV_ID`/`CAT_ALL` den Kontext bei, prüft Favoriten mit `isFavoriteChannel(ch.id)` und startet sonst in der
    Kategorie bzw. in `CAT_ALL`; nicht erlaubte Sender führen weiterhin zum normalen Start.
  - Direct-Mode-Optimierung: `DirectEpg.window(..., skipSimpleWhenXml)` und `Api.epgWindow`/`epgCached`-Overload; bei vorhandenem
    XMLTV keine `get_simple_data_table`-Fallback-Aufrufe pro Sender mehr, ohne XMLTV weiter Fallback.
  - Verschlankung (frischer Blick): toten Code entfernt (`Models.parseLive/parseVod/parseSeries/inCategory`,
    `Catalog.refreshType/loadLiveTiles`); `performGuideSearch` neu gegliedert; `showSearchStartState()`, `applyCountryFilter(sel, toast)`,
    `countryLabel(code,count)`, statische `Pattern` `EXPIRY_ISO`/`EXPIRY_DE`; `PlayerActivity.zap`/`switchChannel` teilen sich
    `dbChannelAt(newIndex, step)`; Einrückung in `loadChannelsAndPlay` korrigiert.
  - Version auf 2.6.1 / versionCode 18 erhöht; Server-PHP unverändert.
- **Android-TV-Test 2.6.1** (AOSP-TV-Emulator **Android 11 / API 30, 64-Bit x86**, 1920×1080, 2 GB RAM, Mock-Xtream-Anbieter
  mit 240 Live-Sendern in 4 Rubriken (DE 60/ES 60/FR 30/IT 30/POR 30/UK 15/US 15), 70 Filmen, 28 Serien und XMLTV):
  - Ausgangslage 2.6.0 (Fehler bestätigt): Guide-Suche „Zauberberg“ (Land Alle) → keine Treffer, weil Sender 201/235 hinter
    den ersten 200 lagen; Start aus Favoriten („Sender 1 / 1“) öffnete nach Kaltstart „Sender 1 / 15“ (falsche Kategorie).
  - Guide-Suche 2.6.1: Konto DE → „Keine Sendungen gefunden“; Land Alle → `Zauberberg 201` (20:00–21:00 · POR|Sender 201) und
    `Zauberberg 235` (20:00–21:30 · US|Sender 235); Treffer antippen → Dialog „20:00 – 21:30 Uhr · Doku“ mit AUFNEHMEN/SCHLIESSEN/ERINNERN;
    Such-Landfilter US → nur `Zauberberg 235`; Such-Landdialog listete alle 7 Länder (DE/ES 74, FR/IT/POR 44, UK/US 29 Einträge);
    breite Suche „en“ zeigte viele Treffer; 300er-Grenze nicht nachgezählt.
  - Länderfilter: Konto DE,ES → Live/Suche/Guide nur DE/ES; Suche „Testfilm“ mit Konto ES → nur `ES|Testfilm 2` und `ES|Testfilm 9`,
    Such-Landdialog nur ES + ALLE (bleibt ES); Konto Alle → alle Länder; Wechsel FR → Live/Guide nur FR; alles auch auf dem Handy.
  - Letzten Sender fortsetzen (An): aus Favoriten `DE|Sender 002` → OSD „Sender 1 / 1“, nach Kaltstart erneut „Sender 1 / 1“;
    aus Sport `DE|Sender 006` (Alle) → „Sender 2 / 60“; Filter DE,ES → Kaltstart „Sender 2 / 30“, Hoch/Runter zappt nur innerhalb
    DE/ES (`DE|Sender 010` „Sender 3 / 30“, `ES|Sender 118` „Sender 30 / 30“); letzter Sender ES, Filter nur DE → Kaltstart bleibt auf
    MainActivity mit DE-Liste.
  - Ablauf: `exp_days=5` → Start-Dialog „Zugang läuft bald ab“ (bei aktivem Resume erschien zuerst der Player, nach Zurück der Dialog),
    Konto „26.12.2026 · läuft in 5 Tagen ab“; zweiter Kaltstart am selben Tag ohne Dialog; `exp_days=-1` → Konto
    „20.12.2026 · abgelaufen“; zurück auf 30 Tage → normale Anzeige.
  - Update: Testadresse `http://10.0.2.2:18080/upd/version.json` (code 99, 2.7.0-test) → Dialog „Update verfügbar“ („Version 2.7.0-test
    ist verfügbar (du hast 2.6.1). Jetzt installieren?“) mit SPÄTER/INSTALLIEREN; **Standard** stellte die GitHub-Adresse wieder her
    (Feld geprüft), Prüfung lief wieder an.
  - Katalog: „Liste & TV-Guide aktualisieren“ → „Lokal gespeichert: 21.12.2026, 12:26 Uhr“; Mock-Log zeigte nur Kategorien, Listen
    und `xmltv.php`, keine `get_simple_data_table`-Flut.
  - Guide: Tageswechsel Heute 21.12. ↔ Morgen 22.12. ↔ Gestern 20.12., „Jetzt“; „Mittagsshow“ (12:00–14:00, „Kochen und Talk.“)
    → ANSEHEN startete Live-Player „Sender 1 / 240“; „Sportschau“ (14–17) → ERINNERN, Erinnerungen-Liste, Detail mit
    ERINNERUNG LÖSCHEN → „Keine Erinnerungen geplant.“; geplante Aufnahme aus dem Guide → Live TV → Aufnahmen „Geplant · DE|Sender 001 ·
    21.12., 14:00 – 17:00 Uhr“, Langdruck → „Geplante Aufnahme löschen?“ → leer.
  - Nachholen: Sender `DE|Sender 005` (Archiv), Gestern „Frühstücksfernsehen“ → NACHHOLEN → Player mit Badge CATCH-UP/„Sendung nachholen“,
    Mock-Log `/timeshift/demo/demo/180/2026-12-20%3A06-00/5.ts`.
  - Filme/Serien: Film-Raster mit Bewertungen, `DE|Testfilm 1` → Badge FILM, Spulen; zurück → Rubrik Weiterschauen „28 % gesehen“,
    erneut öffnen „Film · Weiter ab 0:34“; Merkliste per Langdruck hinzufügen/entfernen (Rubrik erscheint/verschwindet); Serien-Raster,
    `DE|Testsaga 1` → Dialog mit Staffel 1/2 und Folgen, Folge 1 → Badge SERIE, danach Weiterschauen vorhanden.
  - Kindersicherung: PIN 1234 gesetzt → Konto „Aktiv (Filme & Serien mit PIN geschützt)“; Filme-Tab → PIN-Dialog, falsche PIN 0000
    bleibt gesperrt, 1234 öffnet Filme; Konto „Aktiv – für diese Sitzung entsperrt“ + „Jetzt sperren“; „Kategorien ausblenden“ →
    `[Live] Kinder` → „1 Kategorie ausgeblendet“; gesperrt: Live ohne Rubrik Kinder, Guide ohne `DE|Sender 004/008`; „PIN entfernen“
    mit 1234 → Konto „Aus“, Rubrik Kinder wieder da.
  - Favoriten/Zappen: Langdruck fügt `DE|Sender 009` zu Favoriten hinzu/entfernt; „Zappen nur durch Favoriten: An“ → Start
    `DE|Sender 009` (Favorit, aus Nachrichten) „Sender 1 / 2“, Runter → `DE|Sender 002` „Sender 2 / 2“, Runter → wieder 009; Option Aus.
    Ziffern: **5** → `DE|Sender 017` „Sender 5 / 60“, **0** → zurück `DE|Sender 005` „Sender 2 / 60“.
  - Aufnahme/Timeshift: Aufnahme per Medientaste gestartet/gestoppt → zwei Dateien „DE Sender 005 20261221 1209xx“ (16,8 MB),
    Wiedergabe mit OSD „Aufnahme“/Badge AUFNAHME; beide per Langdruck + LÖSCHEN entfernt. Timeshift auf Archiv-Sender `DE|Sender 005`:
    Play/Pause → Badge TIMESHIFT, „Live-Pause · Sender 2 / 60“, Taste LIVE sichtbar, Spulen/Pause, LIVE → zurück zu Live
    (Mock-Log `/timeshift/…/2026-12-21%3A12-00/5.ts` → `/live/…/5.ts`).
  - Suche: Live-Tab, „Test“ + Enter → Tastatur zu, Fokus auf Treffer-Grid, Filme mit Bewertungen, Treffer öffnet Player (FILM).
  - Export/Import nur angestoßen (Dialoge erschienen); Dateiauswahl nicht abgeschlossen. Kein `FATAL EXCEPTION`, `ANR` oder
    `OutOfMemoryError` im `logcat`/Crash-Puffer.
- **Handy-Test 2.6.1** (Pixel-5-Emulator **Android 11 / API 30**, 1080×2340):
  - Konto-Länderfilter ES: Live nur `ES|Sender 061` …; Suche „Testfilm“ → Land ES, `ES|Testfilm 2`/`ES|Testfilm 9`, Such-Landdialog nur
    ES + ALLE; Guide-Suche „Zauberberg“ → keine Treffer; Konto Alle → Guide-Suche „Zauberberg“ → 2 Treffer, Antippen → Sendungsdialog.
  - Resume: Konto ES + Resume An, `ES|Sender 061` → Kaltstart „Sender 1 / 15“; Filter FR (Sender ausgeschlossen) → Kaltstart bleibt
    MainActivity mit FR-Liste; Konto Alle → Kaltstart Player `ES|Sender 061` „Sender 16 / 60“ (Kontext Nachrichten); Player im Querformat,
    Touch-Leiste: Nächster → `ES|Sender 065` „Sender 17 / 60“, Vorheriger → `ES|Sender 061` „Sender 16 / 60“, Zurück → Live-Liste.
  - Filme/Serien: `DE|Testfilm 1` → Badge FILM, zurück → Weiterschauen; `DE|Testsaga 1` → Folgen-Dialog → Folge 1 mit Badge SERIE;
    Guide (Touch): „Sportschau“ → ERINNERN → Erinnerungen → Detail → ERINNERUNG LÖSCHEN → leer; Suche per Lupe „Testfilm“ + Enter →
    Fokus auf Treffer-Grid, Treffer → Film „Film · Weiter ab 0:15“; Favoriten per Langdruck hinzufügen/entfernen.
  - 800.000 Sender (Mock 8 Rubriken × 100.000): Umschalten auf large und „Liste & TV-Guide aktualisieren“ → Rubriken Gruppe 1–8,
    `FR|Sender 1-000001` …, Scrollen bis `…1-000026`–`000028`, App-Speicher (PSS) ca. 106 MB; Suche „000042“ fand `ES|Sender 1-000042`,
    `FR|Sender 2-000042` … `US|Sender 6-000042`; Guide-Suche auf der 800.000er-Liste antwortete in wenigen Sekunden mit „Keine
    Sendungen gefunden“; zurück auf normal und aktualisiert → wieder `DE|Sender 001` …; kein Crash/ANR.
  - Bildschirmfotos: `screenshots/2.6.1/` (01 TV Guide-Suche, 02 TV Favoriten-Player, 03 TV Resume aus Favoriten nach Kaltstart,
    04 Handy Guide-Suche, 05 Handy Konto-Länderdialog).
- **Nicht geprüft (2.6.1):** echte Geräte und echter IPTV-Anbieter (getestet mit lokalem Mock-Anbieter); Android 12+/13+ (Dialoge für
  Benachrichtigungs-Berechtigung und „Wecker und Erinnerungen“, exakte Alarme) – im API-30-Emulator nicht auslösbar, nur per Code
  geprüft; die 300-Treffer-Grenze der Guide-Suche samt Toast wurde nicht mitgezählt; Export/Import-Dateiauswahl auf dem TV nicht
  abgeschlossen; Servermodus/PHP ist unverändert, `tools/test_server.py` wurde nicht erneut ausgeführt; Windows-App und webOS-App
  sind nur geplant, nichts umgesetzt. Bekannte Grenzen: viele Texte sind im Code statt in `strings.xml` fest verdrahtet, das Update lädt
  die APK immer vollständig (kein Delta).

**Bisherige Fassung 2.6.0 (durch 2.6.1 ersetzt):**

- **Gebaut (2.6.0)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.1.0/2.2.0/2.2.1/2.2.2/2.3.0
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 17,
  versionName 2.6.0, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.6.0.apk` (1.880.042 Bytes, sha256
  `4980d831d848aae1d9f1d7c89bcafb0e88a1869ae3cc7c6cd9d69e7b778ba4fe`) ist identisch mit `dist/NovaTV-2.6.0-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 17, name 2.6.0, apk `novatv.apk`).
- **Änderungen 2.6.0:**
  - Update-Adresse: `Config.UPDATE_URL` = `https://github.com/TheDeath82/NovaTV/releases/latest/download/version.json`; `Prefs`
    unterscheidet „nie gesetzt“ (`hasUpdateUrlSetting`) von „leer“ (Prüfung aus, `clearUpdateUrl`); Dialog „Update-Adresse ändern“
    mit neuer Taste **Standard**; automatische Prüfung beim Start (war schon vorhanden, nutzt jetzt die Standard-Adresse);
    ohne Schema wird `https://` ergänzt.
  - Letzten Sender fortsetzen: Option `resume_last` (Standard Aus), letzter Live-Sender in `Prefs` (`last_ch`: id/name/logo/cat);
    gespeichert in `PlayerActivity.playCurrent()`, gelöscht bei neuem Login/Zugang; Autostart nur bei echtem Kaltstart, nur wenn
    der Sender existiert, nicht ausgeblendet ist und der Länderfilter passt; sonst startet die App normal.
  - Ablauf-Warnung: Ablaufdatum aus `Prefs.getExpires()` (`dd.MM.yyyy` und `yyyy-MM-dd`) wird gelesen; ab ≤ 7 Tagen bzw.
    abgelaufen zeigt Konto „Gültig bis“ orange/rot mit „läuft in X Tagen ab“ / „heute“ / „morgen“ / „abgelaufen“; beim Start
    einmal pro Tag ein Dialog (`expiry_warn_day`), danach die Update-Prüfung; Ablauf- und Update-Dialog überlagern sich nicht.
  - Code-Review (frischer Blick + unabhängiger Auditor): Erinnerungen senden `EXTRA_LOCKED=true`, der Player verweigert
    ausgeblendete Kategorien beim Öffnen eines Erinnerungs-Senders (H1); Resume nur im Vordergrund und einmal pro Kaltstart (H2);
    Hinweis auf „Wecker und Erinnerungen“ beim Planen von Aufnahmen auf Android 12+ samt `needsExactAlarmPermission` /
    `openExactAlarmSettings` und `rescheduleAll` in `onResume` (H3); XMLTV-Teil-Cache wird nur durch vollständige Daten ersetzt (M2);
    Update-Empfänger am App-Context überlebt Drehen (M3); Benachrichtigungs-Berechtigung vor Sofortaufnahme (M5); ImageLoader
    speichert Fehler nur 5 Minuten (L2); „Standard“-Taste im Update-Adress-Dialog (L1).
  - Version auf 2.6.0 / versionCode 17 erhöht; Server-PHP unverändert.
- **Android-TV-Test 2.6.0** (AOSP-TV-Emulator **Android 11 / API 30, 64-Bit x86**, 1920×1080, 2 GB RAM, Mock-Xtream-Anbieter
  mit 240 Live-Sendern in 8 Rubriken, 36 Filmen, 8 Serien, XMLTV und Ersatz-EPG):
  - Update: Standard-Adresse gegen das echte GitHub-Release (dort v2.5.0, `version.json` code 16) → Toasts „Du hast die neueste
    Version (2.6.0).“; lokale Testadresse `…/upd/version.json` mit code 99/2.7.0-test → Start-Dialog „Update verfügbar“
    („Version 2.7.0-test ist verfügbar (du hast 2.6.0)“); „Später“ merkt die Version, Neustart zeigt keinen Dialog, aber der
    Mock-Log enthält den Abruf; „Nach Update suchen“ zeigt den Dialog erneut; Feld leeren + Speichern → „Nach Update suchen“
    öffnet direkt den Update-Adresse-Dialog (Prüfung aus); **Standard** stellt die GitHub-Adresse wieder her
    („Standard-Adresse wiederhergestellt.“) und die Prüfung läuft wieder.
  - Ablauf: `exp_days=5` → Start-Dialog „Zugang läuft bald ab“ („… läuft am 26.12.2026 ab (in 5 Tagen)…“), Konto
    „26.12.2026 · läuft in 5 Tagen ab“ (orange); zweiter Kaltstart am selben Tag ohne Dialog; `exp_days=-1` → Konto
    „20.12.2026 · abgelaufen“ (rot), kein zweiter Dialog; zurück auf 30 Tage → normale Anzeige.
  - Letzten Sender: Option in Konto eingeschaltet; Kaltstart öffnete direkt den Player mit dem zuletzt gesehenen Sender
    („Sport 06“, Sender 6 / 30, OSD mit Jetzt/Danach); Ziffern **5**, dann **0** sprangen zurück zu Sender 6; Option aus →
    Kaltstart bleibt auf der Live-Liste.
  - Suche: Lupe per D-Pad links von „Live TV“, „Testfilm“ + Enter → Tastatur zu, Fokus auf dem Treffer-Grid, Treffer
    `DE|Testfilm 01`, `ES|Testfilm Zwei`, … mit Bewertungen; Länder-Dialog in der Suche listete `DE · 57`, `ES · 58`,
    `FR · 28`, `IT · 29`, `POR · 28`, `UK · 28`, `US · 28` Einträge, Auswahl per OK toggelte (ES markiert), danach mit
    Abbrechen geschlossen.
  - Guide: Tageswechsel Heute 21.12. ↔ Gestern 20.12.; Sendungsdialog „Sportschau“ mit ANSEHEN/AUFNEHMEN/SCHLIESSEN, bei
    künftiger Sendung „Late Night Show“ mit ERINNERN/AUFNEHMEN/SCHLIESSEN (Erinnerung gesetzt).
  - Filme/Serien: Filme-Raster, Film per OK → direkte Wiedergabe im Player (OSD „Film“, Spulen ±10 s); Serien-Raster,
    Serien-Dialog mit „Staffel 1 · Folge 1 …“ und SCHLIESSEN.
  - Aufnahme/Timeshift: Aufnahme im Player per Medientaste gestartet/gestoppt (2 Dateien à 2,1 MB), Liste Live TV →
    Aufnahmen zeigte beide; Wiedergabe einer Aufnahme öffnete den Player mit Titel und OSD „Aufnahme“. Play/Pause auf
    Sendung 5 (Archiv) startete Live-Pause (OSD „Live-Pause · Sender 5 / 30“, Mock-Log `/timeshift/…/1105.ts`).
  - Kein `FATAL EXCEPTION`, `ANR` oder `OutOfMemoryError` im `logcat`/Crash-Puffer.
- **Handy-Test 2.6.0** (Pixel-5-Emulator **Android 11 / API 30**, 1080×2340):
  - Anmeldung per Touch (`10.0.2.2:18080`, `demo`/`demo`) → Live-Liste; Sender antippen → Player mit OSD „Sender 1 / 30“;
    Drehen ins Querformat → Vollbild; Zurück → Live-Liste.
  - Suche per Lupe/Touch: „Testfilm“ + Enter → Tastatur zu, Treffer-Grid (Fokusring auf `DE|Testfilm 01`); Film antippen →
    Player; Zurück; „Abbrechen“ schließt die Suche.
  - Konto: „Gültig bis 20.01.2027“; mit `exp_days=-1` und frischer Installation zeigte der Start den Dialog „Zugang abgelaufen“
    („… ist am 20.12.2026 abgelaufen …“), Konto danach „20.12.2026 · abgelaufen“; zurück auf 30 Tage → kein Dialog mehr.
  - 800.000 Sender (Mock 8 Rubriken × 100.000, ca. 186 MB JSON): nach ca. 33 s war „Alle Sender“ mit `ES|Sender 1-000001` …
    sichtbar, App-Speicher (PSS) ca. 114 MB, Scrollen blätterte bis `…1-000033` ff.; Suche „000042“ fand `FR|Sender 1-000042`
    bis `FR|Sender 6-000042` aus mehreren Rubriken; Hauptbildschirm auch im Querformat; kein Crash/ANR.
  - Bildschirmfotos: `screenshots/2.6.0/` (TV 01–08, Handy 09–15; 13 zeigt den Ablauf-Dialog im Querformat).
- **Nicht geprüft (2.6.0):** echte Geräte und echter IPTV-Anbieter (getestet mit lokalem Mock-Anbieter); Android 12+/13+
  (Dialoge für Benachrichtigungs-Berechtigung und „Wecker und Erinnerungen“, exakte Alarme) – im API-30-Emulator nicht
  auslösbar, nur per Code geprüft; die Erinnerungs-Sperre (H1) wurde nicht per UI ausgelöst (keine passende Senderzeit), nur per
  Code geprüft; Länderfilter-Dialog im Konto und dessen Zusammenspiel mit Suche/Zappen in 2.6.0 nicht erneut komplett
  durchgespielt (in 2.5.0 getestet; Resume bei aktivem Länderfilter/ausgeblendeter Kategorie nur per Code). Servermodus/PHP ist
  unverändert; `tools/test_server.py` wurde nicht erneut ausgeführt. Windows-App und webOS-App sind nur geplant, nichts umgesetzt.
  Bekannte Grenzen: Guide-Suche durchsucht nur die ersten 200 Sender (M4), viele Texte sind im Code statt in `strings.xml`
  fest verdrahtet, das Update lädt die APK immer vollständig (kein Delta).

**Bisherige Fassung 2.5.0 (durch 2.6.0 ersetzt):**

- **Gebaut (2.5.0)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.1.0/2.2.0/2.2.1/2.2.2/2.3.0
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 16,
  versionName 2.5.0, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.5.0.apk` (1.875.946 Bytes, sha256
  `e24b4a058bcac07aeae714135d2a60d3e0e5aa6363e764e7f55c44f85f6923d6`) ist identisch mit `dist/NovaTV-2.5.0-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 16, name 2.5.0, apk `novatv.apk`).
- **Änderungen 2.5.0:**
  - Suche mit Enter/Suchtaste: Das Suchfeld behandelt `IME_ACTION_SEARCH`/`IME_ACTION_DONE`/`IME_ACTION_GO`/`IME_ACTION_SEND`
    und die Tasten ENTER/NUMPAD_ENTER selbst (`OnEditorActionListener` + `OnKeyListener`): Suche startet sofort, die
    Bildschirmtastatur schließt, der Fokus springt auf den ersten Treffer. Bisher lief die Suchtaste ins Leere: Auf dem
    TV-Launcher beendete die unbehandelte Aktion die App (vermutete Absturzursache beim Enter-Drücken).
  - Länder-Auswahl in der Suche: Knopf „Land: Alle“/„Land: DE, ES“ neben dem Suchfeld; Dialog mit Mehrfachauswahl der
    Länder aus den Listen (auf den Konto-Filter beschränkt); die Auswahl gilt nur für die laufende Suche, bei Änderung
    startet die Suche neu; nichts wählen = Konto-Länder bzw. alle.
  - Konto „Länder / Sprachen“: Mehrfachauswahl der erkannten Länderkürzel mit Anzahl der Einträge. Als Kürzel gilt ein
    Präfix aus zwei oder drei Buchstaben vor `|` am Namensanfang (`DE|…`, `POR|…`, `^\s*([A-Za-z]{2,3})\s*\|`, Großschreibung);
    Namen ohne Kürzel haben kein Land und werden bei aktivem Filter ausgeblendet. Der Filter gilt global für Live TV,
    Filme, Serien, Kategorienliste (Rubriken ohne Treffer werden ausgeblendet), Favoriten, Weiterschauen/Merkliste,
    Guide, Guide-Suche, Suche und das Zappen im Player (nur Sender der erlaubten Länder).
  - Datenbank-Schema v2: Spalte `country` in `items` samt Indizes (`idx_items_country`, `idx_items_type_country_cat`,
    `idx_items_type_country_ord`). Bestehende Datenbanken der 2.4.0 werden beim ersten Start automatisch migriert
    (Länderkürzel aus den gespeicherten Namen); neue Importe speichern das Kürzel direkt mit.
  - Fokus am TV: Kategorie- und Guide-Zeilen zeigen bei D-Pad-Fokus einen weißen 3-dp-Ring auf blauem Grund
    (`bg_cat_focus_selected`); der aktive Tab mit Fokus ist grün mit weißem Ring, nicht fokussierte Tabs mit Fokus dunkel
    mit weißem Ring; Kacheln, Buttons und Dialog-Schaltflächen haben einen weißen Fokusring, Dialog-Zeilen eine helle
    Hervorhebung, der Text von Tabs wird bei Fokus hell. Die Zeilenmarkierung folgt wieder der wirklich geöffneten Rubrik,
    sobald der Fokus die Liste verlässt.
  - Kategorien und Guide nur per OK: D-Pad-Bewegen in der linken Liste markiert nur noch (Fokusring) und lädt nichts;
    erst OK (TV) bzw. Tippen (Handy) öffnet die Rubrik bzw. lädt die Sendungen des Senders. Die gemerkte Rubrik bzw. der
    gemerkte Guide-Sender wird beim Öffnen eines Tabs weiterhin automatisch geladen.
  - Zurück: In der Suche beendet Zurück die Suche. Sonst setzt das erste Zurück den Fokus auf den aktiven Tab
    (Live TV, Filme, Serien, Guide oder Konto), ohne Tab oder Rubrik zu wechseln, und zeigt den Hinweis „Noch einmal
    Zurück drücken, um die App zu beenden.“; ein zweites Zurück innerhalb von 2,2 Sekunden beendet die App.
  - Version auf 2.5.0 / versionCode 16 erhöht; Server-PHP unverändert.
- **Android-TV-Test 2.5.0** (AOSP-TV-Emulator **Android 11 / API 30, 64-Bit x86**, 1920×1080, 2 GB RAM, Mock-Xtream-Anbieter
  mit 800.000 Live-Sendern in 8 Rubriken à 100.000, 60 Filmen und 40 Serien; Namen mit DE/ES/FR/IT/UK/POR/ohne Kürzel):
  - Upgrade 2.4.0 → 2.5.0 per `adb install -r` über die vorhandene 800.000er-Datenbank: Migration lief durch, App startete
    sofort mit der lokalen Liste, Rubrik „Filme“ (Live) blieb geöffnet.
  - Konto → „Länder / Sprachen“: Dialog listete `DE · 320.040`, `ES · 160.008`, `FR · 120.000`, `IT · 80.000`, `UK · 40.000`,
    `POR · 40.004` Einträge; DE und ES per D-Pad markiert, „Speichern“ → Konto zeigt „Länder / Sprachen: DE, ES“.
  - Filterwirkung: Live-Liste/Rubrik „Filme“ nur `DE|`/`ES|`-Sender; Filme-Tab nur `DE|Testfilm …`/`ES|Testfilm …`;
    Serien-Tab nur `DE|Testserie …`; Guide nur DE/ES-Sender; Player-Zappen „DE|Sender 3-000001“ → „…000002“ mit
    „Sender 2 / 60000“ (gefilterte Gesamtzahl statt 100.000).
  - Suche: „Sender“ + Enter → Tastatur schloss, Treffer nur DE/ES, Fokus auf dem ersten Treffer (weißer Ring), App blieb
    im Vordergrund, kein Absturz (`logcat -b crash` leer); „Test“ + Enter → nur `DE|`/`ES|`-Filme. Such-Landknopf
    „Land: DE, ES“ öffnete die Länderauswahl (nur DE/ES), ES abgewählt → „Land: DE“, Treffer nur DE.
  - Fokus sichtbar: Kategorie „Filme“ mit weißem Ring auf blauem Grund, Tabs „Live TV“/„Guide“ mit weißem Ring auf Grün,
    Suchtreffer, Guide-Sendung und Dialog-Schaltflächen („Abbrechen“/„Speichern“) mit Ring.
  - Liste nur per OK: D-Pad-Bewegung in Kategorien (Sport → Filme) zeigte nur den Ring, Liste blieb bei Sport; OK lud
    „Filme“. Im Guide markierte D-Pad Sender 2 und 3, Sendungsliste blieb bei Sender 1; OK lud Sender 3 („Sportschau“).
  - Zurück: aus der Liste → Fokus auf aktiven Tab (Guide bzw. Live TV, weißer Ring auf Grün) + Hinweis „Noch einmal
    Zurück drücken, um die App zu beenden.“, Rubrik blieb erhalten; zweimal Zurück → TV-Launcher (App beendet);
    in der Suche beendete ein Zurück nur die Suche.
  - Bildschirmfotos: `screenshots/2.5.0/` (01–08); kein `FATAL EXCEPTION`/`OutOfMemoryError` im `logcat`.
- **Nicht geprüft (2.5.0):** echtes Fire-TV-/Android-TV-Gerät und Handy des Nutzers sowie ein echter IPTV-Anbieter;
  getestet mit lokalem Mock-Anbieter. Der gemeldete Absturz beim Enter-Drücken ließ sich mit 2.4.0 im Emulator nicht
  nachstellen (die unbehandelte Suchtaste beendete die App aber auf dem TV-Launcher); die Ursache ist jetzt abgefangen.
  Der Server-Modus/PHP ist unverändert; `tools/test_server.py` (148 Prüfungen) wurde nicht erneut ausgeführt.

**Bisherige Fassung 2.4.0 (durch 2.5.0 ersetzt):**

- **Gebaut (2.4.0)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.1.0/2.2.0/2.2.1/2.2.2/2.3.0
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 15,
  versionName 2.4.0, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.4.0.apk` (1.867.443 Bytes, sha256
  `451a39b0124e9263bbf3b0667e49dfd53ea4d1ec011a448f7ad79d573df84029`) ist identisch mit `dist/NovaTV-2.4.0-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 15, name 2.4.0, apk `novatv.apk`).
- **Änderungen 2.4.0:**
  - Fortschrittsbalken mit Datenmenge: `Catalog.Progress` meldet Phase (Vorbereiten, Download, Einlesen, TV-Guide), Bytes, Gesamtgröße
    und Anzahl Einträge; die Oberfläche fragt alle 200 ms ab. Anzeige z. B. `Liste 1/3 · Live-Liste: 58,3 MB von 116,6 MB (50 %)`
    und `Liste 1/3 · Live wird eingelesen: 79,3 MB von 116,6 MB (67 %) · 543.232 Einträge`. Der Balken erscheint auf dem
    Hauptbildschirm beim ersten Laden (statt Endlos-Kreisel) und in der Konto-Karte „Liste & TV-Guide“ bei jeder Aktualisierung.
  - Ganze Liste herunterladen und einlesen: Beim ersten Start werden Live, Filme und Serien sowie der TV-Guide komplett geladen
    (weiterhin streamend, eine Transaktion pro Liste, maximal 2 GB pro Liste). Schlägt ein Abruf fehl, bleiben alte Daten erhalten.
  - 800.000-Kanäle-Problem: Katalogseiten laden nur noch 80 Einträge (`Catalog.PAGE_SIZE = 80`, Keyset-Abfrage über `ord`),
    kleine Listen (≤ 320 Einträge) bleiben wie bisher im Speicher. Die Live-EPG-Abfrage holt nur den sichtbaren 80er-Block
    (Wiederholung erst nach 60 s). Der direkte XMLTV-Guide nutzt eine EPG-ID-Tabelle (`epg_ids`) mit kleinem Zwischenspeicher statt
    einer 800.000er-Map bei jedem Aufruf. Der Player zappt in großen Rubriken per Datenbank (nächster/vorheriger Sender, Sprung per
    Ziffern, 0 = letzter Sender, Umlauf am Listenende) und hält nur den aktuellen Sender im Speicher.
  - Rubrik merken: Die zuletzt gewählte Rubrik wird pro Tab in den App-Einstellungen gespeichert (`sel_cat_0/1/2`) und beim
    Start wiederhergestellt; fehlt sie (z. B. nach Anbieterwechsel), öffnet die erste echte Rubrik. Einträge ohne Kategorie
    erscheinen als Rubrik „Ohne Kategorie“.
  - TV-Guide und Suche lesen ebenfalls seitenweise aus SQLite (Guide-Suche höchstens 200 Treffer); die Speicher-Datenbank nutzt
    WAL (gleichzeitiges Lesen während des Imports) und baut die Indizes nach dem Import neu auf.
  - Version auf 2.4.0 / versionCode 15 erhöht; Server-PHP unverändert.
- **Android-TV-Test 2.4.0** (AOSP-TV-Emulator **Android 11 / API 30, 64-Bit x86**, 1920×1080, 2 GB RAM, Mock-Xtream-Anbieter):
  - Kleine Liste (6 Live-Sender in 3 Rubriken, 2 Filme, 2 Serien, XMLTV): Erstladung, Live-Liste mit „Jetzt“-EPG, Filme- und
    Serien-Tab, Guide (6 Sender mit Sendungen), lokale Suche; D-Pad-Zappen in „Sport“: Sender 1/3 → 2/3 → 3/3 → 1/3 mit wechselndem
    EPG; Rubrik „Sport“ nach App-Neustart wieder geöffnet (Liste zeigt Fußball Live/Tennis HD), Rubrik „Komödie“ im Filme-Tab nach
    Neustart wieder geöffnet (Lachfilm).
  - Große Liste: **800.000 Live-Sender** in 8 Rubriken (100.000 pro Rubrik), 116,6 MB JSON, Download auf ~4 MB/s begrenzt, dazu
    2 Filme, 2 Serien und XMLTV. Erstladung: Fortschrittsbalken auf dem Hauptbildschirm mit Datenmenge – Download
    `5,8 MB von 116,6 MB (4 %)`, Einlesen `79,3 MB von 116,6 MB (67 %) · 543.232 Einträge`; gesamte Erstladung inkl. Einlesen
    der 800.000 Sender in etwa 35–40 s, danach sofort die Live-Liste (Sender 1-000001 …) mit EPG. Gesamter App-Speicher (PSS)
    während/nach dem Import 36–97 MB, kein `OutOfMemoryError`, kein `FATAL EXCEPTION`, kein ANR.
  - Große Liste bedienen: 85× D-Pad runter scrollte bis Sender 1-000086 über die erste Seite (80) hinaus; OK öffnet Sender 86/100000,
    D-Pad runter zappt auf 87/100000. Zifferneingabe 555 → Sender 555/100000; 100000 → Sender 100000/100000; danach D-Pad runter
    springt am Listenende auf Sender 1/100000 mit „Jetzt: Nachrichten & Wetter · Danach: Sportschau“. Kein Nachladen der ganzen
    Rubrik, PSS dabei ~36 MB.
  - TV-Guide mit 800.000 Sendern: öffnet sofort mit Sender 1-000001 … und „Jetzt“-EPG (PSS ~33 MB). Lokale Suche „000777“ fand
    „Sender 1-000777“ bis „Sender 8-000777“ in ~2 s.
  - Konto-Aktualisierung per D-Pad/Tipp auf **„Liste & TV-Guide aktualisieren“** bei 800.000 Sendern: Fortschrittsbalken in der
    Konto-Karte mit `Liste 1/3 · Live-Liste: 13,5 MB von 116,6 MB (11 %)` und `85,8 MB von 116,6 MB (73 %)`; nach ~45 s fertig,
    Konto-Anzeige „Lokal gespeichert: 20.12.2026, 20:24 Uhr“, Balken ausgeblendet, kein Absturz (PSS ~91 MB).
  - Emulator-Neustart mit gespeicherter 800.000er-Datenbank: App öffnet sofort mit der lokalen Liste, kein erneuter Download.
  - Bildschirmfotos: `screenshots/2.4.0/` (01–08); kein `FATAL EXCEPTION`/`OutOfMemoryError` im `logcat`.
- **Nicht geprüft (2.4.0):** echtes Fire-TV- und Android-11-TV-Gerät des Nutzers sowie ein echter IPTV-Anbieter mit 800.000 Kanälen;
  getestet wurde ein lokaler Mock-Anbieter mit 800.000 Sendern und 116,6 MB Download. Der Server-Modus/PHP ist unverändert; der
  Server-End-to-End-Test (`tools/test_server.py`, 148 Prüfungen) wurde in diesem Durchgang nicht erneut ausgeführt.

**Bisherige Fassung 2.3.0 (durch 2.4.0 ersetzt):**

- **Gebaut (2.3.0)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.1.0/2.2.0/2.2.1/2.2.2
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 14,
  versionName 2.3.0, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.3.0.apk` (1.855.155 Bytes, sha256
  `a47750f9f0f26e2ab2be3d9cc067f71ea1c2569f42523bd79f003e94e8b9c2e9`) ist identisch mit `dist/NovaTV-2.3.0-armv7.apk`,
  `server/download/novatv.apk` und `server/download/version.json` (code 14, name 2.3.0, apk `novatv.apk`).
- **Änderungen 2.3.0:**
  - Neuer lokaler Katalog `Catalog.java` (SQLite `files/catalog.db`, Tabellen `meta`, `categories`, `items`): Live, Filme und Serien
    werden getrennt gespeichert und bei Bedarf pro Typ geladen; die App hält nicht mehr alle Listen komplett im Arbeitsspeicher.
  - Listen-Download streamt in eine temporäre Datei und wird mit `JsonReader` direkt in SQLite geschrieben. Hartes Limit:
    `MAX_DOWNLOAD_BYTES = 2 GiB` pro Liste (gefordert waren mindestens 1 GB); ist der `Content-Length` größer, bricht der Download
    mit Hinweis ab und die alte Liste bleibt erhalten.
  - Suche über SQL (`LIKE`, Tokens, ausgeblendete Kategorien, getrennte Grenzen für Live/Filme/Serien) statt über drei große
    In-Memory-Listen; Favoriten/Zappen und Archivtage im Player lesen aus dem Katalog.
  - TV-Guide im direkten Zugang: XMLTV wird gestreamt und pro Sender als TSV-Datei (`ch_<md5>.tsv`) gespeichert (nur passende Sender,
    −2 bis +8 Tage, max. 2000 Sendungen pro Sender); alte JSON-Cache-Dateien werden beim Aktualisieren entfernt. Sender ohne XMLTV
    nutzen weiter `get_simple_data_table`; die lokale Guide-Datei gilt 12 Stunden, Fehlversuche warten 15 Minuten.
  - Spieler-OSD zeigt „Jetzt/Danach“ im direkten Zugang zuerst aus dem lokalen Guide (ohne `get_short_epg`-Abruf); Ersatz-EPG wird
    10 Minuten lokal zwischengespeichert.
  - Automatische Aktualisierung: Listen und Guide werden 12 Stunden nach der letzten Speicherung im Hintergrund neu geladen
    (`Catalog.REFRESH_MS = 12h`, Prüfung beim Start/`onResume` und spätestens alle 15 Minuten); Fehlversuche werden nach 15 Minuten
    wiederholt. Ist nur der Guide veraltet, wird nur der Guide neu geladen.
  - Konto-Karte **„Liste & TV-Guide“** mit Zeitpunkt der letzten Speicherung, Hinweis auf die 12-Stunden-Aktualisierung und Knopf
    **„Liste & TV-Guide aktualisieren“** (erzwingt Live, Filme, Serien und Guide; Ergebnis als Toast, bei Fehler mit Hinweis).
  - Version auf 2.3.0 / versionCode 14 erhöht; Server-PHP unverändert (Server-Guide-TTL bleibt 4 Stunden).
- **Android-TV-Test 2.3.0** (AOSP-TV-Emulator **Android 5.1.1 / API 22, 32-Bit x86**, 1920×1080, Mock-Xtream-Anbieter mit
  63 Live-Sendern, 40 Filmen, 20 Serien und XMLTV für 2 Sender):
  - Erstladung: getrennte Abrufe `get_live_categories`/`get_live_streams`, `get_vod_categories`/`get_vod_streams`,
    `get_series_categories`/`get_series` (jeweils ohne `category_id`, je 1×) sowie `xmltv.php`; Datenbank: 3/2/1 Kategorien und
    63/40/20 Einträge je Typ, TSV-Dateien für 2 Sender, `simple_`-Datei für Sender 102. Live-Liste zeigt „Jetzt: Testprogramm ch1 …“,
    „Jetzt: Ersatzprogramm 1 …“ und „Jetzt: Testprogramm ch3 …“; Filme-/Serien-Tab getrennt; Guide lädt Sender und Sendungsliste
    („Testprogramm ch1 17:30“ usw.) ohne Serveranfrage aus den lokalen Dateien.
  - Neustart bei frischen Daten: nur `player_api.php` (Konto-Status), keine Listen- oder XMLTV-Abrufe; Live, Guide, Filme, Serien
    sofort da. Lokale Suche „test“ → „Testfilm“ und „Testserie“ (0 Serveranfragen); „sport“ → Live-Sport-Sender.
  - Offline (Mock-Server gestoppt, App neu gestartet): Live-Liste, „Jetzt“-EPG, Guide-Senderliste und lokale Suche funktionieren
    weiter, kein Absturz.
  - Größengrenze: `Content-Length: 3000000000` für `get_vod_streams` → Download sofort abgebrochen; die 40 alten Filme blieben
    erhalten, Live/Serien/Guide wurden aktualisiert, `lists_at` wurde nicht fälschlich erneuert.
  - 12-Stunden-Reload: alle Zeitstempel künstlich 13 Stunden alt gesetzt → App zeigte nach 2 s die lokalen Daten und lud nach ~1,5 s
    im Hintergrund Live/Filme/Serien + XMLTV neu (Zeitstempel danach frisch). Nur der Guide 13 Stunden alt → nur `xmltv.php` neu
    geladen, keine Listen-Abrufe.
  - Konto per Fernbedienung (D-Pad): Fokus auf **„Liste & TV-Guide aktualisieren“**, OK → alle 3 Typen (Kategorien + Listen) und
    `xmltv.php` neu geladen, DB-Zeitstempel und Konto-Anzeige „Lokal gespeichert: …“ aktualisiert, Fokus bleibt auf dem Knopf.
  - Datenmengen-Test: Mock mit zusätzlich 3.000 Live-Sendern, 12.000 Filmen und 2.000 Serien (17.123 Einträge gesamt) →
    Listen-Aktualisierung inkl. Download, Parsen und SQLite-Speichern auf dem API-22-Emulator in ~3,3 s; App-Neustart mit lokaler
    Anzeige nach 2 s und nur `player_api.php`-Abruf; lokale Suche „11999“ → „Stress Film 11999“ ohne Serveranfrage; Dalvik Heap
    ~2–4 MB, kein `OutOfMemoryError`.
  - Kindersicherung mit lokalem Katalog: PIN 1234, „Kategorien ausblenden“ zeigt alle 6 Kategorien aus der lokalen DB; „[Live] Sport“
    ausgeblendet → Sport-Kategorie verschwindet, Suche „sport“ findet nur noch „Sport Eins“ (Kategorie 1).
  - Player: Live 101 startet (`/live/…/101.ts`), D-Pad runter zappt 102 → 103, OSD zeigt „Jetzt: Testprogramm ch1 … · Danach:
    Testprogramm ch1 …“ bzw. „Ersatzprogramm 1/2“; im direkten Zugang kein `get_short_epg`-Abruf mehr, Sender 102 nutzt den lokalen
    Ersatz-EPG. Film „Testfilm“ startet (`/movie/…/501.mp4`), Serie „Testserie“ zeigt Staffel/Folgen (`get_series_info`), Favorit
    im alten Format (ohne Archivtage) wird korrekt geladen. Kein `FATAL EXCEPTION`/`VerifyError`/`OutOfMemoryError` im `logcat`.
- **Nicht geprüft (2.3.0):** echtes Fire-TV- und Android-11-TV-Gerät des Nutzers; der dort gemeldete Absturz ist weiterhin nicht per
  Log belegt (die Datenmenge könnte eine Rolle spielen, ist aber nicht bewiesen – bitte bei Absturz `adb logcat -d > novatv-log.txt`
  bzw. das Fire-TV-Fehlerprotokoll liefern). Ein echter Anbieter mit Listen nahe 1–2 GB wurde nicht geladen (Limit über
  `Content-Length` getestet; der Streaming-Parser wurde mit 17.123 Einträgen getestet). Android 6.0+ wurde in diesem Durchgang nicht
  separat getestet; Wartungsserver-Modus/PHP sind unverändert (Tests aus 2.2.x).

**Bisherige Fassung 2.2.2 (durch 2.4.0 ersetzt):**

- **Gebaut (2.2.2)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.1.0/2.2.0/2.2.1
  signiert (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 13,
  versionName 2.2.2, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.2.2.apk` (1.846.963 Bytes, sha256
  `bae1b4d38446566c1b447799be8afdb68713273fad268eba4a569ded16f42074`) ist identisch mit `server/download/novatv.apk` und
  `server/download/version.json` (code 13, name 2.2.2, apk `novatv.apk`).
- **Änderungen 2.2.2:**
  - D-Pad-Fix für Dialoge mit Eingabefeld: Nach **Zurück** (Bildschirmtastatur schließen) führt **Runter** direkt zur
    Schaltfläche („Speichern“/„OK“) – betrifft PIN setzen/ändern/entfernen, PIN-Abfrage, Server-Adresse und Update-Adresse.
  - `Reminders.schedule`: `setAndAllowWhileIdle` nur ab Android 6.0 (API 23), auf Android 5.x `AlarmManager.set`.
  - `DirectEpg`: XMLTV nur 8 Tage voraus, höchstens 2000 Sendungen pro Sender, Titel/Beschreibung/Kategorie gekürzt
    (weniger Speicherlast auf schwachen TV-Geräten).
  - Backup-Import: Dateien über 4 MB werden abgelehnt (kein unbegrenztes Laden in den Speicher).
  - Aufnahmen: Fällt der externe Aufnahmeordner aus, wird intern (`files/recordings`) gespeichert statt still zu scheitern.
  - Aufräumarbeiten: doppelte Prefs-Helfer entfernt, `startRecordingNow` nutzt die vorhandene Api-Instanz.
- **Android-TV-Test 2.2.2** (AOSP-TV-Emulator **Android 5.1.1 / API 22, 32-Bit x86**, 1920×1080, Mock-Xtream-Anbieter,
  SD-Karte gemountet): Installation über 2.2.1, Start ohne Absturz, Einstellungen bleiben nach Neustart erhalten.
  - Kindersicherung per Fernbedienung: Konto → „PIN setzen“ → 1234 → Zurück (Tastatur zu) → Runter (Fokus „Speichern“) → OK:
    PIN gespeichert („PIN ändern“, „PIN entfernen“ erscheinen). Filme-Tab → PIN-Abfrage → 1234 → Zurück → Runter (Fokus „OK“)
    → OK: Filme entsperrt.
  - Update-Adresse: Dialog geöffnet, Adresse eingegeben, Zurück, Runter (Fokus „Speichern“), OK: Adresse gespeichert.
  - Aufnahmen: TS-Aufnahme im Player gestartet/gestoppt (2,2 MB im externen Aufnahmeordner, kein Absturz); HLS-Aufnahme per
    Aufnahmedienst (Playlist + 4 Segmente geladen, 335 KB, Dienst beendet); Aufnahmen-Liste zeigt beide, lokale Wiedergabe startet.
  - Guide: Erinnerung „Doku Zeit“ gespeichert, Alarm gesetzt (API-22-Pfad ohne `setAndAllowWhileIdle`), kein Fehler.
  - Export/Import: Sicherung (315 Bytes) im externen Backup-Ordner geschrieben, Import gelesen, kein Absturz.
  - Kein `FATAL EXCEPTION`/`VerifyError` im `logcat`.
- **Nicht geprüft (2.2.2):** echtes Fire-TV-Gerät und Fire OS; der wiederholt gemeldete Absturz auf der Fire-TV-Box ließ sich
  im API-22-Emulator nicht nachstellen. Android 6.0 (API 23) wurde nicht separat getestet; die In-App-Installation nur bis zum
  System-Installationsdialog. Live-Liste/EPG, Zappen, Timeshift, geplante Aufnahme, Kategorien ausblenden, Suche, Filme/Serien,
  Update-Suche/Download und Erinnerungs-Benachrichtigung wurden in 2.2.1 auf API 22 geprüft; ihr Code ist in 2.2.2 unverändert.

**Bisherige Fassung 2.2.1 (durch 2.2.2 ersetzt):**

- **Ursache des Parse-Fehlers:** Die 2.2.0 hatte `minSdkVersion 24` (Android 7.0) und nur v2/v3-Signatur. Auf Android 5.x/6.x
  (z. B. Fire OS 5 = Android 5.1, 32-Bit ARMv7) verweigert Android die Installation mit „Beim Parsen des Pakets ist ein Problem
  aufgetreten.“; `adb install` meldete `INSTALL_FAILED_OLDER_SDK`. Die App enthält keine `.so`-Dateien und ist damit nicht auf
  64 Bit beschränkt – ein eigener ARMv7-Build wäre bytegleich. Deshalb wurde die eine APK für alle ABIs angepasst.
- **Gebaut (2.2.1)**: APK erfolgreich kompiliert, verlinkt, mit v1/v2/v3 und demselben Zertifikat wie 2.1.0/2.2.0 signiert
  (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 12,
  versionName 2.2.1, `sdkVersion 21`, `targetSdkVersion 34`, Label NovaTV. `dist/NovaTV-2.2.1.apk` (1.846.963 Bytes, sha256
  `d68776287b401aaf41dbc53392f67170487a406b427cc520907c447849e3adca`) ist identisch mit `server/download/novatv.apk` und
  `server/download/version.json` (code 12, name 2.2.1, apk `novatv.apk`).
- **Anpassungen für Android 5.0/5.1:** `minSdkVersion 21` und v1-Signatur (JAR-Signierung) im Build-Skript;
  `Context.getColor` → `getResources().getColor`; `List.sort` → `Collections.sort`; `getContentLengthLong` → Auslesen des
  `Content-Length`-Headers; `stopForeground(int)` nur ab Android 7.0, sonst `stopForeground(true)`; der Akzentbalken der
  gewählten Kategorie liegt als `drawable-v23` vor (Android 5.0/5.1 nutzen den einfachen Hintergrund).
- **Android-TV-Test 2.2.1** (AOSP-TV-Emulator **Android 5.1.1 / API 22, 32-Bit x86**, 1920×1080, Mock-Xtream-Anbieter):
  Die 2.2.0 ließ sich nicht installieren (`INSTALL_FAILED_OLDER_SDK` – dasselbe wie „Beim Parsen ist ein Fehler aufgetreten.“),
  die 2.2.1 wurde installiert und startete. Anmeldung mit Anbieter-Adresse/Benutzer/Passwort erfolgreich; Live-Liste mit
  „Jetzt: Nachrichten & Wetter“ und „Jetzt: Ersatz-Programm“ (XMLTV/Kurz-EPG); gewählte Kategorie „Nachrichten“ lesbar;
  Live-Wiedergabe von `/live/…/101.ts` mit Testbild, OSD „Tagesschau 24“, „Sender 1 / 2“, Badge „LIVE“; Kanalwechsel per
  „Nächster Sender“; Aufnahme über den Aufnahmedienst gestartet/gestoppt (Datei 6,9 MB, kein Absturz, Benachrichtigung mit
  Stopp-Knopf); Aufnahmen-Liste zeigt beide Aufnahmen, neueste zuerst; Update-Prüfung mit Test-`version.json` (code 99) zeigte
  „Update verfügbar – Version 2.2.2-test …“, lud die APK herunter und öffnete den Android-Installer (nicht installiert).
  Kein Absturz der App im `logcat`.
- **Kurztest 2.2.1 auf Android 11 / API 30** (AOSP-TV-Emulator, 32-Bit x86): Installation, Anmeldung, Live-Liste mit
  Akzentbalken der Kategorie und Live-Wiedergabe mit OSD funktionieren; kein Absturz.
- **Nicht geprüft (2.2.1):** echtes Android-TV-/Fire-TV-Gerät des Nutzers und Fire OS selbst; Android 6.0 (API 23) wurde nicht
  separat im Emulator getestet; die vollständige 2.2.0-Testliste wurde nicht erneut durchgespielt; die In-App-Installation
  wurde nur bis zum System-Installationsdialog geprüft; Wartungsserver und Server-Test (148 Prüfungen) sind unverändert.

**Bisherige Fassung 2.2.0 (durch 2.2.1 ersetzt):**

- **Gebaut (2.2.0)**: APK erfolgreich kompiliert, verlinkt, mit v2/v3 und demselben Zertifikat wie 2.1.0 signiert
  (`apksigner verify` bestätigt, Zertifikat `CN=NovaTV`); `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 11,
  versionName 2.2.0, Label NovaTV. `dist/NovaTV-2.2.0.apk` (1.830.497 Bytes, sha256
  `f5cf51882aef7c01a8bef0b97ba424c03f4a80f10b8d56f1bc0001aabf0e1354`) ist identisch mit `server/download/novatv.apk` und
  `server/download/version.json` (code 11, name 2.2.0).
- **Sicherung der Vorversion**: `backup/beste-version-2.1.0/` enthält die unveränderte 2.1.0 (`NovaTV-2.1.0.apk`,
  1.809.939 Bytes, sha256 `f4187ac03bfb89c992d36c0f9c004b7700939e6955b572e8db6ef810d75e4ba0`), `version.json`, README und
  den Quellcode-Tar `novatv-2.1.0-quellcode.tar.gz`.
- **Android-TV-Test 2.2.0** (AOSP-TV-Emulator Android 11 / API 30, 1920×1080, nur D-Pad – keine Maus, kein Touch; direkter
  Zugang, Mock-Xtream-Anbieter):
  - Live-Liste: Sender als Liste mit Logo, Name und „Jetzt: Titel · HH:MM–HH:MM“ (Tagesschau 24, Zweites Programm,
    Sport Eins, HLS Sender – XMLTV und Kurz-EPG); Favoritenliste zeigt die Zeile ebenfalls; Suchtreffer bleiben Kacheln.
  - Zappen: Ziffer „2“ → Zweites Programm, „0“ → zurück zum letzten Sender (OSD „Sender x / y“); „Zappen nur durch Favoriten“
    in Konto eingeschaltet, Favoriten Sport Eins + Tagesschau 24, im Sender Sport Eins Ziffer „2“ → Tagesschau 24 statt
    HLS Sender (Liste sind dann die Favoriten).
  - Live-Pause: Play bei Tagesschau 24 → `GET /timeshift/…/5/2026-12-20%3A…/101.ts`, Badge „TIMESHIFT“, Untertitel „Live-Pause ·
    Sender 1 / 2 · Jetzt: …“, Button „LIVE“ fokussierbar; OK auf LIVE → zurück zu `/live/…/101.ts`, Badge „LIVE“.
  - Guide: „Jetzt“-Taste springt von „Morgen, 21.12.“ zurück auf „Heute, 20.12.“ zur laufenden Sendung (JETZT); Suche über die
    Lupe („nacht“ → 4 Treffer „Nachtmagazin · 11:12–11:18 · <Sender>“); Treffer öffnen den Sendungsdialog mit „Ansehen“/
    „Schließen“/„Aufnehmen“ bzw. „Erinnern“.
  - Geplante Aufnahme: im Suchtreffer „Aufnehmen“ → Button wird „Aufnahme löschen“; zur Sendezeit startete der Alarm
    (Mock-Anbieter um 11:12:20 Uhr: `GET /live/…/101.ts`, Vordergrunddienst mit Aufnahme-Benachrichtigung), Datei wuchs
    (Liste „● Läuft gerade · 2,3 MB“), Stopp per Aufnahmetaste im Player, danach „Tagesschau 24 Nachtmagazin … · 5,2 MB“;
    Aufnahme lässt sich abspielen (Badge „AUFNAHME“, kein Fehler).
  - HLS-Aufnahme: Sender „HLS Sender“ (`.ts` liefert 404 → `.m3u8`), Aufnahme im Player gestartet/gestoppt; Datei „HLS Sender
    20261220 111722“ (406 KB) aus den HLS-Segmenten, abspielbar (OSD „Aufnahme“, Badge „AUFNAHME“).
  - Erinnerungen: „Erinnern“ im Guide → Eintrag in „Erinnerungen“ („So., 20.12. 11:44 · Tagesschau 24 · Nachtmagazin“),
    Eintrag öffnen → Details („Erinnerung: 5 Minuten vor Beginn“) → „Erinnerung löschen“ → Liste leer („Keine Erinnerungen
    geplant.“). Bei einer Sendung, die in unter 5 Minuten beginnt, kam die Benachrichtigung „Gleich: Testbild · Tagesschau 24 ·
    Beginn 11:35 Uhr“ (Kanal `reminders`), der Eintrag wurde danach entfernt.
  - Kindersicherung im direkten Zugang: PIN setzen (4 Ziffern), Anzeige „Aktiv (Filme & Serien mit PIN geschützt)“;
    Filme-Tab mit falscher PIN bleibt gesperrt, mit richtiger PIN entsperrt („Aktiv – für diese Sitzung entsperrt“,
    „Jetzt sperren“ sperrt wieder); Kategorie [Live] Sport ausgeblendet („1 Kategorie ausgeblendet“, Sport verschwindet bei
    gesperrter Sitzung und ist entsperrt wieder da); PIN ändern (alt → neu) und entsperren mit der neuen PIN; PIN entfernen
    (fragt die aktuelle PIN) → „PIN setzen“, ausgeblendete Kategorien wieder frei.
  - Sicherung (Export/Import): Der TV-Emulator hat keinen Dateidialog – Android leitet „Speichern unter“ an einen
    `frameworkpackagestubs`-Stub. Export legte deshalb die Fallback-Datei `novatv-backup.json` im App-Ordner ab; nach dem
    Hinzufügen eines Favoriten stellte „Daten wiederherstellen“ → „Datei wählen“ die Sicherung wieder her (Favoriten wieder leer,
    „Noch keine Favoriten.“).
  - Update ohne Server: „Update-Adresse ändern“ → `http://10.0.2.2:8099` gespeichert; mit vorübergehend erhöhter `version.json`
    (code 99, „2.2.1-test“) zeigte „Nach Update suchen“ den Dialog „Update verfügbar – Version 2.2.1-test ist verfügbar (du hast
    2.2.0). Jetzt installieren?“ („Später“/„Installieren“; nicht installiert); nach Wiederherstellung der echten `version.json`
    erscheint kein Update-Dialog mehr.
  - Fehlerdialog/Player: Ohne erreichbaren Anbieter nach Wiederholungen „Der Stream konnte nicht geladen werden. Prüfe deine
    Verbindung und versuche es erneut.“ mit fokussiertem „Erneut versuchen“ und „In anderem Player öffnen“ (D-Pad runter); OK
    sendet `ACTION_VIEW` mit `video/*` und der Stream-Adresse an die andere Player-App.
  - **Behoben beim Test:** Export/Import löste auf Android-TV ohne Dateidialog nichts aus, weil der TV-Stub den Dialog-Intent
    abfängt → die App erkennt den Stub jetzt, exportiert in den App-Ordner und importiert von dort (Fallback getestet).
    Außerdem: Fokus auf der Live-Liste springt beim Wechsel aus den Kategorien jetzt auf den ersten Sender, und die Anzeige
    „1 Kategorie ausgeblendet“ ist in der Einzahl korrekt.
  - **Zweiter Durchgang (Prüfung mit frischem Blick, 20.12.2026):** Nachbesserungen im Code, APK neu gebaut (sha256
    `f5cf5188…0e1354`) und die betroffenen Abläufe erneut im TV-Emulator geprüft:
    Favoriten speichern jetzt die Archivtage → Live-Pause startet auch aus „★ Favoriten“ (`TIMESHIFT`, `/timeshift/…/101.ts`);
    HLS-Aufnahme über eine Weiterleitung mit relativen Segmenten (Datei 2,8 MB, abspielbar) und Ende der Aufnahme bei totem
    Stream nach 4 fehlgeschlagenen Playlist-Abrufen (Dienst beendet);
    „Aufnahmen“ zeigte eine geplante Aufnahme und zwei fertige Aufnahmen, obwohl eine leere Datei (abgebrochene Aufnahme) im
    Ordner lag (vorher Absturz durch falsche Zählung);
    Import einer Sicherung ersetzte die Erinnerung: Der alte Alarm (13:47 Uhr) wurde entfernt, nur der importierte (12:47 Uhr)
    blieb aktiv, die Liste zeigte die importierte Erinnerung;
    nach „PIN entfernen“ per D-Pad lag der Fokus auf „PIN setzen“ (vorher Sprung zur Suche);
    „Nach Update suchen“ ohne Adresse öffnete die Adressabfrage und startete nach dem Speichern sofort die Suche
    (`GET /download/version.json`); mit Test-`version.json` (code 99) erschien der Dialog „Update verfügbar“ (nicht installiert);
    dazu zwei Abstürze durch veraltete Listendaten (Live-Liste/Guide-Liste) beim Tippen bzw. Fokuswechsel behoben
    (beide Adapter werden synchron benachrichtigt, Guide-Liste auch beim Zurücksetzen);
    außerdem vereinfacht: doppelter Code in PIN-Dialog, Export/Import und Aufnahme-Liste zusammengeführt, unbenutzte
    Update-Funktion entfernt, Erinnerungen/geplante Aufnahmen werden auch nach einem App-Update wieder angemeldet
    (`MY_PACKAGE_REPLACED`), Update-Dialog mit vollständigem Adressbeispiel.
  - Kein Absturz der App im `logcat`.
- **Nicht geprüft (2.2.0)**: Test mit einem echten IPTV-Anbieter (vom Nutzer separat durchgeführt); der Dateidialog SAF auf
  einem Gerät mit echter Dateiauswahl (im TV-Emulator nur der Fallback im App-Ordner); das automatische Ende einer geplanten
  Aufnahme zur Sendezeit (Aufnahme wurde vorher von Hand gestoppt; die Endzeit-Prüfung im Aufnahmedienst ist im Code, nicht
  im Ablauf getestet); der Format-Hinweis „Dieses Videoformat kann die App nicht abspielen.“ (der Fehlerdialog mit „In anderem
  Player öffnen“ wurde über einen Netzwerkfehler geprüft); Aufnahmen auf echtem Gerät/Speicherkarte, sehr lange Aufnahmen,
  Hersteller-Launcher und echte Fernbedienung; HLS-Aufnahme im Servermodus (nur der direkte Zugang mit Weiterleitung geprüft);
  alte Favoriten ohne gespeicherte Archivtage (Ergänzungspfad im Code, nicht separat im Emulator geprüft). Der Wartungsserver
  ist in 2.2.0 unverändert; der Server-Test (148 Prüfungen) wurde nicht erneut ausgeführt.

**Ältere Testberichte (2.1.0 und früher):**

- **Gebaut und geprüft (2.1.0)**: APK erfolgreich kompiliert, verlinkt, mit v2/v3 signiert und per `apksigner verify` bestätigt;
  `aapt2 dump badging`: Paket `app.novatv.iptv`, versionCode 10, versionName 2.1.0, Label NovaTV, Start-Activity `ActivationActivity`.
  `dist/NovaTV-2.1.0.apk` (1.809.939 Bytes, sha256 `f4187ac03bfb89c992d36c0f9c004b7700939e6955b572e8db6ef810d75e4ba0`)
  ist identisch mit `server/download/novatv.apk` und `server/download/version.json` (code 10, name 2.1.0).
- **Android-TV-Test direkter Zugang (Version 2.1.0, AOSP-TV-Emulator Android 11 / API 30, 1920×1080, nur D-Pad – keine Maus, kein Touch)**
  mit Mock-Xtream-Anbieter:
  - Erster Start: Eingabemaske „IPTV-Zugang (Xtream Codes)“; Fokus per D-Pad, Adresse/Benutzer/Passwort eingegeben
    (Tastatur mit Zurück schließen, Runter zum nächsten Feld, OK auf „Anmelden & speichern“). Falsches Passwort →
    „Anmeldung fehlgeschlagen – Der IPTV-Anbieter hat Benutzername oder Passwort abgelehnt.“; richtiges Passwort →
    „Angemeldet“ und direkter Wechsel zur Oberfläche.
  - Kaltstart: App öffnet direkt die Live-Ansicht (keine erneute Anmeldung). Anbieter-Aufrufe im Mock-Protokoll:
    `player_api.php?username=…&password=…` (Konto), `…&action=get_live_categories`, `…&action=get_live_streams&category_id=1`.
  - Live: Kategorien „Nachrichten“/„Sport“ und Sender erscheinen; Sender starten → direkte Stream-Adresse
    `/live/<user>/<pass>/101.ts` (danach Fallback `.m3u8`) und Kurz-EPG (`get_short_epg`) werden beim Anbieter angefragt.
  - Guide: XMLTV des Anbieters (`xmltv.php`) wird auf dem Gerät geladen und geparst – „Jetzt: Nachrichten & Wetter“,
    Sendungsliste mit Zeiten, „JETZT“-Markierung, Tageswechsel „Morgen“ zeigt „Morgenmagazin“; Sender ohne XMLTV-Eintrag
    nutzen `get_simple_data_table` („Jetzt: Ersatz-Programm“). XMLTV wird nur einmal geladen (Guide und Übersicht teilen
    sich den Download), danach 4 Stunden aus dem Gerätespeicher.
  - Konto: „Konto & Zugang“ mit Status „Aktiv“, Benutzer, „Gültig bis 01.01.2030“, Anbieter-Adresse, „Status aktualisieren“,
    „Zugang ändern“ (Maske mit gespeicherten Daten vorbelegt; Speichern prüft erneut beim Anbieter und startet die App mit
    frischen Listen neu); kein „Nach Update suchen“ und keine MAC-Karte im direkten Modus.
  - Wartungsserver-Option: „Wartungsserver (Geräte-Freigabe)“ öffnet den bisherigen Aktivierungsbildschirm (MAC, Geräte-Passwort,
    Server-Adresse, „Eigener IPTV-Zugang (direkt)“); Setup-Link `novatv://setup?server=http://…:8088/iptv` wird angenommen
    und die Server-Adresse vorbelegt.
  - Wartungsserver-Kompatibilität (Kurztest mit PHP-Server + Mock): Registrierung → „Wartet auf Freigabe“ → Freigabe in der
    Datenbank → automatischer Wechsel zur Oberfläche; Kaltstart mit Token öffnet die Live-Liste über `xtream.php`.
  - Bildschirmfotos: `screenshots/direkt/` (01–07); kein Absturz der App im `logcat`.
- **Code-Prüfung und Vereinfachung (Version 2.1.0, 19.12.2026)** – APK neu gebaut (sha256 `1d6b296d…4ec4f02`) und im TV-Emulator nachgetestet:
  - Behoben: „Status aktualisieren“ im Direktmodus meldete bei abgelaufenem oder gesperrtem Zugang nur „Server nicht erreichbar“
    und ließ die Konto-Seite auf „Aktiv“ stehen → jetzt erscheint die Meldung des Anbieters („Dieser IPTV-Zugang ist abgelaufen.“)
    und die Anmeldemaske (Zugangsdaten und Cache werden geleert).
  - Behoben: Wurde aus dem Direktmodus heraus eine Wartungsserver-Registrierung gestartet (Warte auf Freigabe oder Setup-Link),
    öffnete ein Neustart wieder die Direktansicht → der Modus „Wartungsserver“ wird jetzt bei jeder Server-Antwort und beim
    Setup-Link gespeichert; der Neustart zeigt den Server-Bildschirm mit „Warte auf Freigabe“.
  - Behoben: Beim Wechsel in den Servermodus blieben die direkt gespeicherten Anbieter-Zugangsdaten erhalten → sie werden jetzt
    gelöscht (im Servermodus speichert die App nur ihr Sitzungs-Token, wie oben beschrieben).
  - Behoben: Ein zweiter Tipp auf „Anmelden & speichern“ während des Wechsels zur Oberfläche löste eine doppelte Anmeldung aus → verhindert.
  - Vereinfacht: gemeinsame URL-Normalisierung für Server- und Anbieter-Adresse; `DirectEpg` ohne doppelte Lesefunktionen und mit
    einem gemeinsamen Ersatz-EPG-Abruf (4 Threads) statt eines Sonderfalls für einen Sender; ungenutzte XMLTV-Hilfsmethode entfernt;
    kürzere Konto-Antwort im Direktmodus; veraltete Klassen-Kommentare („nur eigener Server“) korrigiert.
  - Nachgetestet (AOSP-TV-Emulator, Mock-Xtream + PHP-Server): Anmeldung, Live-Liste, Guide mit XMLTV („Nachrichten & Wetter“)
    und Ersatz-EPG („Jetzt: Ersatz-Programm“ für Sport Eins, XMLTV nur einmal geladen); Konto „Aktiv“; Anbieter auf „Expired“
    gestellt → „Status aktualisieren“ → „Nicht angemeldet – Dieser IPTV-Zugang ist abgelaufen.“; erneut angemeldet, Setup-Link zum
    Wartungsserver → „Warte auf Freigabe“ (MAC/Passwort), Neustart → Server-Bildschirm, Freigabe in der Datenbank → Wechsel zur
    Oberfläche und Live-Liste über `xtream.php`, Konto „Konto & Gerät / Aktiv / Freigegeben“; Kaltstart im Servermodus öffnet die
    Live-Liste; kein Absturz im `logcat`. Die Bildschirmfotos in `screenshots/direkt/` stammen weiterhin vom ersten Testdurchlauf
    (die Oberfläche ist unverändert).
- **TV-Test direkter Zugang: Filme, Serien, Suche, Aufnahmen, Catch-up (Version 2.1.0, 19.12.2026)** – AOSP-TV-Emulator
  (Android 11, 1920×1080, nur D-Pad), Mock-Xtream-Anbieter, APK mit den beiden Korrekturen unten neu gebaut (`02a1a767…1224d7`):
  - Filme: Kategorien „Action“/„Komödie“, Kacheln mit Bewertung und Poster; Wiedergabe direkt vom Anbieter
    (`/movie/testuser/testpass/501.mp4` und `/movie/testuser/testpass/502.mkv` – `container_extension` wird verwendet);
    Fortschritt wird beim Verlassen gespeichert, „Weiterschauen“ zeigt „… % gesehen“ und setzt an der gespeicherten Stelle fort
    (OSD „Weiter ab 0:13“), Spulen per Links/Rechts um 10 Sekunden; Merkliste per Langdruck auf OK, Eintrag unter „★ Merkliste“.
  - Serien: Kategorien, Kacheln („★ 8.1 · 2021“), Folgen-Dialog über `get_series_info` („Staffel 1 · Folge 1 · Pilot“, „Staffel 1 ·
    Folge 2 · Zweite Folge“, „Staffel 2 · Folge 1 · Rückkehr“); Folge startet über `/series/testuser/testpass/9001.mp4`; Fortschritt
    je Folge, „Weiterschauen“ öffnet wieder den Folgen-Dialog, dieselbe Folge setzt fort („Serie · Weiter ab 0:12“), eine andere
    Folge startet von vorn.
  - Suche: Lupe → Suchfeld, „test“ findet Film und Serie (Anbieter-Aufrufe `get_live_streams`, `get_vod_streams` und `get_series`
    ohne Kategorie), Treffer starten Film, Serie (Folgen-Dialog) und Sender; „tag“ findet „Tagesschau 24“ und startet die
    Live-Wiedergabe mit Kurz-EPG, Senderwechsel per Hoch/Runter.
  - Aufnahmen: Aufnahme im Live-OSD per D-Pad gestartet (Aufnahme-Dienst lädt `/live/testuser/testpass/101.ts`, Vordergrunddienst
    mit Benachrichtigung), Player verlassen → Aufnahme läuft weiter, Live TV → „Aufnahmen“ zeigt „● Läuft gerade · … · 2,1 MB“;
    im Player über die Aufnahme-Taste gestoppt → Eintrag „Aufnahme · … · 2,1 MB“; Aufnahme abspielen (Badge „AUFNAHME“, Video
    sichtbar), Langdruck → Löschen-Dialog → gelöscht, leerer Zustand.
  - Catch-up: Guide (XMLTV vom Anbieter, Ersatz-EPG für Sport Eins) → vergangene Sendung „Frühere Sendung“ → Dialog mit
    „NACHHOLEN“ → Player mit Badge „CATCH-UP“ und `GET /timeshift/testuser/testpass/60/2026-12-19%3A19-21/101.ts` (Dauer und
    Startzeit aus der Sendung, Zugangsdaten direkt in der URL), Wiedergabe läuft.
  - Behoben: „Erneut versuchen“ im Player ließ sich mit der TV-Fernbedienung nicht auslösen – bei sichtbarem Fehlerdialog fing
    der Player das OK der Fernbedienung ab (er wollte das OSD einblenden, das bei sichtbarem Fehlerdialog nichts tut). Jetzt
    bekommen die Knöpfe im Fehlerdialog die Tasten; geprüft: Film-Stream liefert zuerst 404 → „Der Stream konnte nicht geladen
    werden.“ + „Erneut versuchen“ fokussiert → OK → Stream lädt → Wiedergabe startet. Gilt auch für „Wiedergabe beendet“ am Filmende.
  - Behoben: „Weiterschauen“ zeigte bei Serien für jede angesehene Folge eine eigene Kachel mit demselben Seriennamen (z. B.
    „Testserie · 20 % gesehen“ und „Testserie · 9 % gesehen“) → jetzt eine Kachel je Serie mit dem Stand der zuletzt gesehenen Folge.
  - Kein Absturz der App im `logcat`. Der Test lief gegen einen Mock-Anbieter mit kurzen Testvideos (90 s) und einem 300-s-Liveclip.
- **TV-Test direkter Zugang: Filmende, Guide ohne Catch-up, HLS (Version 2.1.0, 20.12.2026)** – AOSP-TV-Emulator
  (Android 11, 1920×1080, nur D-Pad), Mock-Xtream-Anbieter, APK mit den Korrekturen unten neu gebaut (`f4187ac0…d75e4ba0`):
  - Film bis zum Ende (12-s-Kurzfilm und 90-s-Testfilm, auch aus „Weiterschauen“ fortgesetzt): danach „Wiedergabe beendet.“ mit
    fokussiertem „Erneut versuchen“; OK startet den Film von vorn (`GET /movie/…/505.mp4` ab Byte 0, OSD „Film“), der Fortschritt
    ist gelöscht.
  - Guide bei einem Sender ohne Catch-up (Sport Eins, `tv_archive=0`, Ersatz-EPG mit vergangener, laufender und künftiger Sendung):
    Sender in der Liste wählen → die Sendungsliste startet auf der laufenden Sendung („Ersatz-Programm“, JETZT); vergangene Sendung
    „Frühere Sportschau“ → Dialog ohne „Nachholen“ mit Hinweis „Nachholen ist für diesen Sender nicht verfügbar.“ und „Schließen“;
    laufende Sendung → „Ansehen“ startet die Live-Wiedergabe; künftige Sendung → „Erinnern“ setzt die Erinnerung (zweiter Aufruf:
    „Erinnerung löschen“); nach dem Schließen bleibt die gewählte Sendung markiert. Bei Tagesschau 24 (Archiv vorhanden) bietet
    die vergangene Sendung weiterhin „Nachholen“ an.
  - HLS-Film (`container_extension` = `m3u8`, `/movie/…/504.m3u8` mit VOD-Playlist und Segmenten): Wiedergabe läuft, Fortschritt
    und „Weiterschauen“ funktionieren („Weiter ab 0:27“, Einstieg bei Segment 6), der Film endet mit „Wiedergabe beendet.“.
  - HLS-Live (Sender „HLS Sender“, `.ts` liefert 404, `/live/…/103.m3u8` liefert eine Live-Playlist mit wachsender Segmentliste):
    Der Player versucht `.ts` und wechselt nach dem Fehler automatisch auf `.m3u8` (rund 3–4 s); danach Live-Wiedergabe mit OSD
    („Sender 2 / 2 · Jetzt: HLS Testprogramm“, Badge „LIVE“), die Playlist wird alle 2 s neu geladen, neue Segmente werden nachgeladen.
  - Behoben: Nach „Wiedergabe beendet.“ und OK auf „Erneut versuchen“ zeigte das OSD weiter „Film · Weiter ab 0:10“, obwohl
    der Film von vorn lief → die alte Fortsetzen-Angabe wird beim Filmende entfernt (OSD „Film“ bzw. „Serie“).
  - Behoben: Die Sendungsliste im Guide sprang beim Fokus per Fernbedienung immer auf die erste (älteste) Zeile, obwohl sie auf
    die laufende Sendung setzen sollte (z. B. „Frühere Sendung“ statt „Nachrichten & Wetter“) → beim Fokus steht jetzt die
    laufende oder nächste Sendung im Fokus; Hoch/Runter und die Tagesleiste funktionieren wie bisher, nach einem Dialog bleibt
    die gewählte Sendung markiert.
  - Ergänzt: Der Dialog einer vergangenen Sendung bei Sendern ohne Archiv nennt jetzt den Grund („Nachholen ist für diesen Sender
    nicht verfügbar.“) statt kommentarlos nur „Schließen“ anzubieten.
  - Kein Absturz der App im `logcat`. Bekannte Grenze in 2.1.0: Aufnahmen nutzten nur die TS-Adresse des Senders; reine
    HLS-Sender ließen sich nicht aufnehmen (mit 2.2.0 behoben). Der Test lief gegen einen Mock-Anbieter mit kurzen Testvideos
    (12 s/90 s, HLS 60 s) und einer HLS-Live-Playlist aus 4-s-Segmenten.
- **Server-End-to-End-Test mit Mock-Xtream-Server** (`tools/test_server.py`): **148 Prüfungen bestanden** –
  Registrierung, falsches Passwort, Rate-Limits (429), erzwungener Passwortwechsel, Admin-Login, Freigabe mit/ohne Zugangsdaten,
  PIN + ausgeblendete Kategorien (Speichern und Ausliefern an die App), Ersatz-Zugang, Aktivierung + Token, Ping,
  Xtream-Proxy (Kategorien, Sender, Serien, EPG), EPG-Fenster (XMLTV + Fallback `get_simple_data_table`, Cache je
  Anbieter, Fehler-Backoff, alter Cache bleibt bei fehlgeschlagener Aktualisierung nutzbar),
  Stream-Redirects (live/movie/series/catchup), Ablaufdatum, Sperren, Protokoll, Backup, CSRF-Schutz, 401/403/400-Fälle.
  Ein Test mit einem echten IPTV-Anbieter (große XMLTV-Datei, HTTPS, Catch-up) steht noch aus.
  Der Servercode ist in 2.1.0 unverändert; der Test wurde in dieser Runde nicht erneut ausgeführt.
- **Handy-Emulator-Test (Version 2.0.x, Android 11 / API 30, 720×1280, Hoch- und Querformat)** mit Mock-Xtream-Server
  (H.264/AAC als MPEG-TS, HLS, MP4, XMLTV-EPG, Timeshift-Archiv):
  - Aktivierung: MAC + Geräte-Passwort, „Kopieren“, Registrierung, automatischer Wechsel nach Freigabe;
    Setup-Link `novatv://setup?server=…` übernommen und Gerät automatisch wieder verbunden
  - Live TV: Kategorien, Senderkacheln, Wiedergabe mit ExoPlayer, OSD per Tippen, Kurz-EPG, Aufnahme starten;
    Datei (119,9 MB) vollständig geschrieben
  - Aufnahmen: Liste mit Größe/Datum, lokale Wiedergabe, Löschen per Langdruck (Dialog); Aufnahme-Dienst beendet sich am Stream-Ende
  - Suche: „der“ findet Filme aus allen Kategorien und zeigt sie als Kacheln
  - Filme: Wiedergabe, Fortschritt wird beim Verlassen gespeichert, „Weiterschauen“ mit Prozent + Balken,
    Antippen setzt an gespeicherter Stelle fort (OSD „Weiter ab 0:38“); Merkliste per Langdruck
  - Serien: Kategorien, Folgen-Dialog (Staffeln/Folgen), Folgen-Wiedergabe, „Weiterschauen“ öffnet wieder die Serie
  - TV-Guide: Senderliste mit „Jetzt“-Titel, Tageswechsel (gestern/heute), Sendungsliste, Vorschau-Dialog;
    Erinnerung gespeichert und ausgelöst (Benachrichtigung „Gleich: …“ erscheint); Catch-up gestartet (302 auf Timeshift, CATCH-UP-Badge)
  - Kindersicherung: PIN im Panel gesetzt → Live-Kategorie „Unterhaltung“ ausgeblendet, Filme nur nach PIN;
    falsche PIN abgelehnt, richtige PIN entsperrt (Kategorien wieder sichtbar), „Jetzt sperren“ sperrt erneut; PIN entfernen → „Aus“
  - In-App-Update: 2.0.0 → 2.0.1 im Emulator durchgespielt (Dialog „Update verfügbar“, Download, Android-Installer
    „INSTALL“, danach Version 2.0.1 mit erhaltenen Daten)
  - Bildschirmfotos dazu liegen in `screenshots/` (01–14); kein Absturz der App im Emulator-Log (`logcat`).
- **Behoben nach den Emulator-Tests (2.0.1 – 2.0.4)**:
  - EPG-Zeiten: Server liefert Sekunden, die App rechnete mit Millisekunden → Uhrzeiten waren falsch, „Jetzt“ fehlte (behoben).
  - „Weiterschauen“ erschien nach der Wiedergabe nicht sofort in der Seitenleiste (Seitenliste wird jetzt bei Rückkehr aktualisiert).
  - Serien-Einträge in „Weiterschauen“ öffneten „Keine Folgen gefunden“ (Folgen-ID statt Serien-ID); jetzt wird die Serie
    mit Serien-ID und Name gespeichert und der Folgen-Dialog öffnet sich, die Folge startet an der gespeicherten Stelle.
  - Sonderzeichen: Pfeil-Symbol vor „Weiterschauen“ wurde als Kästchen dargestellt → entfernt; Labels gekürzt, damit
    „Weiterschauen“, „Aufnahmen“ und Sendungstitel im Guide nicht mehr abgeschnitten bzw. umbrochen werden; Tagesanzeige kompakter.
- **Überarbeitung 2.0.5 (Code-Prüfung, App + Server)**:
  - EPG: Cache jetzt pro Anbieterkonto getrennt (`data/epg/<Anbieter>/`), XMLTV wird als Datei geladen statt komplett in den
    Speicher, fehlgeschlagene Abrufe werden 15 Minuten nicht wiederholt, der aktive Anbieter wird beachtet.
  - App: Base64-Erkennung für Kurz-EPG-Titel prüft jetzt streng auf gültiges UTF-8 (keine Zeichensalat-Titel mehr).
  - Kindersicherung greift jetzt auch in Guide, Suche, Favoriten, Weiterschauen/Merkliste und beim Senderwechsel;
    PIN-Abfrage mit Fehlversuchs-Pause; Serien-Kacheln zeigen den Fortschritt; „Erneut versuchen“ nach dem Ende eines Films
    startet wieder von vorn; Aufnahmen liegen immer im selben Ordner, den die Liste anzeigt.
  - Server: TLS-Zertifikate der Anbieter werden geprüft (`HTTP_VERIFY_TLS`), doppelte Token-Erzeugung im Admin behoben,
    gemeinsame Helfer zusammengeführt, irreführende Aussage zu Zugangsdaten korrigiert.
  - Toter Code entfernt (ungenutzte Methoden, Importe, Layout-ID, Berechtigung, überflüssige Versionsabfragen).
  - Hinweis: Die Handy-Emulator-Abläufe wurden nach diesen Änderungen nicht erneut durchgespielt; die TV-Abläufe schon
    (siehe 2.0.6), der Server-Test (148 Prüfungen) und der APK-Build sind grün.
- **Android-TV-Test mit Fernbedienung (Version 2.0.6, AOSP-TV-Emulator Android 11 / API 30, 1920×1080, nur D-Pad – keine Maus, kein Touch)**:
  - Umgebung: AVD `tv_1080p` mit D-Pad-Tastatur (`hw.dPad=yes`, `hw.keyboard=no`), APK 2.0.6, Mock-Xtream-Server + PHP-Server,
    Start über den echten TV-Launcher („Apps“ → Installierte Apps → NovaTV-Banner → OK).
  - Aktivierung: Fokus sichtbar (Rahmen/Farbfläche), OK öffnet die TV-Bildschirmtastatur, Server-Adresse eingegeben, Zurück schließt die Tastatur,
    „Verbinden & registrieren“ → „Warte auf Freigabe“ → Freigabe im Admin-Panel → App wechselt automatisch zur Oberfläche.
  - Live TV: Start mit Fokus im Senderraster; Links → Kategorienliste (gewählte Kategorie mit Akzentbalken), Hoch/Runter wechselt die Kategorie
    (Senderliste lädt), Rechts → Raster, Hoch → Tab-Leiste, Links/Rechts + OK wechselt den Tab; Sender per OK starten; OSD: Play fokussiert,
    Rechts → Senderwechsel/Aufnahme/Beenden, OK Pause, Hoch/Runter Senderwechsel mit Kurz-EPG („Sender 1 / 4“ … „4 / 4“), Zurück beendet.
  - Suche: Lupe → Suchfeld fokussiert, TV-Tastatur, Treffer erscheinen, Zurück schließt die Tastatur, Runter → Treffer, Hoch → zurück ins Suchfeld,
    Rechts → „Abbrechen“ + OK; Sender-Treffer startet die Wiedergabe (Senderwechsel durch alle Sender).
  - Filme/Serien: Tab per OK, Kategorien per Links + Hoch/Runter, Film per OK starten, OSD (Pause/Beenden) per D-Pad, Pause per OK.
  - TV-Guide: Tab „Guide“ → Runter auf die Tagesleiste (‹ fokussiert), Rechts → ›, OK wechselt den Tag („Morgen, 20.12.“, Fokus bleibt auf ›),
    Runter → Sendungsliste, OK → Sendungsdialog („Ansehen“/„Schließen“), Links → Senderliste, Senderwechsel lädt die Sendungen.
  - Aufnahmen: Aufnahme im Live-OSD starten (Stopp-Symbol), Player verlassen speichert sie; Live TV → „Aufnahmen“ öffnet die Liste nur per OK
    (nicht mehr beim Vorbeifahren), Eintrag fokussiert, OK spielt die Aufnahme, Langdruck OK → Löschdialog (Links „Abbrechen“, OK „Löschen“).
  - Kindersicherung: PIN im Admin-Panel gesetzt (Kategorie `live:3` ausgeblendet) → Kategorie verschwindet; Filme/Serien fragen die PIN;
    Ziffernblock per D-Pad, Zurück schließt die Tastatur, Runter → „Abbrechen“, Rechts → „OK“; richtige PIN entsperrt, Konto zeigt „Jetzt sperren“,
    OK sperrt erneut (Fokus bleibt auf „Status aktualisieren“), der Tab fragt wieder die PIN.
  - Konto: Runter/Hoch durch die Buttons, „Server-Adresse ändern“ (Dialog mit Tastatur; Zurück schließt die Tastatur, Runter → „Abbrechen“),
    „Status aktualisieren“ übernimmt PIN und ausgeblendete Kategorien, Hoch vom obersten Button → Tab „Konto“.
  - TV-Launcher: NovaTV erscheint unter „Installierte Apps“ mit Banner; Kaltstart per OK öffnet die App mit Fokus im Senderraster.
  - Bildschirmfotos dazu liegen in `screenshots/tv/` (01–19).
- **Behoben nach dem TV-Test (Version 2.0.6)**:
  - „Aufnahmen“ (Live-Kategorie) öffnete die Aufnahmenliste schon beim Vorbeifahren mit dem D-Pad → öffnet jetzt nur per OK.
  - Fokuswege fest verdrahtet: Links vom Raster zu den Kategorien, Rechts von den Kategorien ins Raster, Hoch aus Raster/Kategorien zur aktiven
    Tab-Leiste, Runter von den Tabs ins Raster; am rechten Rand bleibt der Fokus im Raster (sprang vorher zur Lupe); der erste Pfeil nach einem
    Fokuswechsel ins Raster wird nicht mehr verschluckt.
  - Start: Fokus liegt im Senderraster, beim ersten Start wird eine echte Kategorie statt der leeren Favoriten gewählt.
  - Gewählte Kategorie war nicht sichtbar markiert (die Liste überschreibt den Selected-Zustand) → Akzentbalken + Farbe werden jetzt direkt gesetzt;
    beim Fokus auf die Liste springt die Auswahl auf die geladene Kategorie.
  - Guide: Tagesleiste war per Fernbedienung nicht erreichbar → von Tab „Guide“ runter auf ‹, rechts auf ›, OK wechselt den Tag; Fokus bleibt auf dem
    Tagespfeil, Runter führt zu den Sendungen, Hoch am Listenanfang zurück zur Tagesleiste.
  - Konto: Hoch vom obersten Button verlor den Fokus (ScrollView) → führt jetzt zum Tab „Konto“; nach „Jetzt sperren“ bleibt der Fokus auf „Status aktualisieren“.
  - Suche: Hoch aus den Treffern führt zurück ins Suchfeld.
- **Nicht geprüft (2.1.0)**: direkter Zugang mit einem echten IPTV-Anbieter (echte Zugangsdaten, große XMLTV-Datei, HTTPS,
  Anbieter-Eigenheiten wie Master-HLS-Playlists, Zeitzonen bei Catch-up oder abweichende Xtream-Antworten). Filme, Serien, Suche,
  Aufnahmen, Catch-up, Filmende, Guide ohne Catch-up und HLS (Film und Live) wurden im direkten Modus nur gegen den Mock-Anbieter
  mit kurzen Testvideos (12 s/90 s, HLS 60 s) und einem 300-s-Liveclip durchgeklickt. Aufnahmen von reinen HLS-Sendern (ohne
  `.ts`-Adresse) werden nicht unterstützt. Der Wartungsserver wurde in 2.1.0 nur per Kurztest (Registrierung, Freigabe, Live-Liste)
  geprüft; der volle TV-Test von 2.0.6 und der Server-Test (148 Prüfungen) wurden nicht wiederholt.
- **Nicht geprüft**: echtes Android-TV-Gerät / Fire TV (nur der AOSP-TV-Emulator mit D-Pad; Hersteller-Launcher, echte Fernbedienung mit
  Tastenwiederholung, HDMI-CEC und Leistung auf schwacher Hardware stehen aus) und die Wiedergabe mit einem echten IPTV-Anbieter.
  Der Emulator lief mit Software-Grafik (ohne Audioausgabe; im OSD war dort ein dunkles Rechteck-Artefakt der Emulator-Grafik zu sehen –
  im Layout nicht vorhanden). Bitte zuerst mit einem Testgerät und einem Testzugang ausprobieren. Catch-up-URLs (`/timeshift/…`) sind
  Anbieter-abhängig; unterstützt wird das übliche Xtream-Format. Aufnahmen sind nicht getestet mit sehr langen Sendungen (Speicherplatz beachten).
  Die App nutzt ExoPlayer 2.15.1; gängige H.264/AAC-Streams (HLS `.m3u8`, `.ts`, MP4/MKV) laufen damit, exotische Codecs (z. B. HEVC auf alten Geräten)
  hängen vom Gerät ab.

## Rechtlicher Hinweis

Nutze nur APKs, Inhalte und Zugänge, für die du die nötigen Rechte hast. Die App enthält keinen Code der Vorlagen;
„Smart IPTV“ und „TiviMate“ sind fremde Produkte und werden hier nur als Inspirationsquelle genannt.
Das Geräte-Passwort ist eine Zugangshürde, kein starker Kopierschutz: Der PEPPER-Wert steckt in der APK und kann
von erfahrenen Nutzern extrahiert werden. Die eigentliche Kontrolle liegt bei der Freigabe im Admin-Panel.
