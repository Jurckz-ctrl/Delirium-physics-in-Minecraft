# Optional private native upgrades

A private bundle may supply private-config/native-upgrades.txt with one line per known old library: `filename.dll OLD_SHA256 NEW_SHA256`. DLL names are restricted to simple basenames. Existing unknown libraries and all tuning files remain untouched. Before loading the library, a matching installed DLL is backed up with its old hash, the bundled payload hash is checked, and a temporary replacement is moved into place. Repeated startup is a no-op. Public bundles without private-config remain unchanged.

No upgrade manifest, library, hashes of private data, or game exports are included by this change. Keep backups out of published bundles.
