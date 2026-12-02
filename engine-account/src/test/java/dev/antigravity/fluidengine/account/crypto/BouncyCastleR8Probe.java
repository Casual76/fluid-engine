package dev.antigravity.fluidengine.account.crypto;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Arrays;
import org.bouncycastle.crypto.AsymmetricCipherKeyPair;
import org.bouncycastle.crypto.InvalidCipherTextException;
import org.bouncycastle.crypto.agreement.X25519Agreement;
import org.bouncycastle.crypto.digests.SHA256Digest;
import org.bouncycastle.crypto.engines.AESEngine;
import org.bouncycastle.crypto.generators.HKDFBytesGenerator;
import org.bouncycastle.crypto.hpke.HPKE;
import org.bouncycastle.crypto.hpke.HPKEContextWithEncapsulation;
import org.bouncycastle.crypto.macs.HMac;
import org.bouncycastle.crypto.modes.GCMBlockCipher;
import org.bouncycastle.crypto.modes.GCMModeCipher;
import org.bouncycastle.crypto.params.AEADParameters;
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters;
import org.bouncycastle.crypto.params.HKDFParameters;
import org.bouncycastle.crypto.params.KeyParameter;
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters;
import org.bouncycastle.crypto.params.X25519PublicKeyParameters;
import org.bouncycastle.crypto.signers.Ed25519Signer;

/**
 * F8.55 · Le chiamate a Bouncy Castle che fa l'engine, una per tipo: `PampaCrypto` (SHA-256, HMAC, HKDF, AES-256-GCM),
 * `PampaHpke` di engine-account-host e `PeopleKeys` di engine-people (X25519, Ed25519, HPKE base con la suite del
 * contratto). {@code BouncyCastleR8Test} la passa da R8 insieme al jar intero di Bouncy Castle, con le regole di
 * `consumer-rules.pro`, e la esegue: se le regole lasciassero fuori una classe che serve, qui cade.
 *
 * <p>In Java e solo con classi del JDK e di Bouncy Castle, cosi' l'uscita di R8 gira in un class loader vuoto. Niente
 * lambda ne' classi interne: R8 riceve un solo file della prova.
 */
public final class BouncyCastleR8Probe {
  private BouncyCastleR8Probe() {}

