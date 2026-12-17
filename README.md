# Rèplica

App Android per memoritzar i escoltar el guió inclòs. A **Configuració** pots triar el personatge i un dels quatre modes: **Aprenentatge llegit** (les teves rèpliques s'amaguen fins que les mostres), **Lectura guió** (tot el text visible), **Escoltar guió** (reproducció automàtica de les veus amb música de fons) o **Aprenentatge escoltat** (reproducció automàtica de les altres veus i espera en les teves rèpliques). En aquest darrer mode pots deixar el diàleg sempre visible.

La configuració també permet ajustar les pauses automàtiques i el volum de veus i música amb controls d'escala logarítmica. En els modes automàtics pots pausar i reprendre la reproducció. Toca la meitat esquerra del text o de la zona central per tornar enrere, i la dreta per avançar. Toca o arrossega la barra de progrés per anar a qualsevol punt del guió; l'extrem esquerre porta a l'inici. Les rèpliques llargues es poden desplaçar verticalment.

L'app recorda el personatge i la posició entre sessions. El background és fix i cada personatge té un color al nom. Les acotacions independents es mostren en ordre i les que formen part d'una rèplica es conserven. Les rèpliques compartides també s'oculten quan inclouen el personatge seleccionat.

Per modificar el guió o els seus àudios, edita `app/src/main/assets/guio.txt` i actualitza conjuntament els fragments i `index.json` de `app/src/main/assets/audio`. Els noms i les línies de l'índex han de correspondre exactament amb el guió. Cada rèplica ha d'ocupar una línia amb el format `PERSONATGE: text`; els personatges compartits se separen amb ` I `. Les línies no buides sense aquest format es mostren com a acotacions.

Obre el projecte amb Android Studio i executa'l en un dispositiu o emulador Android 6.0 o posterior. Per generar l'APK de prova des del terminal, fes servir JDK 17 o 21 i executa `gradlew.bat assembleDebug`. El trobaràs a `app/build/outputs/apk/debug/app-debug.apk`.
