# CI/CD

## Überblick

| Workflow | Auslöser | Ergebnis |
|---|---|---|
| `Android` (`android.yml`) | jeder Pull Request, jeder Push auf `main`, manuell | Tests aller Module, Lint, Debug-Build. Testübersicht in der Zusammenfassung des Laufs, Berichte, Debug-APK und Bildschirmfotos der wichtigsten Ansichten (Artefakt `screenshots`) als Artefakte. |
| `Release` (`release.yml`) | geänderte Version auf `main` oder Tag `v*` | Signiertes APK und AAB als GitHub Release mit automatisch erzeugten Notizen und `SHA256SUMS`. |
| `Kanban` (`kanban.yml`) | Änderungen an Issues | Aktualisiert die Tafel in #1. |
| Dependabot (`dependabot.yml`) | wöchentlich | Pull Requests für Gradle-Abhängigkeiten und Actions. |

Der Job `verify` aus `Android` ist die Pflichtprüfung für `main`.

## Einmalige Einrichtung des Signaturschlüssels

Der Schlüssel liegt nie im Repository. Ohne ihn bricht `Release` mit einer klaren Meldung ab.

1. Keystore erzeugen und sicher außerhalb des Repositorys aufbewahren. Geht er verloren, können vorhandene Installationen nicht mehr aktualisiert werden.

   ~~~sh
   keytool -genkeypair -v -keystore sputnik-release.jks -alias sputnik \
     -keyalg RSA -keysize 4096 -validity 10000
   base64 -w0 sputnik-release.jks > sputnik-release.jks.base64
   ~~~

2. Unter *Settings → Secrets and variables → Actions* vier Secrets anlegen:

   | Secret | Inhalt |
   |---|---|
   | `SIGNING_KEYSTORE_BASE64` | Inhalt von `sputnik-release.jks.base64` |
   | `SIGNING_STORE_PASSWORD` | Passwort des Keystores |
   | `SIGNING_KEY_ALIAS` | `sputnik` |
   | `SIGNING_KEY_PASSWORD` | Passwort des Schlüssels |

3. Optional unter *Settings → Environments → release* einen Prüfer eintragen. Dann wartet jedes Release auf eine Freigabe.

## Ein Release veröffentlichen

1. In `app/build.gradle.kts` `versionName` setzen und `versionCode` erhöhen.
2. Die Änderung per Pull Request nach `main` bringen.

Nach dem Merge prüft `Release`, ob es den Tag `v` + `versionName` schon gibt. Wenn nicht, wird getestet, gebaut, signiert, der Tag angelegt und das Release veröffentlicht. Das Hochzählen der Version ist damit die Freigabe. Eine Version mit Bindestrich (`0.3.0-rc.1`) wird als Vorabversion markiert.

Andere Änderungen an `main` veröffentlichen nichts: Der Lauf endet nach dem Schritt „plan“.

Wer vor dem Signieren noch einmal bestätigen möchte, trägt sich unter *Settings → Environments → release* als Prüfer ein.

Alternativ löst weiterhin ein von Hand gepushter Tag das Release aus. Er muss `v` + `versionName` sein und auf `main` liegen:

~~~sh
git tag v0.3.0 && git push origin v0.3.0
~~~

## Lokal nachstellen

~~~sh
node --test .github/kanban/board.test.cjs .github/release/version.test.cjs
./gradlew :domain:test :data:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
~~~

Ein signierter Release-Build entsteht lokal mit den Umgebungsvariablen `SIGNING_KEYSTORE_FILE`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS` und `SIGNING_KEY_PASSWORD`.
