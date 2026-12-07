package com.cqupt.triage.retrieval;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * npz 读取的边界。这个类存在的理由：格式解析是最容易「读出一堆 0 但没人报错」的地方，
 * 所以断言既有正例也有明确的拒绝路径。
 */
class NpzReaderTest {

    @TempDir
    Path tmp;

    /** 造一个 npy 字节流（v1.0 头 + C 顺序 float32）。 */
    private static byte[] npy(String dtype, boolean fortran, int rows, int cols, float[] flat) {
        String shape = "(" + rows + ", " + cols + ")";
        String header = "{'descr': '" + dtype + "', 'fortran_order': " + (fortran ? "True" : "False")
                + ", 'shape': " + shape + ", }";
        // numpy 会让头部 16 字节对齐；读取方不该依赖这点，但正例里保持真实
        while ((10 + header.length() + 1) % 16 != 0) {
            header += " ";
        }
        byte[] headerBytes = (header + "\n").getBytes(StandardCharsets.ISO_8859_1);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(new byte[]{(byte) 0x93, 'N', 'U', 'M', 'P', 'Y'}, 0, 6);
        out.write(1);
        out.write(0);
        ByteBuffer len = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN);
        len.putShort((short) headerBytes.length);
        out.write(len.array(), 0, 2);
        out.write(headerBytes, 0, headerBytes.length);
        ByteBuffer data = ByteBuffer.allocate(flat.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : flat) {
            data.putFloat(f);
        }
        out.write(data.array(), 0, data.array().length);
        return out.toByteArray();
    }

    private static byte[] npz(String entryName, byte[] npy) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bos)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(npy);
            zip.closeEntry();
        }
        return bos.toByteArray();
    }

    @Test
    void readsTwoDimensionalFloat32Matrix() throws IOException {
        byte[] bytes = npz("emb.npy", npy("<f4", false, 2, 3, new float[]{1, 2, 3, 4, 5, 6}));
        float[][] m = NpzReader.readMatrix(bytes);
        assertEquals(2, m.length);
        assertEquals(3, m[0].length);
        assertEquals(1f, m[0][0], 1e-6);
        assertEquals(6f, m[1][2], 1e-6);
    }

    @Test
    void readsFromFile() throws IOException {
        Path f = tmp.resolve("emb.npz");
        Files.write(f, npz("emb.npy", npy("<f4", false, 1, 2, new float[]{0.5f, -0.5f})));
        float[][] m = NpzReader.readMatrix(f);
        assertEquals(1, m.length);
        assertEquals(-0.5f, m[0][1], 1e-6);
    }

    @Test
    void rejectsNonFloat32() {
        IOException e = assertThrows(IOException.class,
                () -> NpzReader.parseNpy(npy("<f8", false, 1, 2, new float[]{0, 0}), "t"));
        assertTrue(e.getMessage().contains("float32"), e.getMessage());
    }

    @Test
    void rejectsFortranOrder() {
        IOException e = assertThrows(IOException.class,
                () -> NpzReader.parseNpy(npy("<f4", true, 1, 2, new float[]{0, 0}), "t"));
        assertTrue(e.getMessage().contains("fortran_order"), e.getMessage());
    }

    @Test
    void reportsMissingFileClearly() {
        IOException e = assertThrows(IOException.class,
                () -> NpzReader.readMatrix(tmp.resolve("nope.npz")));
        assertTrue(e.getMessage().contains("不存在"), e.getMessage());
    }
}
