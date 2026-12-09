package com.example.sculkvision;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Сонар скалк-зрения.
 *
 * <p>От источника звука по воздуху расходится волна (обход в ширину по клеткам).
 * Каждая стена, пол или потолок, до которых волна добралась, на мгновение
 * подсвечиваются. Поэтому за глухой стеной становится видна геометрия комнаты,
 * в которой кто-то шумит: контур пола, стен и потолка проявляется прямо сквозь
 * блоки.
 *
 * <p>Всё считается и рисуется на клиенте: на сервере ничего не нужно.
 * Поверхности рисуются поверх кадра (в HUD), поэтому их не скрывают стены
 * и на них не влияет экранный шейдер.
 */
public final class SonarWaves {
    /** Сколько миллисекунд подсвечивается уже достигнутая поверхность. */
    private static final long FADE_MS = 400L;
    /** Минимальный интервал между волнами, чтобы шаги не спамили. */
    private static final long MIN_EMIT_MS = 180L;
    /** Сколько волн может существовать одновременно. */
    private static final int MAX_WAVES = 6;
    /** Сколько волн от существ добавляет один залп эха. */
    private static final int MAX_BURST = 4;
    /** Ограничение обхода: защита от лагов в открытом поле. */
    private static final int MAX_CELLS = 6000;
    private static final int MAX_FACES = 3000;
    /** Сколько граней максимум рисуем за кадр. */
    private static final int MAX_DRAWN = 1600;
    /** Кэш обхода: шаги подряд идут из почти одной точки. */
    private static final long CACHE_MS = 1000L;
    private static final double CACHE_RADIUS_SQ = 16.0;
    /** Насколько выносим грань из блока, чтобы она не мерцала. */
    private static final double FACE_EPS = 0.004;
    /** Толщина светящейся рамки грани (в долях стороны). */
    private static final float BORDER = 0.07f;
    /** Прозрачность заливки и рамки (0-255). */
    private static final int FILL_ALPHA = 26;
    private static final int EDGE_ALPHA = 150;
    /** Цвет волны — бирюзовый скалк. */
    private static final int RED = 74;
    private static final int GREEN = 236;
    private static final int BLUE = 214;

    private static final Direction[] DIRECTIONS = Direction.values();
    private static final float[][] NORMAL = new float[6][];
    private static final float[][] U_AXIS = new float[6][];
    private static final float[][] V_AXIS = new float[6][];

    static {
        // Оси граней привязаны к ordinal(), а не к порядку перечисления.
        NORMAL[Direction.DOWN.ordinal()] = new float[]{0.0f, -1.0f, 0.0f};
        NORMAL[Direction.UP.ordinal()] = new float[]{0.0f, 1.0f, 0.0f};
        NORMAL[Direction.NORTH.ordinal()] = new float[]{0.0f, 0.0f, -1.0f};
        NORMAL[Direction.SOUTH.ordinal()] = new float[]{0.0f, 0.0f, 1.0f};
        NORMAL[Direction.WEST.ordinal()] = new float[]{-1.0f, 0.0f, 0.0f};
        NORMAL[Direction.EAST.ordinal()] = new float[]{1.0f, 0.0f, 0.0f};

        U_AXIS[Direction.DOWN.ordinal()] = new float[]{1.0f, 0.0f, 0.0f};
        U_AXIS[Direction.UP.ordinal()] = new float[]{1.0f, 0.0f, 0.0f};
        U_AXIS[Direction.NORTH.ordinal()] = new float[]{1.0f, 0.0f, 0.0f};
        U_AXIS[Direction.SOUTH.ordinal()] = new float[]{-1.0f, 0.0f, 0.0f};
        U_AXIS[Direction.WEST.ordinal()] = new float[]{0.0f, 0.0f, -1.0f};
        U_AXIS[Direction.EAST.ordinal()] = new float[]{0.0f, 0.0f, 1.0f};

        V_AXIS[Direction.DOWN.ordinal()] = new float[]{0.0f, 0.0f, 1.0f};
        V_AXIS[Direction.UP.ordinal()] = new float[]{0.0f, 0.0f, 1.0f};
        V_AXIS[Direction.NORTH.ordinal()] = new float[]{0.0f, 1.0f, 0.0f};
        V_AXIS[Direction.SOUTH.ordinal()] = new float[]{0.0f, 1.0f, 0.0f};
        V_AXIS[Direction.WEST.ordinal()] = new float[]{0.0f, 1.0f, 0.0f};
        V_AXIS[Direction.EAST.ordinal()] = new float[]{0.0f, 1.0f, 0.0f};
    }

