# Testovací data (seed skript)

Seed skript naplní lokální Room databázi ukázkovými vozidly a tankováními. Slouží k ručnímu ověření řazení vozidel a scrollování seznamů na referenčním AVD (Pixel 4, API 29).

## Kdy se spustí

- **Pouze v debug buildu.** Kód je ve složce `App/app/src/debug/`, release build ho neobsahuje.
- **Jen při prázdné databázi.** Při každém startu debug verze aplikace se zkontroluje, zda databáze neobsahuje žádná vozidla ani tankování. Pokud je prázdná, data se vloží. Jinak se nic nestane.

Nic se nespouští ručně, stačí otevřít debug verzi aplikace.

## Jak data znovu naplnit (vyčištění)

1. Na emulátoru otevřete **Nastavení → Aplikace → Fueling Management Tool → Úložiště → Vymazat úložiště**.
    - Případně v terminálu: `adb shell pm clear cz.ddt.fuelingmanagementtool`
    - Pokud terminál hlásí `command not found: adb`, použijte celou cestu: `~/Library/Android/sdk/platform-tools/adb shell pm clear cz.ddt.fuelingmanagementtool` (macOS).
2. Otevřete aplikaci **ikonou v emulátoru** (ne tlačítkem Run v Android Studiu – reinstalace může obnovit zálohovaná data). Databáze je prázdná, seed ji naplní.
3. Kontrola v Logcatu (filtr `tag:TestDataSeed`): zpráva „Databáze byla prázdná – testovací data vložena.“

## Obsah testovací sady

8 vozidel, 55 záznamů tankování. Data jsou počítána od dnešního dne.

| Vozidlo | Palivo | Počet tankování | Poslední tankování |
| --- | --- | --- | --- |
| Škoda Octavia | benzín | 20 | před 2 dny |
| Toyota Yaris | benzín | 10 | před 2 dny |
| Dacia Duster | benzín + LPG | 10 | před 10 dny |
| Ford Focus | nafta | 8 | před 40 dny |
| Hyundai i30 | nafta | 4 | před 95 dny |
| Kia Ceed | benzín | 3 | před 150 dny |
| Audi A4 | nafta | 0 | – |
| Renault Clio | benzín | 0 | – |

Pokryté krajní případy:

- **Uživatelské pořadí (SCRUM-112):** vozidla se do databáze vkládají v jiném pořadí, než mají nastavené `sortOrder`. Správné pořadí na obrazovce tak ověřuje, že se řadí podle uloženého uživatelského pořadí, ne podle ID.
- **Vozidla bez tankování:** Audi A4 a Renault Clio (na kartě „Datum: —“).
- **Shodné datum posledního tankování:** Škoda Octavia a Toyota Yaris.
- **Různá data napříč měsíci:** od 2 dnů do cca 5 měsíců.
- **Scrollování:** 8 karet vozidel na obrazovce „Moje vozidla“ a 55 záznamů v přehledu tankování.
- **Příznak plného tankování:** každé třetí tankování je neúplné, ostatní jsou s plnou nádrží (39 plných, 16 neúplných).

## Očekávané pořadí na obrazovce „Moje vozidla“

Výchozí pořadí určuje sloupec `sortOrder` (0 = první nahoře), který nastaví seed skript. Uživatel ho může změnit přetažením karet (podržet kartu a táhnout) a nové pořadí zůstane uloženo i po restartu aplikace. Výchozí pořadí obnovíte vyčištěním dat (viz výše).

1. Škoda Octavia
2. Toyota Yaris
3. Dacia Duster
4. Ford Focus
5. Hyundai i30
6. Kia Ceed
7. Audi A4
8. Renault Clio