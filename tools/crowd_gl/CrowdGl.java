import com.jams.relicforge.client.crowd.direct.DirectGl;
import com.jams.relicforge.core.bake.BakeCache;
import com.jams.relicforge.core.bake.BakedBody;
import com.jams.relicforge.core.crowd.BodyEmitter;
import com.jams.relicforge.core.crowd.CrowdFrame;
import com.jams.relicforge.core.crowd.gpu.DirectPack;
import com.jams.relicforge.core.crowd.gpu.GpuMesh;
import com.jams.relicforge.core.crowd.gpu.ModelLedger;
import com.jams.relicforge.core.crowd.gpu.Palette;
import com.jams.relicforge.core.crowd.gpu.VertexArena;
import com.jams.relicforge.core.bake.BodyBaker;
import com.jams.relicforge.core.facsimile.BodyPool;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.*;
import org.lwjgl.system.MemoryUtil;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * Round 7c offline GL harness for the crowd's Direct path, under Xvfb + Mesa (llvmpipe): compiles the real
 * crowd_direct shaders (vanilla's includes inlined as Minecraft's preprocessor does), draws a crowd through the real
 * {@link DirectGl} and, for reference, the same bodies through the batched path's CPU emitter and vanilla's own
 * rendertype_entity_cutout_no_cull shader; diffs the two pictures, checks GL state before and after the draw, and times
 * the model uploads.
 *   java CrowdGl <bodies> <out dir> <vanilla shaders dir (assets/minecraft/shaders)>
 */
public final class CrowdGl {
    static final int W = 1280, H = 720;

    public static void main(String[] args) throws Exception {
        int n = Integer.parseInt(args[0]);
        Path out = Path.of(args[1]);
        Path mc = Path.of(args[2]);
        Files.createDirectories(out);
        if (!GLFW.glfwInit()) throw new IllegalStateException("glfwInit");
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MAJOR, 4);
        GLFW.glfwWindowHint(GLFW.GLFW_CONTEXT_VERSION_MINOR, 5);
        GLFW.glfwWindowHint(GLFW.GLFW_OPENGL_PROFILE, GLFW.GLFW_OPENGL_CORE_PROFILE);
        long win = GLFW.glfwCreateWindow(W, H, "crowd", 0, 0);
        if (win == 0) throw new IllegalStateException("no window");
        GLFW.glfwMakeContextCurrent(win);
        GL.createCapabilities();
        System.out.println("GL " + GL11.glGetString(GL11.GL_VERSION) + " / " + GL11.glGetString(GL11.GL_RENDERER));
        String why = DirectGl.unsupported();
        System.out.println("Direct supported here: " + (why == null ? "yes" : "no, " + why));