    private static final List<Wave> WAVES = new ArrayList<>();
    private static final Vector4f PROJECTED = new Vector4f();
    private static final BlockPos.Mutable CURSOR = new BlockPos.Mutable();

    private static long lastEmitMs = 0L;
    private static ClientWorld lastWorld = null;
    /** Небольшой кэш обходов: существа рядом делят один и тот же обход. */
    private static final Cache[] CACHES = new Cache[8];
    private static int cacheIndex = 0;
    private static Matrix4f viewProjection = null;
    /** Позиция камеры того кадра, для которого снята матрица. */
    private static double camX = 0.0;
    private static double camY = 0.0;
    private static double camZ = 0.0;

    private SonarWaves() {
    }

    /**
     * Запустить волну от точки, где прозвучал звук.
     *
     * @param force {@code true} — разовый «пинг» (эхо или запуск способности),
     *              который работает и без активного сонара.
     */
    public static void emit(ClientWorld world, double x, double y, double z, boolean force) {
        if (!SculkVisionSettings.sonarEnabled || world == null) {
            return;
        }
        // Обычные звуки проявляют округу только во время способности «Сонар».
        if (!force && !SculkVisionClient.isSonarActive()) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) {
            return;
        }
        if (mc.player.squaredDistanceTo(x, y, z) > SculkVisionClient.RANGE * SculkVisionClient.RANGE) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastEmitMs < MIN_EMIT_MS) {
            return;
        }
        lastEmitMs = now;
        spawnWave(world, x, y, z, now);
    }

    /**
     * Разовый залп волн от существ, найденных эхом. Вызывается ровно один раз
     * на нажатие R — волны расходятся и гаснут, повторных испусканий нет.
     */
    public static void emitBurst(ClientWorld world, List<Vec3d> points) {
        if (!SculkVisionSettings.sonarEnabled || world == null || points.isEmpty()) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null) {
            return;
        }
        long now = System.currentTimeMillis();
        lastEmitMs = now;
        int made = 0;
        for (Vec3d p : points) {
            if (made >= MAX_BURST) {
                break;
            }
            if (mc.player.squaredDistanceTo(p) > SculkVisionClient.RANGE * SculkVisionClient.RANGE) {
                continue;
            }
            if (spawnWave(world, p.x, p.y, p.z, now)) {
                made++;
            }
        }
    }

    /** Создать одну волну из точки: обход (или кэш) плюс запись в список активных. */
    private static boolean spawnWave(ClientWorld world, double x, double y, double z, long now) {
        if (world != lastWorld) {
            WAVES.clear();
            Arrays.fill(CACHES, null);
            cacheIndex = 0;
            viewProjection = null;
            lastWorld = world;
        }

        FaceSet faces = facesFor(world, x, y, z, now);
        if (faces == null || faces.size == 0) {
            return false;
        }

        float speed = MathHelper.clamp(SculkVisionSettings.sonarSpeed, 4, 40);
        while (WAVES.size() >= MAX_WAVES) {
            WAVES.remove(0);
        }
        WAVES.add(new Wave(now, faces, speed));
        return true;
    }

    /** Готовый обход комнаты: берём из кэша, если точка почти та же. */
    private static FaceSet facesFor(ClientWorld world, double x, double y, double z, long now) {
        for (Cache c : CACHES) {
            if (c != null && now - c.timeMs <= CACHE_MS
                    && squared(c.x - x, c.y - y, c.z - z) <= CACHE_RADIUS_SQ) {
                // Шаги подряд звучат из почти одной точки — не пересчитываем комнату.
                return c.faces;
            }
        }
        FaceSet faces = build(world, x, y, z);
        if (faces == null || faces.size == 0) {
            return null;
        }
        CACHES[cacheIndex] = new Cache(x, y, z, now, faces);
        cacheIndex = (cacheIndex + 1) % CACHES.length;
        return faces;
    }

    /**
     * Запомнить матрицы кадра: по ним грани проецируются на экран.
     *
     * <p>Важно: на этом этапе в стеке матриц уже лежит только поворот камеры,
     * а сдвиг мира не применён. Поэтому вершины нужно подавать относительно
     * камеры — ровно так же, как это делает ванильный рендер и тестмод Fabric.
     */
    public static void capture(WorldRenderContext context) {
        if (WAVES.isEmpty()) {
            return;
        }
        Matrix4f projection = context.projectionMatrix();
        if (projection == null || context.matrixStack() == null || context.camera() == null) {
            return;
        }
        Matrix4f view = context.matrixStack().peek().getPositionMatrix();
        Matrix4f result = new Matrix4f(projection);
        result.mul(view);
        viewProjection = result;
        Vec3d pos = context.camera().getPos();
        camX = pos.x;
        camY = pos.y;
        camZ = pos.z;
    }

    /** Нарисовать активные волны поверх кадра. */
    public static void render(DrawContext context) {
        if (WAVES.isEmpty() || viewProjection == null) {
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) {
            return;
        }

        long now = System.currentTimeMillis();
        for (int i = WAVES.size() - 1; i >= 0; i--) {
            Wave wave = WAVES.get(i);
            if (now - wave.startMs > wave.lifeMs) {
                WAVES.remove(i);
            }
        }
        if (WAVES.isEmpty()) {
            viewProjection = null;
            return;
        }

        int width = mc.getWindow().getScaledWidth();
        int height = mc.getWindow().getScaledHeight();
        if (width <= 0 || height <= 0) {
            return;
        }

        Matrix4f gui = context.getMatrices().peek().getPositionMatrix();
        VertexConsumerProvider.Immediate consumers = context.getVertexConsumers();
        VertexConsumer buffer = consumers.getBuffer(RenderLayer.getGui());

        // 4 внешних угла + 4 внутренних (x, y подряд).
        float[] points = new float[16];
        // Делим лимит между волнами, иначе первая съест весь бюджет.
        int perWave = Math.max(150, MAX_DRAWN / Math.max(1, WAVES.size()));

        for (int w = WAVES.size() - 1; w >= 0; w--) {
            Wave wave = WAVES.get(w);
            float elapsed = now - wave.startMs;
            FaceSet faces = wave.faces;
            int drawnThisWave = 0;
            for (int i = 0; i < faces.size; i++) {
                if (drawnThisWave >= perWave) {
                    break;
                }
                float arrival = faces.dist[i] / wave.speed * 1000.0f;
                float age = elapsed - arrival;
                if (age < 0.0f || age > FADE_MS) {
                    continue;
                }
                float fade = 1.0f - age / (float) FADE_MS;
                // Мягкое появление: волна не «щёлкает», а проявляется.
                float pop = Math.min(1.0f, age / 60.0f);
                float alpha = fade * pop;
                if (alpha <= 0.02f) {
                    continue;
                }
                if (!projectFace(faces.x[i], faces.y[i], faces.z[i], faces.dir[i], width, height, points)) {
                    continue;
                }
                drawFace(buffer, gui, points, alpha);
                drawnThisWave++;
            }
        }
        consumers.draw();
    }

    /** Полный обход воздуха от источника звука и сбор освещённых граней. */
    private static FaceSet build(ClientWorld world, double sx, double sy, double sz) {
        int radius = MathHelper.clamp(SculkVisionSettings.sonarRadius, 4, 24);
        int ox = MathHelper.floor(sx);
        int oy = MathHelper.floor(sy);
        int oz = MathHelper.floor(sz);

        Set<Long> visited = new HashSet<>();
        ArrayDeque<Long> queue = new ArrayDeque<>();

        if (isOpaque(world, ox, oy, oz)) {
            // Звук внутри блока (например, стук по стене): стартуем со всех
            // соседних воздушных клеток, чтобы волна пошла в обе стороны.
            boolean found = false;
            for (Direction dir : DIRECTIONS) {
                int dx = dir.getOffsetX();
                int dy = dir.getOffsetY();
                int dz = dir.getOffsetZ();
                if (!isOpaque(world, ox + dx, oy + dy, oz + dz)) {
                    visited.add(packCell(dx, dy, dz));
                    queue.add(packEntry(dx, dy, dz, 1));
                    found = true;
                }
            }
            if (!found) {
                return null;
            }
        } else {
            visited.add(packCell(0, 0, 0));
            queue.add(packEntry(0, 0, 0, 0));
        }

        FaceSet faces = new FaceSet();
        Set<Long> faceKeys = new HashSet<>();
        int radiusSq = radius * radius;
        int faceRadiusSq = (radius + 1) * (radius + 1);
        int cells = 0;

        while (!queue.isEmpty() && cells < MAX_CELLS && faces.size < MAX_FACES) {
            long entry = queue.poll();
            int dist = (int) (entry & 63L);
            long cell = entry >>> 6;
            int dx = (int) ((cell >> 12) & 63L) - 32;
            int dy = (int) ((cell >> 6) & 63L) - 32;
            int dz = (int) (cell & 63L) - 32;
            cells++;

            int wx = ox + dx;
            int wy = oy + dy;
            int wz = oz + dz;

            for (Direction dir : DIRECTIONS) {
                int ndx = dx + dir.getOffsetX();
                int ndy = dy + dir.getOffsetY();
                int ndz = dz + dir.getOffsetZ();
                int d2 = ndx * ndx + ndy * ndy + ndz * ndz;
                if (d2 > faceRadiusSq) {
                    continue;
                }

                int nx = wx + dir.getOffsetX();
                int ny = wy + dir.getOffsetY();
                int nz = wz + dir.getOffsetZ();
                BlockState state = blockAt(world, nx, ny, nz);

                if (state.isOpaqueFullCube(world, CURSOR)) {
                    // Грань смотрит в ту сторону, откуда пришла волна.
                    int faceDir = dir.getOpposite().ordinal();
                    if (faceKeys.add(packFace(nx, ny, nz, faceDir))) {
                        faces.add(nx, ny, nz, faceDir, dist + 1.0f);
                    }
                } else if (d2 <= radiusSq) {
                    long key = packCell(ndx, ndy, ndz);
                    if (visited.add(key)) {
                        queue.add(packEntry(ndx, ndy, ndz, Math.min(dist + 1, 63)));
                    }
                }
            }
        }

        return faces.size == 0 ? null : faces;
    }

    private static BlockState blockAt(ClientWorld world, int x, int y, int z) {
        CURSOR.set(x, y, z);
        return world.getBlockState(CURSOR);
    }

    private static boolean isOpaque(ClientWorld world, int x, int y, int z) {
        return blockAt(world, x, y, z).isOpaqueFullCube(world, CURSOR);
    }

    private static boolean projectFace(int bx, int by, int bz, int dir, int width, int height, float[] out) {
        float[] n = NORMAL[dir];
        float[] u = U_AXIS[dir];
        float[] v = V_AXIS[dir];

        double cx = bx + 0.5 + n[0] * (0.5 + FACE_EPS);
        double cy = by + 0.5 + n[1] * (0.5 + FACE_EPS);
        double cz = bz + 0.5 + n[2] * (0.5 + FACE_EPS);
        float inset = 1.0f - 2.0f * BORDER;

        for (int i = 0; i < 4; i++) {
            float su = (i == 0 || i == 3) ? -0.5f : 0.5f;
            float sv = i < 2 ? -0.5f : 0.5f;
            if (!project(cx + u[0] * su + v[0] * sv,
                    cy + u[1] * su + v[1] * sv,
                    cz + u[2] * su + v[2] * sv, width, height, out, i)) {
                return false;
            }
            if (!project(cx + u[0] * su * inset + v[0] * sv * inset,
                    cy + u[1] * su * inset + v[1] * sv * inset,
                    cz + u[2] * su * inset + v[2] * sv * inset, width, height, out, i + 4)) {
                return false;
            }
        }

        // Полностью за экраном — не тратим вершины.
        float minX = Math.min(Math.min(out[0], out[2]), Math.min(out[4], out[6]));
        float maxX = Math.max(Math.max(out[0], out[2]), Math.max(out[4], out[6]));
        float minY = Math.min(Math.min(out[1], out[3]), Math.min(out[5], out[7]));
        float maxY = Math.max(Math.max(out[1], out[3]), Math.max(out[5], out[7]));
        return !(maxX < 0.0f || minX > width || maxY < 0.0f || minY > height);
    }

    private static boolean project(double x, double y, double z, int width, int height, float[] out, int point) {
        // Мир подаётся относительно камеры: в матрице кадра только поворот.
        PROJECTED.set((float) (x - camX), (float) (y - camY), (float) (z - camZ), 1.0f).mul(viewProjection);
        if (PROJECTED.w <= 0.0001f) {
            return false;
        }
        float inv = 1.0f / PROJECTED.w;
        float sx = (PROJECTED.x * inv * 0.5f + 0.5f) * width;
        float sy = (0.5f - PROJECTED.y * inv * 0.5f) * height;
        // Точка почти вплотную к камере даёт гигантские координаты — не рисуем.
        if (!Float.isFinite(sx) || !Float.isFinite(sy) || Math.abs(sx) > 20000.0f || Math.abs(sy) > 20000.0f) {
            return false;
        }
        out[point * 2] = sx;
        out[point * 2 + 1] = sy;
        return true;
    }

    private static void drawFace(VertexConsumer buffer, Matrix4f matrix, float[] points, float alpha) {
        int fillAlpha = Math.min(255, Math.round(FILL_ALPHA * alpha));
        int edgeAlpha = Math.min(255, Math.round(EDGE_ALPHA * alpha));

        quad(buffer, matrix, points, 4, 5, 6, 7, fillAlpha);

        float minX = Math.min(Math.min(points[0], points[2]), Math.min(points[4], points[6]));
        float maxX = Math.max(Math.max(points[0], points[2]), Math.max(points[4], points[6]));
        float minY = Math.min(Math.min(points[1], points[3]), Math.min(points[5], points[7]));
        float maxY = Math.max(Math.max(points[1], points[3]), Math.max(points[5], points[7]));
        if (maxX - minX < 2.5f && maxY - minY < 2.5f) {
            return;
        }

        // Рамка по краю грани — именно она читается как контур комнаты.
        quad(buffer, matrix, points, 0, 1, 5, 4, edgeAlpha);
        quad(buffer, matrix, points, 1, 2, 6, 5, edgeAlpha);
        quad(buffer, matrix, points, 2, 3, 7, 6, edgeAlpha);
        quad(buffer, matrix, points, 3, 0, 4, 7, edgeAlpha);
    }

    private static void quad(VertexConsumer buffer, Matrix4f matrix, float[] points,
                             int a, int b, int c, int d, int alpha) {
        if (alpha <= 0) {
            return;
        }
        // Обе намотки: грань видна с любой стороны и при включённом отсечении.
        vertex(buffer, matrix, points, a, alpha);
        vertex(buffer, matrix, points, b, alpha);
        vertex(buffer, matrix, points, c, alpha);
        vertex(buffer, matrix, points, d, alpha);
        vertex(buffer, matrix, points, d, alpha);
        vertex(buffer, matrix, points, c, alpha);
        vertex(buffer, matrix, points, b, alpha);
        vertex(buffer, matrix, points, a, alpha);
    }

    private static void vertex(VertexConsumer buffer, Matrix4f matrix, float[] points, int point, int alpha) {
        buffer.vertex(matrix, points[point * 2], points[point * 2 + 1], 0.0f)
                .color(RED, GREEN, BLUE, alpha)
                .next();
    }

    private static double squared(double x, double y, double z) {
        return x * x + y * y + z * z;
    }

    private static long packCell(int dx, int dy, int dz) {
        return ((long) (dx + 32) << 12) | ((long) (dy + 32) << 6) | (dz + 32);
    }

    private static long packEntry(int dx, int dy, int dz, int dist) {
        return (packCell(dx, dy, dz) << 6) | (dist & 63L);
    }

    private static long packFace(int x, int y, int z, int dir) {
        return ((long) (x & 0x1FFFFF) << 34)
                | ((long) (z & 0x1FFFFF) << 13)
                | ((long) ((y + 512) & 0x3FF) << 3)
                | (long) (dir & 7);
    }

    /** Набор освещённых граней одной волны. */
    private static final class FaceSet {
        private int[] x = new int[256];
        private int[] y = new int[256];
        private int[] z = new int[256];
        private byte[] dir = new byte[256];
        private float[] dist = new float[256];
        private int size;
        private float maxDist;

        private void add(int px, int py, int pz, int faceDir, float distance) {
            if (size == x.length) {
                int next = x.length * 2;
                x = Arrays.copyOf(x, next);
                y = Arrays.copyOf(y, next);
                z = Arrays.copyOf(z, next);
                dir = Arrays.copyOf(dir, next);
                dist = Arrays.copyOf(dist, next);
            }
            x[size] = px;
            y[size] = py;
            z[size] = pz;
            dir[size] = (byte) faceDir;
            dist[size] = distance;
            if (distance > maxDist) {
                maxDist = distance;
            }
            size++;
        }
    }

    private static final class Wave {
        private final long startMs;
        private final FaceSet faces;
        private final float speed;
        private final long lifeMs;

        private Wave(long startMs, FaceSet faces, float speed) {
            this.startMs = startMs;
            this.faces = faces;
            this.speed = speed;
            this.lifeMs = (long) (faces.maxDist / speed * 1000.0f) + FADE_MS + 150L;
        }
    }

    private static final class Cache {
        private final double x;
        private final double y;
        private final double z;
        private final long timeMs;
        private final FaceSet faces;

        private Cache(double x, double y, double z, long timeMs, FaceSet faces) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.timeMs = timeMs;
            this.faces = faces;
        }
    }
}
