# CarLinkrOS

CarLinkrOS is het startscherm (launcher) voor Android-headunits van [CarLinkr.nl](https://carlinkr.nl).
CarLinkr.nl bouwt CarPlay- en Android Auto-systemen en andere accessoires in auto's in.

Wat CarLinkrOS doet:
- startscherm met kaart, muziek, snelheid en weer
- onderhoudsherinneringen (olie, APK, banden en meer)
- OBD-II-scanner met waarschuwingen en uitleg van storingscodes
- offline kaarten, navigatie en flitserwaarschuwingen
- thema's, een welkomscherm en Nederlands als taal

## Installeren en bijwerken

Download de nieuwste APK bij [Releases](https://github.com/MarouaneAI/CarLinkrOS/releases/latest).
Een headunit met internet vindt nieuwe versies zelf. Je kunt het ook controleren via
Instellingen → Over → Op updates controleren.

Updates werken alleen voor APK's die met de sleutel van CarLinkr.nl zijn ondertekend.

## Gebaseerd op StradaOS

CarLinkrOS is gebaseerd op [StradaOS](https://github.com/lordnordic-debug/StradaOS) van lordnordic-debug.
Dank aan de makers en iedereen die aan StradaOS heeft bijgedragen.

## Licentie

CarLinkrOS is vrije software onder de [GNU General Public License v3.0](LICENSE), net als StradaOS.
De volledige broncode staat in deze repository.

## Zelf bouwen

Daarvoor heb je JDK 17 of 21 en de Android SDK nodig. Bouw met:

```
./gradlew assembleRelease
```

Ondertekenen gebeurt met de omgevingsvariabelen `STRADAOS_KEYSTORE`, `STRADAOS_KEY_ALIAS`,
`STRADAOS_KEYSTORE_PASSWORD` en `STRADAOS_KEY_PASSWORD`. Zonder die variabelen is de APK niet ondertekend.
