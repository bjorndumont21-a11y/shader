package com.pixelphysics.core;

import java.util.*;

/**
 * Grade esparsa de micro-voxels. Só existem na memória os blocos que têm alguma coisa dentro:
 * cada um é um byte[4096] (16x16x16). Este arquivo não depende do Minecraft, por isso dá para testar.
 */
public final class VoxelGrid {
    /** Diz se um bloco do mundo (coordenadas de bloco) barra os micro-voxels. */
    public interface Solid {
        boolean isSolid(int x, int y, int z);

        /** Blocos com buracos (porta aberta, cerca, laje): 4096 bits dos pixels ocupados, ou null. */
        default long[] partial(int x, int y, int z) {
            return null;
        }
    }

    public static final class Cell {
        public final int x, y, z;
        public final byte[] v = new byte[4096];
        public int count;
        boolean awake = true;
        int neighbourMask = -1;
        final long[] moved = new long[64];
        /** Há quantos ticks cada pixel está caindo (para acelerar). */
        final byte[] age = new byte[4096];

        Cell(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /** Passos laterais por tick. Areia e cascalho usam todos. */
    private static final int SUBSTEPS = 8;
    /** 9,8 m/s² com 1 bloco = 1 m: em pixels por tick ao quadrado. */
    private static final double GRAVITY = 9.8 * 16 / (20 * 20);
    /** Fração (em 16 avos) das posições com a regra de achatamento, por material. */
    static final int SAND_SHARE = 5, GRAVEL_SHARE = 4, SNOW_SHARE = 3;
    /** Espessura mínima de uma poça, em pixels (tensão superficial exagerada para dar para ver). */
    private static final int PUDDLE = 3;
    private static final int MAX_CELLS_PER_TICK = 96;
    private static final int LOOK = 24;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] SPREAD = {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}};

    public final Map<Long, Cell> cells = new HashMap<>();
    /** Fontes infinitas: o bloco fica sempre cheio e solta material em volta. {x, y, z, material}. */
    public final Map<Long, int[]> sources = new HashMap<>();
    private static final int SOURCE_RATE = 160, SOURCE_CELL_LIMIT = 250;
    /** Blocos que mudaram desde a última sincronização. */
    public final Set<Long> dirty = new HashSet<>();
    public Solid solid = (x, y, z) -> false;

    private final Set<Long> touched = new HashSet<>();
    private final Map<Long, Boolean> solidCache = new HashMap<>();
    private final Map<Long, long[]> shapeCache = new HashMap<>();
    private static final long[] NO_SHAPE = new long[0];
    /** Onde líquido bateu neste tick: {x, y, z (em blocos), material}. */
    public final List<double[]> splashes = new ArrayList<>();
    private final Random random = new Random(1234);

