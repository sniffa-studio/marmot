package marmot.velocity;

import java.util.Locale;

public enum AddressMode {
    NETWORK,
    HOST;

    static AddressMode parse(String value) {
        try {
            return valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("address must be network or host, got " + value, e);
        }
    }
}
