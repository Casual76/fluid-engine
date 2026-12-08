# Il contratto del server dell'Account Pampa, per le prove di engine-auth

- I cinque JSON in `contract/v1/` vengono da `Pampa-account/contract/v1/` su F10.7b (`ccffc83`) con le
  correzioni R4-server e R4 C-1; `apps.json` dal ramo `f7-chat-s7` (F10.14 con Pampa Archive, e la S7 della Chat:
  Pampa Mail senza il pubblico `persone`). Quando cambia il contratto, si ricopiano i JSON e si rilanciano le prove.
  R36: `apps.json` è di nuovo uguale alle copie di `engine-account` e `engine-account-host` (`src/test/resources/contract/`),
  con `sync.data` e `sync.backup` per Fluid Weather, ClasseViva Expressive e Pampa Sounds; `AppPolicyTest` di
  `engine-account-host` controlla che le tre copie restino uguali.
- `webauthn-vectors.json` lo scrive `engine-auth/tools/webauthn-vectors.mjs` con le funzioni vere del server
  (`src/webauthn.ts`, `@simplewebauthn/server` 14.1.0) e il suo autenticatore finto (`test/fake/authenticator.ts`), allo
  commit originale dei vettori, `f4f23b2` (F10.1). Si generano in locale con questi comandi.

  ```
  git -C "C:\VibeCoded Projects\Pampa-account" archive f4f23b2 src test contract | tar -x -C <cartella vuota>
  node engine-auth/tools/webauthn-vectors.mjs <cartella vuota> "C:\VibeCoded Projects\Pampa-account" > engine-auth/src/test/resources/pampa-account/webauthn-vectors.json
  ```

  Le chiavi delle passkey finte sono nuove a ogni giro: i valori cambiano, la forma no. Le prove non dipendono dai
  valori.

Le prove che li usano: `FluidWebAuthnContractTest` e `FluidPasskeysErrorsTest`.
