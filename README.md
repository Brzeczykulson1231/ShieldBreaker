# Shield Breaker – automatyczne zbijanie tarczy (Minecraft 1.21.11, Fabric)

Gdy mod jest włączony i celujesz w kogoś, kto trzyma uniesioną tarczę, mod:
1. przełącza na siekierę z paska szybkiego wyboru (sloty 1–9),
2. uderza – siekiera wyłącza tarczę przeciwnika na 5 sekund,
3. po 2 tickach wraca do slotu, który miałeś wcześniej (np. miecz).

Domyślny klawisz włączania/wyłączania: **B** (zmienisz w *Opcje → Sterowanie → Shield Breaker*).

## Budowanie .jar

Potrzebujesz **Javy 25** (lub nowszej), np. Temurin 25 z adoptium.net.

```
# Windows
gradlew.bat build

# Linux / macOS
./gradlew build
```

Gotowy plik: `build/libs/shieldbreaker-1.4.0.jar`.

Bez instalowania czegokolwiek: wrzuć folder do repozytorium na GitHubie – workflow
`.github/workflows/build.yml` zbuduje mod sam, a .jar pobierzesz z zakładki *Actions → Artifacts*.

## Instalacja

1. Zainstaluj **Fabric Loader** (dowolny od 0.15.0 w górę) dla 1.21.11.
2. Do folderu `.minecraft/mods` wrzuć `shieldbreaker-1.4.0.jar` oraz **Fabric API** dla 1.21.11.

## Ustawienia

Na górze pliku `src/main/java/pl/shieldbreaker/ShieldBreakerClient.java`:

| Stała | Domyślnie | Co robi |
|---|---|---|
| `ENABLED_BY_DEFAULT` | `false` | czy mod jest włączony od startu |
| `TOGGLE_KEY` | `B` | domyślny klawisz |
| `RESTORE_DELAY_TICKS` | `2` | po ilu tickach wrócić do poprzedniego slotu |
| `ATTEMPT_COOLDOWN_TICKS` | `10` | przerwa między próbami |
| `SWITCH_BACK` | `true` | czy wracać do poprzedniego slotu |
| `ONLY_PLAYERS` | `false` | tylko gracze czy wszystkie istoty z tarczą |

Uwaga: na większości serwerów to jest traktowane jak cheat i antycheat może cię wyrzucić lub zbanować.

## Aim assist (singleplayer)

Klawisz **N** włącza/wyłącza. Gdy trzymasz miecz, celownik jest delikatnie naprowadzany (poziomo, bez korekty góra/dół) na najbliższą
istotę w małym stożku wokół celownika, ale tylko gdy trzymasz miecz (`ONLY_WITH_SWORD`). Działa też na serwerach multiplayer (na własnym serwerze). Żeby ograniczyć do singleplayera, ustaw `SINGLEPLAYER_ONLY = true` w `AimAssist.java`.
Ustawienia (siła, zasięg, kąt) są na górze pliku `src/main/java/pl/shieldbreaker/AimAssist.java`.
