# Aim Assist (Minecraft 1.21.11, Fabric)

Płynny aim assist: gdy trzymasz **miecz**, celownik jest delikatnie naprowadzany poziomo na najbliższego wroga
w małym stożku wokół celownika (zasięg 4,5 bloku, ok. 30°). Korekta liczona jest w każdej klatce, więc nie drga.

Klawisz włączania/wyłączania: **N** (zmienisz w *Opcje → Sterowanie → Aim Assist*). Domyślnie wyłączony.

## Instalacja
1. Fabric Loader dla 1.21.11.
2. Do `.minecraft/mods` wrzuć `aimassist-2.0.0.jar` i **Fabric API** dla 1.21.11.

Jar buduje się sam na GitHubie (Actions) i jest w *Releases*.

## Ustawienia
Na górze pliku `src/main/java/pl/aimassist/AimAssist.java` (`STRENGTH`, `MAX_STEP_DEGREES`, `RANGE`, `FOV_DEGREES`,
`PITCH_ASSIST`, `ONLY_WITH_SWORD`, `ONLY_WHILE_ATTACKING`, `SINGLEPLAYER_ONLY`, `DEBUG`).

Używaj w singleplayerze albo na własnym serwerze. Na cudzych serwerach to cheat i grozi banem.
