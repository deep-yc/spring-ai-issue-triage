package com.cqupt.triage.retrieval;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 读取 numpy 的 {@code .npz}（本质是 zip 里包一个 {@code .npy}），只支持本项目用到的子集：
 * 二维 {@code <f4}、C 顺序。
 *
 * <p>为什么要自己解析：离线向量是 Python 算的（行业惯例），但线上服务是 Java。
 * 与其为了读一个矩阵引入 Python 运行时，不如把这 100 行写完 ——
 * 用不上的格式当场抛出明确异常，而不是悄悄读出一堆 0。</p>
 *
 * <p>npy 格式：magic(6) + 版本(2) + 头长度(2 或 4) + ASCII 头 + 裸数据。
 * 头长度在 v1 是 2 字节、v2/v3 是 4 字节，都要按小端读。</p>
 */
public final class NpzReader {

    private static final byte[] MAGIC = {(byte) 0x93, 'N', 'U', 'M', 'P', 'Y'};

    private static final Pattern DESCR = Pattern.compile("'descr'\\s*:\\s*'([^']*)'");
    private static final Pattern FORTRAN =
            Pattern.compile("'fortran_order'\\s*:\\s*(True|False)", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHAPE = Pattern.compile("'shape'\\s*:\\s*\\(([^)]*)\\)");

    private NpzReader() {
    }

    /** 读 npz 里的第一个 .npy，返回二维 float32 矩阵。 */
    public static float[][] readMatrix(Path path) throws IOException {
        if (!Files.exists(path)) {
            throw new IOException("向量缓存不存在: " + path.toAbsolutePath());
        }
        try (InputStream raw = Files.newInputStream(path);
             ZipInputStream zip = new ZipInputStream(raw)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().endsWith(".npy")) {
                    return parseNpy(readAll(zip), path + "!" + entry.getName());
                }
            }
        }
        throw new IOException("npz 里没有 .npy: " + path.toAbsolutePath());
    }

    private static byte[] readAll(InputStream in) throws IOException {
        return in.readAllBytes();
    }

    /** 解析单个 npy 字节流。 */
    static float[][] parseNpy(byte[] bytes, String origin) throws IOException {
        if (bytes.length < 10) {
            throw new IOException("npy 太短: " + origin);
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (bytes[i] != MAGIC[i]) {
                throw new IOException("不是 npy（magic 不匹配）: " + origin);
            }
        }
        int major = bytes[6] & 0xFF;
        ByteBuffer buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int headerLen;
        int headerStart;
        if (major == 1) {
            headerLen = buf.getShort(8) & 0xFFFF;
            headerStart = 10;
        } else {
            headerLen = buf.getInt(8);
            headerStart = 12;
        }
        String header = new String(bytes, headerStart, headerLen, StandardCharsets.ISO_8859_1);

        Matcher descr = DESCR.matcher(header);
        if (!descr.find()) {
            throw new IOException("npy 头里没有 descr: " + header);
        }
        String dtype = descr.group(1);
        if (!"<f4".equals(dtype) && !"|f4".equals(dtype) && !"=f4".equals(dtype)) {
            throw new IOException("只支持 float32，实际是 " + dtype + "（" + origin + "）");
        }
        Matcher fortran = FORTRAN.matcher(header);
        if (fortran.find() && "true".equalsIgnoreCase(fortran.group(1))) {
            throw new IOException("不支持 fortran_order=True（" + origin + "）");
        }
        Matcher shape = SHAPE.matcher(header);
        if (!shape.find()) {
            throw new IOException("npy 头里没有 shape: " + header);
        }
        String[] parts = shape.group(1).split(",");
        int rows = 0;
        int cols = 0;
        if (parts.length >= 1 && !parts[0].isBlank()) {
            rows = Integer.parseInt(parts[0].trim());
        }
        if (parts.length >= 2 && !parts[1].isBlank()) {
            cols = Integer.parseInt(parts[1].trim());
        }
        if (rows <= 0 || cols <= 0) {
            throw new IOException("shape 不合法: " + shape.group(1) + "（" + origin + "）");
        }

        int dataStart = headerStart + headerLen;
        long expected = (long) rows * cols * 4;
        if (bytes.length - dataStart < expected) {
            throw new IOException("数据长度不足: 期望 " + expected + " 字节，实际 "
                    + (bytes.length - dataStart) + "（" + origin + "）");
        }

        float[][] out = new float[rows][cols];
        ByteBuffer data = ByteBuffer.wrap(bytes, dataStart, (int) expected).order(ByteOrder.LITTLE_ENDIAN);
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                out[r][c] = data.getFloat();
            }
        }
        return out;
    }

    /** 供测试使用：把字节流当 npz 读。 */
    static float[][] readMatrix(byte[] npzBytes) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(npzBytes))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.getName().endsWith(".npy")) {
                    return parseNpy(readAll(zip), entry.getName());
                }
            }
        }
        throw new IOException("npz 里没有 .npy");
    }
}
