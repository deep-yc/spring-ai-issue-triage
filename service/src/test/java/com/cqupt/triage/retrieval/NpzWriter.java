package com.cqupt.triage.retrieval;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 测试期工具：把一个 float32 二维矩阵写成 numpy 的 {@code .npz}。
 *
 * <p>为什么需要它：仓库里的真实向量是 Python 算的（12 MB），CI 不能背这么大文件，
 * 于是要有能力「从真实文件切一小份出来」。切出来的文件仍然必须能被 numpy 读回去 ——
 * 所以写入格式按 numpy 的 v1.0 头 + 16 字节对齐来，不是自己发明一个容器。</p>
 *
 * <p>只用于生成 fixture，运行时不参与任何代码路径。</p>
 */
final class NpzWriter {

    private NpzWriter() {
    }

    static void writeMatrix(Path target, float[][] matrix) throws IOException {
        int rows = matrix.length;
        int cols = rows == 0 ? 0 : matrix[0].length;
        byte[] header = header(rows, cols);

        ByteArrayOutputStream data = new ByteArrayOutputStream(rows * cols * 4);
        ByteBuffer buf = ByteBuffer.allocate(rows * cols * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float[] row : matrix) {
            for (float v : row) {
                buf.putFloat(v);
            }
        }
        data.write(buf.array());

        ByteArrayOutputStream npy = new ByteArrayOutputStream();
        npy.write(new byte[]{(byte) 0x93, 'N', 'U', 'M', 'P', 'Y'}, 0, 6);
        npy.write(1);
        npy.write(0);
        ByteBuffer len = ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN);
        len.putShort((short) header.length);
        npy.write(len.array(), 0, 2);
        npy.write(header, 0, header.length);
        npy.write(data.toByteArray(), 0, data.size());

        Files.createDirectories(target.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(target))) {
            zip.putNextEntry(new ZipEntry("emb.npy"));
            zip.write(npy.toByteArray());
            zip.closeEntry();
        }
    }

    private static byte[] header(int rows, int cols) {
        String base = "{'descr': '<f4', 'fortran_order': False, 'shape': (" + rows + ", " + cols + "), }";
        // numpy 会把「magic + 版本 + 头长度 + 头」补齐到 16 字节的整数倍
        StringBuilder sb = new StringBuilder(base);
        while ((10 + sb.length() + 1) % 16 != 0) {
            sb.append(' ');
        }
        sb.append('\n');
        return sb.toString().getBytes(StandardCharsets.ISO_8859_1);
    }
}
