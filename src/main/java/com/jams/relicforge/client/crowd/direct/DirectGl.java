package com.jams.relicforge.client.crowd.direct;

import com.jams.relicforge.core.crowd.gpu.DirectPack;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GL40;
import org.lwjgl.opengl.GL43;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/**
 * The Direct path's GL objects and its one draw (round 7c). Plain LWJGL, no Minecraft type, so the offline harness
 * (tools/crowd_gl) runs exactly this code under Mesa.
 *
 * <ul>
 * <li>Models: one vertex buffer ({@link DirectPack#VERTEX_BYTES} a vertex), a range each ({@link
 * com.jams.relicforge.core.crowd.gpu.VertexArena}), uploaded once with glBufferSubData of that range alone; nothing
 * is ever rewritten. Past its size the buffer doubles (one GPU-side copy).</li>
 * <li>Bodies: a texture buffer of {@link DirectPack#ROW_TEXELS} RGBA32F texels a drawn body, re-specified and filled
 * each frame (orphaned, so no wait on the previous frame's draw).</li>
 * <li>Draw: glMultiDrawElementsIndirect, one command a body: its model's index count, base vertex = its range,
 * base instance = its row (read by the Row attribute, divisor 1). One shared quad index buffer.</li>
 * </ul>
 * Needs GL 4.3 ({@link #supported}). Every binding it makes it undoes ({@link #draw}); the caller sets program, uniforms
 * and textures through vanilla's own state tracking.
 */
public final class DirectGl {
    /** GL objects. */
    private int vao, vbo, ibo, rowIdx, tbo, tboTex, cmd;
    private int vboVerts, iboQuads, rowCap, tboBytes, cmdBytes;
    private final int[] loc = new int[6];
    /** Bytes uploaded and buffer growths since {@link #takeStats}. */
    long uploaded, grown;

    /** Whether this context can run the Direct path (and why not, else null). */
    public static String unsupported() {
        GLCapabilities c = GL.getCapabilities();
        if (!c.OpenGL43) return "OpenGL 4.3 is missing (multi-draw indirect)";
        int max = GL11.glGetInteger(GL31.GL_MAX_TEXTURE_BUFFER_SIZE);
        if (max < 2048 * DirectPack.ROW_TEXELS) return "the texture buffer limit is " + max + " texels";
        return null;
    }

