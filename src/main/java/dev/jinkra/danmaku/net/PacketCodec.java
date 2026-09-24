package dev.jinkra.danmaku.net;

import org.brotli.dec.BrotliInputStream;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.BiConsumer;
import java.util.zip.InflaterInputStream;

/** B站16字节大端包头；WebSocket帧重组在监听器中处理。 */
public final class PacketCodec {
    public static final int MAX_BYTES = 4 * 1024 * 1024;
    private PacketCodec() {}
    public static ByteBuffer encode(int operation, byte[] body) {
        return ByteBuffer.allocate(16 + body.length).order(ByteOrder.BIG_ENDIAN)
            .putInt(16 + body.length).putShort((short)16).putShort((short)1)
            .putInt(operation).putInt(1).put(body).flip();
    }
    public static void decode(byte[] bytes, BiConsumer<Integer, byte[]> consumer) throws IOException {
        decode(bytes, consumer, 0, new int[]{MAX_BYTES});
    }
    private static void decode(byte[] bytes, BiConsumer<Integer, byte[]> consumer, int depth, int[] budget) throws IOException {
        if (depth > 4 || bytes.length > MAX_BYTES) throw new IOException("弹幕数据超过安全上限");
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN);
        while (buffer.hasRemaining()) {
            if (buffer.remaining() < 16) throw new IOException("弹幕包头不完整");
            int start = buffer.position();
            int length = buffer.getInt();
            int header = Short.toUnsignedInt(buffer.getShort());
            int version = Short.toUnsignedInt(buffer.getShort());
            int operation = buffer.getInt(); buffer.getInt();
            if (header < 16 || length < header || length > bytes.length - start) throw new IOException("弹幕包长度无效");
            buffer.position(start + header);
            byte[] body = new byte[length - header]; buffer.get(body);
            if (version == 2 || version == 3) {
                try (InputStream in = version == 2 ? new InflaterInputStream(new ByteArrayInputStream(body)) : new BrotliInputStream(new ByteArrayInputStream(body))) {
                    byte[] expanded = in.readNBytes(budget[0] + 1);
                    budget[0] -= expanded.length;
                    if (budget[0] < 0) throw new IOException("解压弹幕超过安全上限");
                    decode(expanded, consumer, depth + 1, budget);
                }
            } else if (version == 0 || version == 1) consumer.accept(operation, body);
            else throw new IOException("不支持的弹幕协议版本: " + version);
        }
    }
}