  /** Esegue tutto; ogni vettore sbagliato e' un {@link AssertionError}. Torna i risultati deterministici, uno per riga. */
  public static String run() throws Exception {
    StringBuilder out = new StringBuilder();

    // SHA-256 (FIPS 180-2, «abc»).
    SHA256Digest sha = new SHA256Digest();
    byte[] abc = "abc".getBytes(StandardCharsets.UTF_8);
    sha.update(abc, 0, abc.length);
    byte[] digest = new byte[sha.getDigestSize()];
    sha.doFinal(digest, 0);
    expect("sha256", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", digest, out);

    // HMAC-SHA256 (RFC 4231, caso 2).
    HMac mac = new HMac(new SHA256Digest());
    mac.init(new KeyParameter("Jefe".getBytes(StandardCharsets.UTF_8)));
    byte[] data = "what do ya want for nothing?".getBytes(StandardCharsets.UTF_8);
    mac.update(data, 0, data.length);
    byte[] tag = new byte[mac.getMacSize()];
    mac.doFinal(tag, 0);
    expect("hmac", "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", tag, out);

    // HKDF-SHA256 (RFC 5869, caso 1).
    HKDFBytesGenerator hkdf = new HKDFBytesGenerator(new SHA256Digest());
    hkdf.init(new HKDFParameters(fill(22, 0x0b), unhex("000102030405060708090a0b0c"), unhex("f0f1f2f3f4f5f6f7f8f9")));
    byte[] okm = new byte[42];
    hkdf.generateBytes(okm, 0, okm.length);
    expect("hkdf", "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865", okm, out);

    // AES-256-GCM come in PampaCrypto: GCMBlockCipher.newInstance(AESEngine.newInstance()), tag da 128 bit.
    byte[] key = unhex("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308");
    byte[] nonce = unhex("cafebabefacedbaddecaf888");
    byte[] aad = unhex("feedfacedeadbeeffeedfacedeadbeefabaddad2");
    byte[] plain = unhex("d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a721c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39");
    byte[] sealed = gcm(true, key, nonce, aad, plain);
    expect("gcm", "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662"
        + "76fc6ece0f4e1768cddf8853bb2d551b", sealed, out);
    check("gcm-open", Arrays.equals(plain, gcm(false, key, nonce, aad, sealed)));
    byte[] touched = sealed.clone();
    touched[3] ^= 1;
    boolean refused = false;
    try {
      gcm(false, key, nonce, aad, touched);
    } catch (InvalidCipherTextException e) {
      refused = true;
    }
    check("gcm-toccato", refused);

    // X25519 (RFC 7748 § 6.1) come in PeopleKeys.agree.
    X25519PrivateKeyParameters alice = new X25519PrivateKeyParameters(unhex("77076d0a7318a57d3c16c17251b26645df4c2f87ebc0992ab177fba51db92c2a"), 0);
    expect("x25519-pub", "8520f0098930a754748b7ddcb43ef75a0dbf3a0d26381af4eba4a98eaa9b4e6a", alice.generatePublicKey().getEncoded(), out);
    X25519Agreement agreement = new X25519Agreement();
    agreement.init(alice);
    byte[] shared = new byte[agreement.getAgreementSize()];
    agreement.calculateAgreement(new X25519PublicKeyParameters(unhex("de9edb7d7b7dc1b4d35b61c2ece435373f8343c85b78674dadfc7e146f882b4f"), 0), shared, 0);
    expect("x25519", "4a5d9d5ba4ce2de1728e3bf480350f25e07e21c947d19e3376f09b3c1e161742", shared, out);
    // Una pubblica debole (tutta zero) e' un rifiuto con IllegalStateException, come in PeopleKeys.isWeak e PampaHpke.
    boolean weak = false;
    try {
      X25519Agreement probe = new X25519Agreement();
      probe.init(alice);
      probe.calculateAgreement(new X25519PublicKeyParameters(new byte[32], 0), new byte[32], 0);
    } catch (IllegalStateException e) {
      weak = true;
    }
    check("x25519-debole", weak);

    // Ed25519 (RFC 8032 § 7.1, test 1) come in PeopleKeys.
    Ed25519PrivateKeyParameters ed = new Ed25519PrivateKeyParameters(unhex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60"), 0);
    Ed25519PublicKeyParameters edPub = ed.generatePublicKey();
    expect("ed25519-pub", "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a", edPub.getEncoded(), out);
    Ed25519Signer signer = new Ed25519Signer();
    signer.init(true, ed);
    byte[] signature = signer.generateSignature();
    expect("ed25519", "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b", signature, out);
    check("ed25519-verifica", verify(edPub.getEncoded(), new byte[0], signature));
    byte[] wrong = signature.clone();
    wrong[0] ^= 1;
    check("ed25519-falsa", !verify(edPub.getEncoded(), new byte[0], wrong));

    // HPKE base, DHKEM(X25519, HKDF-SHA256), HKDF-SHA256, AES-256-GCM: la suite di PampaHpke e di PeopleKeys.
    HPKE hpke = new HPKE(HPKE.mode_base, HPKE.kem_X25519_SHA256, HPKE.kdf_HKDF_SHA256, HPKE.aead_AES_GCM256);
    X25519PrivateKeyParameters recipient = new X25519PrivateKeyParameters(fill(32, 0x42), 0);
    byte[] recipientPub = recipient.generatePublicKey().getEncoded();
    AsymmetricCipherKeyPair recipientPair = hpke.deserializePrivateKey(recipient.getEncoded(), recipientPub);
    byte[] info = "pampa/prova/r8".getBytes(StandardCharsets.UTF_8);
    byte[] message = "busta aperta in tasca".getBytes(StandardCharsets.UTF_8);
    // Con l'effimera fissa (sealWith di PampaHpke) il sigillo e' deterministico: lo stesso con e senza R8.
    X25519PrivateKeyParameters ephemeral = new X25519PrivateKeyParameters(fill(32, 0x24), 0);
    AsymmetricCipherKeyPair ephemeralPair = hpke.deserializePrivateKey(ephemeral.getEncoded(), ephemeral.generatePublicKey().getEncoded());
    HPKEContextWithEncapsulation fixed = hpke.setupBaseS(hpke.deserializePublicKey(recipientPub), info, ephemeralPair);
    byte[] fixedCt = fixed.seal(aad, message);
    out.append("hpke=").append(hex(fixed.getEncapsulation())).append(hex(fixedCt)).append('\n');
    check("hpke-apre", Arrays.equals(message, hpke.setupBaseR(fixed.getEncapsulation(), recipientPair, info).open(aad, fixedCt)));
    // E con l'effimera casuale, come seal di tutti i giorni.
    HPKEContextWithEncapsulation fresh = hpke.setupBaseS(hpke.deserializePublicKey(recipientPub), info);
    byte[] freshCt = fresh.seal(aad, message);
    check("hpke-casuale", Arrays.equals(message, hpke.setupBaseR(fresh.getEncapsulation(), recipientPair, info).open(aad, freshCt)));

    // Le chiavi casuali (X25519KeyPair.random, Ed25519Key.random): passano dal SecureRandom del sistema.
    SecureRandom random = new SecureRandom();
    X25519PrivateKeyParameters a = new X25519PrivateKeyParameters(random);
    X25519PrivateKeyParameters b = new X25519PrivateKeyParameters(random);
    check("x25519-casuale", Arrays.equals(agree(a, b.generatePublicKey()), agree(b, a.generatePublicKey())));
    Ed25519PrivateKeyParameters signerKey = new Ed25519PrivateKeyParameters(random);
    Ed25519Signer s = new Ed25519Signer();
    s.init(true, signerKey);
    s.update(message, 0, message.length);
    check("ed25519-casuale", verify(signerKey.generatePublicKey().getEncoded(), message, s.generateSignature()));

    return out.toString();
  }

  private static byte[] gcm(boolean encrypt, byte[] key, byte[] nonce, byte[] aad, byte[] input) throws InvalidCipherTextException {
    GCMModeCipher cipher = GCMBlockCipher.newInstance(AESEngine.newInstance());
    cipher.init(encrypt, new AEADParameters(new KeyParameter(key), 128, nonce, aad));
    byte[] out = new byte[cipher.getOutputSize(input.length)];
    int n = cipher.processBytes(input, 0, input.length, out, 0);
    n += cipher.doFinal(out, n);
    return n == out.length ? out : Arrays.copyOf(out, n);
  }

  private static boolean verify(byte[] publicKey, byte[] message, byte[] signature) {
    Ed25519Signer verifier = new Ed25519Signer();
    verifier.init(false, new Ed25519PublicKeyParameters(publicKey, 0));
    verifier.update(message, 0, message.length);
    return verifier.verifySignature(signature);
  }

  private static byte[] agree(X25519PrivateKeyParameters own, X25519PublicKeyParameters peer) {
    X25519Agreement agreement = new X25519Agreement();
    agreement.init(own);
    byte[] shared = new byte[agreement.getAgreementSize()];
    agreement.calculateAgreement(peer, shared, 0);
    return shared;
  }

  private static void expect(String name, String expected, byte[] actual, StringBuilder out) {
    String got = hex(actual);
    if (!expected.equals(got)) throw new AssertionError(name + ": atteso " + expected + ", uscito " + got);
    out.append(name).append('=').append(got).append('\n');
  }

  private static void check(String name, boolean ok) {
    if (!ok) throw new AssertionError(name + ": fallito");
  }

  private static byte[] fill(int size, int value) {
    byte[] b = new byte[size];
    Arrays.fill(b, (byte) value);
    return b;
  }

  private static byte[] unhex(String s) {
    byte[] b = new byte[s.length() / 2];
    for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
    return b;
  }

  private static String hex(byte[] b) {
    StringBuilder sb = new StringBuilder(b.length * 2);
    for (byte x : b) sb.append(Character.forDigit((x >> 4) & 0xf, 16)).append(Character.forDigit(x & 0xf, 16));
    return sb.toString();
  }
}
