package com.alex.test.village.cartography;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

import java.io.ByteArrayOutputStream;
import java.util.function.Consumer;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Packs what the map window sends: a village's ground is 90 to 170 KB plain, about a quarter of that packed. */
public final class MapPack {

    /** More than any village's map unpacks to; a broken packet is refused here. */
    private static final int MOST = 8 << 20;

    private MapPack() {}

    public static byte[] pack(Consumer<FriendlyByteBuf> writer) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            writer.accept(buf);
            byte[] plain = new byte[buf.readableBytes()];
            buf.readBytes(plain);
            Deflater deflater = new Deflater(Deflater.BEST_SPEED);
            try {
                deflater.setInput(plain);
                deflater.finish();
                ByteArrayOutputStream out = new ByteArrayOutputStream(plain.length / 3 + 64);
                byte[] part = new byte[8192];
                while (!deflater.finished()) out.write(part, 0, deflater.deflate(part));
                return out.toByteArray();
            } finally {
                deflater.end();
            }
        } finally {
            buf.release();
        }
    }

    public static FriendlyByteBuf unpack(byte[] packed) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(packed);
            ByteArrayOutputStream out = new ByteArrayOutputStream(packed.length * 4);
            byte[] part = new byte[8192];
            while (!inflater.finished()) {
                int count = inflater.inflate(part);
                if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) break;
                out.write(part, 0, count);
                if (out.size() > MOST) throw new IllegalArgumentException("map data too large");
            }
            return new FriendlyByteBuf(Unpooled.wrappedBuffer(out.toByteArray()));
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("broken map data", e);
        } finally {
            inflater.end();
        }
    }
}
