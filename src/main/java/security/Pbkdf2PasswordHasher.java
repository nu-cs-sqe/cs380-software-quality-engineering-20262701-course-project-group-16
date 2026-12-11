package security;

import application.PasswordHasher;
import domain.model.PasswordHash;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.function.Consumer;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** PBKDF2-HMAC-SHA256: 600,000 iterations, independent 16-byte salts and 256-bit output. */
public final class Pbkdf2PasswordHasher implements PasswordHasher {
    private static final int MIN_PASSWORD_CODE_POINTS = 6;
    private static final int MAX_NEW_PASSWORD_CODE_POINTS = 15;
    private static final int MAX_LOGIN_PASSWORD_CODE_POINTS = 128;
    private static final int PBKDF2_ITERATIONS = 600_000;
    private static final int DERIVED_KEY_BITS = PasswordHash.HASH_BYTES * Byte.SIZE;
    private final Consumer<byte[]> saltSource;
    private final PasswordDeriver deriver;

    public Pbkdf2PasswordHasher() {
        this(new SecureRandom()::nextBytes);
    }

    public Pbkdf2PasswordHasher(Consumer<byte[]> saltSource) {
        this(saltSource, Pbkdf2PasswordHasher::deriveWithJca);
    }

    /** Controls salt/provider behavior for isolated lifecycle tests. */
    public Pbkdf2PasswordHasher(Consumer<byte[]> saltSource, PasswordDeriver deriver) {
        this.saltSource = saltSource;
        this.deriver = deriver;
    }

    @Override
    public PasswordHash hash(char[] password) throws GeneralSecurityException {
        if (!validPassword(password, MAX_NEW_PASSWORD_CODE_POINTS)) {
            throw new IllegalArgumentException("Use 6 to 15 characters for a new password.");
        }
        byte[] salt = new byte[PasswordHash.SALT_BYTES];
        saltSource.accept(salt);
        byte[] derived = derive(password, salt);
        try {
            Base64.Encoder encoder = Base64.getEncoder();
            String encodedSalt = encoder.encodeToString(salt);
            String encodedKey = encoder.encodeToString(derived);
            return new PasswordHash(encodedSalt, encodedKey);
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    @Override
    public boolean matches(char[] password, PasswordHash credential)
            throws GeneralSecurityException {
        // Continue accepting credentials registered under the former longer-password policy.
        if (!validPassword(password, MAX_LOGIN_PASSWORD_CODE_POINTS)) {
            return false;
        }
        byte[] salt = Base64.getDecoder().decode(credential.getSaltBase64());
        byte[] derived = derive(password, salt);
        try {
            byte[] savedKey = Base64.getDecoder().decode(credential.getHashBase64());
            return MessageDigest.isEqual(derived, savedKey);
        } finally {
            Arrays.fill(derived, (byte) 0);
        }
    }

    private boolean validPassword(char[] password, int maximumLength) {
        int length = Character.codePointCount(password, 0, password.length);
        if (length < MIN_PASSWORD_CODE_POINTS || length > maximumLength) {
            return false;
        }
        return StandardCharsets.UTF_8.newEncoder().canEncode(CharBuffer.wrap(password));
    }

    private byte[] derive(char[] password, byte[] salt) throws GeneralSecurityException {
        PBEKeySpec specification = new PBEKeySpec(password, salt, PBKDF2_ITERATIONS,
                DERIVED_KEY_BITS);
        try {
            return deriver.derive(specification);
        } finally {
            specification.clearPassword();
        }
    }

    private static byte[] deriveWithJca(PBEKeySpec specification) throws GeneralSecurityException {
        SecretKeyFactory pbkdf2 = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        return pbkdf2.generateSecret(specification).getEncoded();
    }
}