    /**
     * Makes the objects: {@code verts} vertices of model space to start with, attribute locations (Position, UV0,
     * Color, Normal, Tag, Row) from the linked program ({@code -1} where the program dropped one).
     */
    public void create(int verts, int program) {
        String[] names = {"Position", "UV0", "Color", "Normal", "Tag", "Row"};
        for (int i = 0; i < names.length; i++) loc[i] = GL20.glGetAttribLocation(program, names[i]);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevBuf = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        vao = GL30.glGenVertexArrays();
        vbo = GL15.glGenBuffers();
        ibo = GL15.glGenBuffers();
        rowIdx = GL15.glGenBuffers();
        tbo = GL15.glGenBuffers();
        cmd = GL15.glGenBuffers();
        tboTex = GL11.glGenTextures();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, (long) verts * DirectPack.VERTEX_BYTES, GL15.GL_STATIC_DRAW);
        vboVerts = verts;
        GL30.glBindVertexArray(vao);
        pointVertices();
        rows(1024);
        quads(4096);
        GL30.glBindVertexArray(prevVao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevBuf);
    }

    /** The vertex attributes, from the vertex buffer (with the VAO bound). */
    private void pointVertices() {
        int s = DirectPack.VERTEX_BYTES;
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        if (loc[0] >= 0) { GL20.glEnableVertexAttribArray(loc[0]); GL20.glVertexAttribPointer(loc[0], 3, GL11.GL_FLOAT, false, s, 0); }
        if (loc[1] >= 0) { GL20.glEnableVertexAttribArray(loc[1]); GL20.glVertexAttribPointer(loc[1], 2, GL11.GL_FLOAT, false, s, 12); }
        if (loc[2] >= 0) { GL20.glEnableVertexAttribArray(loc[2]); GL20.glVertexAttribPointer(loc[2], 4, GL11.GL_UNSIGNED_BYTE, true, s, 20); }
        if (loc[3] >= 0) { GL20.glEnableVertexAttribArray(loc[3]); GL20.glVertexAttribPointer(loc[3], 3, GL11.GL_BYTE, true, s, 24); }
        if (loc[4] >= 0) { GL20.glEnableVertexAttribArray(loc[4]); GL30.glVertexAttribIPointer(loc[4], 1, GL11.GL_UNSIGNED_BYTE, s, 27); }
    }

    /** Room for {@code n} body rows: the Row attribute's 0..n-1 (with the VAO bound). */
    private void rows(int n) {
        IntBuffer ids = MemoryUtil.memAllocInt(n);
        for (int i = 0; i < n; i++) ids.put(i, i);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, rowIdx);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, ids, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(ids);
        if (loc[5] >= 0) {
            GL20.glEnableVertexAttribArray(loc[5]);
            GL30.glVertexAttribIPointer(loc[5], 1, GL11.GL_UNSIGNED_INT, 4, 0);
            GL33.glVertexAttribDivisor(loc[5], 1);
        }
        rowCap = n;
    }

    /** The shared index buffer: quads (0 1 2, 2 3 0) for models up to {@code q} quads (with the VAO bound). */
    private void quads(int q) {
        IntBuffer idx = MemoryUtil.memAllocInt(q * 6);
        for (int i = 0; i < q; i++) {
            int v = i * 4, o = i * 6;
            idx.put(o, v).put(o + 1, v + 1).put(o + 2, v + 2).put(o + 3, v + 2).put(o + 4, v + 3).put(o + 5, v);
        }
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, idx, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(idx);
        iboQuads = q;
    }

    /** Vertices the model buffer holds. */
    public int capacity() {
        return vboVerts;
    }

    /** Grows the model buffer to {@code verts}, keeping what it holds (one GPU-side copy). */
    public void grow(int verts) {
        if (verts <= vboVerts) return;
        int prevBuf = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int bigger = GL15.glGenBuffers();
        GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, bigger);
        GL15.glBufferData(GL31.GL_COPY_WRITE_BUFFER, (long) verts * DirectPack.VERTEX_BYTES, GL15.GL_STATIC_DRAW);
        GL15.glBindBuffer(GL31.GL_COPY_READ_BUFFER, vbo);
        GL31.glCopyBufferSubData(GL31.GL_COPY_READ_BUFFER, GL31.GL_COPY_WRITE_BUFFER, 0, 0, (long) vboVerts * DirectPack.VERTEX_BYTES);
        GL15.glBindBuffer(GL31.GL_COPY_READ_BUFFER, 0);
        GL15.glBindBuffer(GL31.GL_COPY_WRITE_BUFFER, 0);
        GL15.glDeleteBuffers(vbo);
        vbo = bigger;
        vboVerts = verts;
        GL30.glBindVertexArray(vao);
        pointVertices();
        GL30.glBindVertexArray(prevVao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevBuf);
        grown++;
    }

    /** Uploads one model's packed vertices ({@code bytes}, position to limit) at vertex {@code at}; {@code quads} its quads. */
    public void upload(int at, ByteBuffer bytes, int quads) {
        int prevBuf = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, (long) at * DirectPack.VERTEX_BYTES, bytes);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevBuf);
        uploaded += bytes.remaining();
        if (quads > iboQuads) {
            int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
            GL30.glBindVertexArray(vao);
            quads(Math.max(quads, iboQuads * 2));
            GL30.glBindVertexArray(prevVao);
        }
    }

    /**
     * Draws {@code n} bodies: rows {@code 0..n-1} of {@code rows} (floats, {@link DirectPack#ROW_FLOATS} each) and
     * commands {@code cmds} (5 ints each: count, 1, 0, base vertex, row). The bodies texture is bound to unit
     * {@code unit} (target GL_TEXTURE_BUFFER only; the unit's 2D binding is untouched) and the active unit restored.
     * The program must be in use with its uniforms and samplers set. Restores every binding it changed.
     */
    public void draw(FloatBuffer rows, IntBuffer cmds, int n, int unit) {
        if (n == 0) return;
        int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int prevBuf = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int prevActive = GL11.glGetInteger(GL13Compat.GL_ACTIVE_TEXTURE);
        GL30.glBindVertexArray(vao);
        if (n > rowCap) rows(Math.max(n, rowCap * 2));
        // Rows: orphan then fill (no wait on last frame's draw).
        long rowBytes = (long) n * DirectPack.ROW_FLOATS * 4;
        GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, tbo);
        if (rowBytes > tboBytes) tboBytes = (int) Math.max(rowBytes, tboBytes * 2L);
        GL15.glBufferData(GL31.GL_TEXTURE_BUFFER, tboBytes, GL15.GL_STREAM_DRAW);
        rows.limit(n * DirectPack.ROW_FLOATS).position(0);
        GL15.glBufferSubData(GL31.GL_TEXTURE_BUFFER, 0, rows);
        rows.clear();
        GL15.glBindBuffer(GL31.GL_TEXTURE_BUFFER, 0);
        GL13Compat.activeTexture(GL13Compat.GL_TEXTURE0 + unit);
        int prevTexBuf = GL11.glGetInteger(GL31.GL_TEXTURE_BINDING_BUFFER);
        GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, tboTex);
        GL31.glTexBuffer(GL31.GL_TEXTURE_BUFFER, GL30.GL_RGBA32F, tbo);
        // Commands.
        long cmdLen = (long) n * 20;
        GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, cmd);
        if (cmdLen > cmdBytes) cmdBytes = (int) Math.max(cmdLen, cmdBytes * 2L);
        GL15.glBufferData(GL40.GL_DRAW_INDIRECT_BUFFER, cmdBytes, GL15.GL_STREAM_DRAW);
        cmds.limit(n * 5).position(0);
        GL15.glBufferSubData(GL40.GL_DRAW_INDIRECT_BUFFER, 0, cmds);
        cmds.clear();
        GL43.glMultiDrawElementsIndirect(GL11.GL_TRIANGLES, GL11.GL_UNSIGNED_INT, 0, n, 20);
        GL15.glBindBuffer(GL40.GL_DRAW_INDIRECT_BUFFER, 0);
        GL11.glBindTexture(GL31.GL_TEXTURE_BUFFER, prevTexBuf);
        GL13Compat.activeTexture(prevActive);
        GL30.glBindVertexArray(prevVao);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevBuf);
    }

    /** Deletes every object. */
    public void delete() {
        if (vao == 0) return;
        GL30.glDeleteVertexArrays(vao);
        GL15.glDeleteBuffers(new int[]{vbo, ibo, rowIdx, tbo, cmd});
        GL11.glDeleteTextures(tboTex);
        vao = vbo = ibo = rowIdx = tbo = cmd = tboTex = 0;
        vboVerts = iboQuads = rowCap = tboBytes = cmdBytes = 0;
    }

    public boolean created() {
        return vao != 0;
    }

    /** glActiveTexture without importing GL13 twice over (it's all there is of it here). */
    static final class GL13Compat {
        static final int GL_TEXTURE0 = org.lwjgl.opengl.GL13.GL_TEXTURE0, GL_ACTIVE_TEXTURE = org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE;

        static void activeTexture(int t) {
            org.lwjgl.opengl.GL13.glActiveTexture(t);
        }
    }
}
