# Προϋπολογισμός 50/30/20 — εφαρμογή υπολογιστή

Εφαρμογή για Windows, Mac και Linux (Kotlin + Compose Desktop). Τα δεδομένα μένουν μόνο στον υπολογιστή, χωρίς internet.

- Windows: `%APPDATA%\Budget503020`
- Mac: `~/Library/Application Support/Budget503020`
- Linux: `~/.local/share/budget503020`

Το GitHub φτιάχνει αυτόματα `.msi`, `.dmg` (Apple Silicon και Intel) και `.deb` σε κάθε αλλαγή (καρτέλα Actions).
Η έκδοση αλλάζει στο `src/main/kotlin/gr/budget5030/desktop/Version.kt`. Ετικέτα `vX.Y.Z` → δημοσίευση στα Releases.

Τοπικά: `./gradlew run` (εκκίνηση), `./gradlew test` (τεστ).
