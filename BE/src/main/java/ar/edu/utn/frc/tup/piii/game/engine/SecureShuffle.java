package ar.edu.utn.frc.tup.piii.game.engine;

import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;

/** Engine shuffles, always backed by a cryptographically strong source. */
public final class SecureShuffle {

    private static final SecureRandom RANDOM = new SecureRandom();

    private SecureShuffle() {
    }

    public static void shuffle(List<?> list) {
        Collections.shuffle(list, RANDOM);
    }
}