        // Framebuffer.
        int fbo = GL30.glGenFramebuffers(), col = GL11.glGenTextures(), dep = GL30.glGenRenderbuffers();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, col);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, W, H, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, dep);
        GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL30.GL_DEPTH_COMPONENT24, W, H);
        GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
        GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, col, 0);
        GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, dep);
        GL11.glViewport(0, 0, W, H);

        // Textures: the Facsimile atlas (unit 0), vanilla's overlay (1), a lightmap with a ramp (2).
        BufferedImage atlas = ImageIO.read(new File("src/main/resources/assets/relicforge/textures/entity/facsimile.png"));
        int atlasTex = texture(atlas.getWidth(), atlas.getHeight(), (x, y) -> atlas.getRGB(x, y));
        int overlayTex = texture(16, 16, (x, y) -> y < 8 ? 0xB2FF0000 : 0xFFFFFFFF);
        int lightTex = texture(16, 16, (x, y) -> {
            int r = 100 + x * 10, g = 100 + y * 10, b = 100 + (x + y) * 5;
            return 0xFF000000 | r << 16 | g << 8 | Math.min(255, b);
        });

        // Programs.
        int direct = program(mc, Path.of("src/main/resources/assets/relicforge/shaders/core/crowd_direct"), null);
        int vanilla = program(mc, mc.resolve("core/rendertype_entity_cutout_no_cull"),
                new String[]{"Position", "Color", "UV0", "UV1", "UV2", "Normal"});

        // The crowd: CrowdBench's scene (half in front, 3..96 blocks), settled.
        BodyPool pool = CrowdBench.pool();
        BakeCache cache = new BakeCache(512, pool, 2);
        CrowdFrame f = new CrowdFrame();
        f.cache(cache);
        f.farCells = false;
        f.gpu = true;
        Random r = new Random(1);
        double[] ang = new double[n], dist = new double[n], head = new double[n], speed = new double[n];
        for (int i = 0; i < n; i++) {
            int s = f.bodies.add(i + 1, 5.5f);
            f.bodies.seed[s] = CrowdBench.KINDS[i % CrowdBench.KINDS.length].stamp(1000 + i);
            f.bodies.hasSeed[s] = true;
            f.bodies.seenAt[s] = 1000;
            f.bodies.state[s] = (byte) (i % 3 == 0 ? 1 : 0);
            if (i % 4 == 1) f.bodies.lost[s] = i % 8 == 1 ? com.jams.relicforge.core.horde.AgentEvents.LOST_ARM_R
                    : com.jams.relicforge.core.horde.AgentEvents.LOST_HEAD;
            ang[i] = (r.nextDouble() - 0.5) * 1.2;
            dist[i] = 6 + 42 * Math.pow(r.nextDouble(), 1.3);
            head[i] = r.nextDouble() * Math.PI * 2;
            speed[i] = r.nextInt(4) == 0 ? 0 : 0.04 + r.nextDouble() * 0.16;
        }
        // Camera at the origin, eye 65, looking +x, tilted 8 degrees down.
        double pitch = Math.toRadians(8);
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        // view: world (x fwd) -> camera (-z fwd): rows of a 3x4 row-major matrix.
        float[] view = {0, 0, 1, 0,
                sp, cp, 0, 0,
                -cp, sp, 0, 0};
        float[] normal = {0, 0, 1, sp, cp, 0, -cp, sp, 0};
        float[] clip = CrowdBench.clip(view);
        f.frustum.set(clip);
        BodyEmitter e = new BodyEmitter();
        e.view(view, normal);
        float[] proj = projection();

        // Direct side (as client/crowd/direct/DirectBackend, without the Minecraft parts).
        DirectGl gl = new DirectGl();
        gl.create(1 << 20, direct);
        VertexArena arena = new VertexArena(1 << 20);
        ModelLedger ledger = ModelLedger.direct();
        FloatBuffer rows = MemoryUtil.memAllocFloat(4096 * DirectPack.ROW_FLOATS);
        IntBuffer cmds = MemoryUtil.memAllocInt(4096 * 5);
        ByteBuffer staging = ByteBuffer.allocateDirect(64 << 20).order(ByteOrder.nativeOrder());
        ByteBuffer ref = ByteBuffer.allocateDirect(256 << 20).order(ByteOrder.nativeOrder());
        ByteBuffer extra = ByteBuffer.allocateDirect(16 << 20).order(ByteOrder.nativeOrder());
        int[] extraVerts = new int[1];
        int light = (12 << 4) | (15 << 4) << 16, overlay = 10 << 16;
        float[] palette = new float[Palette.FLOATS];
        int[] at = new int[1 << 16];
        long[] up = new long[3];   // bytes, ns, models
        long[] perFrameMax = new long[1];
        int[] nRows = new int[1];
        int[] refVerts = new int[1];
        boolean[] capture = new boolean[1];
        BodyEmitter.VertexSink refSink = (x, y, z, rr, g, b, a, u, v, ov, lt, nx, ny, nz) -> {
            ref.putFloat(x).putFloat(y).putFloat(z);
            ref.put((byte) (rr * 255)).put((byte) (g * 255)).put((byte) (b * 255)).put((byte) (a * 255));
            ref.putFloat(u).putFloat(v);
            ref.putShort((short) (ov & 0xFFFF)).putShort((short) (ov >>> 16));
            ref.putShort((short) (lt & 0xFFFF)).putShort((short) (lt >>> 16));
            ref.put((byte) (nx * 127)).put((byte) (ny * 127)).put((byte) (nz * 127)).put((byte) 0);
            refVerts[0]++;
        };
        BodyEmitter.VertexSink extraSink = (x, y, z, rr, g, b, a, u, v, ov, lt, nx, ny, nz) -> {
            extra.putFloat(x).putFloat(y).putFloat(z);
            extra.put((byte) (rr * 255)).put((byte) (g * 255)).put((byte) (b * 255)).put((byte) (a * 255));
            extra.putFloat(u).putFloat(v);
            extra.putShort((short) (ov & 0xFFFF)).putShort((short) (ov >>> 16));
            extra.putShort((short) (lt & 0xFFFF)).putShort((short) (lt >>> 16));
            extra.put((byte) (nx * 127)).put((byte) (ny * 127)).put((byte) (nz * 127)).put((byte) 0);
            extraVerts[0]++;
        };
        long[] frameUp = new long[1];
        CrowdFrame.Draw draw = new CrowdFrame.Draw() {
            @Override
            public void body(BakedBody body, int tier, float[] world, double x, double y, double z, float yaw, int lt,
                             int ov, float alpha, float mask, int lost) {
                if (capture[0]) e.body(refSink, body, tier, world, x, y, z, yaw, light, overlay, alpha, lost, false, true);
                int mt = ModelLedger.modelTier(body, tier);
                int v = GpuMesh.vertices(body, mt);
                int h = ledger.use(f.drawingId, mt, BodyEmitter.meshes(body, mt), body, v);
                if (h < 0) {
                    if (capture[0]) throw new IllegalStateException("a body still waits for its model on the captured frame");
                    return;
                }
                if (ledger.payload(h) == null) {
                    int a = arena.alloc(v);
                    if (a < 0) throw new IllegalStateException("arena full");
                    staging.clear();
                    int k = DirectPack.writeModel(body, mt, staging);
                    staging.flip();
                    long t0 = System.nanoTime();
                    gl.upload(a, staging, k / 4);
                    up[1] += System.nanoTime() - t0;
                    up[0] += (long) v * DirectPack.VERTEX_BYTES;
                    frameUp[0] += (long) v * DirectPack.VERTEX_BYTES;
                    up[2]++;
                    at[h] = a;
                    ledger.payload(h, new int[]{a, v});
                }
                int[] m = (int[]) ledger.payload(h);
                if (capture[0] && (lost & ~BodyEmitter.NO_STUMP) != 0)
                    e.extras(extraSink, body, tier, world, x, y, z, yaw, light, overlay, alpha, lost);
                Palette.compute(body, world, x, y, z, yaw, palette);
                double my = y + body.height * 0.5;
                DirectPack.writeRow(rows, nRows[0], palette, body.parts, (float) x, (float) my, (float) z,
                        BodyBaker.liftScale(Math.sqrt(x * x + my * my + z * z)), Palette.hiddenMask(body, lost), 0,
                        CrowdFrame.maskAlpha(mask) / 255f, light, overlay);
                int c = nRows[0] * 5;
                cmds.put(c, m[1] / 4 * 6).put(c + 1, 1).put(c + 2, 0).put(c + 3, m[0]).put(c + 4, nRows[0]);
                nRows[0]++;
            }

            @Override
            public void wounds(int[] pos, int[] aux, int off, int nn) {
                e.decals(pos, aux, off, nn);
            }
        };
        CrowdFrame.Light lightFn = (x, y, z) -> light;
        java.util.concurrent.Executor now = Runnable::run;
        long tick = 1000;
        float t = tick;
        int frames = 900;
        for (int i = 0; i < frames; i++) {
            t += 1 / 3f;
            if ((long) t != tick) { tick = (long) t; CrowdBench.feed(f, tick, n, ang, dist, head, speed); }
            cache.pump(now);
            capture[0] = i == frames - 1;
            nRows[0] = 0;
            refVerts[0] = 0;
            ref.clear();
            extra.clear();
            extraVerts[0] = 0;
            frameUp[0] = 0;
            ledger.begin(i);
            f.frame(tick, t, 0, 65, 0, false, false, draw, lightFn);
            int k = ledger.end();
            for (int q = 0; q < k; q++) {
                int[] m = (int[]) ledger.payload(ledger.doomed(q));
                if (m != null) arena.free(m[0], m[1]);
            }
            ledger.release();
            if (i > 300) perFrameMax[0] = Math.max(perFrameMax[0], frameUp[0]);
        }
        System.out.printf("bodies drawn %d; models %d, uploads %.1f MB total in %.1f ms (%.2f ms/MB), most in one frame after settling %.0f KB%n",
                nRows[0], up[2], up[0] / 1e6, up[1] / 1e6, up[1] / 1e6 / Math.max(1e-9, up[0] / 1e6), perFrameMax[0] / 1024.0);

        // Reference: the batched path's vertices through vanilla's own shader.
        int refVao = entityVao(ref, refVerts[0]), quads = refVerts[0] / 4;
        int extraVao = entityVao(extra, extraVerts[0]), extraQuads = extraVerts[0] / 4;
        System.out.printf("bodies with a lost part: their caps drawn the batched way, %d quads%n", extraQuads);

        // Light directions in view space, as Lighting.setupLevel gives them with the camera's turn.
        float[] l0 = viewDir(view, 0.2f, 1f, -0.7f), l1 = viewDir(view, -0.2f, 1f, 0.7f);
        float[] identity = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        float[] view4 = {view[0], view[4], view[8], 0, view[1], view[5], view[9], 0, view[2], view[6], view[10], 0, 0, 0, 0, 1};
        // Inverse of the view's rotation (its transpose), column-major 3x3.
        float[] iview = {view[0], view[1], view[2], view[4], view[5], view[6], view[8], view[9], view[10]};

        GL11.glEnable(GL11.GL_DEPTH_TEST);
        GL11.glDepthFunc(GL11.GL_LEQUAL);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_BLEND);
        bindTextures(atlasTex, overlayTex, lightTex);

        // 1) reference.
        clear();
        GL20.glUseProgram(vanilla);
        common(vanilla, proj, l0, l1);
        GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(vanilla, "ModelViewMat"), false, identity);
        GL20.glUniformMatrix3fv(GL20.glGetUniformLocation(vanilla, "IViewRotMat"), false, iview);
        GL30.glBindVertexArray(refVao);
        GL11.glDrawElements(GL11.GL_TRIANGLES, quads * 6, GL11.GL_UNSIGNED_INT, 0);
        GL30.glBindVertexArray(0);
        int[] a = read();
        save(a, out.resolve("cpu-vanilla.png"));

        // 2) Direct.
        clear();
        GL20.glUseProgram(direct);
        common(direct, proj, l0, l1);
        GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(direct, "ModelViewMat"), false, identity);
        GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(direct, "ViewMat"), false, view4);
        GL20.glUniform1i(GL20.glGetUniformLocation(direct, "Bodies"), 7);
        int[] before = state();
        while (GL11.glGetError() != 0) { }
        long d0 = System.nanoTime();
        gl.draw(rows, cmds, nRows[0], 7);
        long d1 = System.nanoTime();
        int err = GL11.glGetError();
        int[] after = state();
        GL11.glFinish();
        // The caps the real backend hands to the batched path, with vanilla's shader.
        GL20.glUseProgram(vanilla);
        GL30.glBindVertexArray(extraVao);
        GL11.glDrawElements(GL11.GL_TRIANGLES, extraQuads * 6, GL11.GL_UNSIGNED_INT, 0);
        GL30.glBindVertexArray(0);
        int[] b = read();
        save(b, out.resolve("direct.png"));
        System.out.printf("Direct draw: %d bodies in one multi-draw, %.3f ms to submit; GL error after: %s%n", nRows[0],
                (d1 - d0) / 1e6, err == 0 ? "none" : "0x" + Integer.toHexString(err));
        String[] names = {"VAO", "ARRAY_BUFFER", "ACTIVE_TEXTURE", "unit 0 2D", "unit 7 2D", "unit 7 buffer", "program", "DRAW_INDIRECT", "ELEMENT_ARRAY"};
        boolean same = true;
        for (int i = 0; i < before.length; i++) {
            if (before[i] != after[i]) {
                same = false;
                System.out.printf("  GL state changed: %s %d -> %d%n", names[i], before[i], after[i]);
            }
        }
        System.out.println("GL state the same before and after the draw: " + (same ? "yes" : "NO"));

        // Diff.
        int covA = 0, covB = 0, diff = 0, big = 0;
        int[] d = new int[W * H];
        for (int i = 0; i < W * H; i++) {
            boolean inA = (a[i] & 0xFFFFFF) != 0x203040, inB = (b[i] & 0xFFFFFF) != 0x203040;
            if (inA) covA++;
            if (inB) covB++;
            int m = 0;
            for (int s = 0; s < 24; s += 8) m = Math.max(m, Math.abs((a[i] >> s & 255) - (b[i] >> s & 255)));
            if (m > 6) diff++;
            if (m > 40) big++;
            int lum = ((a[i] >> 16 & 255) + (a[i] >> 8 & 255) + (a[i] & 255)) / 12;
            d[i] = m > 6 ? 0xFFFF0000 : 0xFF000000 | lum * 0x010101;
        }
        save(d, out.resolve("diff.png"));
        System.out.printf("pixels covered: CPU %d, Direct %d; differing (>6/255) %d = %.3f%% of the covered, of which >40/255 %d%n",
                covA, covB, diff, 100.0 * diff / Math.max(1, covA), big);
        gl.delete();
        GLFW.glfwDestroyWindow(win);
        GLFW.glfwTerminate();
    }

    interface Px { int argb(int x, int y); }

    /** A VAO over 36-byte entity vertices (vanilla's NEW_ENTITY layout), quads as triangles. */
    static int entityVao(ByteBuffer data, int verts) {
        int vao = GL30.glGenVertexArrays(), vbo = GL15.glGenBuffers(), ibo = GL15.glGenBuffers();
        GL30.glBindVertexArray(vao);
        data.flip();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data, GL15.GL_STATIC_DRAW);
        GL20.glEnableVertexAttribArray(0); GL20.glVertexAttribPointer(0, 3, GL11.GL_FLOAT, false, 36, 0);
        GL20.glEnableVertexAttribArray(1); GL20.glVertexAttribPointer(1, 4, GL11.GL_UNSIGNED_BYTE, true, 36, 12);
        GL20.glEnableVertexAttribArray(2); GL20.glVertexAttribPointer(2, 2, GL11.GL_FLOAT, false, 36, 16);
        GL20.glEnableVertexAttribArray(3); GL30.glVertexAttribIPointer(3, 2, GL11.GL_SHORT, 36, 24);
        GL20.glEnableVertexAttribArray(4); GL30.glVertexAttribIPointer(4, 2, GL11.GL_SHORT, 36, 28);
        GL20.glEnableVertexAttribArray(5); GL20.glVertexAttribPointer(5, 3, GL11.GL_BYTE, true, 36, 32);
        int quads = verts / 4;
        IntBuffer idx = MemoryUtil.memAllocInt(Math.max(6, quads * 6));
        for (int q = 0; q < quads; q++) {
            int v = q * 4;
            idx.put(q * 6, v).put(q * 6 + 1, v + 1).put(q * 6 + 2, v + 2).put(q * 6 + 3, v + 2).put(q * 6 + 4, v + 3).put(q * 6 + 5, v);
        }
        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, idx, GL15.GL_STATIC_DRAW);
        MemoryUtil.memFree(idx);
        GL30.glBindVertexArray(0);
        return vao;
    }

    static int texture(int w, int h, Px px) {
        ByteBuffer b = MemoryUtil.memAlloc(w * h * 4);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c = px.argb(x, y), o = (y * w + x) * 4;
                b.put(o, (byte) (c >> 16)).put(o + 1, (byte) (c >> 8)).put(o + 2, (byte) c).put(o + 3, (byte) (c >>> 24));
            }
        int t = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, t);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
        MemoryUtil.memFree(b);
        return t;
    }

    static void bindTextures(int atlas, int overlay, int light) {
        GL13.glActiveTexture(GL13.GL_TEXTURE0); GL11.glBindTexture(GL11.GL_TEXTURE_2D, atlas);
        GL13.glActiveTexture(GL13.GL_TEXTURE1); GL11.glBindTexture(GL11.GL_TEXTURE_2D, overlay);
        GL13.glActiveTexture(GL13.GL_TEXTURE2); GL11.glBindTexture(GL11.GL_TEXTURE_2D, light);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
    }

    static void common(int p, float[] proj, float[] l0, float[] l1) {
        GL20.glUniformMatrix4fv(GL20.glGetUniformLocation(p, "ProjMat"), false, proj);
        GL20.glUniform4f(GL20.glGetUniformLocation(p, "ColorModulator"), 1, 1, 1, 1);
        GL20.glUniform3f(GL20.glGetUniformLocation(p, "Light0_Direction"), l0[0], l0[1], l0[2]);
        GL20.glUniform3f(GL20.glGetUniformLocation(p, "Light1_Direction"), l1[0], l1[1], l1[2]);
        GL20.glUniform1f(GL20.glGetUniformLocation(p, "FogStart"), 30);
        GL20.glUniform1f(GL20.glGetUniformLocation(p, "FogEnd"), 60);
        GL20.glUniform4f(GL20.glGetUniformLocation(p, "FogColor"), 0.6f, 0.7f, 0.9f, 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(p, "FogShape"), 1);
        for (int i = 0; i < 3; i++) GL20.glUniform1i(GL20.glGetUniformLocation(p, "Sampler" + i), i);
    }

    static float[] viewDir(float[] v, float x, float y, float z) {
        float l = (float) Math.sqrt(x * x + y * y + z * z);
        x /= l; y /= l; z /= l;
        return new float[]{v[0] * x + v[1] * y + v[2] * z, v[4] * x + v[5] * y + v[6] * z, v[8] * x + v[9] * y + v[10] * z};
    }

    static float[] projection() {
        float near = 0.05f, far = 512, fy = (float) (1 / Math.tan(Math.toRadians(35))), aspect = W / (float) H;
        return new float[]{fy / aspect, 0, 0, 0, 0, fy, 0, 0, 0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0};
    }

    static int[] state() {
        int[] s = new int[9];
        s[0] = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        s[1] = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        s[2] = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        s[3] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE7);
        s[4] = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        s[5] = GL11.glGetInteger(GL31.GL_TEXTURE_BINDING_BUFFER);
        GL13.glActiveTexture(s[2]);
        s[6] = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        s[7] = GL11.glGetInteger(GL40.GL_DRAW_INDIRECT_BUFFER_BINDING);
        s[8] = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
        return s;
    }

    static void clear() {
        GL11.glClearColor(0x20 / 255f, 0x30 / 255f, 0x40 / 255f, 1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
    }

    static int[] read() {
        ByteBuffer px = MemoryUtil.memAlloc(W * H * 4);
        GL11.glReadPixels(0, 0, W, H, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, px);
        int[] o = new int[W * H];
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                int i = ((H - 1 - y) * W + x) * 4;
                o[y * W + x] = 0xFF000000 | (px.get(i) & 255) << 16 | (px.get(i + 1) & 255) << 8 | (px.get(i + 2) & 255);
            }
        MemoryUtil.memFree(px);
        return o;
    }

    static void save(int[] px, Path p) throws Exception {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        img.setRGB(0, 0, W, H, px, 0, W);
        ImageIO.write(img, "png", p.toFile());
    }

    /** Compiles {@code base}.vsh/.fsh with vanilla's #moj_import includes inlined; binds attributes by name order if given. */
    static int program(Path mc, Path base, String[] attrs) throws Exception {
        int p = GL20.glCreateProgram();
        for (String ext : new String[]{"vsh", "fsh"}) {
            String src = Files.readString(Path.of(base + "." + ext));
            src = inline(mc, src);
            int s = GL20.glCreateShader(ext.equals("vsh") ? GL20.GL_VERTEX_SHADER : GL20.GL_FRAGMENT_SHADER);
            GL20.glShaderSource(s, src);
            GL20.glCompileShader(s);
            if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(base + "." + ext + ": " + GL20.glGetShaderInfoLog(s));
            GL20.glAttachShader(p, s);
        }
        if (attrs != null) for (int i = 0; i < attrs.length; i++) GL20.glBindAttribLocation(p, i, attrs[i]);
        GL20.glLinkProgram(p);
        if (GL20.glGetProgrami(p, GL20.GL_LINK_STATUS) == 0) throw new IllegalStateException(base + ": " + GL20.glGetProgramInfoLog(p));
        System.out.println("compiled and linked " + base.getFileName());
        return p;
    }

    static String inline(Path mc, String src) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (String line : src.split("\n")) {
            String tr = line.trim();
            if (tr.startsWith("#moj_import")) {
                String name = tr.substring(tr.indexOf('<') + 1, tr.indexOf('>'));
                for (String l2 : Files.readString(mc.resolve("include").resolve(name)).split("\n"))
                    if (!l2.trim().startsWith("#version")) sb.append(l2).append('\n');
            } else sb.append(line).append('\n');
        }
        return sb.toString();
    }
}
