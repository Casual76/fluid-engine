# engine-account (F10.4, F8.55) · Bouncy Castle: nessuna regola che la tenga.
# L'engine usa solo l'API leggera (org.bouncycastle.crypto.*: SHA-256, HMAC, HKDF, AES-GCM, X25519, Ed25519, HPKE), con
# chiamate dirette che R8 segue da solo: in quella parte del jar nessuna classe si carica per nome (niente Class.forName,
# ServiceLoader o motori nativi). Le classi caricate per nome stanno solo nel provider JCA (jcajce, jce, pqc, x509), che
# l'engine non registra mai (niente Security.addProvider, niente getInstance(..., "BC")). Cosi' un'app che non usa la
# crittografia dell'account non porta Bouncy Castle, e una che la usa porta solo le classi che chiama. Fino alla F8.55
# qui c'era `-keep class org.bouncycastle.** { *; }`: 3,6 MB in piu' nella release di Pampa Mail (M-69).
# La prova e' BouncyCastleR8Test: passa da R8 le stesse chiamate, col jar intero e queste regole, e le esegue.
# Un'app che registra il provider JCA di Bouncy Castle per conto suo si scrive le sue regole.
-dontwarn org.bouncycastle.**
-dontwarn javax.naming.**

# F10.8 · L'aspetto comune: `EngineSettingsStore` (engine-storage) trova la sorgente con ServiceLoader, dal file
# META-INF/services di questo modulo. R8 riscrive `ServiceLoader.load(X::class.java, X::class.java.classLoader)`, ma
# senza ottimizzazioni il file resta letto per nome: interfaccia e classe tengono il nome e il costruttore.
-keep interface dev.antigravity.fluidengine.storage.EngineSharedAppearance
-keep class dev.antigravity.fluidengine.account.PampaSharedAppearance { public <init>(); }