    /** Mesma organização de bits do BlockPos.asLong(): x(26) z(26) y(12). */
    public static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF);
    }

    public static int index(int x, int y, int z) {
        return (y << 8) | (z << 4) | x;
    }

    private Cell last;
    /** Tempo máximo de simulação por tick (0 = sem limite). O que sobrar continua no próximo. */
    public long budgetNanos;

    public Cell cell(int bx, int by, int bz) {
        Cell c = last;
        if (c != null && c.x == bx && c.y == by && c.z == bz) return c;
        c = cells.get(key(bx, by, bz));
        if (c != null) last = c;
        return c;
    }

    private Cell create(int bx, int by, int bz) {
        return cells.computeIfAbsent(key(bx, by, bz), k -> new Cell(bx, by, bz));
    }

    private boolean isSolid(int bx, int by, int bz) {
        return solidCache.computeIfAbsent(key(bx, by, bz), k -> solid.isSolid(bx, by, bz));
    }

    private boolean blockedPixel(int bx, int by, int bz, int i) {
        long[] m = shapeCache.computeIfAbsent(key(bx, by, bz), k -> {
            long[] s = solid.partial(bx, by, bz);
            return s == null ? NO_SHAPE : s;
        });
        return m.length != 0 && (m[i >> 6] & (1L << (i & 63))) != 0;
    }

    private void clearCaches() {
        solidCache.clear();
        shapeCache.clear();
    }

    /** Leitura em coordenadas de micro-voxel. */
    public byte get(int x, int y, int z) {
        Cell c = cell(x >> 4, y >> 4, z >> 4);
        return c == null ? Mat.AIR : c.v[index(x & 15, y & 15, z & 15)];
    }

    private boolean free(int x, int y, int z) {
        return !isSolid(x >> 4, y >> 4, z >> 4) && !blockedPixel(x >> 4, y >> 4, z >> 4, index(x & 15, y & 15, z & 15))
                && get(x, y, z) == Mat.AIR;
    }

    public void set(int x, int y, int z, byte mat) {
        Cell c = create(x >> 4, y >> 4, z >> 4);
        put(c, index(x & 15, y & 15, z & 15), mat);
    }

    private void put(Cell c, int i, byte mat) {
        byte old = c.v[i];
        if (old == mat) return;
        if (old == Mat.AIR) c.count++;
        if (mat == Mat.AIR) c.count--;
        c.v[i] = mat;
        long k = key(c.x, c.y, c.z);
        dirty.add(k);
        touched.add(k);
    }

    public long total(byte mat) {
        long n = 0;
        for (Cell c : cells.values()) for (byte b : c.v) if (b == mat) n++;
        return n;
    }

    public boolean hasAwakeCells() {
        return cells.values().stream().anyMatch(c -> c.awake);
    }

    /** Carrega um bloco salvo no disco. */
    public void load(int bx, int by, int bz, byte[] data) {
        Cell c = create(bx, by, bz);
        System.arraycopy(data, 0, c.v, 0, Math.min(data.length, 4096));
        c.count = 0;
        for (byte b : c.v) if (b != Mat.AIR) c.count++;
        dirty.add(key(bx, by, bz));
    }

    // ------------------------------------------------------------------ simulação

    private int limit = MAX_CELLS_PER_TICK;

    public void tick(long time) {
        long started = System.nanoTime();
        clearCaches();
        splashes.clear();
        if (time % 5 == 0) checkNeighbours();

        emitSources();
        List<Cell> active = new ArrayList<>();
        for (Cell c : cells.values()) if (c.awake) active.add(c);
        // Se houver blocos demais, sorteia quais rodam neste tick; o resto continua acordado.
        if (active.size() > limit) {
            Collections.shuffle(active, random);
            active = new ArrayList<>(active.subList(0, limit));
        }
        active.sort(Comparator.comparingInt(c -> c.y));
        for (Cell c : active) c.awake = false;
        active.removeIf(c -> sources.containsKey(key(c.x, c.y, c.z)));

        for (Cell c : active) {
            if (c.count > 0 && isSolid(c.x, c.y, c.z)) displace(c.x, c.y, c.z, Set.of());
        }
        moveJellies(active);
        for (int step = 0; step < SUBSTEPS; step++) {
            for (Cell c : active) Arrays.fill(c.moved, 0L);
            for (Cell c : active) simulate(c, time, step);
        }
        finishChanges();
        if (budgetNanos > 0) { // ajusta quantos blocos rodam por tick conforme o tempo gasto
            long spent = System.nanoTime() - started;
            if (spent > budgetNanos) limit = Math.max(6, limit * 2 / 3);
            else if (spent < budgetNanos / 2) limit = Math.min(MAX_CELLS_PER_TICK, limit + 4);
        }
    }

    /** Cria a fonte, ou desliga se já existe uma igual ali. Retorna false se não couber. */
    public boolean toggleSource(int bx, int by, int bz, byte mat) {
        clearCaches();
        long k = key(bx, by, bz);
        int[] old = sources.remove(k);
        if (old != null && old[3] == mat) {
            Cell c = cells.get(k);
            if (c != null) for (int i = 0; i < 4096; i++) put(c, i, Mat.AIR);
            finishChanges();
            return true;
        }
        if (isSolid(bx, by, bz)) return false;
        sources.put(k, new int[]{bx, by, bz, mat});
        fill(bx, by, bz, mat);
        finishChanges();
        return true;
    }

    private void fill(int bx, int by, int bz, byte mat) {
        Cell c = create(bx, by, bz);
        if (c.count == 4096 && c.v[0] == mat) return;
        for (int i = 0; i < 4096; i++) if (!blockedPixel(bx, by, bz, i)) put(c, i, mat);
    }

    private void emitSources() {
        for (Iterator<int[]> it = sources.values().iterator(); it.hasNext(); ) {
            int[] s = it.next();
            if (isSolid(s[0], s[1], s[2])) { // colocaram um bloco em cima da fonte
                it.remove();
                continue;
            }
            byte mat = (byte) s[3];
            fill(s[0], s[1], s[2], mat);
            if (cells.size() >= SOURCE_CELL_LIMIT) continue;
            int x = s[0] << 4, y = s[1] << 4, z = s[2] << 4, made = 0;
            // Primeiro por baixo; se estiver apoiada, pelos quatro lados.
            for (int i = 0; i < 256 && made < SOURCE_RATE; i++) {
                int j = (i * 73 + random.nextInt(4)) & 255;
                if (free(x + (j & 15), y - 1, z + (j >> 4))) {
                    set(x + (j & 15), y - 1, z + (j >> 4), mat);
                    made++;
                }
            }
            for (int h = 0; h < 16 && made < SOURCE_RATE; h++) {
                for (int a = 0; a < 16 && made < SOURCE_RATE; a++) {
                    int[][] side = {{x - 1, y + h, z + a}, {x + 16, y + h, z + a}, {x + a, y + h, z - 1}, {x + a, y + h, z + 16}};
                    for (int[] p : side) {
                        if (made < SOURCE_RATE && free(p[0], p[1], p[2])) {
                            set(p[0], p[1], p[2], mat);
                            made++;
                        }
                    }
                }
            }
        }
    }

    private record Pix(int x, int y, int z) {}

    /** Slime não escorre: cada corpo de geleia cai inteiro, sem mudar de forma. */
    private void moveJellies(List<Cell> active) {
        Set<Pix> visited = new HashSet<>();
        for (Cell c : active) {
            for (int i = 0; i < 4096; i++) {
                if (c.v[i] != Mat.SLIME) continue;
                Pix seed = new Pix((c.x << 4) + (i & 15), (c.y << 4) + (i >> 8), (c.z << 4) + ((i >> 4) & 15));
                if (visited.add(seed)) moveJelly(seed, visited);
            }
        }
    }

    private void moveJelly(Pix seed, Set<Pix> visited) {
        List<Pix> body = new ArrayList<>();
        Set<Pix> mine = new HashSet<>();
        body.add(seed);
        mine.add(seed);
        for (int n = 0; n < body.size() && body.size() < 40000; n++) {
            Pix p = body.get(n);
            for (int[] d : SPREAD) {
                Pix q = new Pix(p.x() + d[0], p.y() + d[1], p.z() + d[2]);
                if (get(q.x(), q.y(), q.z()) == Mat.SLIME && mine.add(q)) body.add(q);
            }
        }
        visited.addAll(mine);
        Cell first = cell(seed.x() >> 4, seed.y() >> 4, seed.z() >> 4);
        int si = index(seed.x() & 15, seed.y() & 15, seed.z() & 15);
        int age = Math.min(100, first.age[si] + 1);
        int wanted = (int) Math.max(1, Math.min(4, Math.round(GRAVITY * age)));
        int d = wanted;
        for (Pix p : body) {
            for (int k = 1; k <= d; k++) {
                Pix under = new Pix(p.x(), p.y() - k, p.z());
                if (mine.contains(under)) break;
                if (!free(under.x(), under.y(), under.z())) d = k - 1;
            }
            if (d == 0) break;
        }
        if (d == 0) {
            first.age[si] = 0;
            return;
        }
        for (Pix p : body) set(p.x(), p.y(), p.z(), Mat.AIR);
        for (Pix p : body) {
            set(p.x(), p.y() - d, p.z(), Mat.SLIME);
            cell(p.x() >> 4, (p.y() - d) >> 4, p.z() >> 4).age[index(p.x() & 15, (p.y() - d) & 15, p.z() & 15)] = (byte) age;
        }
    }

    /** Acorda os vizinhos de tudo que mudou e apaga blocos vazios. */
    private void finishChanges() {
        for (long k : touched) {
            Cell c = cells.get(k);
            if (c == null) continue;
            for (int dx = -1; dx <= 1; dx++)
                for (int dy = -1; dy <= 1; dy++)
                    for (int dz = -1; dz <= 1; dz++) {
                        Cell n = cell(c.x + dx, c.y + dy, c.z + dz);
                        if (n != null) n.awake = true;
                    }
        }
        touched.clear();
        cells.values().removeIf(c -> c.count == 0);
        last = null;
    }

    /** Se um bloco vizinho foi quebrado ou colocado, o líquido parado precisa acordar. */
    private void checkNeighbours() {
        for (Cell c : cells.values()) {
            int mask = isSolid(c.x, c.y, c.z) ? 64 : 0;
            for (int i = 0; i < 6; i++) {
                int[] d = SPREAD[i];
                if (isSolid(c.x + d[0], c.y + d[1], c.z + d[2])) mask |= 1 << i;
            }
            // Abrir ou fechar uma porta muda o formato sem mudar o resto.
            for (int[] d : SPREAD) mask = mask * 31 + Arrays.hashCode(solid.partial(c.x + d[0], c.y + d[1], c.z + d[2]));
            mask = mask * 31 + Arrays.hashCode(solid.partial(c.x, c.y, c.z));
            if (mask != c.neighbourMask) {
                c.neighbourMask = mask;
                c.awake = true;
            }
        }
    }

    private void simulate(Cell c, long time, int step) {
        if (c.count == 0 || isSolid(c.x, c.y, c.z)) return;
        int ox = c.x << 4, oy = c.y << 4, oz = c.z << 4;
        for (int i = 0; i < 4096; i++) { // índice cresce com y: processa de baixo para cima
            byte m = c.v[i];
            if (m == Mat.AIR || m == Mat.SLIME || (c.moved[i >> 6] & (1L << (i & 63))) != 0) continue;
            // Depois dos primeiros passos só areia e cascalho ainda se mexem.
            if (step >= (m == Mat.WATER ? 4 : 2) && m != Mat.SAND && m != Mat.GRAVEL && m != Mat.RED_SAND) continue;
            if (m != Mat.LAVA && boxedIn(c, i)) {
                c.age[i] = 0;
                continue;
            }
            int x = ox + (i & 15), y = oy + (i >> 8), z = oz + ((i >> 4) & 15);
            if (m == Mat.LAVA && touchesWater(x, y, z)) {
                put(c, i, Mat.STONE);
                continue;
            }
            // Quantas vezes por tick o material anda para o lado.
            boolean side = switch (m) {
                case Mat.WATER -> step < 4;                     // cerca de 5 m/s
                case Mat.SNOW -> step < 2;                      // cerca de 2,5 m/s
                case Mat.LAVA -> step == 0 && time % 4 == 0;    // cerca de 0,3 m/s
                case Mat.SLIME -> step == 0 && time % 6 == 0;   // cerca de 0,2 m/s
                default -> true;
            };
            if ((m == Mat.LAVA && time % 4 != 0) || (m == Mat.SLIME && time % 6 != 0)) c.awake = true;
            if (step == 0 && fall(c, i, x, y, z, m)) continue;
            if (side) move(x, y, z, m);
        }
    }

    /** Velocidade máxima de queda em pixels por tick (1 px/tick = 1,25 m/s). */
    private static int maxFall(byte m) {
        return switch (m) {
            case Mat.SNOW -> 1;
            case Mat.LAVA, Mat.SLIME -> 4;
            default -> 8; // 10 m/s: gotas grandes de chuva
        };
    }

    private boolean fall(Cell c, int i, int x, int y, int z, byte m) {
        if (!free(x, y - 1, z)) {
            c.age[i] = 0;
            return false;
        }
        int age = Math.min(100, c.age[i] + 1);
        int wanted = (int) Math.max(1, Math.min(maxFall(m), Math.round(GRAVITY * age)));
        int d = 1;
        while (d < wanted && free(x, y - d - 1, z)) d++;
        swap(x, y, z, x, y - d, z);
        c.age[i] = 0;
        cell(x >> 4, (y - d) >> 4, z >> 4).age[index(x & 15, (y - d) & 15, z & 15)] = (byte) age;
        // Respingo quando um fio de líquido que caía bate em algo.
        if (Mat.isLiquid(m) && splashes.size() < 4 && !free(x, y - d - 1, z)
                && get(x, y - d + 1, z) == Mat.AIR && random.nextInt(8) == 0) {
            splashes.add(new double[]{(x + 0.5) / 16, (y - d) / 16.0, (z + 0.5) / 16, m});
        }
        return true;
    }

    /** Cercado por baixo e pelos quatro lados dentro do mesmo bloco: não tem para onde ir. */
    private static boolean boxedIn(Cell c, int i) {
        int x = i & 15, z = (i >> 4) & 15;
        if (i < 256 || x == 0 || x == 15 || z == 0 || z == 15) return false;
        byte below = c.v[i - 256];
        if (below == Mat.AIR || (Mat.isLiquid(below) && !Mat.isLiquid(c.v[i]))) return false;
        return c.v[i - 1] != Mat.AIR && c.v[i + 1] != Mat.AIR && c.v[i - 16] != Mat.AIR && c.v[i + 16] != Mat.AIR;
    }

    private boolean touchesWater(int x, int y, int z) {
        for (int[] d : SPREAD) if (get(x + d[0], y + d[1], z + d[2]) == Mat.WATER) return true;
        return false;
    }

    private void move(int x, int y, int z, byte m) {
        if (free(x, y - 1, z)) {
            // Pó que está só escorregando no monte desce já; queda livre segue a gravidade.
            boolean powder = !Mat.isLiquid(m) && m != Mat.SLIME && m != Mat.SNOW;
            if (powder && cell(x >> 4, y >> 4, z >> 4).age[index(x & 15, y & 15, z & 15)] == 0) {
                swap(x, y, z, x, y - 1, z);
            }
            return;
        }
        boolean liquid = Mat.isLiquid(m);
        // Pós afundam na água e na lava (troca de lugar, o volume se mantém).
        if (!liquid && Mat.isLiquid(get(x, y - 1, z))) {
            swap(x, y, z, x, y - 1, z);
            return;
        }
        int r = random.nextInt(4);
        int depth = 0;
        while (depth < PUDDLE && Mat.isLiquid(get(x, y - 1 - depth, z))) depth++;
        for (int n = 0; n < 4; n++) {
            int[] d = SIDES[(r + n) & 3];
            int nx = x + d[0], nz = z + d[1];
            if (free(nx, y, nz) && free(nx, y - 1, nz) && (m != Mat.SLIME || deep(nx, y, nz, 12))
                    && (!liquid || depth >= PUDDLE || hole(nx, y, nz, depth))) {
                swap(x, y, z, nx, y - 1, nz);
                return;
            }
        }
        if (!liquid) {
            if (m != Mat.SLIME) flatten(x, y, z, m, r);
            return;
        }

        // Pressão: líquido com líquido em cima é empurrado para o lado.
        if (Mat.isLiquid(get(x, y + 1, z))) {
            for (int n = 0; n < 4; n++) {
                int[] d = SIDES[(r + n) & 3];
                if (free(x + d[0], y, z + d[1]) && (depth >= PUDDLE || hole(x + d[0], y, z + d[1], depth))) {
                    swap(x, y, z, x + d[0], y, z + d[1]);
                    return;
                }
            }
        }
        // Procura o desnível mais próximo e anda um passo na direção dele.
        int best = LOOK + 1;
        int[] bestDir = null;
        for (int n = 0; n < 4; n++) {
            int[] d = SIDES[(r + n) & 3];
            for (int dist = 1; dist < best; dist++) {
                int nx = x + d[0] * dist, nz = z + d[1] * dist;
                if (!free(nx, y, nz)) break;
                if (free(nx, y - 1, nz) && (depth >= PUDDLE || hole(nx, y, nz, depth))) {
                    best = dist;
                    bestDir = d;
                    break;
                }
            }
        }
        if (bestDir != null) swap(x, y, z, x + bestDir[0], y, z + bestDir[1]);
    }

    /** Os pixels y-1 até y-n da coluna estão livres? */
    private boolean deep(int x, int y, int z, int n) {
        for (int i = 1; i <= n; i++) if (!free(x, y - i, z)) return false;
        return true;
    }

    /** A coluna vizinha desce abaixo do chão daqui (buraco ou borda de verdade)? */
    private boolean hole(int x, int y, int z, int depth) {
        return deep(x, y, z, depth + 1);
    }

    /**
     * Ângulo de repouso. A regra diagonal sozinha dá montes de 45°. Em parte das posições o grão
     * também anda quando o degrau está 2 pixels adiante, o que achata o monte até o ângulo real.
     */
    private void flatten(int x, int y, int z, byte m, int r) {
        int share = m == Mat.SNOW ? SNOW_SHARE : m == Mat.GRAVEL ? GRAVEL_SHARE : SAND_SHARE;
        if (((x * 7 + z * 13 + y * 5) & 15) >= share) return;
        for (int n = 0; n < 4; n++) {
            int[] d = SIDES[(r + n) & 3];
            int nx = x + d[0], nz = z + d[1], fx = x + 2 * d[0], fz = z + 2 * d[1];
            if (free(nx, y, nz) && free(fx, y, fz) && free(fx, y - 1, fz)) {
                swap(x, y, z, nx, y, nz);
                return;
            }
        }
    }

    private void swap(int ax, int ay, int az, int bx, int by, int bz) {
        Cell a = create(ax >> 4, ay >> 4, az >> 4);
        Cell b = create(bx >> 4, by >> 4, bz >> 4);
        int ia = index(ax & 15, ay & 15, az & 15), ib = index(bx & 15, by & 15, bz & 15);
        byte ma = a.v[ia], mb = b.v[ib];
        put(a, ia, mb);
        put(b, ib, ma);
        b.moved[ib >> 6] |= 1L << (ib & 63);
    }

    // ------------------------------------------------------------------ despejar, deslocar, limpar

    /**
     * Reserva espaço para "amount" voxels a partir do bloco inicial, se espalhando pelos vizinhos.
     * Retorna null se não couber tudo (assim nada é perdido).
     */
    private List<int[]> findRoom(int bx, int by, int bz, int amount, Set<Long> blocked) {
        List<int[]> slots = new ArrayList<>(amount);
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        Set<Long> seen = new HashSet<>();
        queue.add(new int[]{bx, by, bz});
        seen.add(key(bx, by, bz));
        int visited = 0;
        while (!queue.isEmpty() && slots.size() < amount && visited++ < 512) {
            int[] p = queue.poll();
            long k = key(p[0], p[1], p[2]);
            boolean start = visited == 1;
            boolean isBlocked = blocked.contains(k);
            if (!isBlocked && !isSolid(p[0], p[1], p[2])) {
                Cell c = cells.get(k);
                for (int i = 0; i < 4096 && slots.size() < amount; i++) {
                    if ((c == null || c.v[i] == Mat.AIR) && !blockedPixel(p[0], p[1], p[2], i)) slots.add(new int[]{p[0], p[1], p[2], i});
                }
            } else if (!start) {
                continue; // não atravessa paredes
            }
            for (int[] d : SPREAD) {
                int nx = p[0] + d[0], ny = p[1] + d[1], nz = p[2] + d[2];
                if (seen.add(key(nx, ny, nz))) queue.add(new int[]{nx, ny, nz});
            }
        }
        return slots.size() == amount ? slots : null;
    }

    /** Despeja um volume (um balde = 4096). Retorna false se não houver espaço. */
    public boolean pour(int bx, int by, int bz, byte mat, int amount) {
        clearCaches();
        if (isSolid(bx, by, bz)) return false;
        List<int[]> room = findRoom(bx, by, bz, amount, Set.of());
        if (room == null) return false;
        for (int[] s : room) put(create(s[0], s[1], s[2]), s[3], mat);
        finishChanges();
        return true;
    }

    /** Tira tudo de um bloco (um pistão vai entrar) e coloca nos lados e em cima. */
    public boolean displace(int bx, int by, int bz, Set<Long> alsoBlocked) {
        Cell c = cell(bx, by, bz);
        if (c == null || c.count == 0) return true;
        Set<Long> blocked = new HashSet<>(alsoBlocked);
        blocked.add(key(bx, by, bz));
        List<int[]> room = findRoom(bx, by, bz, c.count, blocked);
        if (room == null) return false;
        int next = 0;
        for (int i = 0; i < 4096; i++) {
            byte m = c.v[i];
            if (m == Mat.AIR) continue;
            int[] s = room.get(next++);
            put(create(s[0], s[1], s[2]), s[3], m);
            put(c, i, Mat.AIR);
        }
        return true;
    }

    public int clear(int bx, int by, int bz, int radius) {
        int removed = 0;
        for (Iterator<Cell> it = cells.values().iterator(); it.hasNext(); ) {
            Cell c = it.next();
            if (Math.abs(c.x - bx) <= radius && Math.abs(c.y - by) <= radius && Math.abs(c.z - bz) <= radius) {
                removed += c.count;
                sources.remove(key(c.x, c.y, c.z));
                dirty.add(key(c.x, c.y, c.z));
                it.remove();
                last = null;
            }
        }
        return removed;
    }

    /** Após pistões mexerem nos voxels, fora do tick. */
    public void flushChanges() {
        clearCaches();
        finishChanges();
    }
}
