package com.alex.test.network.compat;

import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * The 1.21 {@code StreamCodec} shape on 1.20.1, which has none: one object that writes a value to a buffer and
 * reads it back. Only what the mod's payloads use. See {@link Net} for how payloads travel.
 */
public interface StreamCodec<B, V> {

    V decode(B buf);

    void encode(B buf, V value);

    static <B, V> StreamCodec<B, V> of(BiConsumer<B, V> encoder, Function<B, V> decoder) {
        return new StreamCodec<>() {
            @Override
            public V decode(B buf) {
                return decoder.apply(buf);
            }

            @Override
            public void encode(B buf, V value) {
                encoder.accept(buf, value);
            }
        };
    }

    static <B, V> StreamCodec<B, V> ofMember(BiConsumer<V, B> encoder, Function<B, V> decoder) {
        return of((buf, value) -> encoder.accept(value, buf), decoder);
    }

    /** A value with no data: nothing is written, the same instance is read back. */
    static <B, V> StreamCodec<B, V> unit(V value) {
        return of((buf, v) -> { }, buf -> value);
    }

    default <O> StreamCodec<B, O> map(Function<? super V, ? extends O> to, Function<? super O, ? extends V> from) {
        StreamCodec<B, V> self = this;
        return new StreamCodec<>() {
            @Override
            public O decode(B buf) {
                return to.apply(self.decode(buf));
            }

            @Override
            public void encode(B buf, O value) {
                self.encode(buf, from.apply(value));
            }
        };
    }

    @SuppressWarnings("unchecked")
    default <S extends B> StreamCodec<S, V> cast() {
        return (StreamCodec<S, V>) this;
    }
}
